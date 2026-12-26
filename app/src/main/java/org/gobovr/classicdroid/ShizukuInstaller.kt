package org.gobovr.classicdroid

import android.content.Context
import android.content.pm.PackageManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku
import java.io.File

/**
 * Optional Shizuku path. If Shizuku is installed, running, and has given this app
 * permission, installs with `pm install-create/write/commit` run through Shizuku
 * (shell user). Shizuku is never required: when it is missing or not permitted,
 * the app uses the normal PackageInstaller session instead.
 */
object ShizukuInstaller {
    const val REQUEST_CODE = 4201

    fun binderAlive(): Boolean = try {
        Shizuku.pingBinder()
    } catch (t: Throwable) {
        false
    }

    fun permitted(): Boolean = try {
        binderAlive() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
    } catch (t: Throwable) {
        false
    }

    fun requestPermission() {
        try {
            Shizuku.requestPermission(REQUEST_CODE)
        } catch (t: Throwable) {
            InstallEvents.emit(InstallEvent.Done(false, "Shizuku permission request failed: ${t.message}"))
        }
    }

    suspend fun install(context: Context, set: InstallSet): Boolean = withContext(Dispatchers.IO) {
        val dir = "/data/local/tmp/classicdroid-" + System.currentTimeMillis()
        try {
            runShell("mkdir -p '$dir'")
            val remote = ArrayList<String>()
            for (file in set.splits) {
                val base = if (set.kind == "bundle") file.name else "base.apk"
                val safe = base.replace(Regex("[^A-Za-z0-9._-]"), "_")
                writeRemote("$dir/$safe", file)
                remote.add(safe)
            }
            val create = runShell("pm install-create -r -i '${context.packageName}'")
            val id = Regex("\\[(\\d+)]").find(create)?.groupValues?.get(1)
                ?: error("pm install-create failed: ${create.trim()}")
            for (name in remote) {
                val path = "$dir/$name"
                val localSize = set.splits.first { (it.name == if (set.kind == "bundle") name else "base.apk") }.length()
                val r = runShell("pm install-write -S $localSize $id '$name' '$path'")
                if (!r.contains("Success")) error("pm install-write failed: ${r.trim()}")
            }
            val commit = runShell("pm install-commit $id")
            if (!commit.contains("Success")) error("pm install-commit failed: ${commit.trim()}")
            true
        } catch (t: Throwable) {
            InstallEvents.emit(InstallEvent.Done(false, "Shizuku install failed: ${t.message}"))
            false
        } finally {
            try { runShell("rm -rf '$dir'") } catch (_: Throwable) {}
        }
    }

    /** Shizuku 13.1.5 keeps newProcess private; call it through reflection (kept by proguard rules). */
    private fun newProcess(cmd: Array<String>): Process {
        val m = Shizuku::class.java.getDeclaredMethod(
            "newProcess", Array<String>::class.java, Array<String>::class.java, String::class.java
        )
        m.isAccessible = true
        return m.invoke(null, cmd, null, null) as Process
    }

    private fun runShell(cmd: String): String {
        val p = newProcess(arrayOf("sh", "-c", "($cmd) 2>&1"))
        val out = p.inputStream.bufferedReader().use { it.readText() }
        p.waitFor()
        return out
    }

    private fun writeRemote(path: String, file: File) {
        val p = newProcess(arrayOf("sh", "-c", "cat > '$path'"))
        file.inputStream().use { ins -> p.outputStream.use { os -> ins.copyTo(os) } }
        val err = p.errorStream.bufferedReader().use { it.readText() }
        val code = p.waitFor()
        if (code != 0) error("copy to $path failed: ${err.trim()}")
    }
}
