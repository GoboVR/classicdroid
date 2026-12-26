package org.gobovr.classicdroid

import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.pm.PackageInfoCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.File
import java.net.URI
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import java.util.zip.ZipFile

/** A prepared install set: one APK, or the arm64-compatible splits of a bundle. */
data class InstallSet(
    val gameId: String,
    val version: String,
    val kind: String,          // "apk" or "bundle"
    val splits: List<File>,    // base.apk first, then splits (or the single APK)
    val obbNote: String = "",
)

/** What a file must be before the app hands it to the installer or keeps it. */
data class ApkExpectation(
    val title: String,
    val packageName: String,
    val version: String,
    val versionCode: Int?,
    val abis: List<String>,
)

/** An APK the user picks from the phone (a local build, or an import fallback for a download). */
data class ImportTarget(
    val id: String,
    val title: String,
    val packageName: String,
    val version: String,
    val versionCode: Int?,
    val sha256: String,
    val size: Long,
    val abis: List<String>,
    val fileName: String,
) {
    fun expectation(): ApkExpectation = ApkExpectation(title, packageName, version, versionCode, abis)
}

class Downloader(private val context: Context) {
    /** App-owned downloads folder; not shared storage. */
    val downloadsDir: File = File(context.filesDir, "downloads").apply { mkdirs() }

    /** Longer read timeout for large APK/XAPK downloads. */
    private val client = Repo.http.newBuilder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .build()

    /** Normalize a download name: no path, safe chars, always ends in .apk. */
    fun sanitizeName(gameId: String, version: String, remoteName: String): String {
        val base = remoteName.substringAfterLast('/').substringAfterLast('\\')
        val cleaned = base.replace(Regex("[^A-Za-z0-9._-]+"), "_").trim('.', '_')
        val noExt = cleaned.replace(Regex("\\.(apkm|xapk|apks|zip|apk)$", RegexOption.IGNORE_CASE), "")
        val stem = if (noExt.isBlank()) "${gameId}_$version" else noExt
        return stem + ".apk"
    }

    /** True when the catalog lists a direct URL or at least one source this app can resolve. */
    fun hasSource(ver: GameVersion): Boolean =
        ver.url.isNotBlank() || ver.sources.any { s ->
            when (s.type) {
                "apkmirror" -> s.page.isNotBlank()
                "uptodown" -> s.page.isNotBlank()
                "archive" -> s.url.isNotBlank()
                else -> false
            }
        }

    private data class Candidate(val label: String, val url: String, val referer: String?, val member: String? = null)

    private fun encodeUrl(raw: String): String =
        raw.replace(" ", "%20").replace("(", "%28").replace(")", "%29")

    private fun hostOf(url: String): String = try { URI(url).host ?: url } catch (_: Throwable) { url }

    private fun getText(url: String, referer: String? = null): String {
        val b = Request.Builder().url(encodeUrl(url))
            .header("User-Agent", UA)
            .header("Accept", "*/*")
            .apply { if (referer != null) header("Referer", referer) }
            .build()
        client.newCall(b).execute().use { r ->
            if (!r.isSuccessful) error("HTTP ${r.code} from ${hostOf(url)}")
            return r.body?.string() ?: error("Empty response from ${hostOf(url)}")
        }
    }

    private fun absolute(base: String, href: String): String {
        val clean = href.replace("&amp;", "&").trim()
        if (clean.startsWith("http://", true) || clean.startsWith("https://", true)) return clean
        if (clean.startsWith("//")) return "https:$clean"
        return URL(URL(base), clean).toString()
    }

    /** APKMirror variant page -> download page -> final file link. */
    private fun apkMirrorFile(variantPage: String): Pair<String, String> {
        val html = getText(variantPage)
        if (html.contains("Just a moment", true) || html.contains("Enable JavaScript and cookies", true)) {
            error("APKMirror showed a browser check")
        }
        val anchors = Regex("<a[^>]*href=\"([^\"]+)\"[^>]*>", RegexOption.IGNORE_CASE)
            .findAll(html).map { it.groupValues[1].replace("&amp;", "&") }.toList()
        val button = anchors.firstOrNull { it.contains("/download/?key=", true) }
            ?: anchors.firstOrNull { it.contains("downloadButton", true) && !it.contains("#downloads", true) }
            ?: error("APKMirror download button not found")
        val dlPage = absolute(variantPage, button)
        val html2 = getText(dlPage, referer = variantPage)
        if (html2.contains("Just a moment", true) || html2.contains("Enable JavaScript and cookies", true)) {
            error("APKMirror showed a browser check")
        }
        val m2 = Regex("<a[^>]*id=\"download-link\"[^>]*href=\"([^\"]+)\"", RegexOption.IGNORE_CASE).find(html2)
            ?: Regex("href=\"([^\"]*(?:download\\.php\\?id=|/download/\\?key=|downloadr2\\.apkmirror\\.com[^\"]*\\.(?:apk|apkm|apks|zip))[^\"]*)\"", RegexOption.IGNORE_CASE).find(html2)
            ?: error("APKMirror file link not found")
        return absolute(dlPage, m2.groupValues[1]) to dlPage
    }

    private fun uptodownFile(page: String): Pair<String, String> {
        val html = getText(page)
        if (html.contains("Just a moment", true)) error("Uptodown showed a browser check")
        val m = Regex("data-url=\"(https://dw[^\"]+)\"").find(html)
            ?: Regex("href=\"(https://dw\\.[^\"]+)\"").find(html)
            ?: error("Uptodown download link not found")
        return m.groupValues[1] to page
    }

    /** Turn the catalog's source list into concrete file URLs, with a reason for each miss. */
    private fun candidates(ver: GameVersion): Pair<List<Candidate>, List<String>> {
        val out = ArrayList<Candidate>()
        val misses = ArrayList<String>()
        if (ver.url.isNotBlank()) out.add(Candidate("catalog link", ver.url, null))
        for (s in ver.sources) {
            try {
                when (s.type) {
                    "archive" -> {
                        if (s.url.isBlank()) error("no URL")
                        out.add(Candidate("archive.org", s.url, "https://archive.org/", s.member.ifBlank { null }))
                    }
                    "apkmirror" -> {
                        if (s.page.isBlank()) error("no page")
                        val (final, referer) = apkMirrorFile(s.page)
                        out.add(Candidate("APKMirror", final, referer))
                    }
                    "uptodown" -> {
                        if (s.page.isBlank()) error("no page")
                        val (final, referer) = uptodownFile(s.page)
                        out.add(Candidate("Uptodown", final, referer))
                    }
                    else -> misses.add("${s.type.ifBlank { "unknown" }}: not supported for one-tap download")
                }
            } catch (t: Throwable) {
                misses.add("${s.type.ifBlank { "source" }}: ${t.message ?: "failed"}")
            }
        }
        return out to misses
    }

    suspend fun download(
        game: Game,
        ver: GameVersion,
        onProgress: (done: Long, total: Long) -> Unit,
    ): File = withContext(Dispatchers.IO) {
        if (ver.sha256.isBlank() || ver.size <= 0) error("This catalog version has no checksum; it cannot be verified.")
        val dir = File(downloadsDir, game.id).apply { mkdirs() }
        val name = sanitizeName(game.id, ver.version, ver.file.ifBlank { "app.apk" })
        val out = File(dir, name)
        val part = File(dir, "$name.part")
        val (list, misses) = candidates(ver)
        if (list.isEmpty()) {
            error("No working download source for this version." + if (misses.isNotEmpty()) " " + misses.joinToString("; ") else "")
        }
        val failures = ArrayList<String>()
        for (c in list) {
            try {
                part.delete()
                val req = Request.Builder().url(encodeUrl(c.url))
                    .header("User-Agent", UA)
                    .header("Accept", "*/*")
                    .apply { if (c.referer != null) header("Referer", c.referer) }
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) error("HTTP ${resp.code} from ${hostOf(c.url)}")
                    val body = resp.body ?: error("Empty download")
                    val total = if (body.contentLength() > 0) body.contentLength() else ver.size
                    part.outputStream().use { os ->
                        body.byteStream().use { ins ->
                            val buf = ByteArray(64 * 1024)
                            var done = 0L
                            var lastReport = 0L
                            while (true) {
                                val n = ins.read(buf)
                                if (n < 0) break
                                os.write(buf, 0, n)
                                done += n
                                if (done - lastReport >= 256L * 1024 || done == total) {
                                    lastReport = done
                                    onProgress(done, total)
                                }
                            }
                        }
                    }
                }
                var produced = part
                if (!c.member.isNullOrBlank()) {
                    val extracted = File(dir, "$name.extracted")
                    extracted.delete()
                    try {
                        ZipFile(part).use { z ->
                            val entry = z.getEntry(c.member)
                                ?: z.entries().toList().firstOrNull { it.name.equals(c.member, true) }
                                ?: error("zip member not found: ${c.member}")
                            z.getInputStream(entry).use { ins -> extracted.outputStream().use { os -> ins.copyTo(os) } }
                        }
                    } catch (t: Throwable) {
                        extracted.delete()
                        throw t
                    }
                    produced = extracted
                }
                try {
                    if (produced.length() != ver.size) error("size mismatch: got ${produced.length()} bytes, catalog says ${ver.size}")
                    val got = sha256(produced)
                    if (!got.equals(ver.sha256, ignoreCase = true)) error("SHA-256 mismatch")
                    if (out.exists()) out.delete()
                    if (!produced.renameTo(out)) error("could not save the file")
                } finally {
                    if (produced != part) produced.delete()
                }
                part.delete()
                return@withContext out
            } catch (t: Throwable) {
                failures.add("${c.label}: ${t.message ?: "failed"}")
            }
        }
        part.delete()
        File(dir, "$name.extracted").delete()
        throw error("Download failed. " + (misses + failures).joinToString("; "))
    }

    /** Inspect a verified download and prepare it for the installer. */
    suspend fun prepare(game: Game, ver: GameVersion, file: File): InstallSet = prepareFile(game.id, ver.version, file)

    suspend fun prepareImported(target: ImportTarget, file: File): InstallSet = prepareFile(target.id, target.version, file)

    private suspend fun prepareFile(id: String, version: String, file: File): InstallSet = withContext(Dispatchers.IO) {
        if (!isBundle(file)) {
            InstallSet(id, version, "apk", listOf(file))
        } else {
            val dir = File(file.parentFile, "${file.nameWithoutExtension}_splits").apply { deleteRecursively(); mkdirs() }
            val entries = splitEntries(file)
            if (entries.isEmpty()) error("Bundle has no APK files inside")
            val baseName = entries.firstOrNull { it.substringAfterLast('/').equals("base.apk", true) }
                ?: entries.firstOrNull { it.substringAfterLast('/').startsWith("base-", true) }
                ?: entries.firstOrNull { !it.substringAfterLast('/').contains("split", true) }
                ?: error("Bundle has no base APK")
            val wanted = selectSplits(entries, baseName, deviceAbis())
            val files = ArrayList<File>()
            var skippedObb = 0
            ZipFile(file).use { z ->
                for (e in z.entries()) {
                    val n = e.name
                    if (n.endsWith(".obb", true)) skippedObb++
                    if (n !in wanted || e.isDirectory) continue
                    val outName = n.substringAfterLast('/')
                    val out = File(dir, outName)
                    z.getInputStream(e).use { ins -> out.outputStream().use { os -> ins.copyTo(os) } }
                    files.add(out)
                }
            }
            if (files.isEmpty()) error("Could not extract split APKs")
            files.sortBy { if (it.name.equals(baseName.substringAfterLast('/'), true)) 0 else 1 }
            val note = if (skippedObb > 0)
                "$skippedObb OBB data file(s) in this bundle are not installed. Most games work without them." else ""
            InstallSet(id, version, "bundle", files, note)
        }
    }

    /** Check that the downloaded or imported file is a real APK with the expected package,
     *  version and ABIs. Throws a clear error before anything is handed to the installer. */
    fun validate(expect: ApkExpectation, set: InstallSet) {
        val base = set.splits.firstOrNull() ?: error("No APK file to check")
        try {
            ZipFile(base).use { z -> if (z.getEntry("AndroidManifest.xml") == null) error("Not a real APK: manifest is missing") }
        } catch (t: Throwable) {
            if (t.message?.startsWith("Not a real APK") == true) throw t
            error("Not a real APK file: ${t.message ?: "bad zip"}")
        }
        val info = try {
            context.packageManager.getPackageArchiveInfo(base.absolutePath, 0)
        } catch (_: Throwable) { null } ?: error("Not a real APK: Android could not read its manifest")
        val actualPkg = info.packageName ?: ""
        if (expect.packageName.isBlank()) error("Catalog has no package name for ${expect.title}; cannot check the file.")
        if (actualPkg != expect.packageName) {
            error("Package mismatch: file is $actualPkg, expected ${expect.packageName}. The file was not installed.")
        }
        val actualVc = PackageInfoCompat.getLongVersionCode(info)
        if (expect.versionCode != null && actualVc != expect.versionCode.toLong()) {
            error("Version code mismatch: file has $actualVc, expected ${expect.versionCode}. The file was not installed.")
        }
        val actualVersion = info.versionName ?: ""
        val expectedVersion = expect.version.substringBefore(" (").trim()
        if (expectedVersion.isNotBlank() && !actualVersion.equals(expectedVersion, ignoreCase = true)) {
            error("Version mismatch: file is \"$actualVersion\", expected \"$expectedVersion\". The file was not installed.")
        }
        val expectedAbis = expect.abis.map { it.trim().lowercase() }.filter { it.isNotBlank() }.distinct().sorted()
        val actualAbis = if (set.kind == "bundle") abisOfSplitSet(set) else abisOfFile(base)
            .map { it.lowercase() }.distinct().sorted()
        if (expectedAbis.isEmpty()) {
            if (actualAbis.isNotEmpty()) {
                error("ABI mismatch: catalog says pure Java (no .so), but the file has ${actualAbis.joinToString()}. The file was not installed.")
            }
        } else if (set.kind == "bundle") {
            if (actualAbis.isEmpty() || actualAbis.any { it !in expectedAbis } ||
                ("arm64-v8a" in expectedAbis && "arm64-v8a" !in actualAbis)) {
                error("ABI mismatch: bundle gives ${actualAbis.joinToString().ifEmpty { "none" }}, expected ${expectedAbis.joinToString()}. The file was not installed.")
            }
        } else if (actualAbis != expectedAbis) {
            error("ABI mismatch: file has ${actualAbis.joinToString().ifEmpty { "none" }}, expected ${expectedAbis.joinToString()}. The file was not installed.")
        }
    }

    /** True when this phone can install/run the APK (pure Java or a supported 64-bit ABI). */
    fun isRunnableOnDevice(set: InstallSet): Boolean {
        val abis = abisOfSplitSet(set)
        if (abis.isEmpty()) return true
        val device = android.os.Build.SUPPORTED_ABIS.toSet()
        return abis.any { it in device }
    }

    fun importTarget(game: Game, ver: GameVersion): ImportTarget = ImportTarget(
        id = game.id,
        title = game.title,
        packageName = ver.packageName.ifBlank { game.`package` },
        version = ver.version,
        versionCode = ver.versionCode,
        sha256 = ver.sha256,
        size = ver.size,
        abis = ver.abis,
        fileName = ver.file.ifBlank { "${game.id}.apk" },
    )

    fun importTarget(tool: CatalogTool, out: ToolOutput): ImportTarget = ImportTarget(
        id = tool.id,
        title = out.file.ifBlank { tool.name },
        packageName = out.`package`,
        version = out.version,
        versionCode = out.versionCode,
        sha256 = out.sha256,
        size = out.size,
        abis = out.abis,
        fileName = out.file.ifBlank { "${tool.id}.apk" },
    )

    /** Copy a user-picked APK into the app downloads folder, then check its size and SHA-256. */
    suspend fun importFromUri(
        uri: Uri,
        target: ImportTarget,
        onProgress: (done: Long, total: Long) -> Unit,
    ): File = withContext(Dispatchers.IO) {
        if (target.sha256.isBlank() || target.size <= 0) error("This file has no checksum; it cannot be checked.")
        var display = target.fileName
        var declaredSize = target.size
        try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val ni = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (ni >= 0 && !c.isNull(ni)) display = c.getString(ni) ?: display
                    val si = c.getColumnIndex(OpenableColumns.SIZE)
                    if (si >= 0 && !c.isNull(si)) declaredSize = c.getLong(si)
                }
            }
        } catch (_: Throwable) {}
        val dir = File(downloadsDir, target.id).apply { mkdirs() }
        val out = File(dir, sanitizeName(target.id, target.version, target.fileName.ifBlank { display }))
        val part = File(dir, "${out.name}.part")
        try {
            val input = context.contentResolver.openInputStream(uri) ?: error("Could not open the picked file")
            input.use { ins ->
                part.outputStream().use { os ->
                    val buf = ByteArray(64 * 1024)
                    var done = 0L
                    var lastReport = 0L
                    val total = if (declaredSize > 0) declaredSize else target.size
                    while (true) {
                        val n = ins.read(buf)
                        if (n < 0) break
                        os.write(buf, 0, n)
                        done += n
                        if (done - lastReport >= 256L * 1024 || done == total) {
                            lastReport = done
                            onProgress(done, total)
                        }
                    }
                }
            }
            if (part.length() != target.size) error("Size mismatch: picked file is ${part.length()} bytes, expected ${target.size}.")
            val got = sha256(part)
            if (!got.equals(target.sha256, ignoreCase = true)) error("SHA-256 mismatch: the picked file is not the expected file.")
            if (out.exists()) out.delete()
            if (!part.renameTo(out)) error("Could not save the imported file")
            out
        } catch (t: Throwable) {
            part.delete()
            throw t
        }
    }

    /** All saved APK files in the app downloads folder (bundle splits excluded). */
    fun savedFiles(): List<File> {
        val out = ArrayList<File>()
        downloadsDir.listFiles()?.forEach { dir ->
            if (dir.isDirectory && !dir.name.endsWith("_splits")) {
                dir.listFiles()?.forEach { f ->
                    if (f.isFile && f.name.endsWith(".apk", true) && !f.name.endsWith(".part", true)) out.add(f)
                }
            }
        }
        return out.sortedByDescending { it.lastModified() }
    }

    /** Split entries kept: base + all ABI-less splits + the arm64-v8a split (if the device has arm64).
     *  Splits for other ABIs are dropped. A bundle with only 32-bit splits keeps just the base
     *  and the caller rejects it when no split has arm64 code. */
    fun selectSplits(entries: List<String>, base: String, abis: List<String>): List<String> {
        val hasArm64Split = entries.any {
            val l = it.lowercase()
            l.contains("arm64_v8a") || l.contains("arm64-v8a")
        }
        val keep = ArrayList<String>()
        for (n in entries) {
            if (n == base) { keep.add(n); continue }
            val low = n.lowercase()
            val isArm64 = low.contains("arm64_v8a") || low.contains("arm64-v8a")
            val otherAbi = Regex("(^|[._-])(armeabi-v7a|armeabi|x86|x86_64|mips|mips64)([._-]|\\b)").containsMatchIn(low)
            if (isArm64) {
                if ("arm64-v8a" in abis) keep.add(n)
                continue
            }
            if (otherAbi) {
                // An arm64 bundle drops 32-bit splits; a 32-bit-only bundle keeps
                // all splits, so the app can save and check the whole original.
                if (!hasArm64Split) keep.add(n)
                continue
            }
            keep.add(n)
        }
        return keep
    }

    /** Native ABIs found in the lib/ folders of a prepared split set. */
    fun abisOfSplitSet(set: InstallSet): List<String> {
        val abis = sortedSetOf<String>()
        for (f in set.splits) {
            try {
                ZipFile(f).use { z ->
                    for (e in z.entries()) {
                        val parts = e.name.split('/')
                        if (parts.size >= 3 && parts[0] == "lib" && e.name.endsWith(".so")) abis.add(parts[1])
                    }
                }
            } catch (_: Throwable) {}
        }
        return abis.toList()
    }

    private fun abisOfFile(file: File): List<String> = abisOfSplitSet(InstallSet("", "", "apk", listOf(file)))

    fun isBundle(file: File): Boolean = try {
        ZipFile(file).use { z ->
            val names = z.entries().asSequence().map { it.name }.toList()
            "AndroidManifest.xml" !in names && names.any { it.lowercase().endsWith(".apk") }
        }
    } catch (t: Throwable) {
        false
    }

    private fun splitEntries(file: File): List<String> = ZipFile(file).use { z ->
        z.entries().asSequence().map { it.name }.filter { it.lowercase().endsWith(".apk") && !it.startsWith("__MACOSX/") }.toList()
    }

    /** ABIs of the device that can run 64-bit code (on the S25 Ultra: arm64-v8a). */
    fun deviceAbis(): List<String> =
        android.os.Build.SUPPORTED_64_BIT_ABIS.toList().ifEmpty { android.os.Build.SUPPORTED_ABIS.toList() }

    companion object {
        private const val UA = "ClassicDroid/1.0"

        fun sha256(file: File): String {
            val md = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { ins ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val n = ins.read(buf)
                    if (n < 0) break
                    md.update(buf, 0, n)
                }
            }
            return md.digest().joinToString("") { "%02x".format(it) }
        }
    }
}
