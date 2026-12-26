package org.gobovr.classicdroid

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import androidx.core.content.FileProvider
import kotlinx.coroutines.flow.MutableSharedFlow

sealed interface InstallEvent {
    data class Done(val ok: Boolean, val message: String) : InstallEvent
}

/** Shared install result bus. The receiver and the Shizuku path both report here. */
object InstallEvents {
    val flow = MutableSharedFlow<InstallEvent>(extraBufferCapacity = 8)
    fun emit(e: InstallEvent) { flow.tryEmit(e) }
}

/** Broadcast receiver for PackageInstaller session results (declared in the manifest). */
class InstallResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        val msg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: ""
        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirm = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
                if (confirm != null) {
                    try {
                        confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        context.startActivity(confirm)
                    } catch (t: Throwable) {
                        InstallEvents.emit(InstallEvent.Done(false, "Could not open the install dialog: ${t.message}"))
                    }
                }
            }
            PackageInstaller.STATUS_SUCCESS -> InstallEvents.emit(InstallEvent.Done(true, "Installed"))
            else -> InstallEvents.emit(InstallEvent.Done(false, if (msg.isNotBlank()) msg else "Install failed (status $status)"))
        }
    }
}

/** Standard Android install: FileProvider URI -> PackageInstaller session (single APK or splits). */
class ApkInstaller(private val context: Context) {

    fun install(set: InstallSet) {
        val pm = context.packageManager
        val installer = pm.packageInstaller
        try {
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
            params.setInstallReason(PackageManager.INSTALL_REASON_USER)
            params.setSize(set.splits.sumOf { it.length() })
            val sessionId = installer.createSession(params)
            val session = installer.openSession(sessionId)
            try {
                for (file in set.splits) {
                    val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
                    val splitName = if (set.kind == "bundle") file.name else "base.apk"
                    val mime = context.contentResolver.getType(uri) ?: "application/vnd.android.package-archive"
                    if (mime != "application/vnd.android.package-archive" && splitName == "base.apk") {
                        error("Unexpected file type: $mime")
                    }
                    val ins = context.contentResolver.openInputStream(uri)
                        ?: error("Could not open downloaded file")
                    ins.use { input ->
                        session.openWrite(splitName, 0, file.length()).use { out ->
                            input.copyTo(out)
                            session.fsync(out)
                        }
                    }
                }
                val resultIntent = Intent(context, InstallResultReceiver::class.java)
                    .setAction(ACTION_INSTALL_RESULT)
                    .putExtra(EXTRA_SESSION_ID, sessionId)
                val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
                val pending = PendingIntent.getBroadcast(context, sessionId, resultIntent, flags)
                session.commit(pending.intentSender)
            } finally {
                session.close()
            }
        } catch (t: Throwable) {
            InstallEvents.emit(InstallEvent.Done(false, t.message ?: "Install failed"))
        }
    }

    companion object {
        const val ACTION_INSTALL_RESULT = "org.gobovr.classicdroid.INSTALL_RESULT"
        const val EXTRA_SESSION_ID = "session_id"
    }
}
