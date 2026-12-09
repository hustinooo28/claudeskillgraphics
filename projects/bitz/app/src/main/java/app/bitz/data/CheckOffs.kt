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

/**
 * What ticking [c] does, as a pure change: the goal or set-aside gets [amount], or the installment
 * or bill is marked paid and logged as a linked payment; either way it leaves the jar.
 * Null when there's nothing to do (already paid, gone).
 */
fun AppData.applyCheckOff(c: CheckOff, amount: Double = c.amount, now: Long = today()): Pair<AppData, CheckUndo>? {
    fun AppData.fromJar(v: Double) = copy(jar = jar.copy(balance = jar.balance - v))
    return when (c.kind) {
        CheckOff.Kind.GOAL -> {
            val g = goals.find { it.id == c.refId } ?: return null
            if (amount <= 0) return null
            copy(goals = goals.map { if (it.id == g.id) it.copy(saved = it.saved + amount, history = it.history + Deposit(now, amount)) else it })
                .fromJar(amount) to CheckUndo(goal = g, fromJar = amount)
        }
        CheckOff.Kind.LOAN -> {
            val debt = debts.find { it.id == c.refId } ?: return null
            val sched = debt.schedule()
            val inst = sched.getOrNull(c.index)?.takeIf { !it.paid } ?: return null
            val t = Txn(epochDay = now, amount = inst.amount, type = TxnType.OUT, category = "Loan payment",
                note = "${debt.name} · ${c.index + 1}/${sched.size}", ref = "loan:${debt.id}:${c.index}", minute = nowMinute())
            copy(debts = debts.map { if (it.id == debt.id) it.copy(paid = (it.paid + c.index).distinct()) else it }, txns = listOf(t) + txns)
                .fromJar(inst.amount) to CheckUndo(debt = debt, txnId = t.id, fromJar = inst.amount)
        }
        CheckOff.Kind.BILL -> {
            val b = bills.find { it.id == c.refId }?.takeIf { !it.done } ?: return null
            val t = Txn(epochDay = now, amount = b.amount, type = TxnType.OUT, category = b.category, note = b.name, ref = "bill:${b.id}", minute = nowMinute())
            copy(bills = bills.map { if (it.id == b.id) it.next() else it }, txns = listOf(t) + txns)
                .fromJar(b.amount) to CheckUndo(bill = b, txnId = t.id, fromJar = b.amount)
        }
    }
}

/**
 * Something for today: late, due today, today's part of an allowance-day goal, or this week's goal
 * amount on the last day of the week. Until these are done, today's streak ring stays locked.
 */
fun CheckOff.isForToday(now: Long = today()): Boolean =
    late || (kind != CheckOff.Kind.GOAL && (day ?: Long.MAX_VALUE) <= now) ||
        (kind == CheckOff.Kind.GOAL && (day == now || java.time.LocalDate.ofEpochDay(now).dayOfWeek.value == 7))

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
        else -> day.relative().let { r -> if (r == day.pretty()) "Due $r" else "Due $r (${day.pretty()})" }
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

    // Goal and set-aside amounts come from the weekly plan, so Home, Plan and Bitzy agree.
    val week = periodRange(BudgetPeriod.WEEK, now).first
    // A daily or school-day allowance: the week's amount is split over your allowance days, one part each day it comes.
    val on = allowanceDays()
    if (on != null && now.date().dayOfWeek.value !in on) return out
    for (line in weeklyPlan(now).lines) {
        if (line.kind != PlanLine.Kind.GOAL) continue
        val g = goals.find { it.id == line.refId } ?: continue
        val done = max(0.0, g.savedThisWeek(now))
        val target = ceil(line.weekly)
        val weekLeft = minOf(target - done, g.target - g.saved)
        val verb = if (g.isSetAside) "set aside" else "save"
        if (on != null) {
            val part = ceil(target / on.size)
            val today = g.history.filter { it.epochDay == now }.sumOf { it.amount }
            val left = minOf(part - today, weekLeft)
            if (left < 1) continue
            out += CheckOff("goal:${g.id}:day:$now", CheckOff.Kind.GOAL, g.id, -1, g.name, ceil(left),
                "Did you $verb for ${g.name} today?",
                "Today's part of ${money(target, settings.currency, false)} this week · ${money(g.target - g.saved, settings.currency, false)} to go", false, now)
            continue
        }
        val left = weekLeft
        if (left < 1) continue
        out += CheckOff("goal:${g.id}:$week", CheckOff.Kind.GOAL, g.id, -1, g.name, ceil(left),
            if (done >= 1) "Did you $verb the rest for ${g.name}?" else "Did you $verb for ${g.name}?",
            if (done >= 1) "${money(done, settings.currency, false)} in this week · ${money(target, settings.currency, false)} is this week's amount"
            else (if (g.isSetAside) g.deadlineEpochDay?.let { "Needed by ${it.pretty()} · " } ?: "" else "This week's amount · ") +
                "${money(g.target - g.saved, settings.currency, false)} to go", false)
    }
    return out
}

/** What Safe to spend would be after recording [chosen] (check-off, amount) pairs. Nothing is saved. */
fun AppData.previewAllocation(chosen: List<Pair<CheckOff, Double>>, now: Long = today()): SafeToSpend =
    chosen.fold(this) { d, (c, amt) -> d.applyCheckOff(c, amt, now)?.first ?: d }.safeToSpend(now)
