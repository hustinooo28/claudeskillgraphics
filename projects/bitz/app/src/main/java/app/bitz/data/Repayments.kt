package app.bitz.data

import kotlinx.serialization.Serializable
import kotlin.math.max
import kotlin.math.min

/*
 * Weekly direct repayment.
 *
 * Money for loans is never held back in a virtual fund. When you pay, it leaves the jar right away
 * and is credited to real installments, earliest first. The ledger ([AppData.repayments]) is the
 * one record of that: installment coverage, this week's status, Safe to spend and the streak are
 * all worked out from it, so they can't disagree or count a peso twice.
 *
 * All amounts here are whole centavos (Long). Bitz records what you did; it never pays anyone.
 */

/** Part of a repayment credited to one installment. */
@Serializable
data class Allocation(
    val debtId: String,
    val index: Int,
    val cents: Long,
    /** The part of [cents] that reduced principal (interest and fees are covered first). */
    val principalCents: Long = 0,
)

@Serializable
enum class RepaymentKind {
    /** This week's payment from the repayment plan. */
    PLAN,
    /** Paying (the rest of) one installment. */
    INSTALLMENT,
}

/**
 * One loan payment Bitz recorded: a Bitz-tracked contribution, not a lender-confirmed payment.
 * Reversing it keeps this record and its expense entry, and adds a separate reversal entry.
 */
@Serializable
data class Repayment(
    /** The request's id. A second request with the same id is recognised and changes nothing. */
    val id: String,
    val kind: RepaymentKind,
    val epochDay: Long,
    val minute: Int? = null,
    /** When it was saved (ms since epoch). */
    val at: Long,
    val cents: Long,
    /** The plan week (its Monday) this pays, for [RepaymentKind.PLAN]. */
    val weekStart: Long? = null,
    val allocations: List<Allocation>,
    /** The expense entry recorded with it. */
    val txnId: String,
    val reversedAt: Long? = null,
    val reversedOn: Long? = null,
    val reversalTxnId: String? = null,
    val reverseReason: String = "",
) {
    val reversed: Boolean get() = reversedAt != null
    val amount: Double get() = cents.pesos()
}

fun AppData.activeRepayments(): List<Repayment> = repayments.filter { !it.reversed }

/**
 * Installment coverage from the ledger. Called whenever data loads or changes, so every screen sees
 * the same coverage. Reversed repayments don't count.
 */
fun AppData.withLedger(): AppData {
    val byDebt = HashMap<String, HashMap<Int, Long>>()
    for (r in repayments) if (!r.reversed) for (a in r.allocations)
        byDebt.getOrPut(a.debtId) { HashMap() }.merge(a.index, a.cents, Long::plus)
    var changed = false
    val nd = debts.map { d ->
        val c: Map<Int, Long> = byDebt[d.id] ?: emptyMap()
        if (c == d.credited) d else { changed = true; d.copy(credited = c) }
    }
    return if (changed) copy(debts = nd) else this
}

// ---------- the plan week ----------

fun weekStartOf(day: Long): Long = periodRange(BudgetPeriod.WEEK, day).first

/** The plan's pay day in the week starting [weekStart]. */
fun PayPlan.payDayIn(weekStart: Long): Long = weekStart + (payDay.coerceIn(1, 7) - 1)

/** Days after the pay day the weekly payment can still be made without breaking the streak. */
const val GRACE_DAYS = 2

enum class WeekStatus(val label: String) {
    PENDING("Pending"), PAID("Paid"), PARTIALLY_PAID("Partly paid"), MISSED("Missed"), PAUSED("Paused"),
}

/** This week's plan payment, worked out from the ledger. */
data class PlanWeek(
    val weekStart: Long,
    val payDay: Long,
    val dueCents: Long,
    val paidCents: Long,
    val status: WeekStatus,
    /** Not enough in the jar to pay what's left. */
    val jarShort: Boolean,
    /** No income recorded since Monday. */
    val noIncomeYet: Boolean,
) {
    val leftCents: Long get() = max(0, dueCents - paidCents)
    val left: Double get() = leftCents.pesos()
    val due: Double get() = dueCents.pesos()
    val paid: Double get() = paidCents.pesos()
    fun isDue(now: Long) = now >= payDay && leftCents > 0
}

/** Everything still owed across loans, in centavos. */
fun AppData.owedCents(): Long = debts.sumOf { d -> d.schedule().sumOf { it.leftCents } }

/**
 * Loan payments that count toward the plan week starting [weekStart], oldest first: that week's plan
 * payments, and any loan installment paid directly that week (paying a loan straight is still paying
 * your loans, so the plan doesn't ask for it again).
 */
fun AppData.planWeekPayments(weekStart: Long): List<Repayment> = activeRepayments().filter {
    when (it.kind) {
        RepaymentKind.PLAN -> it.weekStart == weekStart
        RepaymentKind.INSTALLMENT -> it.epochDay in weekStart..weekStart + 6
    }
}.sortedBy { it.at }

/**
 * The plan's amount for the week starting [ws]. In the week a plan starts, only the allowance days
 * from that day on count (started Thursday, school-day allowance: 2 of 5 days), rounded up to the
 * peso: money that hasn't come in yet isn't asked for. Every other week: the full amount.
 */
fun AppData.planDueCents(ws: Long): Long {
    val p = payPlan ?: return 0
    val weekly = p.weekly.cents()
    val since = p.since ?: return weekly
    if (since <= ws || weekStartOf(since) != ws) return weekly
    val days = allowanceDays() ?: return weekly
    val left = (since..ws + 6).count { d -> (d - ws + 1).toInt() in days }
    if (left >= days.size) return weekly
    val share = (weekly * left + days.size - 1) / days.size
    return min(weekly, (share + 99) / 100 * 100)
}

/**
 * What earlier plan weeks were paid beyond their amount, carried into the week starting [weekStart]
 * ("paid ahead"). Counted from the plan's first week; a payment only ever moves forward, so paying
 * this week never fills a week already missed.
 */
fun AppData.planCarryCents(weekStart: Long): Long {
    val p = payPlan ?: return 0
    if (p.weekly.cents() <= 0) return 0
    var w = weekStartOf(p.since ?: return 0)
    var carry = 0L
    while (w < weekStart) {
        carry = max(0, carry + planWeekPayments(w).sumOf { it.cents } - planDueCents(w))
        w += 7
    }
    return carry
}

/** Everything that counts toward the plan week starting [weekStart]: carried over plus paid that week. */
fun AppData.planPaidCents(weekStart: Long): Long = planCarryCents(weekStart) + planWeekPayments(weekStart).sumOf { it.cents }

/** The day the plan week starting [weekStart] was fully covered, or null if it isn't (yet). */
fun AppData.planPaidOn(weekStart: Long): Long? {
    if (payPlan == null) return null
    val due = planDueCents(weekStart)
    var cum = planCarryCents(weekStart)
    if (cum >= due) return weekStart
    for (r in planWeekPayments(weekStart)) { cum += r.cents; if (cum >= due) return r.epochDay }
    return null
}

/** The plan week starting [ws] (this week by default), as it stands on [now]. */
fun AppData.planWeek(now: Long = today(), ws: Long = weekStartOf(now)): PlanWeek? {
    val p = payPlan ?: return null
    val paidThisWeek = planWeekPayments(ws).sumOf { it.cents }
    val paid = planCarryCents(ws) + paidThisWeek
    // Never more than what's still owed: the last week is smaller, never padded. (Money carried in from
    // earlier weeks already came off what's owed, so only this week's payments are added back.)
    val due = min(planDueCents(ws), owedCents() + paidThisWeek)
    if (due <= 0) return null
    val payDay = p.payDayIn(ws)
    val left = max(0, due - paid)
    val jarShort = left > 0 && jar.balance.cents() < left
    val noIncome = txns.none { it.isIncome && it.epochDay in ws..now }
    val status = when {
        left == 0L -> WeekStatus.PAID
        now >= payDay && jarShort && now <= ws + 6 -> WeekStatus.PAUSED
        now > payDay + GRACE_DAYS -> WeekStatus.MISSED
        paid > 0 -> WeekStatus.PARTIALLY_PAID
        else -> WeekStatus.PENDING
    }
    return PlanWeek(ws, payDay, due, paid, status, jarShort, noIncome)
}

/** Last week's plan payment, if it wasn't made in full (and the plan was running then). */
fun AppData.lastWeekMissed(now: Long = today()): PlanWeek? {
    val ws = weekStartOf(now) - 7
    if (ws < weekStartOf(payPlan?.since ?: return null)) return null
    return planWeek(now, ws)?.takeIf { it.status == WeekStatus.MISSED }
}

// ---------- allocation ----------

/**
 * The order a payment fills installments: everything due before [horizon] (overdue first, then by
 * date), then the [strategy]'s loan, then the others, each earliest first. So a due date is never
 * put at risk to pay ahead.
 */
fun payOrder(dues: List<OpenDue>, strategy: Strategy, horizon: Long): List<OpenDue> {
    val (soon, later) = dues.partition { it.day <= horizon }
    val rank = loanRank(dues, strategy)
    return soon.sortedWith(compareBy<OpenDue> { it.day }.thenBy { rank[it.debtId] ?: 0 }) +
        later.sortedWith(compareBy<OpenDue> { rank[it.debtId] ?: 0 }.thenBy { it.day }.thenBy { it.index })
}

private fun loanRank(dues: List<OpenDue>, s: Strategy): Map<String, Int> {
    val byDebt = dues.groupBy { it.debtId }
    val ordered = when (s) {
        Strategy.AVALANCHE -> byDebt.entries.sortedWith(compareByDescending<Map.Entry<String, List<OpenDue>>> { it.value.first().rate }
            .thenByDescending { e -> e.value.sumOf { it.amount } })
        Strategy.SNOWBALL -> byDebt.entries.sortedBy { e -> e.value.sumOf { it.amount } }
    }
    return ordered.mapIndexed { i, e -> e.key to i }.toMap()
}

/** Splits [cents] over installments in [order], never more than each one's remaining amount. */
fun fill(order: List<OpenDue>, cents: Long): List<Pair<OpenDue, Long>> {
    var left = cents
    val out = ArrayList<Pair<OpenDue, Long>>()
    for (d in order) {
        if (left <= 0) break
        val take = min(left, d.cents)
        if (take > 0) { out += d to take; left -= take }
    }
    return out
}

/** Principal part of adding [add] to an installment that already had [before] credited. */
private fun principalShare(i: Installment, before: Long, add: Long): Long {
    val interest = i.interestPart.cents(); val prin = i.principalPart.cents()
    fun p(c: Long) = (c - interest).coerceIn(0, prin)
    return p(before + add) - p(before)
}

// ---------- validated operations (pure: nothing is saved here) ----------

data class RepayRequest(
    /** Made once per tap; repeating it (double tap, retry) changes nothing. */
    val requestId: String,
    val kind: RepaymentKind,
    val cents: Long,
    /** PLAN: the week the screen showed. If the week has moved on, the request is stale. */
    val weekStart: Long? = null,
    /** INSTALLMENT: which one. */
    val debtId: String? = null,
    val index: Int = -1,
    /** What the screen showed as still to pay; if it changed since, the request is stale. */
    val expectedLeftCents: Long? = null,
)

enum class RepayError {
    NOT_POSITIVE, INSUFFICIENT_JAR, EXCEEDS_OWED, ALREADY_PAID, DUPLICATE, STALE, NOTHING_OWED, SAVE_FAILED, NOT_FOUND
}

sealed interface RepayResult {
    data class Done(val data: AppData, val repayment: Repayment, val duplicate: Boolean = false) : RepayResult
    data class Rejected(val error: RepayError, val message: String) : RepayResult
}

/**
 * Checks [req] and, if it's valid, returns the data with the payment recorded: the jar goes down,
 * the money is credited to installments (earliest first), one expense entry is added and the
 * ledger gets the record. Nothing changes when it's rejected.
 */
fun AppData.applyRepayment(req: RepayRequest, now: Long, minute: Int? = null, at: Long = System.currentTimeMillis()): RepayResult {
    val cur = settings.currency
    fun no(e: RepayError, m: String) = RepayResult.Rejected(e, m)
    repayments.find { it.id == req.requestId }?.let { old ->
        return if (old.reversed) no(RepayError.DUPLICATE, "That payment was already recorded and then reversed.")
        else RepayResult.Done(this, old, duplicate = true)
    }
    if (req.cents <= 0) return no(RepayError.NOT_POSITIVE, "Enter an amount above zero.")
    val d = withLedger()
    val owed = d.owedCents()
    if (owed <= 0) return no(RepayError.NOTHING_OWED, "Nothing is left to pay on your loans.")

    val dues = d.openDues()
    val order: List<OpenDue>
    var weekStart: Long? = null
    when (req.kind) {
        RepaymentKind.PLAN -> {
            val plan = d.payPlan ?: return no(RepayError.STALE, "There's no repayment plan any more.")
            val ws = weekStartOf(now)
            if (req.weekStart != null && req.weekStart != ws) return no(RepayError.STALE, "A new week started. Check this week's amount and try again.")
            val week = d.planWeek(now) ?: return no(RepayError.NOTHING_OWED, "Nothing is left to pay on your loans.")
            if (week.leftCents <= 0) return no(RepayError.ALREADY_PAID, "This week's payment is already recorded.")
            if (req.expectedLeftCents != null && req.expectedLeftCents != week.leftCents)
                return no(RepayError.STALE, "This week's amount changed to ${money(week.left, cur)}. Check it and try again.")
            if (req.cents > week.leftCents) return no(RepayError.EXCEEDS_OWED, "That's more than this week's ${money(week.left, cur)}.")
            weekStart = ws
            order = payOrder(dues, plan.strategy, plan.payDayIn(ws) + 6)
        }
        RepaymentKind.INSTALLMENT -> {
            val debt = d.debts.find { it.id == req.debtId } ?: return no(RepayError.NOT_FOUND, "That loan isn't in Bitz any more.")
            val inst = debt.schedule().getOrNull(req.index) ?: return no(RepayError.NOT_FOUND, "That installment isn't on the loan any more.")
            if (inst.leftCents <= 0) return no(RepayError.ALREADY_PAID, "That installment is already covered.")
            if (req.expectedLeftCents != null && req.expectedLeftCents != inst.leftCents)
                return no(RepayError.STALE, "What's left on it changed to ${money(inst.left, cur)}. Check it and try again.")
            if (req.cents > inst.leftCents) return no(RepayError.EXCEEDS_OWED, "Only ${money(inst.left, cur)} is left on that installment.")
            order = dues.filter { it.debtId == debt.id && it.index == inst.index }
        }
    }
    if (req.cents > owed) return no(RepayError.EXCEEDS_OWED, "That's more than the ${money(owed.pesos(), cur)} you still owe.")
    val jarCents = jar.balance.cents()
    if (req.cents > jarCents) return no(RepayError.INSUFFICIENT_JAR,
        "Your jar has ${money(jarCents.pesos().coerceAtLeast(0.0), cur)}. Add funds first, or pay less now.")

    val parts = fill(order, req.cents)
    if (parts.sumOf { it.second } != req.cents) return no(RepayError.EXCEEDS_OWED, "That's more than what's left to pay.")
    val allocations = parts.map { (due, c) ->
        val inst = d.debts.first { it.id == due.debtId }.schedule()[due.index]
        Allocation(due.debtId, due.index, c, principalShare(inst, inst.credited.cents(), c))
    }
    val names = parts.map { it.first.name }.distinct()
    val note = when (req.kind) {
        RepaymentKind.PLAN -> "Weekly loan payment · " + names.joinToString(", ")
        RepaymentKind.INSTALLMENT -> parts.first().first.let { o ->
            val n = d.debts.first { it.id == o.debtId }.schedule().size
            "${o.name} · ${o.index + 1}/$n"
        }
    }
    val txn = Txn(epochDay = now, amount = req.cents.pesos(), type = TxnType.OUT, category = "Loan payment",
        note = note, ref = "repay:${req.requestId}", minute = minute)
    val r = Repayment(req.requestId, req.kind, now, minute, at, req.cents, weekStart, allocations, txn.id)
    val next = copy(
        jar = jar.copy(balance = (jarCents - req.cents).pesos()),
        txns = listOf(txn) + txns,
        repayments = repayments + r,
    ).withLedger()
    return RepayResult.Done(next, r)
}

/**
 * Reverses a recorded repayment as its own operation: the jar gets the money back, the installments
 * lose the credit, and a reversal entry is added. The original record and its expense entry stay.
 */
fun AppData.applyReversal(repaymentId: String, now: Long, minute: Int? = null, at: Long = System.currentTimeMillis(), reason: String = ""): RepayResult {
    val r = repayments.find { it.id == repaymentId } ?: return RepayResult.Rejected(RepayError.NOT_FOUND, "That payment isn't in your records.")
    if (r.reversed) return RepayResult.Rejected(RepayError.DUPLICATE, "That payment was already reversed.")
    val orig = txns.find { it.id == r.txnId }
    val t = Txn(epochDay = now, amount = r.cents.pesos(), type = TxnType.IN, category = "Reversal",
        note = "Reversed: " + (orig?.note ?: "loan payment"), ref = "reverse:${r.id}", minute = minute, reversalOf = r.txnId)
    val done = r.copy(reversedAt = at, reversedOn = now, reversalTxnId = t.id, reverseReason = reason)
    val next = copy(
        jar = jar.copy(balance = (jar.balance.cents() + r.cents).pesos()),
        txns = listOf(t) + txns,
        repayments = repayments.map { if (it.id == r.id) done else it },
    ).withLedger()
    return RepayResult.Done(next, done)
}

/**
 * Reverses a bill payment (the money goes back to the jar and the bill is due again). The original
 * entry stays; a reversal entry is added. [restore] is the bill as it was before, when known.
 */
fun AppData.applyBillReversal(txnId: String, restore: Bill?, now: Long, minute: Int? = null): AppData? {
    val t = txns.find { it.id == txnId } ?: return null
    if (t.ref?.startsWith("bill:") != true || txnId in reversedTxnIds()) return null
    val billId = t.ref.removePrefix("bill:")
    val rev = Txn(epochDay = now, amount = t.amount, type = TxnType.IN, category = "Reversal", note = "Reversed: ${t.note}",
        ref = "reverse:$txnId", minute = minute, reversalOf = txnId)
    return copy(
        txns = listOf(rev) + txns,
        jar = jar.copy(balance = (jar.balance.cents() + t.amount.cents()).pesos()),
        bills = bills.map { if (it.id == billId && restore != null && restore.id == billId) restore else it },
    )
}

/** The repayment recorded with the expense entry [txnId], if any. */
fun AppData.repaymentForTxn(txnId: String): Repayment? = repayments.find { it.txnId == txnId }

/** Entries that are part of the ledger: they can be reversed, never deleted. */
val Txn.isLedgerEntry: Boolean get() = ref?.startsWith("repay:") == true || ref?.startsWith("reverse:") == true || reversalOf != null
