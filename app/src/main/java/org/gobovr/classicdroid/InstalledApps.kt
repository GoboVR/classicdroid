package org.gobovr.classicdroid

import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.pm.PackageInfoCompat

data class InstalledAppInfo(
    val packageName: String,
    val versionName: String,
    val versionCode: Long,
)

/** Finds catalog games already installed on this phone, including revive builds and package overrides. */
class InstalledApps(context: Context) {
    private val pm = context.packageManager

    /** Every package name a game can use: per-version override, or the game package. */
    fun packagesFor(game: Game): List<String> {
        val out = ArrayList<String>()
        for (v in game.versions) {
            val pkg = v.packageName.ifBlank { game.`package` }
            if (pkg.isNotBlank() && pkg !in out) out.add(pkg)
        }
        if (game.`package`.isNotBlank() && game.`package` !in out) out.add(game.`package`)
        return out
    }

    /** Scan all packages used by the current catalog. */
    fun scan(catalog: Catalog): Map<String, InstalledAppInfo> {
        val names = LinkedHashSet<String>()
        for (game in catalog.games) names.addAll(packagesFor(game))
        val out = LinkedHashMap<String, InstalledAppInfo>()
        for (pkg in names) {
            try {
                val info = pm.getPackageInfo(pkg, 0)
                out[pkg] = InstalledAppInfo(
                    packageName = pkg,
                    versionName = info.versionName ?: "",
                    versionCode = PackageInfoCompat.getLongVersionCode(info),
                )
            } catch (_: PackageManager.NameNotFoundException) {
                // Not installed.
            } catch (_: Throwable) {
                // Hidden package or a package manager error; treat as not installed.
            }
        }
        return out
    }

    fun installedFor(game: Game, installed: Map<String, InstalledAppInfo>): InstalledAppInfo? =
        packagesFor(game).firstNotNullOfOrNull { installed[it] }
}
