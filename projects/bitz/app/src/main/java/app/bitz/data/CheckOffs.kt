package app.bitz.data

import kotlin.math.ceil
import kotlin.math.max

/**
 * "Did you do this?" questions for Home. Checking one moves the money for you:
 * a goal gets the amount and a loan installment or bill is marked paid, and either way
 * it comes out of the jar.
 */
data class CheckOff(
    /** Stable for this question, so a checked row can stay checked while the screen is open. */
    val key: String,
    val kind: Kind,
    val refId: String,
    /** Installment index for a loan, -1 otherwise. */
    val index: Int,
    val name: String,
    val amount: Double,
    val question: String,
    val sub: String,
    val late: Boolean,
    /** Due day for a loan or bill; null for a goal. */
    val day: Long? = null,
) {
    enum class Kind { GOAL, LOAN, BILL }
}

/** What a check-off changed, so Undo can put it back exactly. */
data class CheckUndo(
    val goal: Goal? = null,
    val debt: Debt? = null,
    val bill: Bill? = null,
    val txnId: String? = null,
    val fromJar: Double,
)

/** Saved into [g] since Monday. */
fun Goal.savedThisWeek(now: Long = today()): Double {
    val start = periodRange(BudgetPeriod.WEEK, now).first
    return history.filter { it.epochDay in start..now }.sumOf { it.amount }
}

/**
 * Payments due within a week (and anything late) first, then this week's goal amounts
 * from the weekly plan, minus what's already been put in this week.
 */
fun AppData.checkOffs(now: Long = today()): List<CheckOff> {
    val out = ArrayList<CheckOff>()
    val soon = now + 7
    fun whenText(day: Long) = when {
        day < now -> "Late since ${day.pretty()}"
        day == now -> "Due today"
        day == now + 1 -> "Due tomorrow"
        else -> "Due ${day.relative()} (${day.pretty()})"
    }
    for (d in debts) {
        val sched = d.schedule()
        sched.filter { !it.paid && it.dueEpochDay <= soon }.take(2).forEach { i ->
            out += CheckOff("loan:${d.id}:${i.index}", CheckOff.Kind.LOAN, d.id, i.index, d.name, i.amount,
                "Did you pay ${d.name}?", "${whenText(i.dueEpochDay)} · ${i.index + 1} of ${sched.size}", i.dueEpochDay < now, i.dueEpochDay)
        }
    }
    for (b in bills) if (!b.done && b.dueEpochDay <= soon) {
        out += CheckOff("bill:${b.id}:${b.dueEpochDay}", CheckOff.Kind.BILL, b.id, -1, b.name, b.amount,
            "Did you pay ${b.name}?", whenText(b.dueEpochDay), b.dueEpochDay < now, b.dueEpochDay)
    }
    out.sortWith(compareByDescending<CheckOff> { it.late })

    val week = periodRange(BudgetPeriod.WEEK, now).first
    for (line in weeklyPlan(now).lines) {
        if (line.kind != PlanLine.Kind.GOAL) continue
        val g = goals.find { it.id == line.refId } ?: continue
        val done = max(0.0, g.savedThisWeek(now))
        // Fix this week's amount from where the goal stood on Monday, so saving part of it
        // doesn't shrink the rest.
        val dl = g.deadlineEpochDay
        val target = ceil(if (dl != null && dl > week) (g.target - (g.saved - done)) / max(1.0, ceil((dl - week) / 7.0)) else line.weekly)
        val left = minOf(target - done, g.target - g.saved)
        if (left < 1) continue
        out += CheckOff("goal:${g.id}:$week", CheckOff.Kind.GOAL, g.id, -1, g.name, ceil(left),
            if (done >= 1) "Did you save the rest for ${g.name}?" else "Did you save for ${g.name}?",
            if (done >= 1) "${money(done, settings.currency, false)} in this week · ${money(target, settings.currency, false)} is this week's amount"
            else "This week's amount · ${money(g.target - g.saved, settings.currency, false)} to go", false)
    }
    return out
}
