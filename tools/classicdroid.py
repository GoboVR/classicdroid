#!/usr/bin/env python3
# ClassicDroid CLI (MIT): manage catalog.json, inspect APKs and bundles, and patch APKs.
#
#   classicdroid.py inspect <file.apk|bundle>
#   classicdroid.py hash <file>
#   classicdroid.py lint [catalog.json]
#   classicdroid.py verify [catalog.json] [--dir DIR]
#   classicdroid.py add [catalog.json] --apk FILE --title T --id ID --category 1|2|3
#                      [--package P] [--year Y] [--engine E] [--url U] [--license L]
#                      [--recipe R] [--notes TEXT] [--verified]
#   classicdroid.py patch [catalog.json] --id ID --input FILE -o OUT.apk
#                      [--recipe NAME] [--keystore KS] [--no-sign] [--sdk DIR]
#   classicdroid.py splits <bundle>
import argparse
import hashlib
import json
import os
import re
import shutil
import sys
import tempfile
import zipfile

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import apkpatch  # noqa: E402

DEFAULT_CATALOG = os.path.join(os.path.dirname(HERE), "catalog.json")
RECIPES_FILE = os.path.join(HERE, "recipes.json")
REQUIRED_GAME = ("id", "title", "package", "category", "release_year", "engine",
                 "source", "compatibility", "versions")
VALID_CATEGORIES = (1, 2, 3)
VALID_KINDS = ("apk", "bundle")
VALID_AVAILABILITY = ("available", "unavailable")
VALID_COMPAT = ("works", "runs", "needs_patch", "needs_build", "not_arm64", "needs_arm32_revive", "unverified", "unavailable")
VALID_SOURCES = ("apkmirror", "uptodown", "archive")


def die(msg, code=1):
    print("error: " + msg, file=sys.stderr)
    sys.exit(code)


def load_json(path):
    with open(path, encoding="utf-8") as f:
        return json.load(f)


def save_json(path, data):
    tmp = path + ".tmp"
    with open(tmp, "w", encoding="utf-8") as f:
        json.dump(data, f, indent=2, ensure_ascii=False)
        f.write("\n")
    os.replace(tmp, path)


def load_recipes():
    return load_json(RECIPES_FILE)["recipes"]


def sanitize_name(name):
    """Normalize a download name: no path, safe chars, ends in .apk."""
    base = os.path.basename(name.replace("\\", "/"))
    base = re.sub(r"[^A-Za-z0-9._-]+", "_", base).strip("._") or "game"
    base = re.sub(r"\.(apkm|xapk|apks|zip|apk)$", "", base, flags=re.I)
    return base + ".apk"


# --------------------------------------------------------------------------- #
def cmd_hash(args):
    out = apkpatch.inspect_apk(args.file)
    if apkpatch.is_bundle_zip(args.file):
        out["kind"] = "bundle"
        apks, obbs, _ = apkpatch.bundle_entries(args.file)
        out["splits"] = len(apks)
        out["obb"] = obbs
    else:
        out["kind"] = "apk"
    print(json.dumps(out, indent=2))


def cmd_inspect(args):
    out = apkpatch.inspect_apk(args.file)
    print(json.dumps(out, indent=2))


def cmd_splits(args):
    apks, obbs, meta = apkpatch.bundle_entries(args.file)
    print(json.dumps({"apk_entries": apks, "obb_entries": obbs, "other": meta,
                      "abis": apkpatch.abis_in_zip(args.file)}, indent=2))


def cmd_lint(args):
    cat = load_json(args.catalog)
    errors, warnings, seen = [], [], set()
    if cat.get("schema_version") != 1:
        errors.append("schema_version must be 1")
    recipes = load_recipes()
    allowed_genres = set(cat.get("genres") or [])
    for g in cat.get("games", []):
        gid = g.get("id", "?")
        for k in REQUIRED_GAME:
            if k not in g:
                errors.append("%s: missing field %s" % (gid, k))
        if gid in seen:
            errors.append("%s: duplicate id" % gid)
        seen.add(gid)
        if g.get("category") not in VALID_CATEGORIES:
            errors.append("%s: category must be 1, 2 or 3" % gid)
        genres = g.get("genres")
        if not isinstance(genres, list) or not genres:
            errors.append("%s: genres must be a non-empty list" % gid)
        elif allowed_genres and any(x not in allowed_genres for x in genres):
            errors.append("%s: unknown genre in %s" % (gid, genres))
        if g.get("availability") not in VALID_AVAILABILITY:
            errors.append("%s: availability must be available or unavailable" % gid)
        if g.get("availability") == "unavailable" and g.get("versions") and not all(
                v.get("local_build") or (v.get("import_fallback") and not v.get("url") and not v.get("sources"))
                for v in g.get("versions")):
            warnings.append("%s: marked unavailable but has version entries" % gid)
        if g.get("availability") == "available" and not g.get("versions"):
            errors.append("%s: marked available but has no version entries" % gid)
        if "port" in g and not isinstance(g.get("port"), bool):
            errors.append("%s: port must be true or false" % gid)
        compat = (g.get("compatibility") or {}).get("status")
        if compat not in VALID_COMPAT:
            errors.append("%s: compatibility.status %r is not one of %s" % (gid, compat, ", ".join(VALID_COMPAT)))
        if not g.get("versions"):
            warnings.append("%s: no versions" % gid)
        for v in g.get("versions", []):
            name = "%s %s" % (gid, v.get("version", "?"))
            has_source = bool(v.get("url")) or bool(v.get("sources"))
            local_build = v.get("local_build") is True
            import_fallback = v.get("import_fallback") is True
            needs_file = import_fallback and not has_source
            req = ["version", "file", "sha256", "size", "kind"] + (["url_or_sources"] if v.get("verified") and not has_source and not local_build and not needs_file else [])
            if v.get("verified") and not has_source and not local_build and not needs_file:
                errors.append("%s: verified version needs url or sources" % name)
                req.remove("url_or_sources")
            if local_build and has_source:
                errors.append("%s: local_build version must not have a public url or source" % name)
            for src in v.get("sources") or []:
                if src.get("type") not in VALID_SOURCES:
                    errors.append("%s: unknown source type %r" % (name, src.get("type")))
                if src.get("type") == "apkmirror" and not str(src.get("page", "")).startswith("https://www.apkmirror.com/"):
                    errors.append("%s: apkmirror source needs a page URL" % name)
                if src.get("type") == "uptodown" and not str(src.get("page", "")).startswith("https://"):
                    errors.append("%s: uptodown source needs a page URL" % name)
                if src.get("type") == "archive" and not str(src.get("url", "")).startswith("https://"):
                    errors.append("%s: archive source needs a URL" % name)
            for k in req:
                if not v.get(k) and v.get(k) != 0:
                    errors.append("%s: version missing %s" % (name, k))
            if v.get("kind") not in VALID_KINDS:
                errors.append("%s: kind must be apk or bundle" % name)
            if not re.fullmatch(r"[0-9a-f]{64}", v.get("sha256", "")):
                errors.append("%s: sha256 is not 64 lowercase hex chars" % name)
            if not v.get("file", "").endswith(".apk"):
                errors.append("%s: file name must end in .apk" % name)
            if not str(v.get("url", "")).startswith("https://") and not v.get("sources"):
                if local_build or import_fallback:
                    pass
                elif v.get("verified"):
                    errors.append("%s: verified entry needs an https url or sources" % name)
                else:
                    warnings.append("%s: no download url or source (hash taken from another source)" % name)
            if v.get("kind") == "bundle" and not v.get("splits"):
                warnings.append("%s: bundle without split count" % name)
            if v.get("verified") is not True:
                warnings.append("%s: not verified (hash/ABI not checked by us)" % name)
            abis = v.get("abis") or []
            if "arm64-v8a" not in abis and "x86_64" not in abis:
                note = "no arm64-v8a (32-bit only?)" if abis else "no .so files listed (pure Java) or unknown"
                warnings.append("%s: %s" % (name, note))
        p = g.get("patch") or {}
        r = p.get("recipe", "none")
        if r != "none" and r not in recipes:
            errors.append("%s: patch recipe %r is not in tools/recipes.json" % (gid, r))
    tool_ids = set()
    for t in cat.get("tools") or []:
        tid = t.get("id", "?")
        for k in ("id", "name", "url", "license", "summary"):
            if not t.get(k):
                errors.append("tool %s: missing field %s" % (tid, k))
        if tid in tool_ids:
            errors.append("tool %s: duplicate id" % tid)
        tool_ids.add(tid)
        if not str(t.get("url", "")).startswith("https://"):
            errors.append("tool %s: url must be https" % tid)
        out = t.get("output")
        if out is not None:
            if not str(out.get("file", "")).endswith(".apk"):
                errors.append("tool %s: output.file must end in .apk" % tid)
            if not re.fullmatch(r"[0-9a-f]{64}", str(out.get("sha256", ""))):
                errors.append("tool %s: output.sha256 is not 64 lowercase hex chars" % tid)
            if not out.get("size"):
                errors.append("tool %s: output.size is missing" % tid)
            if not out.get("package") or not out.get("version"):
                errors.append("tool %s: output needs package and version" % tid)
            if "local_build" in out and not isinstance(out.get("local_build"), bool):
                errors.append("tool %s: output.local_build must be true or false" % tid)
            if out.get("url") and not str(out.get("url", "")).startswith("https://"):
                errors.append("tool %s: output.url must be https" % tid)
    guide_ids = set()
    for gd in cat.get("guides") or []:
        gid = gd.get("id", "?")
        for k in ("id", "title", "url", "summary"):
            if not gd.get(k):
                errors.append("guide %s: missing field %s" % (gid, k))
        if gid in guide_ids:
            errors.append("guide %s: duplicate id" % gid)
        guide_ids.add(gid)
        if not str(gd.get("url", "")).startswith("https://"):
            errors.append("guide %s: url must be https" % gid)
        if not isinstance(gd.get("needs"), list) or not gd.get("needs"):
            errors.append("guide %s: needs must be a non-empty list" % gid)
        if not isinstance(gd.get("steps"), list) or not gd.get("steps"):
            errors.append("guide %s: steps must be a non-empty list" % gid)
    print("games: %d  tools: %d  guides: %d  errors: %d  warnings: %d" % (len(cat.get("games", [])), len(cat.get("tools") or []), len(cat.get("guides") or []), len(errors), len(warnings)))
    for e in errors:
        print("ERROR " + e)
    for w in warnings:
        print("WARN  " + w)
    sys.exit(1 if errors else 0)


def cmd_verify(args):
    cat = load_json(args.catalog)
    ok = True
    for g in cat.get("games", []):
        for v in g.get("versions", []):
            label = "%s %s" % (g["id"], v["version"])
            local = None
            if args.dir:
                cand = os.path.join(args.dir, v["file"])
                if os.path.isfile(cand):
                    local = cand
            if local is None:
                print("SKIP %s: file not in %s" % (label, args.dir or "(no --dir)"))
                continue
            got = apkpatch.sha256_file(local)
            if got != v["sha256"]:
                print("FAIL %s: sha256 %s != catalog %s" % (label, got, v["sha256"]))
                ok = False
                continue
            size = os.path.getsize(local)
            abis = apkpatch.abis_in_zip(local)
            problems = []
            if size != v["size"]:
                problems.append("size %d != %d" % (size, v["size"]))
            if abis != sorted(v.get("abis") or []):
                problems.append("abis %s != %s" % (abis, v.get("abis")))
            if apkpatch.is_bundle_zip(local) != (v["kind"] == "bundle"):
                problems.append("kind mismatch")
            if problems:
                print("FAIL %s: %s" % (label, "; ".join(problems)))
                ok = False
            else:
                print("OK   %s: sha256, size, abis (%s)" % (label, ", ".join(abis) or "pure Java"))
    sys.exit(0 if ok else 1)


def cmd_add(args):
    cat = load_json(args.catalog)
    apk = args.apk
    if not os.path.isfile(apk):
        die("no such file: " + apk)
    info = apkpatch.inspect_apk(apk)
    kind = "bundle" if apkpatch.is_bundle_zip(apk) else "apk"
    splits = len(apkpatch.bundle_entries(apk)[0]) if kind == "bundle" else 0
    gid = args.id
    game = next((g for g in cat["games"] if g["id"] == gid), None)
    if game is None:
        if not (args.title and args.category):
            die("new game needs --title and --category")
        game = {
            "id": gid,
            "title": args.title,
            "package": args.package or info.get("package", ""),
            "category": args.category,
            "release_year": args.year,
            "engine": args.engine or "unknown",
            "era_note": "",
            "notes": args.notes or "",
            "tags": [],
            "source": {"upstream": "", "download_page": args.url or "", "license": args.license or "unknown"},
            "compatibility": {"status": "unverified", "notes": ""},
            "versions": [],
            "patch": {"recipe": args.recipe, "note": ""},
            "verified": bool(args.verified),
        }
        cat["games"].append(game)
    if args.recipe:
        game.setdefault("patch", {})["recipe"] = args.recipe
    ver = {
        "version": args.version or info.get("version") or "unknown",
        "version_code": info.get("version_code"),
        "date": args.date or "",
        "file": sanitize_name(args.filename or os.path.basename(apk)),
        "url": args.url or "",
        "sha256": info["sha256"],
        "size": info["size"],
        "kind": kind,
        "abis": info["abis"],
        "min_sdk": info.get("min_sdk"),
        "target_sdk": info.get("target_sdk"),
        "splits": splits,
        "verified": True,
        "note": "sha256 and size computed by tools/classicdroid.py add from the local file",
    }
    old = next((v for v in game["versions"] if v["version"] == ver["version"]), None)
    if old:
        game["versions"].remove(old)
    game["versions"].insert(0, ver)
    cat["updated"] = args.date or cat.get("updated", "")
    save_json(args.catalog, cat)
    print(json.dumps(ver, indent=2))


def cmd_patch(args):
    recipes = load_recipes()
    allowed_genres = set(cat.get("genres") or [])
    recipe_name = args.recipe
    sha = None
    if args.id and args.catalog and os.path.isfile(args.catalog):
        cat = load_json(args.catalog)
        game = next((g for g in cat["games"] if g["id"] == args.id), None)
        if not game:
            die("game %r not found in catalog" % args.id)
        p = game.get("patch") or {}
        recipe_name = recipe_name or p.get("recipe", "none")
        for v in game.get("versions", []):
            if apkpatch.sha256_file(args.input) == v["sha256"]:
                sha = v["sha256"]
                break
    if not recipe_name or recipe_name == "none":
        die("no patch recipe for this game (use --recipe)")
    if recipe_name not in recipes:
        die("unknown recipe %r" % recipe_name)
    ks = args.keystore or os.environ.get("CLASSICDROID_KS")
    if ks:
        store_pass = os.environ.get("CLASSICDROID_KS_PASS", "android")
        key_alias = os.environ.get("CLASSICDROID_KEY_ALIAS", "androiddebugkey")
        key_pass = os.environ.get("CLASSICDROID_KEY_PASS", "android")
    else:
        ks = apkpatch.ensure_debug_keystore()
        store_pass = key_pass = "android"
        key_alias = "androiddebugkey"
    steps = recipes[recipe_name]["steps"]
    try:
        res = apkpatch.apply_steps(args.input, args.output, steps, keystore=ks, sdk=args.sdk,
                                   sign=not args.no_sign, expected_sha256=sha)
    except apkpatch.PatchError as e:
        die(str(e))
    print(json.dumps({"recipe": recipe_name, "output": args.output,
                      "steps": steps, "result": res}, indent=2))


def main():
    p = argparse.ArgumentParser(description="ClassicDroid catalog and APK toolset")
    sub = p.add_subparsers(dest="cmd", required=True)

    s = sub.add_parser("hash", help="sha256, size, abis of a file")
    s.add_argument("file")
    s.set_defaults(func=cmd_hash)

    s = sub.add_parser("inspect", help="inspect an APK")
    s.add_argument("file")
    s.set_defaults(func=cmd_inspect)

    s = sub.add_parser("splits", help="list split APKs inside an .apkm/.xapk bundle")
    s.add_argument("file")
    s.set_defaults(func=cmd_splits)

    s = sub.add_parser("lint", help="check catalog.json")
    s.add_argument("catalog", nargs="?", default=DEFAULT_CATALOG)
    s.set_defaults(func=cmd_lint)

    s = sub.add_parser("verify", help="verify local files against catalog hashes")
    s.add_argument("catalog", nargs="?", default=DEFAULT_CATALOG)
    s.add_argument("--dir", help="folder with the downloaded files")
    s.set_defaults(func=cmd_verify)

    s = sub.add_parser("add", help="add or update a version entry in catalog.json")
    s.add_argument("catalog", nargs="?", default=DEFAULT_CATALOG)
    s.add_argument("--apk", required=True)
    s.add_argument("--id", required=True)
    s.add_argument("--title")
    s.add_argument("--package")
    s.add_argument("--category", type=int)
    s.add_argument("--year", type=int)
    s.add_argument("--engine")
    s.add_argument("--url")
    s.add_argument("--license")
    s.add_argument("--recipe")
    s.add_argument("--notes")
    s.add_argument("--version")
    s.add_argument("--date")
    s.add_argument("--filename")
    s.add_argument("--verified", action="store_true")
    s.set_defaults(func=cmd_add)

    s = sub.add_parser("patch", help="patch and sign an APK using a recipe")
    s.add_argument("catalog", nargs="?", default=DEFAULT_CATALOG)
    s.add_argument("--id", help="game id in the catalog")
    s.add_argument("--recipe", help="recipe name from tools/recipes.json")
    s.add_argument("--input", required=True)
    s.add_argument("-o", "--output", required=True)
    s.add_argument("--keystore", help="release keystore (default: debug key)")
    s.add_argument("--no-sign", action="store_true")
    s.add_argument("--sdk", help="Android SDK folder")
    s.set_defaults(func=cmd_patch)

    args = p.parse_args()
    args.func(args)


if __name__ == "__main__":
    main()
