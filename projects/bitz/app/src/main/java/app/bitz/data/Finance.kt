package app.bitz.data

import java.text.DecimalFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

// ---------- formatting & dates ----------

private val moneyFmt = DecimalFormat("#,##0.00")
private val moneyFmtShort = DecimalFormat("#,##0")

/**
 * An amount as text. Centavos are always shown when there are any: [decimals] = false only drops a
 * ".00" (₱1,250 instead of ₱1,250.00); ₱1,250.50 is never shown as ₱1,251. Formatted from whole
 * centavos, so a value like 0.1 + 0.2 can't print as ₱0.30000000000000004 or round the wrong way.
 */
fun money(v: Double, cur: String = "₱", decimals: Boolean = true): String {
    val c = abs(v).cents()
    val s = if (decimals || c % 100 != 0L) moneyFmt.format(c / 100.0) else moneyFmtShort.format(c / 100)
    return (if (c > 0 && v < 0) "−" else "") + cur + s
}

fun today(): Long = LocalDate.now().toEpochDay()
fun Long.date(): LocalDate = LocalDate.ofEpochDay(this)

private val dFmt = DateTimeFormatter.ofPattern("MMM d")
private val dyFmt = DateTimeFormatter.ofPattern("MMM d, yyyy")
private val mFmt = DateTimeFormatter.ofPattern("MMMM yyyy")

fun Long.pretty(): String {
    val d = date(); val now = LocalDate.now()
    return if (d.year == now.year) d.format(dFmt) else d.format(dyFmt)
}
fun Long.monthLabel(): String = date().format(mFmt)

/** Minute of the day right now, for timestamping entries. */
fun nowMinute(): Int = java.time.LocalTime.now().let { it.hour * 60 + it.minute }

fun Long.relative(): String {
    val n = this - today()
    return when {
        n == 0L -> "today"
        n == 1L -> "tomorrow"
        n == -1L -> "yesterday"
        n > 1 && n < 14 -> "in $n days"
        n < -1 && n > -14 -> "${-n} days late"
        else -> pretty()
    }
}

/** For things that already happened (history): "today", "yesterday", "3 days ago". */
fun Long.ago(): String {
    val n = today() - this
    return when {
        n <= 0L -> "today"
        n == 1L -> "yesterday"
        n < 7 -> "$n days ago"
        else -> pretty()
    }
}

fun addMonths(epochDay: Long, months: Int): Long = epochDay.date().plusMonths(months.toLong()).toEpochDay()

fun monthStart(epochDay: Long = today()): Long = epochDay.date().withDayOfMonth(1).toEpochDay()
fun monthEnd(epochDay: Long = today()): Long = epochDay.date().withDayOfMonth(1).plusMonths(1).minusDays(1).toEpochDay()

// ---------- debts ----------

// ---------- exact money ----------

/** Pesos to whole centavos. Every repayment, allocation and coverage check is done in centavos. */
fun Double.cents(): Long = Math.round(this * 100.0)
/** Centavos back to pesos, for storing and showing. */
fun Long.pesos(): Double = this / 100.0

/**
 * An amount that has to cover a total (₱100 over 3 weeks), rounded up to the next centavo only
 * (₱33.34), never to the next peso: Bitz shows and asks for the real amount.
 */
fun Double.upToCentavo(): Double = ceil(this * 100.0 - 1e-6) / 100.0

/**
 * One installment.
 * - [confirmed]: marked paid to the lender (lender-confirmed payment).
 * - [credited]: Bitz-tracked contributions toward it from the repayment ledger.
 * - [paid]: nothing left to cover, either way.
 */
data class Installment(
    val index: Int,
    val dueEpochDay: Long,
    val amount: Double,
    val principalPart: Double,
    val interestPart: Double,
    val paid: Boolean,
    val confirmed: Boolean = paid,
    val credited: Double = 0.0,
) {
    /** Still to cover. */
    val left: Double get() = if (paid) 0.0 else ((amount.cents() - credited.cents()).coerceAtLeast(0)).pesos()
    val leftCents: Long get() = left.cents()
    /** Share of this installment covered so far (0–1). */
    val coveredRatio: Float get() = if (paid) 1f else if (amount <= 0) 1f else (credited / amount).toFloat().coerceIn(0f, 1f)
    /**
     * Principal repaid through this installment. Contributions cover interest and fees first, then
     * principal (the conservative order most lenders use), so this never overstates progress.
     */
    val principalRepaid: Double get() = when {
        confirmed -> principalPart
        else -> (credited.cents() - interestPart.cents()).coerceIn(0, principalPart.cents()).pesos()
    }
}

fun Debt.schedule(): List<Installment> {
    val n = max(1, termMonths)
    val out = ArrayList<Installment>(n)
    fun inst(i: Int, amount: Double, prin: Double, interest: Double) = Installment(i, addMonths(firstDueEpochDay, i), amount, prin, interest, false)
    when (rateType) {
        RateType.NONE -> {
            val each = principal / n
            for (i in 0 until n) out += inst(i, each, each, 0.0)
        }
        RateType.FLAT_MONTHLY -> {
            val p = principal / n
            val interest = principal * ratePct / 100.0
            for (i in 0 until n) out += inst(i, p + interest, p, interest)
        }
        RateType.ANNUAL_AMORTIZED -> {
            val r = ratePct / 100.0 / 12.0
            val pmt = if (r == 0.0) principal / n else principal * r / (1 - (1 + r).pow(-n))
            var bal = principal
            for (i in 0 until n) {
                val interest = bal * r
                val prin = if (i == n - 1) bal else pmt - interest
                bal -= prin
                out += inst(i, prin + interest, prin, interest)
            }
        }
    }
    if (fees > 0 && out.isNotEmpty()) {
        val f = out[0]; out[0] = f.copy(amount = f.amount + fees, interestPart = f.interestPart + fees)
    }
    // Coverage: lender-confirmed, or fully covered by Bitz-tracked contributions (compared in centavos).
    for (k in out.indices) {
        val i = out[k]
        val amt = i.amount.cents()
        val cr = (credited[i.index] ?: 0L).coerceIn(0, amt)
        val confirmed = i.index in paid
        out[k] = i.copy(confirmed = confirmed, credited = cr.pesos(), paid = confirmed || cr >= amt)
    }
    return out
}

fun Debt.totalCost(): Double = schedule().sumOf { it.amount }
/** Still owed on the lender's schedule (principal, interest and fees), after every contribution. */
fun Debt.remaining(): Double = schedule().sumOf { it.leftCents }.pesos()
/** Covered so far: lender-confirmed installments plus Bitz-tracked contributions. */
fun Debt.paidAmount(): Double = (totalCost().cents() - remaining().cents()).pesos()
fun Debt.nextDue(): Installment? = schedule().firstOrNull { !it.paid }
fun Debt.isCleared(): Boolean = schedule().all { it.paid }
/** Principal repaid so far (see [Installment.principalRepaid]). */
fun Debt.principalRepaid(): Double = schedule().sumOf { it.principalRepaid.cents() }.pesos()
/** Principal still outstanding. */
fun Debt.outstandingPrincipal(): Double = (principal.cents() - principalRepaid().cents()).coerceAtLeast(0).pesos()

/** Effective monthly cost-of-money, used to rank debts for the avalanche plan. */
fun Debt.effectiveMonthlyRatePct(): Double = when (rateType) {
    RateType.NONE -> 0.0
    // Add-on rate is charged on the ORIGINAL principal, so the true rate is roughly double.
    RateType.FLAT_MONTHLY -> ratePct * 2 * termMonths / (termMonths + 1.0)
    RateType.ANNUAL_AMORTIZED -> ratePct / 12.0
}

/** Approximate APR, shown so add-on rates can be compared honestly. */
fun Debt.approxApr(): Double = effectiveMonthlyRatePct() * 12

// ---------- bills ----------

fun Bill.next(): Bill = when (repeat) {
    Repeat.NONE -> copy(done = true)
    Repeat.WEEKLY -> copy(dueEpochDay = dueEpochDay + 7)
    Repeat.MONTHLY -> copy(dueEpochDay = addMonths(dueEpochDay, 1))
    Repeat.YEARLY -> copy(dueEpochDay = dueEpochDay.date().plusYears(1).toEpochDay())
}

// ---------- upcoming ----------

enum class DueKind { BILL, DEBT }

data class DueItem(
    val kind: DueKind,
    val refId: String,
    val title: String,
    val subtitle: String,
    val amount: Double,
    val epochDay: Long,
    val label: String = "",
    val installmentIndex: Int = -1,
)

fun AppData.upcoming(withinDays: Int = 30, includeOverdue: Boolean = true): List<DueItem> {
    val t = today(); val end = t + withinDays
    val list = ArrayList<DueItem>()
    for (b in bills) if (!b.done && b.dueEpochDay <= end && (includeOverdue || b.dueEpochDay >= t))
        list += DueItem(DueKind.BILL, b.id, b.name, b.repeat.label + " bill", b.amount, b.dueEpochDay, b.label)
    for (d in debts) {
        val sched = d.schedule()
        for (i in sched) if (!i.paid && i.dueEpochDay <= end && (includeOverdue || i.dueEpochDay >= t))
            list += DueItem(
                DueKind.DEBT, d.id, d.name,
                "Installment ${i.index + 1} of ${sched.size}" + if (i.credited > 0) " · rest of it" else "", i.left, i.dueEpochDay, d.label, i.index,
            )
    }
    return list.sortedBy { it.epochDay }
}

/** The money in the jar: what you actually have. */
fun AppData.cashOnHand(): Double = jar.balance
fun AppData.totalDebt(): Double = debts.sumOf { it.remaining() }

/** Categories that move money rather than spend it. */
val notSpending = setOf("Savings", "Loan payment")

/**
 * Everyday spending: money out that wasn't a planned payment. Loan and bill payments are left
 * out so they aren't counted twice (once in the spending average, again as an upcoming due).
 * Entries from before 1.4 have no link, so a bill payment is recognised by its bill's name.
 */
fun AppData.isEveryday(t: Txn): Boolean = t.type == TxnType.OUT && t.category !in notSpending && t.ref == null &&
    bills.none { it.name == t.note && it.category == t.category }

/**
 * Days since spending was last recorded (or "nothing spent today" was checked in).
 * 0 = today. Null when nothing has ever been recorded.
 */
fun AppData.recordingGap(now: Long = today()): Int? {
    val last = (txns.filter { it.type == TxnType.OUT && it.ref == null && it.epochDay <= now }.map { it.epochDay } +
        settings.checkIns.filter { it <= now }).maxOrNull() ?: return null
    return (now - last).toInt()
}

fun AppData.spentThisMonth(category: String? = null): Double {
    val s = monthStart(); val e = monthEnd()
    val reversed = reversedTxnIds()
    return txns.filter { it.id !in reversed && it.type == TxnType.OUT && it.epochDay in s..e && (category == null || it.category == category) && (category != null || it.category !in notSpending) }
        .sumOf { it.amount }
}
fun AppData.earnedThisMonth(): Double {
    val s = monthStart(); val e = monthEnd()
    return txns.filter { it.isIncome && it.epochDay in s..e }.sumOf { it.amount }
}

// ---------- goals ----------

fun Goal.progress(): Float = if (target <= 0) 0f else min(1.0, saved / target).toFloat()
fun Goal.monthlyNeeded(): Double {
    val left = max(0.0, target - saved)
    val dl = deadlineEpochDay ?: return 0.0
    val months = max(1.0, ceil(ChronoUnit.DAYS.between(LocalDate.now(), dl.date()) / 30.4))
    return left / months
}

/** Goals that count toward progress: savings goals that aren't archived (set-asides are money held to spend). */
fun AppData.savingsGoals(): List<Goal> = goals.filter { !it.archived && !it.isSetAside }

/** The next weekly amount a goal is planned to get, and on which day. */
data class NextContribution(val goal: Goal, val amount: Double, val day: Long)

/**
 * Savings goals at a glance, straight from each goal's saved amount (moving money from the jar
 * into a goal is counted once, as the goal's saved amount; never again as spending or income).
 */
data class GoalSummary(
    val savedCents: Long,
    val targetCents: Long,
    val active: Int,
    val completed: Int,
    /** Up to every goal, in the order Home shows them. */
    val ordered: List<Goal>,
    val next: NextContribution?,
    /** Goal expected to finish first at its planned weekly amount (an estimate), and when. */
    val nearest: Pair<Goal, Long>?,
) {
    val saved: Double get() = savedCents.pesos()
    val target: Double get() = targetCents.pesos()
    val progress: Float get() = if (targetCents <= 0) 0f else (savedCents.toDouble() / targetCents).toFloat().coerceIn(0f, 1f)
}

fun AppData.goalSummary(now: Long = today()): GoalSummary {
    val list = savingsGoals()
    // Saved past the target doesn't count twice toward the total.
    val saved = list.sumOf { minOf(it.saved.cents(), it.target.cents()).coerceAtLeast(0) }
    val weekly = weeklyPlan(now).lines.filter { it.kind == PlanLine.Kind.GOAL }.associate { it.refId to it.weekly }
    val open = list.filter { it.saved < it.target }
    val ws = weekStartOf(now)
    val next = open.mapNotNull { g ->
        val w = weekly[g.id]?.takeIf { it > 0.005 } ?: return@mapNotNull null
        val left = w - g.savedThisWeek(now)
        val thisWeek = ws + goalPayDay(g) - 1
        // This week's amount not in yet: it's due on the pay day (today if that has passed). Otherwise next week's.
        if (left > 0.005) NextContribution(g, minOf(left, g.target - g.saved), maxOf(thisWeek, now))
        else NextContribution(g, minOf(w, g.target - g.saved), thisWeek + 7)
    }.minWithOrNull(compareBy<NextContribution> { it.day }.thenByDescending { it.amount })
    val nearest = open.mapNotNull { g ->
        val w = weekly[g.id]?.takeIf { it > 0.005 } ?: return@mapNotNull null
        g to now + 7L * ceil((g.target - g.saved) / w).toLong()
    }.minByOrNull { it.second }
    // In progress first (soonest deadline, then furthest along), finished ones last.
    val ordered = list.sortedWith(
        compareBy<Goal> { it.saved >= it.target }
            .thenBy { it.deadlineEpochDay ?: Long.MAX_VALUE }
            .thenByDescending { it.progress() },
    )
    return GoalSummary(saved, list.sumOf { it.target.cents() }, open.size, list.size - open.size, ordered, next, nearest)
}

// ---------- motivation ----------

/** Monday-based week number. */
private fun week(epochDay: Long) = Math.floorDiv(epochDay + 3, 7L)

/** Consecutive weeks (this week or last, going back) with at least one deposit into any goal. */
fun AppData.savingStreakWeeks(): Int {
    val weeks = goals.flatMap { g -> g.history.filter { it.amount > 0 }.map { week(it.epochDay) } }.toSet()
    var w = week(today())
    if (w !in weeks) w -= 1
    var n = 0
    while (w in weeks) { n++; w-- }
    return n
}

val milestones = listOf(0.25, 0.5, 0.75, 1.0)
fun Goal.milestonesReached(): Int = milestones.count { target > 0 && saved / target >= it - 1e-9 }

/** Message for a milestone crossed by moving from [before] to [after] saved, or null. */
fun Goal.milestoneMessage(before: Double, after: Double): String? {
    val m = milestones.lastOrNull { target > 0 && before / target < it && after / target >= it - 1e-9 } ?: return null
    return when (m) {
        0.25 -> "A quarter of the way to $name. Keep going!"
        0.5 -> "Halfway to $name! Kaya mo 'yan."
        0.75 -> "75% — $name is almost yours."
        else -> "Goal reached: $name! You did it, bit by bit."
    }
}

enum class Pace { DONE, AHEAD, ON_TRACK, BEHIND, NO_DEADLINE }

data class GoalPace(val pace: Pace, val gap: Double)

fun Goal.pace(): GoalPace {
    if (saved >= target) return GoalPace(Pace.DONE, 0.0)
    val dl = deadlineEpochDay ?: return GoalPace(Pace.NO_DEADLINE, 0.0)
    val total = (dl - createdEpochDay).coerceAtLeast(1)
    val elapsed = (today() - createdEpochDay).coerceIn(0, total)
    val expected = target * elapsed / total
    return when {
        saved >= expected + target * 0.05 -> GoalPace(Pace.AHEAD, saved - expected)
        saved >= expected - 1 -> GoalPace(Pace.ON_TRACK, 0.0)
        else -> GoalPace(Pace.BEHIND, expected - saved)
    }
}

private val lines = listOf(
    "Every ₱20 counts. Bit by bit.",
    "Kaya mo 'yan — konti-konti lang.",
    "Pay yourself first, then spend what's left.",
    "Small, steady deposits beat big, rare ones.",
    "Ipon today, peace of mind tomorrow.",
    "Skip one milk tea, feed one goal.",
    "Future you says thank you.",
)
fun dailyMotivation(): String = lines[(today() % lines.size).toInt()]

data class GoalTemplate(val name: String, val target: Double, val months: Int?, val blurb: String)

val goalTemplates = listOf(
    GoalTemplate("Emergency fund", 30000.0, 10, "3 months of basic expenses"),
    GoalTemplate("52-week challenge", 68900.0, 12, "Save ₱50 more each week: ₱50, ₱100… ₱2,600"),
    GoalTemplate("₱100 a day", 3000.0, 1, "30 days of ₱100 — a quick win"),
    GoalTemplate("Travel fund", 15000.0, 6, "Boracay, Siargao, Japan…"),
    GoalTemplate("New phone", 25000.0, 8, "Cash instead of installments"),
)

// ---------- payoff planner ----------

enum class Strategy(val label: String, val blurb: String) {
    AVALANCHE("Highest interest first", "Extra money pays ahead on the most expensive loan. Can save the most, if your lender lowers interest for early payment."),
    SNOWBALL("Smallest first", "Extra money clears the smallest loan first. Fewer loans to juggle, sooner."),
}
