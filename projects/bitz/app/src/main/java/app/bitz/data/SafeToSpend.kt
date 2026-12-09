package app.bitz.data

import java.time.LocalDate
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/** One amount held back from the jar in Safe to spend. */
data class Reserve(
    val kind: Kind,
    val name: String,
    val amount: Double,
    /** Due or needed by; null for a budget. */
    val day: Long? = null,
    val late: Boolean = false,
) {
    enum class Kind { PAYMENT, ESSENTIAL, COMMITMENT }
}

/**
 * How much of the jar can be spent without missing what's due before money comes in again.
 *
 * Safe to spend = jar − this week's unpaid loan payment − what's still uncovered of bills and
 * installments due by the next income − what's left of essential budgets for that time
 * (− a set-aside that's needed before then and isn't full yet).
 *
 * Rules that keep it honest:
 * - Only money already in the jar counts. Expected income only sets how long it has to last.
 * - Only what's still unpaid is held back: paid installments and bills, and the part of an
 *   installment already covered by Bitz-tracked contributions, are gone from the schedule.
 * - An installment this week's plan payment will cover in time is held back once, as the plan payment.
 * - Nothing is ever reserved for loans in a virtual fund: money moves only when a payment is recorded.
 * - Essentials are the user's own budgets (Food, Transport…). Spending in them lowers the jar and
 *   the budget's remainder together, so Safe to spend doesn't drop twice.
 * - Everything here is worked out from the records, never stored, so nothing can be subtracted twice.
 */
data class SafeToSpend(
    val jar: Double,
    /** Money already moved into goal and set-aside jars (not spendable, not subtracted again). */
    val inJars: Double,
    val until: Long,
    /** "until payday (Dec 15)", "for the next 7 days"… */
    val untilText: String,
    val incomeEstimated: Boolean,
    val noIncome: Boolean,
    val payments: List<Reserve>,
    val essentials: List<Reserve>,
    val commitments: List<Reserve>,
    val spentToday: Double,
    /** Days since spending was last recorded; null if never. */
    val gap: Int?,
    val now: Long,
) {
    /** Spending days left: today up to the day before the next income. */
    val days: Int get() = max(1, (until - now).toInt())
    val reservedPayments: Double get() = payments.sumOf { it.amount }
    val reservedEssentials: Double get() = essentials.sumOf { it.amount }
    val reservedCommitments: Double get() = commitments.sumOf { it.amount }
    val reserved: Double get() = (payments + essentials + commitments).sumOf { it.amount.cents() }.pesos()
    /** Can be below zero: then nothing is safe to spend and [short] says by how much. Never shown as money you have. */
    val safe: Double get() = (jar.cents() - reserved.cents()).pesos()
    val short: Double get() = max(0.0, -safe)
    val perDay: Double get() = max(0.0, safe) / days
    /** Records look out of date: the real number may be lower. */
    val stale: Boolean get() = gap == null || gap >= 2
}

internal fun Bill.occurrencesUntil(end: Long): List<Long> {
    if (done) return emptyList()
    val out = ArrayList<Long>()
    var d = dueEpochDay
    while (d <= end && out.size < 40) {
        out += d
        d = when (repeat) {
            Repeat.NONE -> Long.MAX_VALUE
            Repeat.WEEKLY -> d + 7
            Repeat.MONTHLY -> addMonths(d, 1)
            Repeat.YEARLY -> LocalDate.ofEpochDay(d).plusYears(1).toEpochDay()
        }
    }
    return out
}

/** What's left of [b] to cover the days from [now] up to (not including) [until]. */
internal fun AppData.budgetReserve(b: Budget, now: Long, until: Long): Double {
    var total = 0.0
    var cursor = now
    var first = true
    while (cursor < until) {
        val range = periodRange(b.period, cursor)
        val end = min(range.last, until - 1)
        val covered = end - cursor + 1
        if (first) {
            val st = budgetStatus(b, now)
            val daysLeftInPeriod = range.last - now + 1
            total += max(0.0, st.left) * covered / daysLeftInPeriod
            first = false
        } else {
            total += b.limit * covered / (range.last - range.first + 1)
        }
        cursor = range.last + 1
    }
    return total
}

/**
 * [to]: work it out up to a day the user names ("before the 15th", "if my allowance is 3 days late")
 * instead of the next income. Expected income is never counted either way.
 */
fun AppData.safeToSpend(now: Long = today(), to: Long? = null): SafeToSpend {
    val inc = nextIncome(now)
    val until = to?.coerceIn(now + 1, now + 62) ?: inc?.day?.coerceIn(now + 1, now + 31) ?: (now + 7)
    val what = inc?.let {
        when {
            it.label.equals("Allowance", true) -> "your next allowance"
            it.label.equals("Salary", true) -> "payday"
            else -> "your next ${it.label.lowercase()}"
        }
    }
    val untilText = when {
        to != null -> "until ${until.pretty()}"
        what == null -> "for the next 7 days"
        else -> (if (inc.estimated) "until about " else "until ") + "$what (${until.pretty()})"
    }

    val payments = ArrayList<Reserve>()
    val week = planWeek(now)?.takeIf { it.leftCents > 0 }
    if (week != null)
        payments += Reserve(Reserve.Kind.PAYMENT, "This week's loan payment", week.left, week.payDay, now > week.payDay)
    val credit = pendingPlanCredit(now)
    for (d in debts) for (i in d.schedule()) if (!i.paid && i.dueEpochDay <= until) {
        val planHelps = week != null && week.payDay <= maxOf(i.dueEpochDay, now)
        val diff = i.leftCents - (if (planHelps) credit[d.id to i.index] ?: 0L else 0L)
        if (diff > 0) payments += Reserve(Reserve.Kind.PAYMENT, d.name, diff.pesos(), i.dueEpochDay, i.dueEpochDay < now)
    }
    for (b in bills) for (day in b.occurrencesUntil(until))
        payments += Reserve(Reserve.Kind.PAYMENT, b.name, b.amount, day, day < now)
    payments.sortBy { it.day }

    val essentials = budgets.filter { it.category in essentialCategories }
        .map { Reserve(Reserve.Kind.ESSENTIAL, it.category, ceil(budgetReserve(it, now, until))) }
        .filter { it.amount >= 1 }

    // Goal amounts are a choice, not a due: they're asked about on their pay day, never held back.
    // A set-aside needed before the next income is different: that money has to be there by then.
    val commitments = goals.filter { it.isSetAside && !it.archived && it.saved < it.target && (it.deadlineEpochDay ?: Long.MAX_VALUE) <= until }
        .map { g -> Reserve(Reserve.Kind.COMMITMENT, g.name, ceil(g.target - g.saved), g.deadlineEpochDay) }

    return SafeToSpend(
        jar = jar.balance,
        inJars = goals.sumOf { it.saved },
        until = until, untilText = untilText,
        incomeEstimated = to == null && (inc?.estimated ?: false), noIncome = inc == null,
        payments = payments, essentials = essentials, commitments = commitments,
        spentToday = txns.filter { it.epochDay == now && isEveryday(it) }.sumOf { it.amount },
        gap = recordingGap(now), now = now,
    )
}

/** Loan installments and bill occurrences due from [from] to [to], for looking ahead (next month). */
fun AppData.duesBetween(from: Long, to: Long): List<Reserve> {
    val out = ArrayList<Reserve>()
    for (d in debts) for (i in d.schedule()) if (!i.paid && i.dueEpochDay in from..to)
        out += Reserve(Reserve.Kind.PAYMENT, d.name, i.left, i.dueEpochDay)
    for (b in bills) for (day in b.occurrencesUntil(to)) if (day >= from)
        out += Reserve(Reserve.Kind.PAYMENT, b.name, b.amount, day)
    return out.sortedBy { it.day }
}
