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

fun money(v: Double, cur: String = "₱", decimals: Boolean = true): String {
    val s = if (decimals) moneyFmt.format(abs(v)) else moneyFmtShort.format(abs(v))
    return (if (v < 0) "−" else "") + cur + s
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

fun addMonths(epochDay: Long, months: Int): Long = epochDay.date().plusMonths(months.toLong()).toEpochDay()

fun monthStart(epochDay: Long = today()): Long = epochDay.date().withDayOfMonth(1).toEpochDay()
fun monthEnd(epochDay: Long = today()): Long = epochDay.date().withDayOfMonth(1).plusMonths(1).minusDays(1).toEpochDay()

// ---------- debts ----------

data class Installment(
    val index: Int,
    val dueEpochDay: Long,
    val amount: Double,
    val principalPart: Double,
    val interestPart: Double,
    val paid: Boolean,
)

fun Debt.schedule(): List<Installment> {
    val n = max(1, termMonths)
    val out = ArrayList<Installment>(n)
    when (rateType) {
        RateType.NONE -> {
            val each = principal / n
            for (i in 0 until n) out += Installment(i, addMonths(firstDueEpochDay, i), each, each, 0.0, i in paid)
        }
        RateType.FLAT_MONTHLY -> {
            val p = principal / n
            val interest = principal * ratePct / 100.0
            for (i in 0 until n) out += Installment(i, addMonths(firstDueEpochDay, i), p + interest, p, interest, i in paid)
        }
        RateType.ANNUAL_AMORTIZED -> {
            val r = ratePct / 100.0 / 12.0
            val pmt = if (r == 0.0) principal / n else principal * r / (1 - (1 + r).pow(-n))
            var bal = principal
            for (i in 0 until n) {
                val interest = bal * r
                val prin = if (i == n - 1) bal else pmt - interest
                bal -= prin
                out += Installment(i, addMonths(firstDueEpochDay, i), prin + interest, prin, interest, i in paid)
            }
        }
    }
    if (fees > 0 && out.isNotEmpty()) {
        val f = out[0]; out[0] = f.copy(amount = f.amount + fees, interestPart = f.interestPart + fees)
    }
    return out
}

fun Debt.totalCost(): Double = schedule().sumOf { it.amount }
fun Debt.remaining(): Double = schedule().filter { !it.paid }.sumOf { it.amount }
fun Debt.paidAmount(): Double = schedule().filter { it.paid }.sumOf { it.amount }
fun Debt.nextDue(): Installment? = schedule().firstOrNull { !it.paid }
fun Debt.isCleared(): Boolean = paid.size >= max(1, termMonths)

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

enum class DueKind { BILL, DEBT, ORDER }

data class DueItem(
    val kind: DueKind,
    val refId: String,
    val title: String,
    val subtitle: String,
    val amount: Double,
    val epochDay: Long,
    val source: String?,
    val installmentIndex: Int = -1,
)

fun AppData.upcoming(withinDays: Int = 30, includeOverdue: Boolean = true): List<DueItem> {
    val t = today(); val end = t + withinDays
    val list = ArrayList<DueItem>()
    for (b in bills) if (!b.done && b.dueEpochDay <= end && (includeOverdue || b.dueEpochDay >= t))
        list += DueItem(DueKind.BILL, b.id, b.name, b.repeat.label + " bill", b.amount, b.dueEpochDay, b.source)
    for (d in debts) {
        val sched = d.schedule()
        for (i in sched) if (!i.paid && i.dueEpochDay <= end && (includeOverdue || i.dueEpochDay >= t))
            list += DueItem(
                DueKind.DEBT, d.id, d.name,
                "Installment ${i.index + 1} of ${sched.size}", i.amount, i.dueEpochDay, d.source, i.index,
            )
    }
    for (o in orders) if (o.status != OrderStatus.DELIVERED && o.pay == OrderPay.COD)
        list += DueItem(DueKind.ORDER, o.id, o.item, "Cash on delivery", o.amount, o.etaEpochDay ?: t, o.source)
    return list.sortedBy { it.epochDay }
}

fun AppData.cashOnHand(): Double = accounts.filter { it.kind != AccountKind.CREDIT }.sumOf { it.balance }
fun AppData.totalDebt(): Double = debts.sumOf { it.remaining() }

fun AppData.spentThisMonth(category: String? = null): Double {
    val s = monthStart(); val e = monthEnd()
    return txns.filter { it.type == TxnType.OUT && it.epochDay in s..e && (category == null || it.category == category) }
        .sumOf { it.amount }
}
fun AppData.earnedThisMonth(): Double {
    val s = monthStart(); val e = monthEnd()
    return txns.filter { it.type == TxnType.IN && it.epochDay in s..e }.sumOf { it.amount }
}

/** Money free to spend until month end after setting aside dues, COD orders and goal targets. */
fun AppData.safeToSpend(): Double {
    val dueThisMonth = upcoming(withinDays = (monthEnd() - today()).toInt()).sumOf { it.amount }
    val goalsThisMonth = goals.sumOf { it.monthlyNeeded() }
    return cashOnHand() - dueThisMonth - goalsThisMonth
}

// ---------- goals ----------

fun Goal.progress(): Float = if (target <= 0) 0f else min(1.0, saved / target).toFloat()
fun Goal.monthlyNeeded(): Double {
    val left = max(0.0, target - saved)
    val dl = deadlineEpochDay ?: return 0.0
    val months = max(1.0, ceil(ChronoUnit.DAYS.between(LocalDate.now(), dl.date()) / 30.4))
    return left / months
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
    AVALANCHE("Avalanche", "Extra money goes to the most expensive debt first. Saves the most interest."),
    SNOWBALL("Snowball", "Extra money goes to the smallest balance first. Quick wins keep you motivated."),
}

data class PlanDebt(val id: String, val name: String, val payoffMonth: Int, val interest: Double)
data class PlanMonth(val month: Int, val payments: Map<String, Double>, val totalLeft: Double)

data class PayoffPlan(
    val strategy: Strategy,
    val monthly: Double,
    val minimumNeeded: Double,
    val months: Int,
    val totalInterest: Double,
    val order: List<PlanDebt>,
    val timeline: List<PlanMonth>,
    val feasible: Boolean,
)

/**
 * Simulates paying all open debts with a fixed monthly amount. Every debt gets its regular
 * installment; whatever is left over goes to the strategy's target debt (and rolls over
 * when a debt is cleared).
 */
fun planPayoff(debts: List<Debt>, monthly: Double, strategy: Strategy): PayoffPlan {
    data class S(val d: Debt, var bal: Double, val min: Double, val r: Double, var interest: Double = 0.0, var done: Int = -1)

    val open = debts.filter { !it.isCleared() }.map { d ->
        val sched = d.schedule().filter { !it.paid }
        val bal = when (d.rateType) {
            RateType.ANNUAL_AMORTIZED -> sched.sumOf { it.principalPart }
            else -> sched.sumOf { it.amount } // add-on interest is already baked into the amount owed
        }
        val r = if (d.rateType == RateType.ANNUAL_AMORTIZED) d.ratePct / 100 / 12 else 0.0
        S(d, bal, sched.firstOrNull()?.amount ?: bal, r)
    }
    val minimumNeeded = open.sumOf { it.min }
    val feasible = monthly + 0.005 >= minimumNeeded
    val timeline = ArrayList<PlanMonth>()
    var month = 0
    while (open.any { it.bal > 0.005 } && month < 600) {
        month++
        open.forEach { s -> if (s.bal > 0) { val i = s.bal * s.r; s.interest += i; s.bal += i } }
        var budget = max(monthly, 0.0)
        val pay = LinkedHashMap<String, Double>()
        for (s in open) if (s.bal > 0.005) {
            val p = min(min(s.min, s.bal), budget)
            s.bal -= p; budget -= p; pay[s.d.id] = (pay[s.d.id] ?: 0.0) + p
        }
        val targets = open.filter { it.bal > 0.005 }.let { l ->
            when (strategy) {
                Strategy.AVALANCHE -> l.sortedWith(compareByDescending<S> { it.d.effectiveMonthlyRatePct() }.thenBy { it.bal })
                Strategy.SNOWBALL -> l.sortedBy { it.bal }
            }
        }
        for (s in targets) {
            if (budget <= 0.005) break
            val p = min(budget, s.bal); s.bal -= p; budget -= p; pay[s.d.id] = (pay[s.d.id] ?: 0.0) + p
        }
        open.forEach { if (it.bal <= 0.005 && it.done < 0) it.done = month }
        timeline += PlanMonth(month, pay, open.sumOf { max(0.0, it.bal) })
        if (pay.values.sum() <= 0.005) break
    }
    val addOnInterest = open.sumOf { s ->
        s.d.schedule().filter { !it.paid }.sumOf { it.interestPart }.takeIf { s.d.rateType != RateType.ANNUAL_AMORTIZED } ?: 0.0
    }
    return PayoffPlan(
        strategy, monthly, minimumNeeded, month,
        open.sumOf { it.interest } + addOnInterest,
        open.sortedBy { if (it.done < 0) Int.MAX_VALUE else it.done }
            .map { PlanDebt(it.d.id, it.d.name, it.done, it.interest) },
        timeline, feasible && open.all { it.done > 0 },
    )
}
