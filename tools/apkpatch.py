#!/usr/bin/env python3
# ClassicDroid APK patcher library (MIT).
# Edits the compiled binary AndroidManifest.xml directly (no apktool needed),
# strips 32-bit native libraries, applies small classes.dex byte patches and
# re-signs with apksigner (v2 + v3).
import hashlib
import os
import shutil
import struct
import subprocess
import tempfile
import zipfile
import zlib

ANDROID_NS = "http://schemas.android.com/apk/res/android"
RES_TARGET_SDK = 0x01010270
RES_SCREEN_ORIENTATION = 0x0101001E
RES_NAME = 0x01010003
RES_VALUE = 0x01010024
RES_EXPORTED = 0x01010010

# 32-bit / legacy ABI directories that cannot load on an arm64-only phone.
OLD_ABIS = ("armeabi", "armeabi-v7a", "x86", "mips", "mips64")


class PatchError(Exception):
    pass


# --------------------------------------------------------------------------- #
# Binary XML (AXML) helpers
# --------------------------------------------------------------------------- #
class Axml:
    def __init__(self, data):
        self.m = bytearray(data)
        m = self.m
        if len(m) < 8 or struct.unpack_from("<H", m, 0)[0] != 3:
            raise PatchError("not a binary AndroidManifest.xml")
        self.u32 = lambda o: struct.unpack_from("<I", m, o)[0]
        self.sp = 8
        self.spsize = self.u32(self.sp + 4)
        self.cnt = self.u32(self.sp + 8)
        if self.u32(self.sp + 12) != 0:
            raise PatchError("UTF-16 string pool is not supported")
        self.flags = self.u32(self.sp + 16)
        self.utf8 = bool(self.flags & 0x100)
        sstart = self.u32(self.sp + 20)
        self.offs = [self.u32(self.sp + 28 + 4 * i) for i in range(self.cnt)]
        self.strs = [self._get_str(i, sstart) for i in range(self.cnt)]
        self._read_chunks()

    # -- string pool --------------------------------------------------------
    def _get_str(self, i, sstart=None):
        if sstart is None:
            sstart = self.u32(self.sp + 20)
        m = self.m
        p = self.sp + sstart + self.offs[i]
        if self.utf8:
            l = m[p]
            p += 1 if l < 0x80 else 2
            l2 = m[p]
            p += 1
            if l2 & 0x80:
                l2 = ((l2 & 0x7F) << 8) | m[p]
                p += 1
            return bytes(m[p:p + l2]).decode("utf-8")
        l = struct.unpack_from("<H", m, p)[0]
        return bytes(m[p + 2:p + 2 + 2 * l]).decode("utf-16le")

    def _read_chunks(self):
        m = self.m
        self.chunks = []
        o = self.sp + self.spsize
        while o + 8 <= len(m):
            t, hs, sz = struct.unpack_from("<HHI", m, o)
            if sz < 8 or o + sz > len(m):
                raise PatchError("corrupt binary XML chunk at 0x%x" % o)
            self.chunks.append([t, o, sz])
            o += sz

    def _write_strs(self, strs):
        def enc(s):
            if self.utf8:
                b = s.encode("utf-8")
                cl = len(s.encode("utf-16le")) // 2
                L = lambda n: bytes([n]) if n < 0x80 else bytes([0x80 | (n >> 8), n & 0xFF])
                return L(cl) + L(len(b)) + b + b"\0"
            return struct.pack("<H", len(s)) + s.encode("utf-16le") + b"\0\0"

        blob = bytearray()
        noffs = []
        for s in strs:
            noffs.append(len(blob))
            blob += enc(s)
        blob += b"\0" * ((-len(blob)) % 4)
        sstart2 = 28 + 4 * len(strs)
        pool = struct.pack("<HHIIIIII", 1, 28, sstart2 + len(blob), len(strs), 0,
                           self.flags, sstart2, 0)
        pool += struct.pack("<%dI" % len(strs), *noffs) + bytes(blob)
        self.m = bytearray(self.m[:8]) + pool + bytes(self.m[self.sp + self.spsize:])
        self.sp = 8
        self.spsize = len(pool)
        self.cnt = len(strs)
        self.strs = list(strs)
        self._read_chunks()

    def _resmap(self):
        for t, o, sz in self.chunks:
            if t == 0x0180:
                return struct.unpack_from("<%dI" % ((sz - 8) // 4), self.m, o + 8)
        return ()

    def _set_resmap(self, ids):
        for c in self.chunks:
            if c[0] == 0x0180:
                t, o, _ = c
                blob = struct.pack("<HHI", 0x0180, 8, 8 + 4 * len(ids)) + struct.pack("<%dI" % len(ids), *ids)
                self._replace_chunk(c, blob)
                return
        raise PatchError("no resource map chunk in manifest")

    def _replace_chunk(self, c, blob):
        t, o, sz = c
        self.m[o:o + sz] = blob
        delta = len(blob) - sz
        self._read_chunks()
        if delta:
            self._fix_total_size()

    def _fix_total_size(self):
        struct.pack_into("<I", self.m, 4, len(self.m))

    def _shift_refs(self, k):
        """Shift every string index >= k by +1 after inserting a string at k."""
        m = self.m
        u32 = lambda b, off: struct.unpack_from("<I", m, off)[0]

        def adj(off):
            v = u32(m, off)
            if v != 0xFFFFFFFF and v >= k:
                struct.pack_into("<I", m, off, v + 1)

        for t, o, sz in self.chunks:
            if t in (0x0100, 0x0101):
                adj(o + 12)
                adj(o + 16)
                adj(o + 20)
            elif t == 0x0102:
                adj(o + 12)
                adj(o + 16)
                adj(o + 20)
                ext = o + 16
                astart, asize, acount = struct.unpack_from("<HHH", m, ext + 8)
                for i in range(acount):
                    a = ext + astart + i * asize
                    adj(a)
                    adj(a + 4)
                    adj(a + 8)
                    if m[a + 15] == 0x03:
                        adj(a + 16)
            elif t == 0x0103:
                adj(o + 12)
                adj(o + 16)
            elif t == 0x0104:
                adj(o + 12)
                adj(o + 16)

    def ensure_attr(self, resid, text):
        ids = list(self._resmap())
        if resid in ids:
            return ids.index(resid)
        # insert in sorted resource-id order so the map stays valid for aapt
        k = 0
        while k < len(ids) and ids[k] < resid:
            k += 1
        self._shift_refs(k)
        # re-read after shifting
        ids = list(self._resmap())
        ids.insert(k, resid)
        self._set_resmap(ids)
        # insert the string at index k (strings before the resmap are the attr names)
        strs = self.strs
        strs.insert(k, text)
        self._write_strs(strs)
        return k

    def add_str(self, text):
        # string pool: first len(resmap) entries are attribute names; values after
        start = len(self._resmap())
        for i in range(start, len(self.strs)):
            if self.strs[i] == text:
                return i
        self.strs.append(text)
        self._write_strs(self.strs)
        return len(self.strs) - 1

    def android_ns_idx(self):
        for t, o, sz in self.chunks:
            if t == 0x0102:
                ext = o + 16
                astart, asize, acount = struct.unpack_from("<HHH", self.m, ext + 8)
                for i in range(acount):
                    a = ext + astart + i * asize
                    ns = struct.unpack_from("<I", self.m, a)[0]
                    if ns != 0xFFFFFFFF:
                        return ns
        try:
            return self.strs.index(ANDROID_NS)
        except ValueError:
            raise PatchError("android namespace URI not found in manifest")

    def elements_with_child(self, child_tag):
        """Return chunk indexes of start elements that have a direct child `child_tag`."""
        tags = []
        need = set()
        for ci, (t, o, sz) in enumerate(self.chunks):
            if t == 0x0102:
                name_i = struct.unpack_from("<I", self.m, o + 16 + 4)[0]
                name = self.strs[name_i]
                if tags and tags[-1] == child_tag:
                    need.add(ci - 1)  # parent start element
                tags.append(name)
            elif t == 0x0103:
                if tags:
                    tags.pop()
        return sorted(need)

    def _attr_name_idx(self, o):
        # element name (start chunk) -> parent chunk index lookup helper
        return self

    # -- manifest edits -----------------------------------------------------
    def set_target_sdk(self, newv):
        ids = list(self._resmap())
        if RES_TARGET_SDK not in ids:
            raise PatchError("android:targetSdkVersion is not in the manifest; "
                             "add it with apktool or use a recipe that inserts it")
        nameidx = ids.index(RES_TARGET_SDK)
        hits = 0
        m = self.m
        for t, o, sz in self.chunks:
            if t != 0x0102:
                continue
            ext = o + 16
            astart, asize, acount = struct.unpack_from("<HHH", m, ext + 8)
            a = ext + astart
            for i in range(acount):
                ns, name, raw, vsz, res0, vtype, data = struct.unpack_from("<IIIHBBI", m, a + i * asize)
                if name == nameidx and vtype == 0x10:
                    struct.pack_into("<I", m, a + i * asize + 16, newv)
                    hits += 1
        if hits != 1:
            raise PatchError("expected one targetSdkVersion attribute, found %d" % hits)
        return hits

    def set_landscape(self):
        ids = list(self._resmap())
        if RES_SCREEN_ORIENTATION not in ids:
            return 0
        nameidx = ids.index(RES_SCREEN_ORIENTATION)
        m = self.m
        n = 0
        for t, o, sz in self.chunks:
            if t != 0x0102:
                continue
            ext = o + 16
            astart, asize, acount = struct.unpack_from("<HHH", m, ext + 8)
            a = ext + astart
            for i in range(acount):
                ns, name, raw, vsz, res0, vtype, data = struct.unpack_from("<IIIHBBI", m, a + i * asize)
                if name == nameidx and vtype == 0x10 and data != 0:
                    struct.pack_into("<I", m, a + i * asize + 16, 0)
                    n += 1
        return n

    def add_max_aspect(self, value):
        """Adds <meta-data android:name="android.max_aspect" android:value="..."/> to <application>."""
        m = self.m
        value_i = self.ensure_attr(RES_VALUE, "value")
        name_i = self.ensure_attr(RES_NAME, "name")
        md_i = self.add_str("meta-data")
        val_i = self.add_str("android.max_aspect")
        m = self.m
        app_i = self.strs.index("application")
        ns_uri = self.android_ns_idx()
        fb = struct.unpack("<I", struct.pack("<f", float(value)))[0]
        start = struct.pack("<HHIIi", 0x0102, 16, 76, 0, -1) + struct.pack(
            "<iiHHHHHH", -1, md_i, 0x14, 0x14, 2, 0, 0, 0)
        start += struct.pack("<IIIHBBI", ns_uri, name_i, val_i, 8, 0, 0x03, val_i)
        start += struct.pack("<IIIHBBI", ns_uri, value_i, 0xFFFFFFFF, 8, 0, 0x04, fb)
        end = struct.pack("<HHIIi", 0x0103, 16, 24, 0, -1) + struct.pack("<ii", -1, md_i)
        pos = None
        for idx, (t, o, sz) in enumerate(self.chunks):
            if t == 0x0103 and struct.unpack_from("<i", m, o + 20)[0] == app_i:
                pos = idx
        if pos is None:
            raise PatchError("<application> end tag not found in manifest")
        # insert chunks at byte offset of the application end tag
        at = self.chunks[pos][1]
        self.m[at:at] = start + end
        self._read_chunks()
        self._fix_total_size()

    def set_exported_true(self):
        """Set android:exported="true" on every activity/service/receiver/activity-alias
        that has an <intent-filter> child. Adds the attribute where it is missing."""
        ids = list(self._resmap())
        if RES_EXPORTED in ids:
            exp_i = ids.index(RES_EXPORTED)
        else:
            exp_i = self.ensure_attr(RES_EXPORTED, "exported")
        ns_uri = self.android_ns_idx()
        targets = set(self.elements_with_child("intent-filter"))
        n = 0
        # process from the end so chunk offsets stay valid while growing elements
        for ci in sorted(targets, reverse=True):
            t, o, sz = self.chunks[ci]
            if t != 0x0102:
                continue
            m = self.m
            ext = o + 16
            astart, asize, acount = struct.unpack_from("<HHH", m, ext + 8)
            a0 = ext + astart
            found = False
            for i in range(acount):
                ns, name, raw, vsz, res0, vtype, data = struct.unpack_from("<IIIHBBI", m, a0 + i * asize)
                if name == exp_i:
                    struct.pack_into("<I", m, a0 + i * asize + 8, 0xFFFFFFFF)  # rawValue
                    struct.pack_into("<HBBI", m, a0 + i * asize + 12, 8, 0, 0x12, 1)
                    found = True
                    break
            if not found:
                attr = struct.pack("<IIIHBBI", ns_uri, exp_i, 0xFFFFFFFF, 8, 0, 0x12, 1)
                at = a0 + acount * asize
                m[at:at] = attr
                struct.pack_into("<I", m, o + 4, sz + len(attr))       # chunk size
                struct.pack_into("<H", m, ext + 12, acount + 1)        # attributeCount
                self._read_chunks()
            n += 1
        self._fix_total_size()
        return n

    def bytes(self):
        self._fix_total_size()
        return bytes(self.m)


# --------------------------------------------------------------------------- #
# APK / bundle helpers
# --------------------------------------------------------------------------- #
def sha256_file(path):
    h = hashlib.sha256()
    with open(path, "rb") as f:
        for chunk in iter(lambda: f.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest()


def abis_in_zip(path):
    """Native ABIs from lib/<abi>/*.so entries of an APK or bundle."""
    abis = set()
    so_count = 0
    try:
        z = zipfile.ZipFile(path)
    except zipfile.BadZipFile:
        return []
    for n in z.namelist():
        parts = n.split("/")
        if len(parts) >= 3 and parts[0] == "lib" and n.endswith(".so"):
            abis.add(parts[1])
            so_count += 1
        # nested split APK inside a bundle: read its lib/ entries too
        if n.lower().endswith(".apk") and len(parts) <= 2:
            try:
                inner = zipfile.ZipFile(z.open(n))
                for m in inner.namelist():
                    p = m.split("/")
                    if len(p) >= 3 and p[0] == "lib" and m.endswith(".so"):
                        abis.add(p[1])
                        so_count += 1
            except Exception:
                pass
    return sorted(abis)


def bundle_entries(path):
    """Return (apk_entries, obb_entries, metadata_entries) inside an .apkm/.xapk/.zip bundle."""
    z = zipfile.ZipFile(path)
    apks, obbs, meta = [], [], []
    for n in z.namelist():
        low = n.lower()
        if low.endswith(".apk"):
            apks.append(n)
        elif low.endswith(".obb"):
            obbs.append(n)
        elif not n.endswith("/"):
            meta.append(n)
    return apks, obbs, meta


def is_bundle_zip(path):
    """True if `path` is a zip that holds split APKs (a bundle), not a single APK."""
    try:
        z = zipfile.ZipFile(path)
    except zipfile.BadZipFile:
        return False
    names = z.namelist()
    if "AndroidManifest.xml" in names:
        return False
    return any(n.lower().endswith(".apk") for n in names)


def extract_bundle(path, outdir):
    """Extract the APK members of a bundle into outdir; returns list of (name, path)."""
    os.makedirs(outdir, exist_ok=True)
    z = zipfile.ZipFile(path)
    out = []
    for n in z.namelist():
        if not n.lower().endswith(".apk"):
            continue
        base = os.path.basename(n)
        if ".." in n or base != n.replace("\\", "/").split("/")[-1]:
            raise PatchError("unsafe entry name in bundle: %r" % n)
        dst = os.path.join(outdir, base)
        with z.open(n) as src, open(dst, "wb") as f:
            shutil.copyfileobj(src, f)
        out.append((n, dst))
    return out


def read_manifest_apk(path):
    z = zipfile.ZipFile(path)
    return z.read("AndroidManifest.xml")


RES_VERSION_CODE = 0x0101021B
RES_VERSION_NAME = 0x0101021C
RES_MIN_SDK = 0x0101020C


def read_manifest_info(data):
    """Read package, versionCode, versionName, minSdk and targetSdk from binary
    AndroidManifest.xml bytes without aapt2. Returns a dict (missing -> None)."""
    ax = Axml(data)
    ids = list(ax._resmap())
    out = {}
    m = ax.m

    def val(name, ns, typ, d):
        if typ == 0x03:
            return ax.strs[d] if d < len(ax.strs) else None
        if typ in (0x10, 0x11):
            return d
        if typ == 0x12:
            return d != 0
        return None

    for t, o, sz in ax.chunks:
        if t != 0x0102:
            continue
        ext = o + 16
        tag_i = struct.unpack_from("<I", m, ext + 4)[0]
        tag = ax.strs[tag_i] if tag_i < len(ax.strs) else ""
        if tag not in ("manifest", "uses-sdk"):
            continue
        astart, asize, acount = struct.unpack_from("<HHH", m, ext + 8)
        a0 = ext + astart
        for i in range(acount):
            ns, name_i, raw, vsz, res0, typ, d = struct.unpack_from("<IIIHBBI", m, a0 + i * asize)
            aname = ax.strs[name_i] if name_i < len(ax.strs) else ""
            if tag == "manifest":
                if aname == "package":
                    out["package"] = val(aname, ns, typ, d)
                elif aname == "versionCode" or (name_i in ids and ids[name_i] == RES_VERSION_CODE):
                    out["version_code"] = val(aname, ns, typ, d)
                elif aname == "versionName" or (name_i in ids and ids[name_i] == RES_VERSION_NAME):
                    out["version"] = val(aname, ns, typ, d)
            else:
                if aname == "minSdkVersion" or (name_i in ids and ids[name_i] == RES_MIN_SDK):
                    out["min_sdk"] = val(aname, ns, typ, d)
                elif aname == "targetSdkVersion" or (name_i in ids and ids[name_i] == RES_TARGET_SDK):
                    out["target_sdk"] = val(aname, ns, typ, d)
    return out


def inspect_manifest(path):
    """Manifest info for an APK, or for the base APK inside a bundle."""
    try:
        z = zipfile.ZipFile(path)
        if "AndroidManifest.xml" in z.namelist():
            return read_manifest_info(z.read("AndroidManifest.xml"))
        apks = sorted(n for n in z.namelist() if n.lower().endswith(".apk"))
        base = next((n for n in apks if n.lower().split("/")[-1] == "base.apk"), apks[0] if apks else None)
        if base:
            inner = zipfile.ZipFile(z.open(base))
            return read_manifest_info(inner.read("AndroidManifest.xml"))
    except Exception:
        pass
    return {}


# --------------------------------------------------------------------------- #
# ZIP rewriting
# --------------------------------------------------------------------------- #
def rewrite_apk(src, dst, manifest=None, dex=None, strip_abis=()):
    """Copy APK `src` to `dst` (minus old signatures), replacing manifest/dex and
    dropping lib/<abi> entries for ABIs in strip_abis."""
    zin = zipfile.ZipFile(src)
    drop_dirs = tuple("lib/%s/" % a for a in strip_abis)
    written = {}
    with zipfile.ZipFile(dst, "w") as zout:
        for it in zin.infolist():
            name = it.filename
            if name.startswith("META-INF/") and (name.endswith((".RSA", ".DSA", ".EC", ".SF")) or name == "META-INF/MANIFEST.MF"):
                continue
            if drop_dirs and any(name.startswith(d) for d in drop_dirs):
                continue
            data = zin.read(name)
            if name == "AndroidManifest.xml" and manifest is not None:
                data = manifest
            elif name == "classes.dex" and dex is not None:
                data = dex
            # keep original compression; STORED entries (e.g. resources.arsc) must stay stored
            ct = it.compress_type if it.compress_type in (zipfile.ZIP_STORED, zipfile.ZIP_DEFLATED) else zipfile.ZIP_DEFLATED
            zi = zipfile.ZipInfo(name, date_time=it.date_time)
            zi.compress_type = ct
            zi.external_attr = it.external_attr
            zout.writestr(zi, data)
    return written


# --------------------------------------------------------------------------- #
# Dex patches (ported from GoboVR/echo-show-launcher games/tools/dexpatch.py)
# --------------------------------------------------------------------------- #
DEX_PATCHES = {
    # Flappy Bird 1.3 (AndEngine): six setRequestedOrientation calls -> nops,
    # and one comparison in the "crop" scaling code flipped (if-gez -> if-ltz).
    "flappybird": dict(
        sha256="a3e6958ce2100966f4e207778e4cdbe72788214148c7f4bfd042ba365498deb3",
        edits=[(o, bytes.fromhex("6e203127"), 6, b"\0" * 6)
               for o in (0x04b446, 0x04b458, 0x04b4dc, 0x04b4e4, 0x04b4f6, 0x04b57a)]
        + [(0x0fab9a, bytes.fromhex("3b01"), 2, bytes.fromhex("3a01"))],
    ),
    # Angry Birds 4.2.0: with targetSdk >= 26 Android rejects the Google Play billing
    # bindService call. Replace the call with nops and set the result register false.
    "angrybirds": dict(
        sha256="84c1aef882c7439307bc452a647c5f2c898b5b34ac376042961741c619d08632",
        edits=[(0x32474e, bytes.fromhex("6e400c001023"), 6, b"\0" * 6),
               (0x324754, bytes.fromhex("0a00"), 2, bytes.fromhex("1200"))],
    ),
}


def patch_dex(name, src_apk, dex_bytes=None):
    p = DEX_PATCHES[name]
    got = sha256_file(src_apk)
    if got != p["sha256"]:
        raise PatchError("input APK is not the version this dex patch was made for "
                         "(SHA-256 %s, expected %s)" % (got, p["sha256"]))
    z = zipfile.ZipFile(src_apk)
    if dex_bytes is None:
        d = bytearray(z.read("classes.dex"))
    else:
        d = bytearray(dex_bytes)
    for off, expect, n, new in p["edits"]:
        if bytes(d[off:off + len(expect)]) != expect:
            raise PatchError("unexpected bytes at 0x%x for dex patch %s" % (off, name))
        d[off:off + n] = new
    d[12:32] = hashlib.sha1(bytes(d[32:])).digest()
    struct.pack_into("<I", d, 8, zlib.adler32(bytes(d[12:])) & 0xFFFFFFFF)
    return bytes(d)


# --------------------------------------------------------------------------- #
# Android SDK build-tools
# --------------------------------------------------------------------------- #
def find_build_tool(name, sdk=None):
    found = shutil.which(name)
    if found:
        return found
    roots = []
    if sdk:
        roots.append(sdk)
    for env in ("ANDROID_HOME", "ANDROID_SDK_ROOT"):
        if os.environ.get(env):
            roots.append(os.environ[env])
    roots += [os.path.expanduser("~/Android/Sdk"), "/opt/android-sdk"]
    for root in roots:
        bt = os.path.join(root, "build-tools")
        if not os.path.isdir(bt):
            continue
        for ver in sorted(os.listdir(bt), reverse=True):
            cand = os.path.join(bt, ver, name)
            if os.path.isfile(cand):
                return cand
    raise PatchError("%s not found: install Android SDK build-tools or put it on PATH" % name)


def tool_env():
    env = os.environ.copy()
    jh = env.get("JAVA_HOME")
    if jh and os.path.isdir(os.path.join(jh, "bin")):
        env["PATH"] = os.path.join(jh, "bin") + os.pathsep + env.get("PATH", "")
    return env


def sign_apk(in_apk, out_apk, keystore=None, store_pass="android", key_alias="androiddebugkey",
             key_pass="android", sdk=None, v1=True):
    """zipalign + apksigner with v2 and v3 schemes (v1 off by default)."""
    zipalign = find_build_tool("zipalign", sdk)
    apksigner = find_build_tool("apksigner", sdk)
    env = tool_env()
    tmpdir = tempfile.mkdtemp(prefix="cd-sign-")
    try:
        aligned = os.path.join(tmpdir, "aligned.apk")
        r = subprocess.run([zipalign, "-f", "-p", "4", in_apk, aligned],
                           capture_output=True, text=True, env=env)
        if r.returncode != 0:
            raise PatchError("zipalign failed: " + (r.stderr or r.stdout).strip())
        cmd = [apksigner, "sign",
               "--v1-signing-enabled", "true" if v1 else "false",
               "--v2-signing-enabled", "true",
               "--v3-signing-enabled", "true",
               "--ks", keystore, "--ks-pass", "pass:" + store_pass,
               "--ks-key-alias", key_alias, "--key-pass", "pass:" + key_pass,
               "--out", out_apk, aligned]
        r = subprocess.run(cmd, capture_output=True, text=True, env=env)
        if r.returncode != 0:
            raise PatchError("apksigner failed: " + (r.stderr or r.stdout).strip())
    finally:
        shutil.rmtree(tmpdir, ignore_errors=True)
    return out_apk


def ensure_debug_keystore(path=None):
    path = path or os.path.expanduser("~/.android/debug.keystore")
    if os.path.isfile(path):
        return path
    os.makedirs(os.path.dirname(path), exist_ok=True)
    keytool = shutil.which("keytool")
    if not keytool:
        raise PatchError("keytool not found: install a JDK")
    subprocess.run([keytool, "-genkeypair", "-keystore", path, "-storepass", "android",
                    "-keypass", "android", "-alias", "androiddebugkey",
                    "-dname", "CN=Android Debug,O=Android,C=US", "-keyalg", "RSA",
                    "-keysize", "2048", "-validity", "10000"],
                   check=True, capture_output=True, text=True)
    return path


def verify_signature(apk, sdk=None):
    apksigner = find_build_tool("apksigner", sdk)
    r = subprocess.run([apksigner, "verify", "--verbose", "--print-certs", apk],
                       capture_output=True, text=True, env=tool_env())
    info = {}
    for line in (r.stdout + r.stderr).splitlines():
        if "Verified using v2 scheme" in line:
            info["v2"] = line.strip().endswith("true")
        if "Verified using v3 scheme" in line:
            info["v3"] = line.strip().endswith("true")
    info["ok"] = r.returncode == 0
    return info


# --------------------------------------------------------------------------- #
# Recipe runner
# --------------------------------------------------------------------------- #
def apply_steps(src_apk, dst_apk, steps, keystore=None, sdk=None, sign=True,
                strip_abis=(), extracted_apks=None, expected_sha256=None):
    """Apply patch steps to an APK.

    Each step is a dict: {"op": ..., "value": ...}. Supported ops:
      dex_patch, set_target_sdk, set_landscape, add_max_aspect, set_exported,
      strip_32bit_so
    """
    if expected_sha256:
        got = sha256_file(src_apk)
        if got != expected_sha256:
            raise PatchError("input SHA-256 %s does not match catalog %s" % (got, expected_sha256))
    manifest = None
    dex = None
    strip = set(strip_abis)
    workdir = tempfile.mkdtemp(prefix="cd-patch-")
    try:
        cur = src_apk
        step_i = 0
        for step in steps:
            op = step["op"]
            step_i += 1
            nxt = os.path.join(workdir, "%02d.apk" % step_i)
            if op == "dex_patch":
                dex = patch_dex(step["value"], src_apk, dex)
                continue
            if op == "strip_32bit_so":
                strip.update(OLD_ABIS)
                continue
            ax = Axml(read_manifest_apk(src_apk) if manifest is None else manifest)
            if op == "set_target_sdk":
                ax.set_target_sdk(int(step["value"]))
            elif op == "set_landscape":
                ax.set_landscape()
            elif op == "add_max_aspect":
                ax.add_max_aspect(step["value"])
            elif op == "set_exported":
                ax.set_exported_true()
            else:
                raise PatchError("unknown patch op: %s" % op)
            manifest = ax.bytes()
        # one final rewrite with all changes
        abis = abis_in_zip(src_apk)
        if strip:
            if any(a in abis for a in ("arm64-v8a", "x86_64")):
                pass
            elif abis:
                # 32-bit only APK: stripping its only libraries would break the game
                raise PatchError("APK has only 32-bit native libraries (%s); stripping them "
                                 "would break it. It needs an arm64 build or .so swap." % ", ".join(abis))
        unsigned = os.path.join(workdir, "unsigned.apk")
        rewrite_apk(cur, unsigned, manifest=manifest, dex=dex, strip_abis=sorted(strip))
        if not sign:
            shutil.copyfile(unsigned, dst_apk)
            return {"signed": False, "steps": len(steps), "stripped_abis": sorted(strip)}
        ks = keystore or ensure_debug_keystore()
        sign_apk(unsigned, dst_apk, keystore=ks, sdk=sdk)
        return {"signed": True, "steps": len(steps), "stripped_abis": sorted(strip),
                "verified": verify_signature(dst_apk, sdk)}
    finally:
        shutil.rmtree(workdir, ignore_errors=True)


# --------------------------------------------------------------------------- #
# Inspect with aapt2 / aapt
# --------------------------------------------------------------------------- #
def inspect_apk(path, sdk=None):
    info = {"file": os.path.basename(path), "size": os.path.getsize(path),
            "sha256": sha256_file(path), "abis": abis_in_zip(path)}
    try:
        aapt = find_build_tool("aapt2", sdk)
        r = subprocess.run([aapt, "dump", "badging", path], capture_output=True, text=True, env=tool_env())
        for line in r.stdout.splitlines():
            if line.startswith("package:"):
                for tok in line.split():
                    if tok.startswith("name='"):
                        info["package"] = tok.split("'")[1]
                    elif tok.startswith("versionCode='"):
                        info["version_code"] = int(tok.split("'")[1])
                    elif tok.startswith("versionName='"):
                        info["version"] = tok.split("'")[1]
            elif line.startswith("sdkVersion:'"):
                info["min_sdk"] = int(line.split("'")[1])
            elif line.startswith("targetSdkVersion:'"):
                info["target_sdk"] = int(line.split("'")[1])
            elif line.startswith("native-code:"):
                info["native_code"] = [x.strip("'") for x in line.split(":", 1)[1].split()]
    except Exception:
        pass
    # Fallback (or fill gaps) with our own binary manifest reader (no aapt2 needed).
    mi = inspect_manifest(path)
    for k in ("package", "version_code", "version", "min_sdk", "target_sdk"):
        if k not in info and k in mi and mi[k] is not None:
            info[k] = mi[k]
    return info
