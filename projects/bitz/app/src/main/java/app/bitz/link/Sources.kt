package app.bitz.link

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat

/**
 * Apps Bitz can "link" to. None of these services offer a public API for personal account
 * data, so linking works on-device: Bitz reads the notifications those apps already show you
 * (only if you turn it on), pulls out the amount / due date, and asks you to confirm.
 */
data class Source(
    val key: String,
    val name: String,
    /** Substrings matched against the notifying app's package name. */
    val packageHints: List<String>,
    /** Words that identify this source inside SMS notifications. */
    val textHints: List<String>,
    val what: String,
)

object Sources {
    val all = listOf(
        Source("gcash", "GCash", listOf("gcash"), listOf("gcash", "gcredit", "ggives", "gloan"),
            "Cash in / sent / received, GCredit, GGives & GLoan dues"),
        Source("gotyme", "GoTyme", listOf("gotyme"), listOf("gotyme"),
            "Deposits, transfers and card payments"),
        Source("shopee", "Shopee", listOf("shopee"), listOf("shopee", "spaylater", "spay later", "shopeepay"),
            "Upcoming orders, SPayLater bill & due date"),
        Source("tiktok", "TikTok Shop", listOf("musically", "trill", "tiktok"), listOf("tiktok"),
            "Order shipped / out for delivery, PayLater dues"),
        Source("maya", "Maya", listOf("paymaya", "maya"), listOf("maya", "paymaya"),
            "Wallet, Maya Credit & loan dues"),
        Source("lazada", "Lazada", listOf("lazada"), listOf("lazada", "lazpaylater"),
            "Orders and LazPayLater"),
        Source("bank", "Bank SMS", emptyList(), listOf("bpi", "bdo", "metrobank", "unionbank", "landbank", "seabank", "cimb", "rcbc", "pnb", "security bank"),
            "Debit/credit alerts from your bank's text messages"),
    )

    fun byKey(key: String?): Source? = all.find { it.key == key }
    fun name(key: String?): String = byKey(key)?.name ?: "Manual"

    private val smsApps = listOf("messaging", "mms", "sms", "message")

    /** Figures out which linked source a notification belongs to, or null to ignore it. */
    fun match(pkg: String, text: String, enabled: List<String>): Source? {
        val p = pkg.lowercase(); val t = text.lowercase()
        val direct = all.firstOrNull { s -> s.packageHints.any { p.contains(it) } }
        if (direct != null) return direct.takeIf { it.key in enabled }
        if (smsApps.any { p.contains(it) }) {
            return all.firstOrNull { s -> s.key in enabled && s.textHints.any { t.contains(it) } }
        }
        return null
    }

    /** Opens the source's own app if installed, otherwise its Play Store search. */
    fun open(ctx: Context, s: Source) {
        val pm = ctx.packageManager
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val match = runCatching { pm.queryIntentActivities(launcher, 0) }.getOrDefault(emptyList())
            .firstOrNull { ri -> s.packageHints.any { ri.activityInfo.packageName.lowercase().contains(it) } }
        val intent = if (match != null) {
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                .setComponent(ComponentName(match.activityInfo.packageName, match.activityInfo.name))
        } else {
            Intent(Intent.ACTION_VIEW, Uri.parse("market://search?q=${Uri.encode(s.name)}"))
        }
        runCatching { ctx.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    fun isInstalled(ctx: Context, s: Source): Boolean {
        if (s.packageHints.isEmpty()) return false
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return runCatching { ctx.packageManager.queryIntentActivities(launcher, 0) }.getOrDefault(emptyList())
            .any { ri -> s.packageHints.any { ri.activityInfo.packageName.lowercase().contains(it) } }
    }

    fun captureAllowed(ctx: Context): Boolean =
        NotificationManagerCompat.getEnabledListenerPackages(ctx).contains(ctx.packageName)

    fun openCaptureSettings(ctx: Context) {
        runCatching {
            ctx.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }
}
