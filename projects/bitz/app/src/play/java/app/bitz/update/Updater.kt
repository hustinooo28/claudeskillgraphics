package app.bitz.update

import android.content.Context

/**
 * Play Store version: Google Play installs updates, so Bitz never checks GitHub or downloads an APK.
 * (Play's Device and Network Abuse policy doesn't allow an app from Play to update itself any other way.)
 */
object Updater {
    @Suppress("UNUSED_PARAMETER")
    suspend fun check(ctx: Context, manual: Boolean) = Unit
}
