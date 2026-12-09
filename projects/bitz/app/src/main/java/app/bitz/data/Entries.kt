package app.bitz.data

/*
 * Everyday money entries: recording a spend or money in, editing or deleting one, paying a bill and
 * moving money into or out of a goal. Each is worked out here, as plain data, and returns either
 * the new data or why it was refused (nothing changes then). Repo saves the result before it is
 * shown, so an entry is never reported as recorded unless it was written.
 *
 * Amounts are added up in centavos. A repeated request (the same entry id twice, from a double tap
 * or a notification button pressed again) changes nothing.
 */

/** The most a single entry can be: well above any real allowance or salary, far below overflow. */
const val MAX_ENTRY_CENTS = 100_000_000_00L   // ₱100 million

private fun AppData.jarPlus(cents: Long): AppData = copy(jar = jar.copy(balance = (jar.balance.cents() + cents).pesos()))

/** Why [amount] can't be recorded, or null when it's fine. */
fun amountProblem(amount: Double): String? = when {
    amount.isNaN() || amount.isInfinite() -> "That amount doesn't look right."
    amount.cents() <= 0 -> "Enter an amount above zero."
    amount.cents() > MAX_ENTRY_CENTS -> "That's more than Bitz can record in one entry."
    else -> null
}

/** Records a spend or money in. The jar moves by exactly the amount, once. */
fun AppData.applyAddTxn(t: Txn, now: Long = today()): Pair<AppData?, String?> {
    if (txns.any { it.id == t.id }) return null to null           // already recorded: nothing to do
    amountProblem(t.amount)?.let { return null to it }
    if (t.epochDay > now) return null to "That date is in the future. Record it on the day it happens."
    val c = t.amount.cents()
    val clean = t.copy(amount = c.pesos(), category = t.category.ifBlank { if (t.type == TxnType.IN) "Income" else "Other" })
    return copy(txns = listOf(clean) + txns).jarPlus(if (t.type == TxnType.IN) c else -c) to null
}

/** Takes an entry out, and its effect on the jar (or the set-aside it came from). Ledger entries are reversed, never deleted. */
fun AppData.applyDeleteTxn(id: String): Pair<AppData?, String?> {
    val t = txns.find { it.id == id } ?: return null to null        // already gone
    if (t.isLedgerEntry || id in reversedTxnIds()) return null to "This is a loan payment record. Undo it from the loan instead."
    val c = t.amount.cents()
    val rest = copy(txns = txns.filter { it.id != id })
    // Spent from a set-aside: the money goes back there (or to the jar if the set-aside is gone).
    t.ref?.takeIf { it.startsWith("aside:") }?.removePrefix("aside:")?.let { gid ->
        return (if (rest.goals.any { it.id == gid })
            rest.copy(goals = rest.goals.map { if (it.id == gid) it.copy(saved = (it.saved.cents() + c).pesos(), history = it.history + Deposit(today(), c.pesos())) else it })
        else rest.jarPlus(c)) to null
    }
    return rest.jarPlus(if (t.type == TxnType.IN) -c else c) to null
}

/** Changes an entry in one step: the old one's effect comes off and the new one's goes on, or nothing changes. */
fun AppData.applyEditTxn(oldId: String, t: Txn, now: Long = today()): Pair<AppData?, String?> {
    val idx = txns.indexOfFirst { it.id == oldId }
    if (idx < 0) return null to "That entry isn't there any more."
    val old = txns[idx]
    if (old.isLedgerEntry || oldId in reversedTxnIds()) return null to "This is a loan payment record. Undo it from the loan instead."
    if (old.ref?.startsWith("aside:") == true) return null to "This came out of a set-aside. Delete it and record it again."
    val (removed, why) = applyDeleteTxn(oldId)
    if (removed == null) return null to why
    // Same entry, changed: it keeps its id, its link (a bill it paid) and its place in the list.
    val (added, err) = removed.applyAddTxn(t.copy(id = oldId, ref = old.ref), now)
    if (added == null) return null to (err ?: "Couldn't change that entry.")
    val list = added.txns.drop(1).toMutableList().apply { add(idx.coerceAtMost(size), added.txns.first()) }
    return added.copy(txns = list) to null
}

/**
 * Pays a bill: with [fromJar] one spend linked to it leaves the jar; either way the bill moves to its
 * next date. [due] is the due date the person saw: if the bill has already moved past it, this
 * payment was already recorded and nothing happens (a notification button pressed twice).
 */
fun AppData.applyPayBill(id: String, fromJar: Boolean, now: Long = today(), due: Long? = null): Pair<AppData?, String?> {
    val b = bills.find { it.id == id } ?: return null to "That bill isn't there any more."
    if (b.done || (due != null && b.dueEpochDay != due)) return null to null
    val moved = copy(bills = bills.map { if (it.id == id) it.next() else it })
    if (!fromJar) return moved to null
    amountProblem(b.amount)?.let { return null to it }
    val c = b.amount.cents()
    val t = Txn(id = "bill-$id-${b.dueEpochDay}", epochDay = now, amount = c.pesos(), type = TxnType.OUT, category = b.category, note = b.name,
        ref = "bill:$id", minute = nowMinute())
    if (txns.any { it.id == t.id }) return null to null
    return moved.copy(txns = listOf(t) + moved.txns).jarPlus(-c) to null
}

/**
 * Moves money into a goal (positive) or back out (negative). From the jar it can't be more than
 * the jar holds; taking out can't be more than the goal holds.
 */
fun AppData.applyContribute(goalId: String, amount: Double, fromJar: Boolean, now: Long = today()): Pair<AppData?, String?> {
    val g = goals.find { it.id == goalId } ?: return null to "That goal isn't there any more."
    if (amount.isNaN() || amount.isInfinite() || amount.cents() == 0L) return null to "Enter an amount above zero."
    val want = amount.cents()
    val real = if (want < 0) -minOf(-want, g.saved.cents()) else want
    if (real == 0L) return null to "There's nothing in ${g.name} to take out."
    if (real > 0 && fromJar && real > jar.balance.cents()) return null to "Your jar only has ${money(jar.balance, settings.currency, false)}."
    if (kotlin.math.abs(real) > MAX_ENTRY_CENTS) return null to "That's more than Bitz can record in one entry."
    val nd = copy(goals = goals.map {
        if (it.id == goalId) it.copy(saved = (it.saved.cents() + real).pesos(), history = it.history + Deposit(now, real.pesos())) else it
    })
    return (if (fromJar) nd.jarPlus(-real) else nd) to null
}
