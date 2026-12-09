package app.bitz.data

import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/** One thing to set money aside for this week. */
data class PlanLine(
    val kind: Kind,
    val refId: String,
    val title: String,
    val label: String,
    val weekly: Double,
    val note: String,
    val dueEpochDay: Long? = null,
    val installmentIndex: Int = -1,
) {
    enum class Kind { LOAN, BILL, GOAL, SAVE }
}

/** refId of the single plan line that stands for the loan payment plan. */
const val PLAN_ID = "pay-plan"

enum class Health(val title: String) {
    GOOD("Comfortable"), TIGHT("Tight"), OVER("Over your income"), NO_INCOME("Add your income"),
}

data class WeeklyPlan(
    /** Expected income per week from the profile. */
    val income: Double,
    val lines: List<PlanLine>,
    /** Sum of every line. */
    val committed: Double,
    /** Income left after the plan: free for everyday spending. */
    val free: Double,
    /** Average weekly spending over the last 4 weeks, or null if there isn't enough history. */
    val spending: Double?,
    val health: Health,
    val tip: String,
    val savePct: Double,
) {
    val perDay: Double get() = max(0.0, free) / 7.0
    val toSave: Double get() = lines.filter { it.kind == PlanLine.Kind.GOAL || it.kind == PlanLine.Kind.SAVE }.sumOf { it.weekly }
    val toPay: Double get() = lines.filter { it.kind == PlanLine.Kind.LOAN || it.kind == PlanLine.Kind.BILL }.sumOf { it.weekly }
}

private fun weeksUntil(day: Long, now: Long): Double = max(1.0, ceil((day - now) / 7.0))

/**
 * Turns income, loans, bills and goals into "set this much aside this week".
 *
 * - A loan installment or bill: its amount spread over the weeks left before it's due (all of it if late).
 * - A goal with a date: what's left divided by the weeks left.
 * - Goals without a date share the savings budget (the profile's savings %) that dated goals leave over.
 * - With no goals at all, the savings budget becomes one "pay yourself first" line.
 */
fun AppData.weeklyPlan(now: Long = today()): WeeklyPlan {
    val kind = profile?.kind ?: ProfileKind.OTHER
    val income = profile?.weeklyIncome() ?: 0.0
    val lines = ArrayList<PlanLine>()

    // With a payment plan, loans become one steady weekly amount.
    val paySim = activePaySim(now)
    if (paySim != null) {
        lines += PlanLine(PlanLine.Kind.LOAN, PLAN_ID, "Loan repayment plan", "Loans", paySim.weekly,
            paySim.doneDay?.let { "All loans done by ${it.pretty()}" + if (paySim.lateCount > 0) " · ${paySim.lateCount} due date(s) at risk" else "" }
                ?: "This amount doesn't clear your loans. Raise it in the plan.")
    }
    if (paySim == null) for (d in debts) {
        val next = d.nextDue() ?: continue
        val late = next.dueEpochDay < now
        val w = if (late) next.amount else next.amount / weeksUntil(next.dueEpochDay, now)
        lines += PlanLine(PlanLine.Kind.LOAN, d.id, d.name, d.label.ifBlank { d.kind.label }, w,
            if (late) "Late since ${next.dueEpochDay.pretty()} · pay it now"
            else "${money(next.amount, "₱", false)} due ${next.dueEpochDay.relative()}",
            next.dueEpochDay, next.index)
    }
    for (b in bills) {
        if (b.done) continue
        val late = b.dueEpochDay < now
        val w = if (late) b.amount else b.amount / weeksUntil(b.dueEpochDay, now)
        lines += PlanLine(PlanLine.Kind.BILL, b.id, b.name, b.label.ifBlank { "Bills" }, w,
            if (late) "Late · pay it now" else "${money(b.amount, "₱", false)} due ${b.dueEpochDay.relative()}", b.dueEpochDay)
    }

    val open = goals.filter { it.saved < it.target && !it.archived }
    val dated = open.filter { it.deadlineEpochDay != null }
    val flex = open.filter { it.deadlineEpochDay == null }
    val weekStart = periodRange(BudgetPeriod.WEEK, now).first
    for (g in dated) {
        val dl = g.deadlineEpochDay!!
        val left = g.target - g.saved
        // Fixed from where the goal stood on Monday, so saving part of it doesn't shrink the rest.
        val before = g.saved - max(0.0, g.savedThisWeek(now))
        val w = if (dl <= now) left else (g.target - before) / max(1.0, ceil((dl - weekStart) / 7.0))
        lines += PlanLine(PlanLine.Kind.GOAL, g.id, g.name, g.label.ifBlank { if (g.isSetAside) "Set aside" else "Savings" }, w,
            "${money(left, "₱", false)} to go · by ${dl.pretty()}", dl)
    }
    val saveBudget = income * kind.savePct
    val datedTotal = lines.filter { it.kind == PlanLine.Kind.GOAL }.sumOf { it.weekly }
    if (flex.isNotEmpty()) {
        val pool = max(saveBudget - datedTotal, if (income > 0) income * 0.05 else 0.0)
        val each = pool / flex.size
        for (g in flex) {
            // Without an income to plan from, spread what's left over 12 weeks.
            val w = if (income > 0) min(each, g.target - g.saved) else min(ceil((g.target - g.saved) / 12.0 / 10.0) * 10.0, g.target - g.saved)
            val weeks = if (w > 0) ceil((g.target - g.saved) / w).toInt() else 0
            lines += PlanLine(PlanLine.Kind.GOAL, g.id, g.name, g.label.ifBlank { if (g.isSetAside) "Set aside" else "Savings" }, w,
                if (w > 0) "No date · done in about $weeks week${if (weeks == 1) "" else "s"} at this pace" else "No date set")
        }
    } else if (open.isEmpty() && income > 0) {
        lines += PlanLine(PlanLine.Kind.SAVE, "", "Pay yourself first", "Savings", saveBudget,
            "${(kind.savePct * 100).toInt()}% of your income, before you spend")
    }

    val committed = lines.sumOf { it.weekly }
    val free = income - committed
    val spending = recentWeeklySpending(now)
    val health = when {
        income <= 0 -> Health.NO_INCOME
        committed <= income * (1 - kind.needsPct) + 0.01 -> Health.GOOD
        committed <= income * 0.85 -> Health.TIGHT
        else -> Health.OVER
    }
    val tip = tipFor(health, income, committed, free, spending, lines, kind, now)
    return WeeklyPlan(income, lines.sortedWith(compareBy<PlanLine> { it.dueEpochDay ?: Long.MAX_VALUE }.thenByDescending { it.weekly }),
        committed, free, spending, health, tip, kind.savePct)
}

/** Average spent per week over the last 28 days (excluding savings and loan payments). */
fun AppData.recentWeeklySpending(now: Long = today()): Double? {
    val from = now - 27
    val first = txns.minOfOrNull { it.epochDay } ?: return null
    if (now - first < 6) return null
    val total = txns.filter { it.epochDay in from..now && isEveryday(it) }.sumOf { it.amount }
    val days = min(28L, now - first + 1)
    return total / days * 7.0
}

private fun tipFor(
    health: Health, income: Double, committed: Double, free: Double, spending: Double?,
    lines: List<PlanLine>, kind: ProfileKind, now: Long,
): String {
    val m = { v: Double -> money(v, "₱", false) }
    return when (health) {
        Health.NO_INCOME -> "Add what you earn or receive (allowance, salary, gigs) and Bitz will work out what to set aside each week."
        Health.OVER -> {
            val goal = lines.filter { it.kind == PlanLine.Kind.GOAL && it.dueEpochDay != null }.maxByOrNull { it.weekly }
            val fixed = lines.filter { it.kind == PlanLine.Kind.LOAN || it.kind == PlanLine.Kind.BILL }.sumOf { it.weekly }
            if (goal != null && fixed < income) {
                val room = max(income * (1 - kind.needsPct) - (committed - goal.weekly), income * 0.05)
                val left = goal.weekly * weeksUntil(goal.dueEpochDay!!, now)
                val weeks = ceil(left / room).toLong()
                "Your plan needs ${m(committed)} a week but you bring in about ${m(income)}. Moving \"${goal.title}\" to ${(now + weeks * 7).pretty()} brings it down to ${m(room)} a week."
            } else "Loans and bills alone take ${(fixed / income * 100).toInt()}% of your income. Try the payoff plan, or ask the lender about a longer term before you miss a payment."
        }
        Health.TIGHT -> "Doable, but there isn't much room. Skip new pay-later purchases until the next due date passes."
        Health.GOOD -> when {
            spending != null && spending > free -> "You've been spending about ${m(spending)} a week. After your plan, ${m(free)} is free, so trim ${m(spending - free)} a week."
            // How much is safe to spend each day comes from Safe to spend, never from here, so the two can't disagree.
            else -> "Everything in this plan fits your income."
        }
    }
}
