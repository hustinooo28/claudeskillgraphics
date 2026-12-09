package app.bitz.update

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller

/**
 * Hears back from Android's installer. When it needs the user to confirm, it shows Android's own
 * "update this app?" screen. When it fails, Bitz says so. On success Android restarts Bitz on the
 * new version, with all data in place.
 */
class InstallResult : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val confirm = if (android.os.Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                    else intent.getParcelableExtra(Intent.EXTRA_INTENT)
                if (confirm != null) runCatching { ctx.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    .onFailure { Updater.installFailed("Couldn't open Android's installer. Try again.") }
            }
            PackageInstaller.STATUS_SUCCESS -> {}
            PackageInstaller.STATUS_FAILURE_ABORTED -> Updater.installFailed("Update cancelled. Tap Update when you're ready.")
            PackageInstaller.STATUS_FAILURE_STORAGE -> Updater.installFailed("Not enough space on your phone for the update.")
            else -> Updater.installFailed("Android couldn't install the update. Nothing changed. Try again.")
        }
    }
}
