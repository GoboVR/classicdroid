package org.gobovr.classicdroid

import android.content.Context
import androidx.core.content.pm.PackageInfoCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import java.io.File
import java.util.concurrent.TimeUnit

/** Published as the `update.json` asset on a ClassicDroid GitHub release. */
@Serializable
data class UpdateManifest(
    val `package`: String = "",
    @SerialName("version_name") val versionName: String = "",
    @SerialName("version_code") val versionCode: Int = 0,
    @SerialName("release_tag") val releaseTag: String = "",
    val apk: String = "",
    val sha256: String = "",
    val size: Long = 0,
)

data class AppUpdate(
    val versionName: String,
    val versionCode: Int,
    val releaseTag: String,
    val apkUrl: String,
    val sha256: String,
    val size: Long,
)

/** Checks GoboVR/classicdroid releases for a newer app APK and verifies its SHA-256 before install. */
class AppUpdater(private val context: Context) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val client: OkHttpClient = Repo.http.newBuilder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .build()

    private val installedVersionCode: Long
        get() = PackageInfoCompat.getLongVersionCode(
            context.packageManager.getPackageInfo(context.packageName, 0)
        )

    /** Returns a newer release, or null when this installed version is current. */
    suspend fun check(): AppUpdate? = withContext(Dispatchers.IO) {
        val installed = installedVersionCode
        val url = "https://api.github.com/repos/GoboVR/classicdroid/releases?per_page=20"
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "ClassicDroid/${BuildConfig.VERSION_NAME}")
            .build()
        val body = client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) error("GitHub returned HTTP ${response.code}")
            response.body?.string() ?: error("Empty GitHub response")
        }
        val releases = JSONArray(body)
        for (i in 0 until releases.length()) {
            val release = releases.optJSONObject(i) ?: continue
            if (release.optBoolean("draft") || release.optBoolean("prerelease")) continue
            val assets = release.optJSONArray("assets") ?: continue
            var metaUrl: String? = null
            var apkUrl: String? = null
            var apkDigest: String? = null
            for (j in 0 until assets.length()) {
                val asset = assets.optJSONObject(j) ?: continue
                val name = asset.optString("name")
                val download = asset.optString("browser_download_url")
                if (download.isBlank() || !download.startsWith("https://github.com/GoboVR/classicdroid/")) continue
                if (name == "update.json") metaUrl = download
                if (name == "classicdroid-release.apk") {
                    apkUrl = download
                    apkDigest = asset.optString("digest").takeIf { it.isNotBlank() }
                }
            }
            // Old releases without update metadata are skipped.
            if (metaUrl == null || apkUrl == null) continue
            val metaText = client.newCall(
                Request.Builder()
                    .url(metaUrl)
                    .header("User-Agent", "ClassicDroid/${BuildConfig.VERSION_NAME}")
                    .build()
            ).execute().use { response ->
                if (!response.isSuccessful) error("Update metadata download failed: HTTP ${response.code}")
                response.body?.string() ?: error("Empty update metadata")
            }
            val meta = json.decodeFromString(UpdateManifest.serializer(), metaText)
            if (meta.`package` != context.packageName) continue
            if (meta.versionCode <= installed) return@withContext null
            val sha = meta.sha256.trim().lowercase()
            if (!Regex("[0-9a-f]{64}").matches(sha)) error("Update metadata has a bad SHA-256")
            if (meta.size <= 0) error("Update metadata has no file size")
            if (meta.versionName.isBlank()) error("Update metadata has no version name")
            if (meta.apk.isNotBlank() && meta.apk != "classicdroid-release.apk") {
                error("Unexpected update file name: ${meta.apk}")
            }
            if (apkDigest != null && !apkDigest.equals("sha256:$sha", ignoreCase = true)) {
                error("GitHub asset digest does not match update.json")
            }
            return@withContext AppUpdate(
                versionName = meta.versionName.trim(),
                versionCode = meta.versionCode,
                releaseTag = meta.releaseTag.ifBlank { release.optString("tag_name") },
                apkUrl = apkUrl,
                sha256 = sha,
                size = meta.size,
            )
        }
        null
    }

    /** Download and verify the update APK; throws before saving if any check fails. */
    suspend fun download(update: AppUpdate, onProgress: (done: Long, total: Long) -> Unit): File =
        withContext(Dispatchers.IO) {
            if (!update.apkUrl.startsWith("https://github.com/GoboVR/classicdroid/")) {
                error("Update link is not from GoboVR/classicdroid")
            }
            val dir = File(context.filesDir, "updates").apply { mkdirs() }
            val out = File(dir, "classicdroid-release.apk")
            val part = File(dir, "classicdroid-release.apk.part")
            part.delete()
            try {
                val request = Request.Builder()
                    .url(update.apkUrl)
                    .header("User-Agent", "ClassicDroid/${BuildConfig.VERSION_NAME}")
                    .header("Accept", "*/*")
                    .build()
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) error("Update download failed: HTTP ${response.code}")
                    val body = response.body ?: error("Empty update download")
                    val total = if (body.contentLength() > 0) body.contentLength() else update.size
                    part.outputStream().use { os ->
                        body.byteStream().use { ins ->
                            val buf = ByteArray(64 * 1024)
                            var done = 0L
                            var last = 0L
                            while (true) {
                                val n = ins.read(buf)
                                if (n < 0) break
                                os.write(buf, 0, n)
                                done += n
                                if (done - last >= 256L * 1024 || done == total) {
                                    last = done
                                    onProgress(done, total)
                                }
                            }
                        }
                    }
                }
                if (part.length() != update.size) {
                    error("Update size mismatch: got ${part.length()} bytes, expected ${update.size}")
                }
                val got = Downloader.sha256(part)
                if (!got.equals(update.sha256, ignoreCase = true)) {
                    error("Update SHA-256 mismatch; the file was not installed.")
                }
                val info = try {
                    context.packageManager.getPackageArchiveInfo(part.absolutePath, 0)
                } catch (_: Throwable) { null } ?: error("Update file is not a valid APK")
                if (info.packageName != context.packageName) {
                    error("Update package mismatch: ${info.packageName}")
                }
                val code = PackageInfoCompat.getLongVersionCode(info)
                if (code != update.versionCode.toLong()) {
                    error("Update version code mismatch: file has $code, expected ${update.versionCode}")
                }
                val name = info.versionName ?: ""
                if (update.versionName.isNotBlank() && !name.equals(update.versionName, ignoreCase = true)) {
                    error("Update version name mismatch: file is \"$name\", expected \"${update.versionName}\"")
                }
                if (update.versionCode.toLong() <= installedVersionCode) {
                    error("This update is not newer than the installed app.")
                }
                if (out.exists()) out.delete()
                if (!part.renameTo(out)) error("Could not save the update file")
                out
            } catch (t: Throwable) {
                part.delete()
                throw t
            }
        }
}
