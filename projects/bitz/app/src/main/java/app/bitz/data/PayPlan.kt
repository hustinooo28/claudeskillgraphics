package app.bitz.data

import kotlinx.serialization.Serializable
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/**
 * The loan payment plan you chose: a steady amount (stored per week, shown per day or per payday
 * to match how you get paid), and which loan gets any extra.
 */
@Serializable
data class PayPlan(
    val weekly: Double,
    val strategy: Strategy = Strategy.AVALANCHE,
    /** "Done by" you asked for, if any. */
    val targetEpochDay: Long? = null,
    /** The plan also counted on money already in the jar for the first payments. */
    val useJar: Boolean = false,
    /** The weekday (1 = Monday … 7 = Sunday) the week's payment is made. Friday unless you choose another. */
    val payDay: Int = DEFAULT_PAY_DAY,
    /** The day this plan started (for the streak's pay-day grace). */
    val since: Long? = null,
)

const val DEFAULT_PAY_DAY = 5

val weekdayNames = listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday")
fun weekdayName(day: Int): String = weekdayNames[(day - 1).coerceIn(0, 6)]

/** The first pay day on or after [now] for a plan paid on [payDay]. */
fun firstPayDay(now: Long, payDay: Int): Long {
    val d = weekStartOf(now) + (payDay.coerceIn(1, 7) - 1)
    return if (d >= now) d else d + 7
}

/** How often the plan's amount is set aside, matched to how you get paid: ₱80 a day → "₱25 a day", not "₱175 a week". */
data class PayEvery(val perWeek: Double, val each: String, val every: String) {
    companion object {
        val DAY = PayEvery(7.0, "a day", "every day")
        val WORKDAY = PayEvery(5.0, "each school or work day", "each school or work day")
        val WEEK = PayEvery(1.0, "a week", "every week")
        val TWO_WEEKS = PayEvery(0.5, "every 2 weeks", "every 2 weeks")
        val PAYDAY = PayEvery(24.0 / 52.0, "each payday", "each payday (15th and 30th)")
        val MONTH = PayEvery(12.0 / 52.0, "a month", "every month")

        /** An allowance on the days you chose: every day, school days, or e.g. 3 days a week. */
        fun allowance(days: Set<Int>): PayEvery = when {
            days.size >= 7 -> DAY
            days == (1..5).toSet() -> WORKDAY
            else -> PayEvery(days.size.toDouble(), "each allowance day", "on your ${days.size} allowance days a week")
        }
    }

    fun of(weekly: Double): Double = Math.round(weekly / perWeek * 100) / 100.0
    fun weekly(each: Double): Double = each * perWeek

    /**
     * An amount per day or payday, given back as a weekly amount. Up: the exact amount, to the
     * centavo (a minimum is never raised to a rounder number). Down: a round amount that fits
     * (₱25, ₱150, ₱1,250), so a suggestion never asks for more than there's room for.
     */
    fun round(weekly: Double, up: Boolean): Double {
        val v = if (up) (weekly / perWeek).upToCentavo() else of(weekly)
        if (v <= 0) return 0.0
        if (up) return weekly(v)
        val step = when { v < 100 -> 5.0; v < 500 -> 10.0; v < 5000 -> 50.0; else -> 100.0 }
        return weekly(floor(v / step + 1e-9) * step)
    }
}

fun Freq.payEvery(): PayEvery = when (this) {
    Freq.DAILY -> PayEvery.DAY
    Freq.SCHOOL_DAYS -> PayEvery.WORKDAY
    Freq.WEEKLY -> PayEvery.WEEK
    Freq.BIWEEKLY -> PayEvery.TWO_WEEKS
    Freq.SEMI_MONTHLY -> PayEvery.PAYDAY
    Freq.MONTHLY, Freq.VARIES -> PayEvery.MONTH
}

/** This income's rhythm, counting the allowance days you chose. */
fun Income.payEvery(): PayEvery = allowanceDays().takeIf { it.isNotEmpty() }?.let { PayEvery.allowance(it) } ?: freq.payEvery()

/** Your main income's rhythm (the one that brings in the most), or weekly without income. */
fun AppData.payEvery(): PayEvery =
    profile?.mainIncome()?.payEvery() ?: PayEvery.WEEK

/**
 * Money in the jar that could go to loans right now: the jar minus bills due before your next
 * income and what daily needs take until then. Set-asides already left the jar, so they're safe.
 */
fun AppData.jarForLoans(now: Long = today()): Double {
    val next = nextIncome(now)?.day?.coerceIn(now + 1, now + 31) ?: (now + 7)
    val perDay = (loanRoom(now)?.living ?: recentWeeklySpending(now) ?: 0.0) / 7.0
    val billsSoon = bills.sumOf { b -> b.occurrencesUntil(next).size * b.amount }
    return max(0.0, jar.balance - billsSoon - perDay * (next - now))
}

/** The earliest installments (overdue first) that [budget] covers in full, in due-date order. */
fun payNowFrom(dues: List<OpenDue>, budget: Double): List<OpenDue> {
    var left = budget
    val out = ArrayList<OpenDue>()
    for (d in dues.sortedBy { it.day }) { if (d.amount > left + 0.005) break; left -= d.amount; out += d }
    return out
}

/** One installment that still needs money; [amount] is what's left of it. */
data class OpenDue(val debtId: String, val name: String, val index: Int, val amount: Double, val day: Long, val rate: Double) {
    val cents: Long get() = amount.cents()
}

/** Money credited to one installment in a simulated week. */
data class PayCredit(val due: OpenDue, val cents: Long, val completes: Boolean, val early: Boolean)

data class PayWeek(
    val week: Int,
    /** The pay day of this week. */
    val start: Long,
    /** Paid that day, straight to installments. */
    val paid: Double,
    val credits: List<PayCredit>,
    /** Installments due before the next payment that still aren't fully covered. */
    val late: List<OpenDue>,
) {
    /** Installments finished this week; `early` = finished before the week it's due. */
    val payments: List<Pair<OpenDue, Boolean>> get() = credits.filter { it.completes }.map { it.due to it.early }
}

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
    /** max(0, income − living − bills − buffer), worked out in centavos. Never negative. */
    val cap: Double get() = max(0L, income.cents() - living.cents() - bills.cents() - safety.cents()).pesos()
}

data class PayAdvice(
    val weekly: Double,
    val sim: PaySim,
    val minimum: Double,
    val room: Room?,
    /** Income alone can keep every remaining due date. False means: honest about it, never an impossible amount. */
    val fits: Boolean,
    val text: String,
    val every: PayEvery = PayEvery.WEEK,
    /** Paid from the jar right away (when the plan uses the jar). */
    val payNow: List<OpenDue> = emptyList(),
) {
    val each: Double get() = every.of(weekly)
    val payNowTotal: Double get() = payNow.sumOf { it.amount }
}

fun AppData.openDues(): List<OpenDue> = debts.filter { !it.isCleared() }.flatMap { d ->
    val rate = d.effectiveMonthlyRatePct()
    d.schedule().filter { !it.paid }.map { OpenDue(d.id, d.name, it.index, it.left, it.dueEpochDay, rate) }
}.sortedBy { it.day }

/** Payments made every week from [from] (that day is week 0) that are in hand by [day]. */
private fun weeksBy(day: Long, from: Long): Int = max(1, floor((day - from) / 7.0).toInt() + 1)

/**
 * The smallest steady weekly amount that pays every installment on or before its due date
 * (and, with [target], finishes everything by then), paying on [now] and every 7 days after.
 * Overdue installments count as due now.
 */
fun minimumWeekly(dues: List<OpenDue>, now: Long, target: Long? = null): Double {
    var w = 0.0; var cum = 0.0
    for (d in dues.sortedBy { it.day }) { cum += d.amount; w = max(w, cum / weeksBy(d.day, now)) }
    if (target != null && dues.isNotEmpty()) w = max(w, dues.sumOf { it.amount } / weeksBy(target, now))
    return w
}

/**
 * Week by week, as it really happens: on each pay day [weekly] leaves the jar and is credited
 * straight to installments (whatever falls due before the next pay day first, then the
 * [strategy]'s loan). Nothing is held back in between. [firstPay] is the first pay day;
 * [firstAmount] is what's left of this week's payment if part of it is already paid.
 */
fun simulatePayPlan(
    dues: List<OpenDue>, weekly: Double, strategy: Strategy, now: Long, maxWeeks: Int = 520,
    firstPay: Long = now, firstAmount: Double? = null,
): PaySim {
    if (dues.isEmpty()) return PaySim(weekly, emptyList(), now, 0, 0.0, emptyMap())
    val left = LinkedHashMap<Pair<String, Int>, OpenDue>()
    dues.sortedBy { it.day }.forEach { left[it.debtId to it.index] = it }
    val weeks = ArrayList<PayWeek>()
    val debtDone = HashMap<String, Long>()
    val lateSeen = HashSet<Pair<String, Int>>()
    var doneDay: Long? = null
    val weeklyCents = weekly.cents()
    for (k in 0 until maxWeeks) {
        if (left.isEmpty()) break
        val pay = firstPay + 7L * k
        val next = pay + 7
        val amount = if (k == 0 && firstAmount != null) firstAmount.cents() else weeklyCents
        val parts = fill(payOrder(left.values.toList(), strategy, next - 1), amount)
        val credits = ArrayList<PayCredit>()
        for ((d, c) in parts) {
            val key = d.debtId to d.index
            val rest = d.cents - c
            if (rest <= 0) left.remove(key) else left[key] = d.copy(amount = rest.pesos())
            credits += PayCredit(d, c, rest <= 0, rest <= 0 && d.day >= next)
            if (rest <= 0 && left.keys.none { it.first == d.debtId }) debtDone[d.debtId] = pay
        }
        val late = left.values.filter { it.day < next }
        late.forEach { lateSeen.add(it.debtId to it.index) }
        weeks += PayWeek(k, pay, parts.sumOf { it.second }.pesos(), credits, late)
        if (left.isEmpty()) doneDay = pay
        if (amount <= 0 && k > 0 && left.values.all { it.day < pay }) break
    }
    return PaySim(weekly, weeks, doneDay, lateSeen.size, dues.sumOf { it.amount }, debtDone)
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
    return Room(income, living, bills, income * settings.bufferPct.coerceIn(0.0, 0.5))
}

private fun nice(v: Double): Double = when {
    v <= 0 -> 0.0
    v < 500 -> ceil(v / 10) * 10
    v < 5000 -> ceil(v / 50) * 50
    else -> ceil(v / 100) * 100
}

/** Three sensible amounts: the gentlest that never misses a due date, the fastest that still leaves room to live, and the middle. Weekly, rounded per day or payday. */
data class PayPresets(val gentle: Double, val balanced: Double, val fastest: Double)

fun AppData.payPresets(now: Long = today(), dues: List<OpenDue> = openDues()): PayPresets {
    val e = payEvery()
    val min = e.round(minimumWeekly(dues, firstPayDay(now, payPlan?.payDay ?: DEFAULT_PAY_DAY)), up = true)
    val cap = loanRoom(now)?.cap?.let { e.round(it, up = false) } ?: (min * 2)
    val fast = max(min, cap)
    return PayPresets(min, e.round((min + fast) / 2, up = true).coerceIn(min, fast), fast)
}

/**
 * Bitzy's optimizer, built around your income: the steadiest amount per day (or per payday) that
 * clears your loans by [target] (or, with no target, as fast as is comfortable) without eating
 * into what you need to live on.
 *
 * - [useJar]: pay the earliest installments now from money already in the jar (only what isn't
 *   needed until your next income), and plan the rest from income.
 * - If your income can't keep every due date, it never asks for an impossible amount: it says so,
 *   suggests the most that fits, and points to the lender.
 */
fun AppData.optimizePayPlan(target: Long?, strategy: Strategy = Strategy.AVALANCHE, now: Long = today(), useJar: Boolean = false): PayAdvice? {
    val all = openDues()
    if (all.isEmpty()) return null
    val e = payEvery()
    val m = { v: Double -> money(v, "₱", false) }
    val per = { w: Double -> "${m(e.of(w))} ${e.each}" }
    val payNow = if (useJar) payNowFrom(all, jarForLoans(now)) else emptyList()
    val dues = all - payNow.toSet()
    val jarPart = if (payNow.isEmpty()) "" else "Pay ${m(payNow.sumOf { it.amount })} now from your jar " +
        "(${payNow.size} installment${if (payNow.size == 1) "" else "s"}${if (payNow.any { it.day < now }) ", late ones first" else ""}). "
    val lateNow = dues.count { it.day < now }
    val first = firstPayDay(now, payPlan?.payDay ?: DEFAULT_PAY_DAY)
    fun sim(w: Double) = simulatePayPlan(dues, w, strategy, now, firstPay = first)
    fun minimum(target: Long? = null) = minimumWeekly(dues, first, target)

    if (dues.isEmpty()) {
        val sim = sim(0.0)
        return PayAdvice(0.0, sim, 0.0, loanRoom(now), true,
            "Your jar covers everything that's left: pay ${m(payNow.sumOf { it.amount })} and you're loan-free, with enough kept for daily needs until your next income.",
            e, payNow)
    }
    val room = loanRoom(now)
    val min = e.round(minimum(), up = true)
    val scheduledEnd = dues.maxOf { it.day }

    if (room == null) {
        val w = if (target != null) e.round(minimum(target), up = true) else min
        val sim = sim(w)
        return PayAdvice(w, sim, min, null, true,
            jarPart + "Setting aside ${per(w)} pays every installment on time" +
                (sim.doneDay?.let { ", all done by ${it.pretty()}" } ?: "") +
                ". Add your income and I'll match it to how often you get paid and check it leaves you enough to live on.", e, payNow)
    }
    val cap = e.round(room.cap, up = false)
    val left = { w: Double -> per(max(0.0, room.income - room.bills - w)) }

    if (cap + 0.5 < min) {
        // Income can't keep every due date. Never ask for the impossible, and never more than fits: the most that fits, honestly.
        val w = cap
        val sim = sim(w)
        val jarHint = if (!useJar && jarForLoans(now) >= (dues.minOfOrNull { it.amount } ?: Double.MAX_VALUE))
            " You also have ${m(jarForLoans(now))} in your jar you could use now: pick \"Jar now + income\" to see the difference." else ""
        return PayAdvice(w, sim, min, room, false,
            jarPart + "You earn about ${per(room.income)}. After food, fare and bills, about ${per(w)} can go to loans" +
                ". " +
                (if (lateNow > 0) "$lateNow installment${if (lateNow == 1) " is" else "s are"} already late, so " else "") +
                "that isn't enough to keep every due date" +
                (sim.doneDay?.let { ", but it clears everything by ${it.pretty()}" } ?: "") + ". " +
                "Pay the oldest one first, and ask your lender early about a payment arrangement: it's easier before more fees pile up." + jarHint,
            e, payNow)
    }

    val want = if (target != null) e.round(minimum(target), up = true) else null
    return when {
        want != null && want <= cap -> {
            val sim = sim(want)
            PayAdvice(want, sim, min, room, true,
                jarPart + "${per(want)} clears everything by ${(sim.doneDay ?: target!!).pretty()} without missing a due date. " +
                    "You'd still have about ${left(want)} for food, transport and the rest.", e, payNow)
        }
        want != null -> {
            val sim = sim(cap)
            val weeksLater = sim.doneDay?.let { ((it - target!!) / 7).coerceAtLeast(1) }
            PayAdvice(cap, sim, min, room, true,
                jarPart + "Finishing by ${target!!.pretty()} needs ${per(want)}, which would leave only ${left(want)} to live on. " +
                    "${per(cap)} is the most that still keeps ${per(room.living)} for daily needs" +
                    (sim.doneDay?.let { ": you'd be done by ${it.pretty()}" + (weeksLater?.let { w -> ", about $w week${if (w == 1L) "" else "s"} later" } ?: "") } ?: "") + ".",
                e, payNow)
        }
        else -> {
            // No date: the middle road. Faster than the schedule, but with breathing room.
            val w = e.round((min + cap) / 2, up = true).coerceIn(min, cap)
            val sim = sim(w)
            val saved = sim.doneDay?.let { ((scheduledEnd - it) / 7).coerceAtLeast(0) } ?: 0
            PayAdvice(w, sim, min, room, true,
                jarPart + "${per(w)} is a comfortable middle: every due date is covered" +
                    (sim.doneDay?.let { ", you're done by ${it.pretty()}" } ?: "") +
                    (if (saved > 0) " ($saved weeks ahead of schedule)" else "") +
                    ", and about ${left(w)} stays free for daily life.", e, payNow)
        }
    }
}

/**
 * The active plan, projected from today. This week's payment (or what's left of it) comes first,
 * on the pay day; money already paid is already credited to installments, so nothing is counted twice.
 * Nothing is held back from the jar for it: money only moves when a payment is recorded.
 */
fun AppData.activePaySim(now: Long = today()): PaySim? {
    val p = payPlan ?: return null
    val dues = openDues().takeIf { it.isNotEmpty() } ?: return null
    val wk = planWeek(now)
    val owing = wk != null && wk.leftCents > 0
    val first = if (owing) max(now, wk!!.payDay) else p.payDayIn(weekStartOf(now)) + 7
    return simulatePayPlan(dues, p.weekly, p.strategy, now, firstPay = first, firstAmount = if (owing) wk!!.left else null)
}
