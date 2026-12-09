package app.bitz.data

import kotlin.math.ceil
import kotlin.math.max

/** How far ahead "Did you do these?" looks: anything due later than this isn't asked about yet. */
const val SOON_DAYS = 3

/**
 * "Did you do these?" questions for Home. Ticking one runs a real, validated operation: a loan
 * payment goes through the repayment ledger, a bill is paid, a goal gets its amount. The row only
 * counts as done once that's saved.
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
    /** Due day for a loan, bill or this week's plan payment; the pay day for a goal. */
    val day: Long? = null,
    /**
     * Holds today's streak until it's done. False when it can't be done today for a reason that
     * isn't yours (not enough in the jar): the streak pauses instead.
     */
    val blocking: Boolean = true,
    /** The plan week (its Monday), for [Kind.PLAN]. */
    val weekStart: Long? = null,
) {
    enum class Kind { GOAL, LOAN, BILL, PLAN }
    /** This week's loan payment: today's streak needs it on the pay day. */
    val requiredForStreak: Boolean get() = kind == Kind.PLAN && blocking
}

/** What a check-off changed, so it can be reversed as its own operation. */
data class CheckUndo(
    val goal: Goal? = null,
    val debt: Debt? = null,
    val bill: Bill? = null,
    val txnId: String? = null,
    val fromJar: Double,
    /** The ledger record, for a loan payment. */
    val repaymentId: String? = null,
)

sealed interface CheckResult {
    data class Done(val undo: CheckUndo) : CheckResult
    data class Failed(val message: String) : CheckResult
}

/** The request a loan or plan check-off makes. */
fun CheckOff.repayRequest(requestId: String, amount: Double = this.amount): RepayRequest? = when (kind) {
    CheckOff.Kind.PLAN -> RepayRequest(requestId, RepaymentKind.PLAN, amount.cents(), weekStart = weekStart)
    CheckOff.Kind.LOAN -> RepayRequest(requestId, RepaymentKind.INSTALLMENT, amount.cents(), debtId = refId, index = index)
    else -> null
}

/**
 * What ticking [c] does, as a pure change: a loan or this week's plan payment is recorded in the
 * repayment ledger (validated: never more than the jar or what's owed), a bill is paid and logged,
 * or a goal gets [amount]. Null when it isn't valid any more (already paid, gone, too little in the jar).
 */
fun AppData.applyCheckOff(c: CheckOff, amount: Double = c.amount, now: Long = today(), requestId: String = newId()): Pair<AppData, CheckUndo>? {
    fun AppData.fromJar(v: Double) = copy(jar = jar.copy(balance = (jar.balance.cents() - v.cents()).pesos()))
    return when (c.kind) {
        CheckOff.Kind.GOAL -> {
            val g = goals.find { it.id == c.refId } ?: return null
            if (amount <= 0) return null
            copy(goals = goals.map { if (it.id == g.id) it.copy(saved = (it.saved.cents() + amount.cents()).pesos(), history = it.history + Deposit(now, amount)) else it })
                .fromJar(amount) to CheckUndo(goal = g, fromJar = amount)
        }
        CheckOff.Kind.LOAN, CheckOff.Kind.PLAN -> {
            val r = applyRepayment(c.repayRequest(requestId, amount)!!, now, nowMinute()) as? RepayResult.Done ?: return null
            if (r.duplicate) return null
            r.data to CheckUndo(txnId = r.repayment.txnId, fromJar = r.repayment.amount, repaymentId = r.repayment.id)
        }
        CheckOff.Kind.BILL -> {
            val b = bills.find { it.id == c.refId }?.takeIf { !it.done } ?: return null
            val t = Txn(epochDay = now, amount = b.amount, type = TxnType.OUT, category = b.category, note = b.name, ref = "bill:${b.id}", minute = nowMinute())
            copy(bills = bills.map { if (it.id == b.id) it.next() else it }, txns = listOf(t) + txns)
                .fromJar(b.amount) to CheckUndo(bill = b, txnId = t.id, fromJar = b.amount)
        }
    }
}

/** Something for today: late, or due today or earlier, that you can actually do. Until these are done, today's streak ring stays locked. */
fun CheckOff.isForToday(now: Long = today()): Boolean = blocking && (late || (day ?: Long.MAX_VALUE) <= now)

/** Saved into [g] since Monday. */
fun Goal.savedThisWeek(now: Long = today()): Double {
    val start = periodRange(BudgetPeriod.WEEK, now).first
    return history.filter { it.epochDay in start..now }.sumOf { it.amount }
}

/** The weekday a goal's weekly amount goes in. */
fun AppData.goalPayDay(g: Goal): Int = (g.payDay ?: payPlan?.payDay ?: DEFAULT_PAY_DAY).coerceIn(1, 7)

/**
 * Where this week's unpaid plan payment will go when it's made (installment → centavos), if it's
 * made before that installment is due. Used so an installment the plan will cover isn't asked
 * about or held back twice.
 */
fun AppData.pendingPlanCredit(now: Long = today()): Map<Pair<String, Int>, Long> {
    val plan = payPlan ?: return emptyMap()
    val week = planWeek(now)?.takeIf { it.leftCents > 0 } ?: return emptyMap()
    return fill(payOrder(openDues(), plan.strategy, week.payDay + 6), week.leftCents)
        .associate { (d, c) -> (d.debtId to d.index) to c }
}

/**
 * Today's list, and nothing further out than [SOON_DAYS]:
 * - anything late;
 * - bills, and what's still uncovered of an installment, due within [SOON_DAYS] days (an
 *   installment this week's plan payment will cover in time isn't asked about);
 * - this week's loan payment, from its pay day until it's paid;
 * - each goal's weekly amount, from its pay day until it's in.
 */
fun AppData.checkOffs(now: Long = today()): List<CheckOff> {
    val cur = settings.currency
    val jarCents = jar.balance.cents()
    val pays = ArrayList<CheckOff>()
    val soon = now + SOON_DAYS
    fun whenText(day: Long) = when {
        day < now -> "Late since ${day.pretty()}"
        day == now -> "Due today"
        day == now + 1 -> "Due tomorrow"
        else -> "Due ${day.relative()}"
    }
    val week = planWeek(now)
    val credit = pendingPlanCredit(now)
    for (d in debts) {
        val sched = d.schedule()
        for (i in sched) {
            if (i.paid || i.dueEpochDay > soon) continue
            // The plan's payment helps only if it's made by the due date (or today, if it's already due).
            val planHelps = week != null && week.payDay <= maxOf(i.dueEpochDay, now)
            val diff = i.leftCents - (if (planHelps) credit[d.id to i.index] ?: 0L else 0L)
            if (diff <= 0) continue
            val part = diff < i.amount.cents()
            pays += CheckOff("loan:${d.id}:${i.index}", CheckOff.Kind.LOAN, d.id, i.index, d.name, diff.pesos(),
                if (part) "Did you pay the rest of ${d.name}?" else "Did you pay ${d.name}?",
                "${whenText(i.dueEpochDay)} · ${i.index + 1} of ${sched.size}" + if (part) " · ${money(i.amount - diff.pesos(), cur, false)} covered" else "",
                i.dueEpochDay < now, i.dueEpochDay, blocking = jarCents >= diff)
        }
    }
    for (b in bills) if (!b.done && b.dueEpochDay <= soon) {
        pays += CheckOff("bill:${b.id}:${b.dueEpochDay}", CheckOff.Kind.BILL, b.id, -1, b.name, b.amount,
            "Did you pay ${b.name}?", whenText(b.dueEpochDay), b.dueEpochDay < now, b.dueEpochDay, blocking = jarCents >= b.amount.cents())
    }
    if (week != null && week.isDue(now)) {
        val p = payPlan!!
        pays += CheckOff("plan:${week.weekStart}", CheckOff.Kind.PLAN, PLAN_ID, -1, "loans", week.left,
            "Did you pay this week's ${money(week.left, cur, false)} to your loans?",
            (if (week.paidCents > 0) "${money(week.paid, cur, false)} of ${money(week.due, cur, false)} paid · " else "") +
                if (now == week.payDay) "${weekdayName(p.payDay)}'s payment" else "Was due ${weekdayName(p.payDay)}",
            now > week.payDay, week.payDay, blocking = !week.jarShort, weekStart = week.weekStart)
    }
    val out = ArrayList(pays.sortedWith(compareByDescending<CheckOff> { it.late }.thenBy { it.day ?: Long.MAX_VALUE }))

    // Goal and set-aside amounts come from the weekly plan, so Home, Plan and Bitzy agree. Asked on the goal's pay day.
    val ws = weekStartOf(now)
    for (line in weeklyPlan(now).lines) {
        if (line.kind != PlanLine.Kind.GOAL) continue
        val g = goals.find { it.id == line.refId } ?: continue
        val payDay = ws + goalPayDay(g) - 1
        if (now < payDay) continue
        val done = max(0.0, g.savedThisWeek(now))
        val target = ceil(line.weekly)
        val left = minOf(target - done, g.target - g.saved)
        if (left < 1) continue
        val verb = if (g.isSetAside) "set aside" else "save"
        out += CheckOff("goal:${g.id}:$ws", CheckOff.Kind.GOAL, g.id, -1, g.name, ceil(left),
            if (done >= 1) "Did you $verb the rest for ${g.name}?" else "Did you $verb for ${g.name}?",
            if (done >= 1) "${money(done, cur, false)} in this week · ${money(target, cur, false)} is this week's amount"
            else (if (g.isSetAside) g.deadlineEpochDay?.let { "Needed by ${it.pretty()} · " } ?: "" else "This week's amount · ") +
                "${money(g.target - g.saved, cur, false)} to go", false, payDay, blocking = jarCents >= ceil(left).cents())
    }
    return out
}

/** What Safe to spend would be after recording [chosen] (check-off, amount) pairs. Nothing is saved. */
fun AppData.previewAllocation(chosen: List<Pair<CheckOff, Double>>, now: Long = today()): SafeToSpend =
    chosen.fold(this) { d, (c, amt) -> d.applyCheckOff(c, amt, now)?.first ?: d }.safeToSpend(now)
