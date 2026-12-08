package app.bitz.link

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import app.bitz.data.Capture
import app.bitz.data.CaptureKind
import app.bitz.data.Repo
import java.time.LocalDate
import java.time.Month
import java.time.format.TextStyle
import java.util.Locale

/**
 * Listens for notifications ONLY from linked money apps (and SMS that mention them).
 * Everything else is ignored immediately and never stored. Matched notifications are
 * reduced to: source, a short text, amount, kind and due date — nothing else.
 */
class CaptureService : NotificationListenerService() {
    override fun onListenerConnected() { Repo.init(applicationContext) }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (sbn.packageName == packageName) return
        Repo.init(applicationContext)
        val settings = Repo.data.value.settings
        if (settings.captureSources.isEmpty()) return
        val ex = sbn.notification.extras
        val title = ex.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val body = (ex.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: ex.getCharSequence(Notification.EXTRA_TEXT))
            ?.toString().orEmpty()
        val text = listOf(title, body).filter { it.isNotBlank() }.joinToString(" — ")
        if (text.isBlank()) return
        // Never touch one-time codes, PINs or login messages — dropped before anything else happens.
        if (Parser.isSensitive(text)) return
        val source = Sources.match(sbn.packageName, text, settings.captureSources) ?: return
        val parsed = Parser.parse(text) ?: return
        Repo.addCapture(
            Capture(
                source = source.key,
                text = Parser.redact(text).take(220),
                postedAt = sbn.postTime,
                amount = parsed.amount,
                kind = parsed.kind,
                dueEpochDay = parsed.due,
            )
        )
    }
}

object Parser {
    data class Result(val amount: Double?, val kind: CaptureKind, val due: Long?)

    private val amountRx = Regex("""(?<![A-Za-z])(?:₱|PHP|Php|php|P)\s?([0-9]{1,3}(?:,[0-9]{3})+(?:\.[0-9]{1,2})?|[0-9]+(?:\.[0-9]{1,2})?)""")
    private val longDigits = Regex("""\b\d{6,}\b""")
    private val months = Month.values().associateBy { it.getDisplayName(TextStyle.SHORT, Locale.ENGLISH).lowercase() }
    private const val MON = """(jan(?:uary)?|feb(?:ruary)?|mar(?:ch)?|apr(?:il)?|may|june?|july?|aug(?:ust)?|sept?(?:ember)?|oct(?:ober)?|nov(?:ember)?|dec(?:ember)?)\.?"""

    private val incomeWords = listOf("received", "you've received", "credited", "cash in", "cash-in", "refund", "deposit", "incoming", "sent you")
    private val expenseWords = listOf("you have sent", "you sent", "paid", "payment of", "purchase", "debited", "transferred", "cash out", "cash-out", "spent", "deducted")
    private val dueWords = listOf("due", "bill is ready", "statement", "repay", "pay by", "overdue", "installment", "amount to pay", "minimum")
    private val orderWords = listOf("order", "shipped", "out for delivery", "parcel", "delivered", "to receive", "courier", "rider", "package")

    fun parse(text: String): Result? {
        val t = text.lowercase()
        val amount = amountRx.findAll(text).mapNotNull { it.groupValues[1].replace(",", "").toDoubleOrNull() }
            .firstOrNull { it > 0 }
        val kind = when {
            dueWords.any { t.contains(it) } && !t.contains("paid") -> CaptureKind.DUE
            orderWords.any { t.contains(it) } -> CaptureKind.ORDER
            incomeWords.any { t.contains(it) } -> CaptureKind.INCOME
            expenseWords.any { t.contains(it) } -> CaptureKind.EXPENSE
            else -> CaptureKind.OTHER
        }
        if (amount == null && kind != CaptureKind.ORDER && kind != CaptureKind.DUE) return null
        if (kind == CaptureKind.OTHER && amount == null) return null
        return Result(amount, kind, findDate(t))
    }

    /** Finds dates like "Dec 15", "15 Dec 2026", "12/15/2026" or "2026-12-15". */
    fun findDate(t: String): Long? {
        val now = LocalDate.now()
        fun build(y: Int?, m: Int, d: Int): Long? = runCatching {
            var date = LocalDate.of(y ?: now.year, m, d)
            if (y == null && date.isBefore(now.minusMonths(2))) date = date.plusYears(1)
            date.toEpochDay()
        }.getOrNull()

        Regex("""\b(\d{4})-(\d{1,2})-(\d{1,2})\b""").find(t)?.let { m ->
            return build(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt())
        }
        Regex("""\b$MON\s+(\d{1,2})(?:st|nd|rd|th)?\b(?:,?\s+(\d{4}))?""").findAll(t).forEach { m ->
            val mon = months[m.groupValues[1].take(3)] ?: return@forEach
            return build(m.groupValues[3].toIntOrNull(), mon.value, m.groupValues[2].toInt())
        }
        Regex("""\b(\d{1,2})\s+$MON\b(?:,?\s+(\d{4}))?""").findAll(t).forEach { m ->
            val mon = months[m.groupValues[2].take(3)] ?: return@forEach
            return build(m.groupValues[3].toIntOrNull(), mon.value, m.groupValues[1].toInt())
        }
        Regex("""\b(\d{1,2})/(\d{1,2})/(\d{2,4})\b""").find(t)?.let { m ->
            val y = m.groupValues[3].toInt().let { if (it < 100) 2000 + it else it }
            return build(y, m.groupValues[1].toInt(), m.groupValues[2].toInt())
        }
        return null
    }

    private val sensitiveRx = Regex(
        """\b(otp|one[- ]?time|verification code|authentication code|auth code|security code|passcode|password|mpin|m-pin|\bpin\b|""" +
            """login|log in|sign[- ]?in attempt|new device|do not share|don't share|never share|huwag (ibigay|ibahagi)|reset your)""",
        RegexOption.IGNORE_CASE,
    )

    /** True for OTPs, PINs, logins and security alerts. These are never read or stored. */
    fun isSensitive(text: String): Boolean = sensitiveRx.containsMatchIn(text)

    /** Masks long digit runs (account/reference/phone numbers) before anything is stored. */
    fun redact(text: String): String = longDigits.replace(text) { "•••" + it.value.takeLast(3) }
}
