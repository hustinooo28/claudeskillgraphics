package app.bitz.data

import kotlinx.serialization.Serializable
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/** The loan payment plan you chose: a steady amount every week, and which loan gets any extra. */
@Serializable
data class PayPlan(
    val weekly: Double,
    val strategy: Strategy = Strategy.AVALANCHE,
    /** "Done by" you asked for, if any. */
    val targetEpochDay: Long? = null,
)

/** One unpaid installment. */
data class OpenDue(val debtId: String, val name: String, val index: Int, val amount: Double, val day: Long, val rate: Double)

data class PayWeek(
    val week: Int,
    val start: Long,
    val setAside: Double,
    /** Installments paid this week; `early` = paid ahead of its due date. */
    val payments: List<Pair<OpenDue, Boolean>>,
    /** Money waiting in the loan fund at the end of the week. */
    val fund: Double,
    /** Installments that fell due this week and couldn't be paid on time. */
    val late: List<OpenDue>,
)

data class PaySim(
    val weekly: Double,
    val weeks: List<PayWeek>,
    /** Day the last installment gets paid, or null if the plan never finishes. */
    val doneDay: Long?,
    val lateCount: Int,
    val total: Double,
    /** Day each loan is fully paid. */
    val debtDone: Map<String, Long>,
)

/**
 * What Bitz knows about your week, used to keep the plan from choking you.
 *
 * - [income]: from your profile.
 * - [living]: kept for daily needs (your profile's needs share, or your recent spending if higher).
 * - [bills]: this week's share of upcoming bills.
 * - [cap]: the most that can go to loans and still leave [living], [bills] and a small safety saving.
 */
data class Room(val income: Double, val living: Double, val bills: Double, val safety: Double) {
    val cap: Double get() = max(0.0, income - living - bills - safety)
}

data class PayAdvice(
    val weekly: Double,
    val sim: PaySim,
    val minimum: Double,
    val room: Room?,
    val fits: Boolean,
    val text: String,
)

fun AppData.openDues(): List<OpenDue> = debts.filter { !it.isCleared() }.flatMap { d ->
    val rate = d.effectiveMonthlyRatePct()
    d.schedule().filter { !it.paid }.map { OpenDue(d.id, d.name, it.index, it.amount, it.dueEpochDay, rate) }
}.sortedBy { it.day }

/** Money set aside every week from today (week 0) that is in hand by [day]. */
private fun weeksBy(day: Long, from: Long): Int = max(1, floor((day - from) / 7.0).toInt() + 1)

/**
 * The smallest steady weekly amount that pays every installment on or before its due date
 * (and, with [target], finishes everything by then). Overdue installments count as due now.
 */
fun minimumWeekly(dues: List<OpenDue>, now: Long, target: Long? = null): Double {
    var w = 0.0; var cum = 0.0
    for (d in dues.sortedBy { it.day }) { cum += d.amount; w = max(w, cum / weeksBy(d.day, now)) }
    if (target != null && dues.isNotEmpty()) w = max(w, dues.sumOf { it.amount } / weeksBy(target, now))
    return w
}

/**
 * Week by week: [weekly] goes into a loan fund every week. Installments are paid when they fall
 * due. Whatever the fund holds beyond what future dues need gets used to pay the next
 * installments of the [strategy]'s priority loan early.
 */
fun simulatePayPlan(dues: List<OpenDue>, weekly: Double, strategy: Strategy, now: Long, maxWeeks: Int = 520): PaySim {
    val left = dues.sortedBy { it.day }.toMutableList()
    val weeks = ArrayList<PayWeek>()
    val debtDone = HashMap<String, Long>()
    var fund = 0.0
    var lateCount = 0
    val lateSeen = HashSet<Pair<String, Int>>()
    var doneDay: Long? = null
    fun noteDone(d: OpenDue, day: Long) { if (left.none { it.debtId == d.debtId }) debtDone[d.debtId] = day }

    /** Fund needed now so that, with [weekly] from next week on, every remaining due is paid on time. */
    fun reserve(nextWeek: Long): Double {
        var cum = 0.0; var r = 0.0
        for (d in left) { cum += d.amount; r = max(r, cum - weekly * (weeksBy(d.day, nextWeek) - if (d.day < nextWeek) 1 else 0)) }
        return r
    }

    for (k in 0 until maxWeeks) {
        if (left.isEmpty()) break
        val start = now + 7L * k; val end = start + 6
        fund += weekly
        val paid = ArrayList<Pair<OpenDue, Boolean>>()
        val late = ArrayList<OpenDue>()
        // 1. What's due (or overdue), oldest first.
        for (d in left.filter { it.day <= end }.sortedBy { it.day }) {
            if (fund + 0.005 >= d.amount) {
                fund -= d.amount; left.remove(d); paid += d to false; noteDone(d, min(max(d.day, start), end))
            } else {
                late += d
                if (lateSeen.add(d.debtId to d.index)) lateCount++
            }
        }
        // 2. Extra: pay ahead on the priority loan, whole installments only, never touching what future dues need.
        if (late.isEmpty()) while (left.isNotEmpty()) {
            val target = priority(left, strategy) ?: break
            val next = left.filter { it.debtId == target }.minByOrNull { it.day } ?: break
            left.remove(next)
            if (fund - next.amount + 0.005 >= reserve(end + 1)) {
                fund -= next.amount; paid += next to true; noteDone(next, end)
            } else { left.add(next); left.sortBy { it.day }; break }
        }
        weeks += PayWeek(k, start, weekly, paid, fund, late)
        if (left.isEmpty()) doneDay = paid.maxOfOrNull { if (it.second) end else min(max(it.first.day, start), end) } ?: end
        if (weekly <= 0.0 && k > 0 && left.all { it.day < start }) break
    }
    return PaySim(weekly, weeks, doneDay, lateCount, dues.sumOf { it.amount }, debtDone)
}

private fun priority(left: List<OpenDue>, s: Strategy): String? {
    val byDebt = left.groupBy { it.debtId }
    return when (s) {
        Strategy.AVALANCHE -> byDebt.maxWithOrNull(compareBy<Map.Entry<String, List<OpenDue>>> { it.value.first().rate }
            .thenByDescending { e -> e.value.sumOf { it.amount } })?.key
        Strategy.SNOWBALL -> byDebt.minByOrNull { e -> e.value.sumOf { it.amount } }?.key
    }
}

/** How much room the week has for loans, or null without income. */
fun AppData.loanRoom(now: Long = today()): Room? {
    val p = profile ?: return null
    val income = p.weeklyIncome().takeIf { it > 0 } ?: return null
    val needs = income * p.kind.needsPct
    val spent = recentWeeklySpending(now)
    // Keep at least your needs share, or 80 % of what you've actually been spending if that's more (cutting deeper rarely lasts).
    val living = max(needs, (spent ?: 0.0) * 0.8).coerceAtMost(income)
    val bills = bills.filter { !it.done }.sumOf { b ->
        if (b.dueEpochDay < now) b.amount else b.amount / max(1.0, ceil((b.dueEpochDay - now) / 7.0))
    }
    return Room(income, living, bills, income * 0.05)
}

private fun nice(v: Double): Double = when {
    v <= 0 -> 0.0
    v < 500 -> ceil(v / 10) * 10
    v < 5000 -> ceil(v / 50) * 50
    else -> ceil(v / 100) * 100
}

/** Three sensible weekly amounts: the gentlest that never misses a due date, the fastest that still leaves room to live, and the middle. */
data class PayPresets(val gentle: Double, val balanced: Double, val fastest: Double)

fun AppData.payPresets(now: Long = today()): PayPresets {
    val dues = openDues()
    val min = nice(minimumWeekly(dues, now))
    val cap = loanRoom(now)?.cap?.let { floor(it / 10) * 10 } ?: (min * 2)
    val fast = max(min, cap)
    return PayPresets(min, nice((min + fast) / 2).coerceIn(min, fast), fast)
}

/**
 * Bitzy's optimizer: the steadiest weekly amount that clears your loans by [target] (or, with no
 * target, as fast as is comfortable) without missing a due date and without eating into
 * what you need to live on. If the target can't be met comfortably, it says so and gives the
 * earliest date that is.
 */
fun AppData.optimizePayPlan(target: Long?, strategy: Strategy = Strategy.AVALANCHE, now: Long = today()): PayAdvice? {
    val dues = openDues()
    if (dues.isEmpty()) return null
    val m = { v: Double -> money(v, "₱", false) }
    val room = loanRoom(now)
    val min = nice(minimumWeekly(dues, now))
    val scheduledEnd = dues.maxOf { it.day }

    if (room == null) {
        val w = if (target != null) nice(minimumWeekly(dues, now, target)) else min
        val sim = simulatePayPlan(dues, w, strategy, now)
        return PayAdvice(w, sim, min, null, true,
            "Setting aside ${m(w)} a week pays every installment on time" +
                (sim.doneDay?.let { ", all done by ${it.pretty()}" } ?: "") +
                ". Add your income and I can check it leaves you enough to live on.")
    }
    val cap = floor(room.cap / 10) * 10
    val left = { w: Double -> room.income - room.bills - w }

    if (cap + 0.5 < min) {
        val sim = simulatePayPlan(dues, min, strategy, now)
        return PayAdvice(min, sim, min, room, false,
            "Heads up: just keeping up with your installments takes ${m(min)} a week, but after daily needs and bills you have about ${m(room.cap)}. " +
                "Pausing flexible goals helps. If it's still short, ask your lender early about restructuring: it's easier before a payment is missed.")
    }

    val want = if (target != null) nice(minimumWeekly(dues, now, target)) else null
    return when {
        want != null && want <= cap -> {
            val sim = simulatePayPlan(dues, want, strategy, now)
            PayAdvice(want, sim, min, room, true,
                "${m(want)} a week clears everything by ${(sim.doneDay ?: target!!).pretty()} without missing a due date. " +
                    "You'd still have about ${m(left(want))} a week for food, transport and the rest.")
        }
        want != null -> {
            val sim = simulatePayPlan(dues, cap, strategy, now)
            val weeksLater = sim.doneDay?.let { ((it - target!!) / 7).coerceAtLeast(1) }
            PayAdvice(cap, sim, min, room, true,
                "Finishing by ${target!!.pretty()} needs ${m(want)} a week, which would leave only ${m(left(want).coerceAtLeast(0.0))} to live on. " +
                    "${m(cap)} a week is the most that still keeps ${m(room.living)} for daily needs" +
                    (sim.doneDay?.let { ": you'd be done by ${it.pretty()}" + (weeksLater?.let { w -> ", about $w week${if (w == 1L) "" else "s"} later" } ?: "") } ?: "") + ".")
        }
        else -> {
            // No date: the middle road. Faster than the schedule, but with breathing room.
            val w = nice((min + cap) / 2).coerceIn(min, cap)
            val sim = simulatePayPlan(dues, w, strategy, now)
            val saved = sim.doneDay?.let { ((scheduledEnd - it) / 7).coerceAtLeast(0) } ?: 0
            PayAdvice(w, sim, min, room, true,
                "${m(w)} a week is a comfortable middle: every due date is covered" +
                    (sim.doneDay?.let { ", you're done by ${it.pretty()}" } ?: "") +
                    (if (saved > 0) " ($saved weeks ahead of schedule)" else "") +
                    ", and about ${m(left(w))} a week stays free for daily life.")
        }
    }
}

/** The active plan, simulated from today. */
fun AppData.activePaySim(now: Long = today()): PaySim? {
    val p = payPlan ?: return null
    val dues = openDues().takeIf { it.isNotEmpty() } ?: return null
    return simulatePayPlan(dues, p.weekly, p.strategy, now)
}
