package app.bitz.data

import java.time.LocalDate
import kotlin.math.min

/** Irregular costs worth preparing for: money kept aside for one thing, not a goal to grow. */
data class SetAsideTemplate(val name: String, val category: String, val repeat: Repeat, val months: Int)

val setAsideTemplates = listOf(
    SetAsideTemplate("Padala", "Family", Repeat.MONTHLY, 1),
    SetAsideTemplate("School fees", "Education", Repeat.NONE, 3),
    SetAsideTemplate("Medicine", "Health", Repeat.MONTHLY, 1),
    SetAsideTemplate("Birthday", "Family", Repeat.YEARLY, 2),
    SetAsideTemplate("Annual subscription", "Bills", Repeat.YEARLY, 6),
    SetAsideTemplate("Holidays", "Family", Repeat.YEARLY, 3),
)

/** The spending category a set-aside is used for, from its template name, else "Other". */
fun Goal.asideCategory(): String =
    setAsideTemplates.firstOrNull { name.contains(it.name, ignoreCase = true) }?.category ?: "Other"

private fun next(day: Long, r: Repeat): Long = when (r) {
    Repeat.NONE -> day
    Repeat.WEEKLY -> day + 7
    Repeat.MONTHLY -> addMonths(day, 1)
    Repeat.YEARLY -> LocalDate.ofEpochDay(day).plusYears(1).toEpochDay()
}

/**
 * Spends [amount] from set-aside [goalId]: the money was already out of the jar, so the jar doesn't change.
 * The spend is recorded with ref "aside:<id>" so it's never counted as everyday spending or subtracted again.
 * A repeating set-aside moves on to its next date; a one-off that's used up is removed.
 */
fun AppData.useSetAside(goalId: String, amount: Double, now: Long = today()): AppData? {
    val g = goals.find { it.id == goalId && it.isSetAside } ?: return null
    val used = min(amount, g.saved)
    if (used <= 0) return null
    val txn = Txn(epochDay = now, amount = used, type = TxnType.OUT, category = g.asideCategory(), note = g.name,
        ref = "aside:${g.id}", minute = nowMinute())
    val left = g.saved - used
    val updated: Goal? = when {
        g.repeat != Repeat.NONE -> {
            var dl = g.deadlineEpochDay ?: now
            while (dl <= now) dl = next(dl, g.repeat)
            g.copy(saved = left, deadlineEpochDay = dl, history = g.history + Deposit(now, -used))
        }
        left <= 0.005 -> null
        else -> g.copy(saved = left, history = g.history + Deposit(now, -used))
    }
    return copy(
        goals = goals.mapNotNull { if (it.id == goalId) updated else it },
        txns = listOf(txn) + txns,
    )
}
