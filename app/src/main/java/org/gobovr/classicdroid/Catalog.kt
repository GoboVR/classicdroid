package org.gobovr.classicdroid

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class Catalog(
    @SerialName("schema_version") val schemaVersion: Int = 1,
    val updated: String = "",
    val categories: Map<String, String> = emptyMap(),
    val genres: List<String> = emptyList(),
    val games: List<Game> = emptyList(),
    val tools: List<CatalogTool> = emptyList(),
    val guides: List<CatalogGuide> = emptyList(),
)

/** A build-it-yourself guide shown separately from the game list. */
@Serializable
data class CatalogGuide(
    val id: String = "",
    val title: String = "",
    val url: String = "",
    val summary: String = "",
    val needs: List<String> = emptyList(),
    val steps: List<String> = emptyList(),
    val note: String = "",
)

/** A non-game guide or tool shown separately from the game list. */
@Serializable
data class CatalogTool(
    val id: String = "",
    val name: String = "",
    val url: String = "",
    val license: String = "",
    val summary: String = "",
    val note: String = "",
    val output: ToolOutput? = null,
)

/** File facts for an APK built locally from a tool's source. */
@Serializable
data class ToolOutput(
    val file: String = "",
    val sha256: String = "",
    val size: Long = 0,
    val `package`: String = "",
    val version: String = "",
    @SerialName("version_code") val versionCode: Int? = null,
    val abis: List<String> = emptyList(),
    @SerialName("min_sdk") val minSdk: Int? = null,
    @SerialName("target_sdk") val targetSdk: Int? = null,
    @SerialName("local_build") val localBuild: Boolean = false,
    val url: String = "",
    val signer: String = "",
    val note: String = "",
)

@Serializable
data class Game(
    val id: String,
    val title: String,
    val `package`: String = "",
    val category: Int = 0,
    val genres: List<String> = emptyList(),
    val availability: String = "available",
    val port: Boolean = false,
    @SerialName("release_year") val releaseYear: Int? = null,
    val engine: String = "",
    @SerialName("era_note") val eraNote: String = "",
    val notes: String = "",
    val tags: List<String> = emptyList(),
    val source: Source = Source(),
    val compatibility: Compatibility = Compatibility(),
    val versions: List<GameVersion> = emptyList(),
    val patch: Patch? = null,
    val verified: Boolean = false,
)

@Serializable
data class Source(
    val upstream: String = "",
    @SerialName("download_page") val downloadPage: String = "",
    val license: String = "",
)

@Serializable
data class Compatibility(
    val status: String = "unverified",
    val notes: String = "",
)

@Serializable
data class GameVersion(
    val version: String,
    @SerialName("package") val packageName: String = "",
    @SerialName("version_code") val versionCode: Int? = null,
    val date: String = "",
    val file: String = "",
    val url: String = "",
    val sha256: String = "",
    val size: Long = 0,
    val kind: String = "apk",
    val abis: List<String> = emptyList(),
    @SerialName("min_sdk") val minSdk: Int? = null,
    @SerialName("target_sdk") val targetSdk: Int? = null,
    val splits: Int = 0,
    val verified: Boolean = false,
    val note: String = "",
    @SerialName("local_build") val localBuild: Boolean = false,
    @SerialName("import_fallback") val importFallback: Boolean = false,
    val sources: List<DownloadSource> = emptyList(),
)

/** Where a version can be downloaded from. The app resolves the real file URL at install time. */
@Serializable
data class DownloadSource(
    val type: String = "",              // apkmirror | apkpure | uptodown | archive
    val page: String = "",              // apkmirror / uptodown page
    val `package`: String = "",         // apkpure package
    @SerialName("version_code") val versionCode: Int? = null,
    val kind: String = "APK",           // apkpure: APK or XAPK
    val url: String = "",               // archive
)

@Serializable
data class Patch(
    val recipe: String = "none",
    val steps: List<PatchStep> = emptyList(),
    val note: String = "",
)

@Serializable
data class PatchStep(
    val op: String = "",
    val value: String = "",
)

/** UI badge helpers. All text is plain English. */
object Badges {
    fun categoryLabel(category: Int): String = when (category) {
        1 -> "Community port / open source"
        2 -> "Pure Java classic"
        3 -> "Engine / native libraries"
        else -> "Unknown category"
    }

    fun categoryShort(category: Int): String = when (category) {
        1 -> "Ports & open source"
        2 -> "Pure Java classic"
        3 -> "Engine / native"
        else -> "Other"
    }

    fun archLabel(abis: List<String>): String {
        if (abis.isEmpty()) return "Pure Java / no .so (check the APK)"
        return if ("arm64-v8a" in abis) {
            if (abis.any { it != "arm64-v8a" }) "arm64-v8a + 32-bit" else "arm64-v8a only"
        } else {
            "32-bit only: not for S25 Ultra"
        }
    }

    fun compatLabel(status: String): String = when (status) {
        "works" -> "Likely works"
        "runs" -> "Runs on S25 Ultra (ARM64 port)"
        "needs_patch" -> "Needs patch (see steps)"
        "needs_build" -> "Needs build (no ready APK)"
        "not_arm64" -> "Will not run: no arm64 code"
        "needs_arm32_revive" -> "32-bit original for arm32-revive"
        "unverified" -> "Not verified"
        "unavailable" -> "No download source yet"
        else -> status
    }
}
