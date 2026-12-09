package app.bitz.data

/**
 * What Bitz's notifications say, worked out as plain data so it can be checked without a phone.
 * The workers in reminders/ only decide when to send and how to show it.
 *
 * Rules: say "late" when something is late (never "coming up"), say what a button will do to the
 * jar before it's tapped, nothing during quiet hours, and at most one of each kind a day.
 */
data class Notice(
    val title: String,
    val lines: List<String>,
    /** The bill or installment the notification's button would record as paid, if any. */
    val payable: DueItem? = null,
    /** What that button does to the jar, said before it's pressed. */
    val buttonNote: String? = null,
)

/** No notifications from 9 pm to 8 am. */
const val QUIET_FROM = 21
const val QUIET_UNTIL = 8
fun inQuietHours(hour: Int): Boolean = hour >= QUIET_FROM || hour < QUIET_UNTIL

/** Payments that are late or due within [withinDays], late ones first. Null when there's nothing. */
fun AppData.dueNotice(withinDays: Int, now: Long = today()): Notice? {
    val items = upcoming(withinDays = withinDays, includeOverdue = true)
    if (items.isEmpty()) return null
    val cur = settings.currency
    val late = items.filter { it.epochDay < now }
    val total = items.sumOf { it.amount.cents() }.pesos()
    fun plural(n: Int) = "$n payment${if (n == 1) "" else "s"}"
    val title = when {
        late.isNotEmpty() && late.size == items.size ->
            if (late.size == 1) "${late[0].title} is late · ${money(late[0].amount, cur, false)}" else "${plural(late.size)} late · ${money(total, cur, false)}"
        late.isNotEmpty() -> "${plural(late.size)} late, ${items.size - late.size} coming up"
        items.size == 1 -> "${items[0].title} due ${items[0].epochDay.relative()} · ${money(items[0].amount, cur, false)}"
        else -> "${plural(items.size)} coming up · ${money(total, cur, false)}"
    }
    val lines = items.take(6).map { d ->
        "${d.title} · ${money(d.amount, cur, false)} · " + if (d.epochDay < now) "late since ${d.epochDay.pretty()}" else d.epochDay.relative()
    }
    val first = items.first()
    val after = (jar.balance.cents() - first.amount.cents()).pesos()
    val note = if (after >= 0) "\"I paid\" takes ${money(first.amount, cur, false)} from your jar, leaving ${money(after, cur, false)}."
        else null   // the jar can't cover it: no one-tap button, open the app instead
    return Notice(title, lines, payable = first.takeIf { note != null }, buttonNote = note)
}

/** On the day a goal's planned amount is due: how much, for which goal, and what it leaves in the jar. */
fun AppData.savingsNotice(now: Long = today()): Notice? {
    val n = goalSummary(now).next?.takeIf { it.day == now && it.amount > 0.005 } ?: return null
    val cur = settings.currency
    val after = (jar.balance.cents() - n.amount.cents()).pesos()
    val body = if (after >= 0) "Move ${money(n.amount, cur, false)} from your jar to ${n.goal.name}. You'd have ${money(after, cur, false)} left."
        else "Your jar has ${money(jar.balance.coerceAtLeast(0.0), cur, false)}, less than this week's ${money(n.amount, cur, false)}. Save what you can."
    return Notice("Time to save for ${n.goal.name}", listOf(body))
}
