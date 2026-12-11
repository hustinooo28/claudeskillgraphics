package app.bitz.data

import java.time.DayOfWeek
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/*
 * Spending analysis and forecasting. Everything here reads the entries you logged; nothing is guessed
 * from outside data, and nothing leaves the phone. Where Bitz has to estimate (your next payday, your
 * usual daily spending), the result says so.
 */

private fun AppData.spending(from: Long, to: Long): List<Txn> =
    txns.filter { it.type == TxnType.OUT && it.epochDay in from..to && it.category !in notSpending }

// ---------- periods and budgets ----------

/** Days of the [p] period that contains [now]. Weeks start on Monday. */
fun periodRange(p: BudgetPeriod, now: Long): LongRange = when (p) {
    BudgetPeriod.DAY -> now..now
    BudgetPeriod.WEEK -> now.date().with(DayOfWeek.MONDAY).toEpochDay().let { it..it + 6 }
    BudgetPeriod.MONTH -> monthStart(now)..monthEnd(now)
}

private fun previousRange(p: BudgetPeriod, now: Long): LongRange = when (p) {
    BudgetPeriod.DAY -> (now - 1)..(now - 1)
    BudgetPeriod.WEEK -> periodRange(p, now).first.let { (it - 7)..(it - 1) }
    BudgetPeriod.MONTH -> periodRange(p, monthStart(now) - 1)
}

data class BudgetStatus(
    val budget: Budget,
    val spent: Double,
    /** Unused limit carried over from last period (rollover budgets only). */
    val carried: Double,
    val limit: Double,
    val daysLeft: Int,
) {
    val left: Double get() = limit - spent
    val used: Double get() = if (limit <= 0) 0.0 else spent / limit
    /** A fair amount per day for the rest of the period. */
    val perDayLeft: Double get() = max(0.0, left) / max(1, daysLeft)
}

fun AppData.budgetStatus(b: Budget, now: Long = today()): BudgetStatus {
    val r = periodRange(b.period, now)
    val spent = spending(r.first, now).filter { it.category == b.category }.sumOf { it.amount }
    val carried = if (b.rollover) {
        val pr = previousRange(b.period, now)
        // Only once the budget existed long enough to have a previous period worth counting.
        val before = spending(pr.first, pr.last).filter { it.category == b.category }.sumOf { it.amount }
        if (txns.any { it.epochDay <= pr.last }) max(0.0, b.limit - before).coerceAtMost(b.limit) else 0.0
    } else 0.0
    return BudgetStatus(b, spent, carried, b.limit + carried, (r.last - now + 1).toInt())
}

// ---------- comparisons ----------

data class CategoryChange(val category: String, val now: Double, val before: Double) {
    val diff: Double get() = now - before
}

/** Spending in two equal windows, e.g. this month so far vs the same days last month. */
data class Comparison(val label: String, val current: Double, val previous: Double, val byCategory: List<CategoryChange>) {
    /** +0.25 = 25 % more than before. Null when there's nothing to compare with. */
    val change: Double? get() = if (previous < 1) null else (current - previous) / previous
}

/** Money out in [from]..[to]: everyday spending, plus loan payments when [loans] (reversed ones don't count). */
private fun AppData.outflow(from: Long, to: Long, loans: Boolean): List<Txn> {
    if (!loans) return spending(from, to)
    val reversed = reversedTxnIds()
    return txns.filter {
        it.type == TxnType.OUT && it.epochDay in from..to && it.reversalOf == null &&
            (it.category !in notSpending || it.category == LOAN_PAYMENT && it.id !in reversed)
    }
}

private fun AppData.compare(label: String, cur: LongRange, prev: LongRange, loans: Boolean = false): Comparison {
    val a = outflow(cur.first, cur.last, loans); val b = outflow(prev.first, prev.last, loans)
    val cats = (a.map { it.category } + b.map { it.category }).distinct().map { c ->
        CategoryChange(c, a.filter { it.category == c }.sumOf { it.amount }, b.filter { it.category == c }.sumOf { it.amount })
    }.sortedByDescending { abs(it.diff) }
    return Comparison(label, a.sumOf { it.amount }, b.sumOf { it.amount }, cats)
}

/** This month so far vs the same number of days of last month (fair even early in the month). */
fun AppData.compareMonths(now: Long = today(), withLoans: Boolean = false): Comparison {
    val s = monthStart(now); val day = (now - s).toInt()
    val ps = monthStart(s - 1); val pe = min(ps + day, s - 1)
    return compare("vs the same days last month", s..now, ps..pe, withLoans)
}

/** This week so far vs last week up to the same weekday. */
fun AppData.compareWeeks(now: Long = today(), withLoans: Boolean = false): Comparison {
    val mon = periodRange(BudgetPeriod.WEEK, now).first
    return compare("vs the same days last week", mon..now, (mon - 7)..(now - 7), withLoans)
}

const val LOAN_PAYMENT = "Loan payment"

/** The loan payments inside [Comparison.current] (0 when the comparison leaves loans out). */
val Comparison.loans: Double get() = byCategory.find { it.category == LOAN_PAYMENT }?.now ?: 0.0

/** What was spent on each thing so far this period, biggest first (only categories with spending). */
fun Comparison.biggest(): List<CategoryChange> = byCategory.filter { it.now > 0 }.sortedByDescending { it.now }

/** The top [n] categories, with everything else summed into one "Other" slice, for a share bar. */
fun Comparison.slices(n: Int = 4): List<Pair<String, Double>> {
    val all = biggest()
    if (all.size <= n + 1) return all.map { it.category to it.now }
    return all.take(n).map { it.category to it.now } + ("Other" to all.drop(n).sumOf { it.now })
}

// ---------- where the money went ----------

/** One part of where the period's money went. */
data class FlowSlice(val name: String, val amount: Double, val kind: Kind, val before: Double = 0.0) {
    enum class Kind { SPENT, SAVED, LOANS, KEPT }
}

/**
 * Where this week's (or month's) money went: each thing you spent on, what you saved to goals, what
 * you paid to loans, and, when what came in covers it all, what's still kept. Shares are of
 * [base]: the money recorded coming in when it covers everything that went out ([ofIncome]), or
 * else of everything that went out (so nothing is counted from income you haven't recorded).
 * Built from compare*() and summary(), so no figure is worked out twice. Sums in centavos.
 */
data class MoneyFlow(val slices: List<FlowSlice>, val base: Double, val ofIncome: Boolean) {
    fun share(s: FlowSlice): Double = if (base > 0) s.amount / base else 0.0
}

fun AppData.moneyFlow(month: Boolean, now: Long = today(), maxCategories: Int = 4): MoneyFlow {
    val cmp = if (month) compareMonths(now, withLoans = true) else compareWeeks(now, withLoans = true)
    val sum = summary(month, now)
    val cats = cmp.biggest().filter { it.category != LOAN_PAYMENT }
    val shown = if (cats.size <= maxCategories + 1) cats else cats.take(maxCategories)
    val other = cats.drop(shown.size)
    val slices = ArrayList<FlowSlice>()
    shown.forEach { slices += FlowSlice(it.category, it.now, FlowSlice.Kind.SPENT, it.before) }
    if (other.isNotEmpty()) slices += FlowSlice("Other", other.sumOf { it.now.cents() }.pesos(), FlowSlice.Kind.SPENT, other.sumOf { it.before.cents() }.pesos())
    val saved = max(0L, sum.saved.cents())
    if (saved > 0) slices += FlowSlice("Savings", saved.pesos(), FlowSlice.Kind.SAVED)
    val loans = cmp.loans.cents()
    if (loans > 0) slices += FlowSlice("Loans", loans.pesos(), FlowSlice.Kind.LOANS)
    val out = slices.sumOf { it.amount.cents() }
    val income = sum.income.cents()
    val ofIncome = income > 0 && income >= out
    if (ofIncome && income - out > 0) slices += FlowSlice("Left over", (income - out).pesos(), FlowSlice.Kind.KEPT)
    return MoneyFlow(slices, (if (ofIncome) income else out).pesos(), ofIncome)
}

/**
 * The same flow in at most four parts, one per kind, in a fixed order: spending (every category
 * together), savings, loans, and what's left. The chart colours follow the kind, never the size.
 * Sums in centavos.
 */
fun MoneyFlow.byKind(): List<FlowSlice> = FlowSlice.Kind.values().mapNotNull { k ->
    val c = slices.filter { it.kind == k }.sumOf { it.amount.cents() }
    if (c <= 0) null else FlowSlice(when (k) {
        FlowSlice.Kind.SPENT -> "Spending"; FlowSlice.Kind.SAVED -> "Savings"
        FlowSlice.Kind.LOANS -> "Loans"; FlowSlice.Kind.KEPT -> "Left over"
    }, c.pesos(), k)
}

// ---------- patterns ----------

/** Something that seems to repeat: the same thing, about the same amount, at a steady interval. */
data class RepeatingExpense(val name: String, val category: String, val amount: Double, val everyDays: Int, val times: Int, val next: Long) {
    val perMonth: Double get() = amount * 30.4 / everyDays
    val interval: String get() = when { everyDays <= 9 -> "weekly"; everyDays <= 18 -> "every 2 weeks"; everyDays <= 45 -> "monthly"; else -> "every ${everyDays / 30} months" }
}

/**
 * Entries with the same note, within 15 % of each other in amount, at least twice, at a steady interval
 * (weekly to every few months). Things already set up as bills are left out.
 */
fun AppData.repeatingExpenses(now: Long = today()): List<RepeatingExpense> {
    val billNames = bills.map { it.name.lowercase().trim() }.toSet()
    return spending(now - 200, now).filter { it.note.isNotBlank() }
        .groupBy { it.note.lowercase().trim() }
        .filterKeys { it !in billNames }
        .mapNotNull { (_, list) ->
            if (list.size < 2) return@mapNotNull null
            val sorted = list.sortedBy { it.epochDay }
            val avg = sorted.map { it.amount }.average()
            if (sorted.any { abs(it.amount - avg) > avg * 0.15 }) return@mapNotNull null
            val gaps = sorted.zipWithNext { a, b -> (b.epochDay - a.epochDay).toInt() }
            val gap = gaps.average()
            if (gap < 6 || gap > 100 || gaps.any { abs(it - gap) > max(3.0, gap * 0.25) }) return@mapNotNull null
            val last = sorted.last()
            RepeatingExpense(last.note, last.category, avg, gap.roundToInt(), sorted.size, last.epochDay + gap.roundToInt())
        }.sortedByDescending { it.perMonth }
}

/** A recent entry far above what you usually spend in that category. */
data class Unusual(val txn: Txn, val typical: Double) { val times: Double get() = txn.amount / typical }

fun AppData.unusualSpending(now: Long = today()): List<Unusual> {
    val history = spending(now - 120, now)
    return history.filter { it.epochDay >= now - 13 }.mapNotNull { t ->
        val same = history.filter { it.category == t.category && it.id != t.id }.map { it.amount }.sorted()
        if (same.size < 4) return@mapNotNull null
        val median = same[same.size / 2]
        if (t.amount >= 300 && t.amount >= median * 3) Unusual(t, median) else null
    }.sortedByDescending { it.times }
}

/** Plain-language habits from the last eight weeks. */
fun AppData.habits(now: Long = today()): List<String> {
    val recent = spending(now - 55, now)
    if (recent.size < 8) return emptyList()
    val out = ArrayList<String>()
    val total = recent.sumOf { it.amount }
    val m = { v: Double -> money(v, settings.currency, false) }
    // Busiest day of the week.
    val byDay = recent.groupBy { it.epochDay.date().dayOfWeek }.mapValues { (_, l) -> l.sumOf { it.amount } / 8.0 }
    val avgDay = total / 56.0
    byDay.maxByOrNull { it.value }?.takeIf { it.value >= avgDay * 1.6 }?.let { (d, v) ->
        out += "You spend the most on ${d.getDisplayName(TextStyle.FULL, Locale.ENGLISH)}s: about ${m(v)}, vs ${m(avgDay)} on a usual day."
    }
    // Biggest category.
    recent.groupBy { it.category }.mapValues { (_, l) -> l.sumOf { it.amount } }.maxByOrNull { it.value }?.let { (c, v) ->
        if (v / total >= 0.3) out += "$c is ${(v / total * 100).roundToInt()}% of your spending (${m(v / 8)} a week)."
    }
    // Lots of small spends.
    val small = recent.filter { it.amount < 150 }
    if (small.size >= 15 && small.sumOf { it.amount } >= total * 0.15)
        out += "Small buys under ₱150 add up: ${small.size} of them, ${m(small.sumOf { it.amount })} in 8 weeks."
    return out
}

/** What you usually spend on [category] in a week, from the last four weeks; null without enough history. */
fun AppData.recentCategorySpend(category: String, now: Long = today()): Double? {
    val first = txns.minOfOrNull { it.epochDay } ?: return null
    if (now - first < 6) return null
    val days = min(28L, now - first + 1)
    val total = spending(now - 27, now).filter { it.category == category }.sumOf { it.amount }
    return if (total <= 0) null else total / days * 7.0
}

/** Average daily spending over the last four weeks (or since the first entry). */
fun AppData.dailySpending(now: Long = today()): Double? = recentWeeklySpending(now)?.div(7.0)

// ---------- forecast ----------

/** When money is next expected in, worked out from your income sources and the entries you logged. */
data class NextIncome(val day: Long, val amount: Double, val label: String, val estimated: Boolean)

fun AppData.nextIncome(now: Long = today()): NextIncome? {
    val incomes = profile?.incomes?.filter { it.amount > 0 } ?: return null
    return incomes.map { nextIncomeOf(it, incomes, now) }.minByOrNull { it.day }
}

/** Every income expected after [from] up to and including [to], each source on its own days. */
fun AppData.incomesBetween(from: Long, to: Long): List<NextIncome> {
    val incomes = profile?.incomes?.filter { it.amount > 0 } ?: return emptyList()
    return incomes.flatMap { inc ->
        generateSequence(nextIncomeOf(inc, incomes, from)) { prev -> nextIncomeOf(inc, incomes, prev.day) }
            .takeWhile { it.day <= to }.take(62).toList()
    }.sortedBy { it.day }
}

/** When [inc] next comes in after [now]. */
private fun AppData.nextIncomeOf(inc: Income, incomes: List<Income>, now: Long): NextIncome {
    val logged = txns.filter { it.isIncome && it.epochDay <= now && (it.category == inc.label || incomes.size == 1) }.maxOfOrNull { it.epochDay }
    val day: Long = when (inc.freq) {
        // The next of the days you said your allowance comes.
        Freq.DAILY, Freq.SCHOOL_DAYS -> inc.allowanceDays().let { on -> (now + 1..now + 7).first { it.date().dayOfWeek.value in on } }
        Freq.SEMI_MONTHLY -> {
            val d = now.date()
            if (d.dayOfMonth < 15) d.withDayOfMonth(15).toEpochDay()
            else d.withDayOfMonth(min(30, d.lengthOfMonth())).toEpochDay().let { if (it > now) it else d.plusMonths(1).withDayOfMonth(15).toEpochDay() }
        }
        Freq.WEEKLY, Freq.BIWEEKLY -> {
            val step = if (inc.freq == Freq.WEEKLY) 7L else 14L
            var d = (logged ?: (now - 1)) + step
            while (d <= now) d += step
            d
        }
        Freq.MONTHLY, Freq.VARIES -> {
            if (logged != null) {
                var d = logged.date().plusMonths(1)
                while (d.toEpochDay() <= now) d = d.plusMonths(1)
                d.toEpochDay()
            } else now.date().withDayOfMonth(min(30, now.date().lengthOfMonth())).toEpochDay().let { if (it > now) it else monthEnd(it + 1) }
        }
    }
    return NextIncome(day, inc.amount, inc.label, estimated = logged == null || inc.freq == Freq.VARIES)
}

data class Forecast(
    val start: Double,
    val until: Long,
    /** What that day is: "payday", "your next allowance"… or null when no income is set up. */
    val untilWhat: String?,
    val dailySpend: Double,
    val dues: Double,
    val end: Double,
    val lowest: Double,
    val lowestDay: Long,
    /** Balance at the end of each day, for a chart. */
    val path: List<Pair<Long, Double>>,
    /** Income expected on the way, added in (only when the forecast looks past the next income). */
    val incoming: Double = 0.0,
    /** Less than a week of records: the daily spending is from only [basisDays] days, so it's an early guess. */
    val early: Boolean = false,
    val basisDays: Int = 28,
) {
    val runsShort: Boolean get() = lowest < 0
}

/**
 * Your jar from today until your next income: usual daily spending plus every bill and installment
 * that falls due on the way. With no income set up, it looks two weeks ahead.
 */
fun AppData.forecast(now: Long = today(), minDays: Int = 0): Forecast? {
    // A week or more of records: the usual. Less: what the days so far say, flagged as an early guess.
    val usual = dailySpending(now)
    val first = txns.minOfOrNull { it.epochDay }
    val basis = if (usual != null || first == null) 28 else (now - first + 1).toInt().coerceIn(1, 7)
    val daily = usual ?: earlyDailySpending(now) ?: return null
    val inc = nextIncome(now)
    val next = (inc?.day ?: (now + 14)).coerceAtMost(now + 31)
    // Looking further than the next income (for a chart worth reading when money comes in every day):
    // the incomes on the way are added on their days, and the forecast says so.
    val until = max(next, now + minDays)
    val incoming = if (until > next) incomesBetween(now, until) else emptyList()
    val dueList = upcoming((until - now).toInt()).filter { it.epochDay >= now }
    // Spending already logged today counts; the forecast starts from tomorrow.
    var bal = jar.balance
    var low = bal; var lowDay = now
    val path = ArrayList<Pair<Long, Double>>()
    path += now to bal
    for (d in (now + 1)..until) {
        bal -= daily
        bal -= dueList.filter { it.epochDay == d }.sumOf { it.amount }
        bal += incoming.filter { it.day == d }.sumOf { it.amount }
        path += d to bal
        if (bal < low) { low = bal; lowDay = d }
    }
    // Installments already overdue are owed now too.
    val overdue = upcoming(0).filter { it.epochDay < now }.sumOf { it.amount }
    if (overdue > 0) { low -= overdue; bal -= overdue }
    val what = if (incoming.isNotEmpty()) null
        else inc?.let { if (it.label.equals("Allowance", true)) "your next allowance" else if (it.label.equals("Salary", true)) "payday" else "your next ${it.label.lowercase()}" }
    return Forecast(jar.balance, until, what, daily, dueList.sumOf { it.amount } + overdue, bal, low, lowDay, path, incoming.sumOf { it.amount },
        early = usual == null, basisDays = basis)
}

/** Everyday spending per day over the days since your first record, for when there's less than a week of them. Null with no records. */
fun AppData.earlyDailySpending(now: Long = today()): Double? {
    val first = txns.minOfOrNull { it.epochDay } ?: return null
    val days = (now - first + 1).coerceAtLeast(1)
    return txns.filter { it.epochDay in first..now && isEveryday(it) }.sumOf { it.amount } / days
}

// ---------- summaries ----------

data class Summary(val label: String, val range: LongRange, val income: Double, val spent: Double, val saved: Double, val paid: Double) {
    val net: Double get() = income - spent - saved - paid
}

/** Money in and out for this week or this month: income, spending (bills included), saved to goals, paid to loans. */
fun AppData.summary(month: Boolean, now: Long = today()): Summary {
    val r = periodRange(if (month) BudgetPeriod.MONTH else BudgetPeriod.WEEK, now)
    // A reversed payment and its reversal cancel out, so neither counts.
    val reversed = reversedTxnIds()
    val inRange = txns.filter { it.epochDay in r.first..now && it.id !in reversed && it.reversalOf == null }
    return Summary(
        if (month) now.date().month.getDisplayName(TextStyle.FULL, Locale.ENGLISH) else "This week", r,
        income = inRange.filter { it.isIncome && it.category != "Savings" }.sumOf { it.amount },
        spent = inRange.filter { it.type == TxnType.OUT && it.category !in notSpending }.sumOf { it.amount },
        saved = goals.flatMap { it.history }.filter { it.epochDay in r.first..now }.sumOf { it.amount },
        paid = inRange.filter { it.type == TxnType.OUT && it.category == "Loan payment" }.sumOf { it.amount },
    )
}
