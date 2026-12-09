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
 * Late payments first, then each loan's and bill's next payment (anything due within a week, or
 * the next one within a month so the list is never mysteriously empty), then this week's amount
 * for every open goal, minus what's already gone in this week.
 */
fun AppData.checkOffs(now: Long = today()): List<CheckOff> {
    val pays = ArrayList<CheckOff>()
    val soon = now + 7
    val month = now + 31
    fun whenText(day: Long) = when {
        day < now -> "Late since ${day.pretty()}"
        day == now -> "Due today"
        day == now + 1 -> "Due tomorrow"
        else -> "Due ${day.relative()} (${day.pretty()})"
    }
    fun ask(name: String, day: Long) = if (day <= soon) "Did you pay $name?" else "Paid $name already?"
    for (d in debts) {
        val sched = d.schedule()
        val open = sched.filter { !it.paid }
        val due = open.filter { it.dueEpochDay <= soon }.take(2).ifEmpty { open.take(1).filter { it.dueEpochDay <= month } }
        due.forEach { i ->
            pays += CheckOff("loan:${d.id}:${i.index}", CheckOff.Kind.LOAN, d.id, i.index, d.name, i.amount,
                ask(d.name, i.dueEpochDay), "${whenText(i.dueEpochDay)} · ${i.index + 1} of ${sched.size}", i.dueEpochDay < now, i.dueEpochDay)
        }
    }
    for (b in bills) if (!b.done && b.dueEpochDay <= month) {
        pays += CheckOff("bill:${b.id}:${b.dueEpochDay}", CheckOff.Kind.BILL, b.id, -1, b.name, b.amount,
            ask(b.name, b.dueEpochDay), whenText(b.dueEpochDay), b.dueEpochDay < now, b.dueEpochDay)
    }
    val out = ArrayList(pays.sortedWith(compareByDescending<CheckOff> { it.late }.thenBy { it.day ?: Long.MAX_VALUE }))

    val week = periodRange(BudgetPeriod.WEEK, now).first
    val planned = weeklyPlan(now).lines.filter { it.kind == PlanLine.Kind.GOAL }.associateBy { it.refId }
    for (g in goals) {
        if (g.saved >= g.target - 0.5) continue
        val done = max(0.0, g.savedThisWeek(now))
        val before = g.saved - done
        // This week's amount is fixed from where the goal stood on Monday, so saving part of it
        // doesn't shrink the rest. Without a date or an income to plan from, spread it over 12 weeks.
        val dl = g.deadlineEpochDay
        val raw = when {
            dl != null && dl > week -> (g.target - before) / max(1.0, ceil((dl - week) / 7.0))
            (planned[g.id]?.weekly ?: 0.0) >= 1 -> planned.getValue(g.id).weekly
            else -> ceil((g.target - before) / 12.0 / 10.0) * 10.0
        }
        val target = ceil(raw)
        val left = minOf(target - done, g.target - g.saved)
        if (left < 1) continue
        out += CheckOff("goal:${g.id}:$week", CheckOff.Kind.GOAL, g.id, -1, g.name, ceil(left),
            if (done >= 1) "Did you save the rest for ${g.name}?" else "Did you save for ${g.name}?",
            if (done >= 1) "${money(done, settings.currency, false)} in this week · ${money(target, settings.currency, false)} is this week's amount"
            else "This week's amount · ${money(g.target - g.saved, settings.currency, false)} to go", false)
    }
    return out
}
