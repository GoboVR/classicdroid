#!/usr/bin/env python3
# ClassicDroid source resolver (MIT).
#
# Finds, downloads and verifies the files for catalog versions, without browser
# automation and without copying any GPL code. The idea is the same as other
# open APK helpers:
#   * APKMirror: its app-exists API (one request names the latest stable release
#     and its variant pages), then the variant page -> download page -> file. The
#     client identifies as "ClassicDroid/<ver>", not as a browser.
#   * APKPure: the direct endpoint d.apkpure.com/b/<KIND>/<package>?versionCode=N
#     answers with one redirect to the file.
#   * Archive.org: plain direct URLs (and zip members) for archived APKs.
#   * Uptodown: only used for HTML fallback (page -> data-url / download link);
#     often blocked by a challenge, so it is last.
#
# Usage:
#   python3 tools/fetch_sources.py [--catalog catalog.json] [--only id,id] [--job-dir DIR]
#                                  [--check] [--no-download]
# For each version with sources it downloads each source, checks it is an APK or
# bundle, compares the sources' SHA-256, reads the manifest/ABIs and writes the
# verified facts back into the catalog. A game where no source works is marked
# availability=unavailable with a note.
import argparse
import base64
import gzip
import hashlib
import json
import os
import re
import shutil
import sys
import tempfile
import time
import urllib.error
import urllib.parse
import urllib.request
import zipfile

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import apkpatch  # noqa: E402

UA = "ClassicDroid/1.0"
# Public client credential published by APKMirror's API for third-party apps
# (the same one several open clients use). Not a secret.
APKMIRROR_API = "https://www.apkmirror.com/wp-json/apkm/v1/app_exists/"
APKMIRROR_AUTH = "Basic YXBpLWFwa3VwZGF0ZXI6cm01cmNmcnVVakt5MDRzTXB5TVBKWFc4"
DELAY = 2.0


def log(*a):
    print(*a, file=sys.stderr, flush=True)


def http_get(url, referer=None, max_bytes=None, timeout=60, method="GET", data=None, headers=None):
    h = {"User-Agent": UA, "Accept": "*/*"}
    if referer:
        h["Referer"] = referer
    if headers:
        h.update(headers)
    req = urllib.request.Request(url, data=data, headers=h, method=method)
    try:
        with urllib.request.urlopen(req, timeout=timeout) as resp:
            body = resp.read(max_bytes) if max_bytes else resp.read()
            if resp.headers.get("Content-Encoding") == "gzip" and method != "HEAD":
                body = gzip.decompress(body)
            return resp.status, resp.geturl(), body, dict(resp.headers)
    except urllib.error.HTTPError as e:
        return e.code, url, e.read(4000), dict(e.headers)
    except Exception as e:
        return 0, url, str(e).encode(), {}


def http_text(url, **kw):
    st, final, body, hdr = http_get(url, **kw)
    return st, final, body.decode("utf-8", "replace") if isinstance(body, (bytes, bytearray)) else str(body), hdr


# --------------------------------------------------------------------------- #
# APKMirror
# --------------------------------------------------------------------------- #
def apkmirror_api(packages):
    body = json.dumps({"pnames": list(packages), "exclude": ["alpha", "beta"]}).encode()
    st, _, raw, _ = http_get(APKMIRROR_API, method="POST", data=body,
                             headers={"Content-Type": "application/json", "Authorization": APKMIRROR_AUTH})
    if st != 200:
        raise RuntimeError("APKMirror API HTTP %s: %s" % (st, raw[:120]))
    return {g["pname"]: g for g in json.loads(raw).get("data", [])}


def apkmirror_resolve(variant_page):
    """Return (final_download_url, referer) for an APKMirror variant page."""
    st, _, html, _ = http_text(variant_page)
    if st != 200:
        raise RuntimeError("APKMirror variant page HTTP %s" % st)
    if "Just a moment" in html or "cf-mitigated" in str(html[:500]):
        raise RuntimeError("APKMirror Cloudflare challenge on variant page")
    m = re.search(r'<a[^>]*class="[^"]*downloadButton[^"]*"[^>]*href="([^"]+)"', html, re.I)
    if not m:
        raise RuntimeError("APKMirror download button not found")
    dl_page = urllib.parse.urljoin("https://www.apkmirror.com", m.group(1))
    time.sleep(DELAY)
    st, _, html2, _ = http_text(dl_page, referer=variant_page)
    if st != 200:
        raise RuntimeError("APKMirror download page HTTP %s" % st)
    if "Just a moment" in html2:
        raise RuntimeError("APKMirror Cloudflare challenge on download page")
    links = re.findall(
        r'href="([^"]*(?:download\.php\?id=|downloadr2\.apkmirror\.com/wp-content/uploads/[^"]*\.(?:apk|apkm|apks|zip))[^"]*)"',
        html2)
    if not links:
        raise RuntimeError("APKMirror final download link not found")
    final = links[0]
    if final.startswith("/"):
        final = "https://www.apkmirror.com" + final
    return final, dl_page


def apkmirror_download_url(page):
    final, referer = apkmirror_resolve(page)
    st, loc, body, hdr = http_get(final, referer=referer, max_bytes=2048)
    if st not in (200, 206) or b"<html" in body[:200].lower():
        raise RuntimeError("APKMirror file request failed (HTTP %s)" % st)
    return final, referer


# --------------------------------------------------------------------------- #
# APKPure direct
# --------------------------------------------------------------------------- #
def apkpure_url(package, version_code=None, kind="APK"):
    q = "?versionCode=%s" % version_code if version_code else "?version=latest"
    return "https://d.apkpure.com/b/%s/%s%s" % (kind, package, q)


def apkpure_resolve(package, version_code=None, kind="APK"):
    url = apkpure_url(package, version_code, kind)
    st, final, _, _ = http_get(url, method="HEAD")
    if st == 200 and "winudf.com" in final:
        return url
    # Some endpoints reject HEAD; try a tiny ranged GET.
    st, final, body, hdr = http_get(url, max_bytes=1024, headers={"Range": "bytes=0-1023"})
    if st in (200, 206) and "winudf.com" in final:
        return url
    raise RuntimeError("APKPure direct HTTP %s" % st)


# --------------------------------------------------------------------------- #
# Uptodown HTML fallback
# --------------------------------------------------------------------------- #
def uptodown_resolve(page):
    st, _, html, _ = http_text(page)
    if st != 200:
        raise RuntimeError("Uptodown page HTTP %s" % st)
    if "Just a moment" in html:
        raise RuntimeError("Uptodown challenge")
    m = re.search(r'data-url="(https://dw[^"]+)"', html) or \
        re.search(r'id="detail-download-button"[^>]*data-url="([^"]+)"', html) or \
        re.search(r'href="(https://dw\.[^"]+)"', html)
    if not m:
        raise RuntimeError("Uptodown download link not found")
    return page


# --------------------------------------------------------------------------- #
# One source -> local file
# --------------------------------------------------------------------------- #
def resolve_candidate(src):
    """Return (url, referer) for a catalog source dict."""
    t = src.get("type")
    if t == "apkmirror":
        return apkmirror_download_url(src["page"])
    if t == "apkpure":
        url = apkpure_resolve(src["package"], src.get("version_code"), src.get("kind", "APK"))
        return url, "https://apkpure.com/"
    if t == "uptodown":
        url = uptodown_resolve(src["page"])
        return url, src["page"]
    if t == "archive":
        if src.get("member"):
            return src["url"], "https://archive.org/"
        return src["url"], "https://archive.org/"
    raise RuntimeError("unknown source type %r" % t)


def download_to(url, referer, dst, extra_headers=None):
    h = {"User-Agent": UA, "Accept": "*/*"}
    if referer:
        h["Referer"] = referer
    if extra_headers:
        h.update(extra_headers)
    req = urllib.request.Request(url, headers=h)
    n = 0
    with urllib.request.urlopen(req, timeout=180) as resp, open(dst, "wb") as f:
        while True:
            b = resp.read(1 << 20)
            if not b:
                break
            f.write(b)
            n += len(b)
    return n


def sha256_file(path):
    h = hashlib.sha256()
    with open(path, "rb") as f:
        for c in iter(lambda: f.read(1 << 20), b""):
            h.update(c)
    return h.hexdigest()


def inspect_local(path):
    hdr = open(path, "rb").read(4)
    if hdr[:2] != b"PK":
        raise RuntimeError("not a zip/apk file")
    info = apkpatch.inspect_apk(path)
    bundle = apkpatch.is_bundle_zip(path)
    out = {
        "sha256": sha256_file(path),
        "size": os.path.getsize(path),
        "kind": "bundle" if bundle else "apk",
        "abis": apkpatch.abis_in_zip(path),
        "splits": len(apkpatch.bundle_entries(path)[0]) if bundle else 0,
    }
    for k in ("package", "version_code", "version", "min_sdk", "target_sdk"):
        if info.get(k) is not None:
            out[k] = info[k]
    return out


# --------------------------------------------------------------------------- #
def main():
    ap = argparse.ArgumentParser(description="Resolve and verify catalog download sources")
    ap.add_argument("--catalog", default=os.path.join(os.path.dirname(HERE), "catalog.json"))
    ap.add_argument("--only", help="comma separated game ids")
    ap.add_argument("--job-dir", default=os.environ.get("CLASSICDROID_JOB_DIR") or os.path.join(os.path.expanduser("~"), "tmp", "classicdroid-fetch"))
    ap.add_argument("--check", action="store_true", help="only check that each source resolves, do not download")
    ap.add_argument("--no-download", action="store_true")
    args = ap.parse_args()

    cat = json.load(open(args.catalog, encoding="utf-8"))
    only = set(args.only.split(",")) if args.only else None
    os.makedirs(args.job_dir, exist_ok=True)
    changed = False

    for game in cat["games"]:
        if only and game["id"] not in only:
            continue
        versions = game.get("versions", [])
        if not versions:
            continue
        for ver in versions:
            sources = []
            if ver.get("url"):
                sources.append({"type": "direct", "url": ver["url"]})
            sources += ver.get("sources", [])
            if not sources:
                continue
            label = "%s %s" % (game["id"], ver.get("version"))
            log("\n== " + label)
            results = []
            for src in sources:
                t = src.get("type")
                # Direct links (GitHub, F-Droid, archive.org) are already in url.
                if t == "direct" and not args.check and ver.get("verified") and ver.get("sha256") and ver.get("size"):
                    # still re-download when explicitly requested; skip only with --check
                    pass
                try:
                    if t == "apkpure":
                        download_url, referer = resolve_candidate(src)
                    elif t == "apkmirror":
                        download_url, referer = resolve_candidate(src)
                    elif t == "uptodown":
                        download_url, referer = resolve_candidate(src)
                    elif t == "archive":
                        download_url, referer = src["url"], "https://archive.org/"
                    elif t == "direct":
                        download_url, referer = src["url"], None
                    else:
                        raise RuntimeError("unknown source")
                    log("  %s -> %s" % (t, download_url[:110]))
                    if args.check:
                        continue
                    dst = os.path.join(args.job_dir, "%s.%s.part" % (game["id"], t))
                    try:
                        info = None
                        last = None
                        for attempt in range(3):
                            try:
                                time.sleep(DELAY)
                                download_to(download_url, referer, dst)
                                info = inspect_local(dst)
                                break
                            except Exception as e:
                                last = e
                                log("  %s download attempt %d failed: %s" % (t, attempt + 1, e))
                        if info is None:
                            raise last or RuntimeError("download failed")
                    finally:
                        if os.path.exists(dst):
                            os.remove(dst)
                    log("  %s: sha256 %s size %d abis %s pkg %s ver %s" % (
                        t, info["sha256"], info["size"], ",".join(info["abis"]) or "-",
                        info.get("package"), info.get("version")))
                    results.append((t, info))
                except Exception as e:
                    log("  %s FAILED: %s" % (t, e))
            if args.check or args.no_download or not results:
                continue
            # Prefer a verified result matching the catalog sha256 if one exists.
            chosen = next((r for r in results if r[1]["sha256"] == ver.get("sha256")), results[0])
            tname, info = chosen
            mismatches = [r[0] for r in results if r[1]["sha256"] != info["sha256"]]
            ver["sha256"] = info["sha256"]
            ver["size"] = info["size"]
            ver["kind"] = info["kind"]
            ver["abis"] = info["abis"]
            ver["splits"] = info["splits"]
            if info.get("version_code") is not None:
                ver["version_code"] = info["version_code"]
            if info.get("min_sdk") is not None:
                ver["min_sdk"] = info["min_sdk"]
            if info.get("target_sdk") is not None:
                ver["target_sdk"] = info["target_sdk"]
            if not ver.get("version") or ver["version"] in ("unknown", "latest"):
                if info.get("version"):
                    ver["version"] = info["version"]
            pkg = info.get("package")
            if game.get("package") and pkg and pkg != game["package"]:
                ver["note"] = (ver.get("note", "") + " File package is %s, not %s." % (pkg, game["package"])).strip()
            ver["verified"] = True
            note = "Downloaded and verified %s (%s)." % (time.strftime("%Y-%m-%d"),
                                                         "sha256, size, ABIs and manifest read from the file")
            if mismatches:
                note += " Sources with a different SHA-256: %s." % ", ".join(mismatches)
            ver["note"] = note
            changed = True
        # availability
        ok = any(v.get("verified") and (v.get("url") or v.get("sources")) for v in versions)
        game["availability"] = "available" if ok else "unavailable"
        log("  => %s availability=%s" % (game["id"], game["availability"]))

    if changed:
        cat["updated"] = time.strftime("%Y-%m-%d")
        tmp = args.catalog + ".tmp"
        with open(tmp, "w", encoding="utf-8") as f:
            json.dump(cat, f, indent=2, ensure_ascii=False)
            f.write("\n")
        os.replace(tmp, args.catalog)
        log("\nCatalog updated: " + args.catalog)


if __name__ == "__main__":
    main()
