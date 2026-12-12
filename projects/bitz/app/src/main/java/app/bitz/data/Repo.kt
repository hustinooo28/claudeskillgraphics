package app.bitz.data

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import java.io.File
import kotlin.math.min

/**
 * Single source of truth. Everything lives in one JSON file in the app's private storage —
 * nothing is sent anywhere.
 */
object Repo {
    // coerceInputValues: a value this version no longer knows (such as the removed PIGGY jar shape) falls back
    // to the field's default instead of failing the whole load.
    val json = Json { ignoreUnknownKeys = true; coerceInputValues = true; encodeDefaults = true; prettyPrint = false }
    private val io = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var file: File
    private var appCtx: Context? = null
    private val _data = MutableStateFlow(AppData())
    val data: StateFlow<AppData> get() = _data
    @Volatile private var loaded = false

    fun init(ctx: Context) {
        if (loaded) return
        synchronized(this) {
            if (loaded) return
            appCtx = ctx.applicationContext
            file = File(ctx.applicationContext.filesDir, "bitz.dat")
            val legacy = File(ctx.applicationContext.filesDir, "bitz.json")
            val text = runCatching {
                when {
                    file.exists() -> file.readBytes().let { if (Vault.isEncrypted(it)) Vault.decrypt(it) else it }.decodeToString()
                    legacy.exists() -> legacy.readText()
                    else -> null
                }
            }.getOrNull()
            _data.value = (text?.let { runCatching { json.decodeFromString(AppData.serializer(), it) }.getOrNull() }
                ?.let(::migrate)?.let(::applyRetention)?.let(Setup::apply)?.let { Ranks.apply(it) } ?: AppData()).withLedger()
            loaded = true
            if (legacy.exists()) { save(_data.value); legacy.delete() }
        }
    }

    /** Test-only: show [d] without touching storage. */
    fun setForPreview(d: AppData) { synchronized(this) { _data.value = d.withLedger(); loaded = true } }

    /** Everyday changes: shown right away, saved in the background (always the latest state). */
    fun update(block: (AppData) -> AppData) {
        synchronized(this) { _data.value = Ranks.apply(Setup.apply(Streaks.apply(block(_data.value).withLedger()))) }
        io.launch { synchronized(this@Repo) { runCatching { persist(_data.value) } } }
        appCtx?.let { app.bitz.widget.Widgets.refresh(it) }
    }

    /** The app was opened: on a day without allowance that keeps the streak. Saves only if something changed. */
    fun openedToday() {
        val d = _data.value
        if (!d.settings.onboarded) return
        if (Streaks.openedApp(d) !== d) update { Streaks.openedApp(it) }
    }

    /** Writes the current data right away (for notification buttons, which may not live long enough for the background save). */
    fun saveNow() = synchronized(this) { persist(_data.value) }

    /** Test-only: replaces the file write (e.g. to make it fail). */
    @Volatile internal var writer: ((AppData) -> Unit)? = null

    private fun persist(d: AppData) {
        writer?.let { it(d); return }
        if (::file.isInitialized) save(d)
    }

    @Synchronized private fun save(d: AppData) {
        val tmp = File(file.parentFile, "bitz.dat.tmp")
        tmp.writeBytes(Vault.encrypt(json.encodeToString(AppData.serializer(), d).encodeToByteArray()))
        if (!tmp.renameTo(file)) throw java.io.IOException("Couldn't replace the data file")
    }

    /**
     * Money operations: the change is worked out, written to storage, and only then shown. If the
     * write fails nothing changes, so a payment is never reported (or shown) unless it was saved.
     * [block] returns the new data and a result, or null + a reason to reject it with no change.
     */
    private fun <T> commit(block: (AppData) -> Pair<AppData?, T>): T {
        val result: T
        synchronized(this) {
            val (changed, r) = block(_data.value)
            if (changed == null) return r
            val next = Ranks.apply(Setup.apply(Streaks.apply(changed.withLedger())))
            persist(next)   // throws → nothing below runs, the old state stays
            _data.value = next
            result = r
        }
        appCtx?.let { app.bitz.widget.Widgets.refresh(it) }
        return result
    }

    private fun AppData.audit(event: String) = copy(audit = (listOf(Audit(System.currentTimeMillis(), event)) + audit).take(300))

    /**
     * Records a loan payment through the ledger: validated (above zero, not more than the jar or
     * what's owed, not a repeat, not stale), saved, then shown. A repeat of the same request
     * changes nothing and gives back the first result.
     */
    fun repay(req: RepayRequest): RepayResult = try {
        commit { d ->
            when (val r = d.applyRepayment(req, today(), nowMinute())) {
                is RepayResult.Done -> if (r.duplicate) null to r
                    else r.data.audit("Loan payment ${money(r.repayment.amount, d.settings.currency)} recorded") to r
                is RepayResult.Rejected -> null to r
            }
        }.let { if (it is RepayResult.Done) it.copy(data = _data.value) else it }
    } catch (e: Exception) {
        RepayResult.Rejected(RepayError.SAVE_FAILED, "Couldn't save the payment, so nothing was recorded. Try again.")
    }

    /** Reverses a recorded payment as a separate operation (see [applyReversal]). */
    fun reverseRepayment(repaymentId: String, reason: String = ""): RepayResult = try {
        commit { d ->
            when (val r = d.applyReversal(repaymentId, today(), nowMinute(), reason = reason)) {
                is RepayResult.Done -> r.data.audit("Loan payment ${money(r.repayment.amount, d.settings.currency)} reversed") to r
                is RepayResult.Rejected -> null to r
            }
        }
    } catch (e: Exception) {
        RepayResult.Rejected(RepayError.SAVE_FAILED, "Couldn't save the reversal, so nothing changed. Try again.")
    }

    /**
     * Data versions:
     * - 1 → 2: 1.0.x kept balances in wallets; Bitz 1.1 keeps them in one jar.
     * - 2 → 3: streak days are recorded when "Did you do these?" is done, so days counted the old
     *   way are carried over, and an existing repayment plan gets a start date. Nothing is removed.
     */
    internal fun migrate(d0: AppData): AppData {
        var d = d0
        if (d.schema < 2) {
            val cash = d.accounts.filter { it.kind != AccountKind.CREDIT }.sumOf { it.balance }
            val full = if (cash > 0) (kotlin.math.ceil(cash * 1.5 / 1000) * 1000).coerceAtLeast(5000.0) else d.jar.full
            d = d.copy(schema = 2, jar = d.jar.copy(balance = cash, full = full))
        }
        if (d.schema < 3) {
            val days = Streaks.legacyActiveDays(d).sorted().takeLast(Streaks.MAX_DAYS)
            d = d.copy(schema = 3, settings = d.settings.copy(checkIns = days),
                payPlan = d.payPlan?.let { it.copy(since = it.since ?: weekStartOf(today())) })
        }
        return d.copy(accounts = emptyList())
    }

    /** Automatic deletion: security log after 90 days. */
    private fun applyRetention(d: AppData): AppData {
        val now = System.currentTimeMillis()
        return d.copy(audit = d.audit.filter { it.at > now - 90L * 86_400_000 }.take(300))
    }

    fun log(event: String) = update { d -> d.copy(audit = (listOf(Audit(System.currentTimeMillis(), event)) + d.audit).take(300)) }

    /** Wipes everything: data file, encryption key and all in-memory state. */
    fun eraseAll() {
        synchronized(this) { _data.value = AppData() }
        appCtx?.let { app.bitz.jar.CoinStore.deleteAll(it) }
        appCtx?.let { app.bitz.cart.CartPhotos.deleteAll(it) }
        io.launch {
            synchronized(this@Repo) { file.delete(); File(file.parentFile, "bitz.dat.tmp").delete(); Vault.destroyKey() }
        }
    }

    fun exportJson(): String = Json { encodeDefaults = true; prettyPrint = true }
        .encodeToString(AppData.serializer(), _data.value)

    /**
     * Restores a backup only after checking it: size cap, every number finite and within a sane
     * range, no oversized strings or lists. Photo coins aren't in backups, so their slots are cleared.
     */
    fun importJson(text: String): Boolean = runCatching {
        require(text.length <= 5_000_000) { "Backup too large" }
        validateBackup(json.parseToJsonElement(text))
        val raw = json.decodeFromString(AppData.serializer(), text)
        val d = migrate(raw).let { it.copy(settings = it.settings.copy(coinSlots = List(3) { CoinSlot() })) }
        update { applyRetention(d) }
        log("Backup restored")
    }.isSuccess

    // ---------- actions ----------


    /**
     * Records a spend or money in: validated, saved, then shown. Returns why it wasn't recorded, or
     * null when it was. The same entry twice (a double tap) is recorded once.
     */
    fun addTxn(t: Txn): String? = money { d -> d.applyAddTxn(t) }

    /** Changes an entry in one step (never a delete without the re-add). */
    fun editTxn(oldId: String, t: Txn): String? = money { d -> d.applyEditTxn(oldId, t) }

    /** Runs a money change through [commit]; a failed write becomes a plain message and changes nothing. */
    private fun money(block: (AppData) -> Pair<AppData?, String?>): String? = try {
        commit(block)
    } catch (e: Exception) { "Couldn't save it, so nothing changed. Try again." }

    /**
     * Puts something in this week's cart, optionally logged as a spend from the jar. Saved first,
     * then shown; returns why it wasn't added, or null when it was. A repeat of the same item is ignored.
     */
    fun addToCart(item: CartItem, spend: Boolean, category: String = "Shopping"): String? = try {
        commit { d -> d.applyAddToCart(item, spend, category) }
    } catch (e: Exception) { "Couldn't save it, so nothing was added. Try again." }

    /** Takes an item out of the cart; with [alsoSpend] its spend goes too (the money back to the jar). */
    fun removeFromCart(id: String, alsoSpend: Boolean): String? = try {
        commit { d -> d.applyRemoveFromCart(id, alsoSpend) to null }
    } catch (e: Exception) { "Couldn't save that. Try again." }

    /** How long recording a spend took; kept on this device only. */
    fun recordCapture(secs: Int) = update { d -> d.copy(stats = d.stats.withCapture(secs)) }

    /** Deletes an everyday entry. Ledger entries (loan payments, reversals) and reversed entries can't be deleted, only reversed. */
    fun canDelete(t: Txn): Boolean = !t.isLedgerEntry && t.id !in data.value.reversedTxnIds()

    fun deleteTxn(id: String): String? = money { d -> d.applyDeleteTxn(id) }

    fun setJar(j: Jar) = update { d -> d.copy(jar = j) }

    /** Other jars: validated, saved, then shown, like any money record. Null when done, else why not. */
    private fun jarOp(event: String, op: (AppData) -> JarResult): String? = try {
        commit { d -> when (val r = op(d)) { is JarResult.Done -> r.data.audit(event) to null; is JarResult.Rejected -> null to r.message } }
    } catch (e: Exception) { "Couldn't save that, so nothing changed. Try again." }
    fun addOtherJar(name: String, shape: JarShape, opening: Double) = jarOp("New jar: $name") { it.addOtherJar(name, shape, opening) }
    fun addJarEntry(jarId: String, type: TxnType, amount: Double, note: String) = jarOp("Jar entry") { it.addJarEntry(jarId, type, amount, note) }
    fun reverseJarEntry(jarId: String, entryId: String) = jarOp("Jar entry reversed") { it.reverseJarEntry(jarId, entryId) }
    /** Name, look and when it's full. Money isn't touched here. */
    fun editOtherJar(id: String, name: String, shape: JarShape, lid: LidStyle, full: Double) = update { d ->
        d.copy(otherJars = d.otherJars.map { if (it.id == id) it.copy(name = name.trim().ifEmpty { it.name }.take(24), shape = shape, lid = lid, full = if (full > 0) full else it.full) else it })
    }
    /** Removes a jar and its records (asked twice in the UI). Your own money isn't touched. */
    fun deleteOtherJar(id: String) = update { d -> d.copy(otherJars = d.otherJars.filter { it.id != id }) }
    fun setProfile(p: Profile) = update { d -> d.copy(profile = p) }
    /** A new plan starts today (its first week only asks for the allowance days left); a changed one keeps its start. */
    fun setPayPlan(p: PayPlan?) = update { d -> d.copy(payPlan = p?.let { it.copy(since = it.since ?: d.payPlan?.since ?: today()) }) }
    /** Moves the plan's pay day. The amount stays the same: it's never raised without you. */
    fun setPayDay(day: Int) = update { d -> d.copy(payPlan = d.payPlan?.copy(payDay = day.coerceIn(1, 7))) }

    /** The streak's daily goal: update the jar, or save [daily] to goals. Today is re-checked straight away. */
    fun setStreakGoal(rule: StreakRule, daily: Double) =
        settings { it.copy(streakRule = rule, streakSaveDaily = if (rule == StreakRule.SAVE) daily.coerceAtLeast(0.0) else it.streakSaveDaily) }
    fun celebrated() = settings { it.copy(freshUnlocks = emptyList()) }
    fun setDesign(id: String, on: Boolean) = settings { s ->
        if (id !in s.unlocked) s else s.copy(designsOn = if (on) (s.designsOn + id).distinct() else s.designsOn - id)
    }

    fun upsertBudget(b: Budget) = update { d ->
        d.copy(budgets = d.budgets.filter { it.id != b.id && it.category != b.category } + b)
    }
    fun deleteBudget(id: String) = update { d -> d.copy(budgets = d.budgets.filter { it.id != id }) }

    fun upsertDebt(x: Debt) = update { d ->
        d.copy(debts = if (d.debts.any { it.id == x.id }) d.debts.map { if (it.id == x.id) x else it } else d.debts + x)
    }
    fun deleteDebt(id: String) = update { d -> d.copy(debts = d.debts.filter { it.id != id }) }

    /**
     * Paying an installment. With [fromJar], what's left of it is recorded through the ledger (a
     * Bitz-tracked contribution: out of the jar, validated, saved first). Without, it's marked as
     * paid to the lender from money outside Bitz (lender-confirmed); nothing leaves the jar.
     */
    fun payInstallment(debtId: String, index: Int, fromJar: Boolean): RepayResult? {
        if (!fromJar) { confirmInstallment(debtId, index, true); return null }
        val inst = data.value.debts.find { it.id == debtId }?.schedule()?.getOrNull(index)
            ?: return RepayResult.Rejected(RepayError.NOT_FOUND, "That installment isn't there any more.")
        return repay(RepayRequest(newId(), RepaymentKind.INSTALLMENT, inst.leftCents, debtId = debtId, index = index, expectedLeftCents = inst.leftCents))
    }

    /** Lender-confirmed: you (un)mark an installment as paid to the lender. Moves no money; Bitz-tracked contributions stay. */
    fun confirmInstallment(debtId: String, index: Int, paid: Boolean) = update { d ->
        d.copy(debts = d.debts.map { if (it.id == debtId) it.copy(paid = if (paid) (it.paid + index).distinct() else it.paid - index) else it })
    }
    fun unpayInstallment(debtId: String, index: Int) = confirmInstallment(debtId, index, false)

    fun upsertBill(b: Bill) = update { d ->
        d.copy(bills = if (d.bills.any { it.id == b.id }) d.bills.map { if (it.id == b.id) b else it } else d.bills + b)
    }
    fun deleteBill(id: String) = update { d -> d.copy(bills = d.bills.filter { it.id != id }) }
    fun payBill(id: String, fromJar: Boolean, due: Long? = null): String? = money { d -> d.applyPayBill(id, fromJar, due = due) }

    fun upsertGoal(g: Goal) = update { d ->
        d.copy(goals = if (d.goals.any { it.id == g.id }) d.goals.map { if (it.id == g.id) g else it } else d.goals + g)
    }
    fun useSetAside(goalId: String, amount: Double): String? = money { d -> (d.useSetAside(goalId, amount, today()) ?: return@money null to "Nothing to use there.") to null }
    fun deleteGoal(id: String) = update { d -> d.copy(goals = d.goals.filter { it.id != id }) }
    /** Positive = save, negative = withdraw. With [fromJar] the money moves out of / back into the main jar. */
    fun contribute(goalId: String, amount: Double, fromJar: Boolean): String? = money { d -> d.applyContribute(goalId, amount, fromJar) }

    /**
     * Home's one-tap check-off. A loan or this week's plan payment goes through the ledger
     * ([repay]); a bill or goal is saved the same way (written first, then shown). Returns what
     * changed so it can be reversed, or why nothing was done.
     */
    fun checkOff(c: CheckOff, amount: Double = c.amount, requestId: String = newId()): CheckResult {
        c.repayRequest(requestId, amount)?.let { req ->
            return when (val r = repay(req)) {
                is RepayResult.Done -> CheckResult.Done(CheckUndo(txnId = r.repayment.txnId, fromJar = r.repayment.amount, repaymentId = r.repayment.id))
                is RepayResult.Rejected -> CheckResult.Failed(r.message)
            }
        }
        if (amount.cents() > data.value.jar.balance.cents())
            return CheckResult.Failed("Your jar has ${money(data.value.jar.balance.coerceAtLeast(0.0), data.value.settings.currency, false)}. Change the amount, or add funds first.")
        return try {
            commit { d -> d.applyCheckOff(c, amount, today())?.let { it.first to (CheckResult.Done(it.second) as CheckResult) }
                ?: (null to CheckResult.Failed("That's already done.")) }
        } catch (e: Exception) { CheckResult.Failed("Couldn't save, so nothing changed. Try again.") }
    }

    /** Several check-offs as one change (the allocation step after adding funds): all are saved, or none. */
    fun checkOffAll(items: List<Pair<CheckOff, Double>>): CheckResult = try {
        commit { d ->
            var acc = d
            for ((c, amt) in items) acc = acc.applyCheckOff(c, amt, today())?.first
                ?: return@commit null to CheckResult.Failed("${c.name} couldn't be recorded (already done, or not enough in the jar). Nothing was moved.")
            acc to (CheckResult.Done(CheckUndo(fromJar = items.sumOf { it.second })) as CheckResult)
        }
    } catch (e: Exception) { CheckResult.Failed("Couldn't save, so nothing was moved. Try again.") }

    /**
     * Reverses what a check-off did, as its own operation, keeping every original record: a loan
     * payment gets a reversal entry, a bill payment too (and the bill is due again), and money
     * saved to a goal goes back to the jar as a withdrawal in its history.
     */
    fun reverseCheckOff(u: CheckUndo): CheckResult {
        u.repaymentId?.let { id ->
            return when (val r = reverseRepayment(id)) {
                is RepayResult.Done -> CheckResult.Done(u)
                is RepayResult.Rejected -> CheckResult.Failed(r.message)
            }
        }
        return try {
            commit { d ->
                val now = today()
                val next = when {
                    u.bill != null && u.txnId != null -> d.applyBillReversal(u.txnId, u.bill, now, nowMinute())?.audit("Bill payment reversed")
                    u.goal != null -> d.goals.find { it.id == u.goal.id }?.let { g ->
                        val back = minOf(u.fromJar.cents(), g.saved.cents()).pesos()
                        d.copy(goals = d.goals.map { if (it.id == g.id) it.copy(saved = (it.saved.cents() - back.cents()).pesos(), history = it.history + Deposit(now, -back)) else it },
                            jar = d.jar.copy(balance = (d.jar.balance.cents() + back.cents()).pesos()))
                    }
                    else -> null
                }
                next to (if (next == null) CheckResult.Failed("That can't be reversed any more.") else CheckResult.Done(u))
            }
        } catch (e: Exception) { CheckResult.Failed("Couldn't save, so nothing changed. Try again.") }
    }

    fun setCoinSlot(index: Int, slot: CoinSlot) = settings { s ->
        val list = s.coinSlots.toMutableList().apply { while (size < 3) add(CoinSlot()) }
        list[index] = slot
        s.copy(coinSlots = list)
    }

    fun settings(block: (Settings) -> Settings) = update { d -> d.copy(settings = block(d.settings)) }

    internal fun validateBackup(e: kotlinx.serialization.json.JsonElement, depth: Int = 0) {
        require(depth < 12) { "Backup nested too deep" }
        when (e) {
            is kotlinx.serialization.json.JsonObject -> { require(e.size <= 200); e.values.forEach { validateBackup(it, depth + 1) } }
            is kotlinx.serialization.json.JsonArray -> { require(e.size <= 50_000); e.forEach { validateBackup(it, depth + 1) } }
            is kotlinx.serialization.json.JsonPrimitive -> if (e.isString) require(e.content.length <= 4_000) else {
                val n = e.content.toDoubleOrNull()
                if (n != null) require(n.isFinite() && kotlin.math.abs(n) <= 1e13) { "Bad number in backup" }
            }
            else -> Unit
        }
    }
}
