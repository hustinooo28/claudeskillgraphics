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
    val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; prettyPrint = false }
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
            _data.value = text?.let { runCatching { json.decodeFromString(AppData.serializer(), it) }.getOrNull() }
                ?.let(::migrate)?.let(::applyRetention) ?: AppData()
            loaded = true
            if (legacy.exists()) { save(_data.value); legacy.delete() }
        }
    }

    /** Test-only: show [d] without touching storage. */
    fun setForPreview(d: AppData) { synchronized(this) { _data.value = d; loaded = true } }

    fun update(block: (AppData) -> AppData) {
        synchronized(this) { _data.value = Streaks.apply(block(_data.value)) }
        val snapshot = _data.value
        io.launch { save(snapshot) }
        appCtx?.let { app.bitz.widget.Widgets.refresh(it) }
    }

    @Synchronized private fun save(d: AppData) {
        val tmp = File(file.parentFile, "bitz.dat.tmp")
        tmp.writeBytes(Vault.encrypt(json.encodeToString(AppData.serializer(), d).encodeToByteArray()))
        tmp.renameTo(file)
    }

    /** 1.0.x kept balances in wallets. Bitz 1.1 keeps them in one jar. */
    internal fun migrate(d: AppData): AppData {
        if (d.schema >= 2) return d.copy(schema = 2, accounts = emptyList())
        val cash = d.accounts.filter { it.kind != AccountKind.CREDIT }.sumOf { it.balance }
        val full = if (cash > 0) (kotlin.math.ceil(cash * 1.5 / 1000) * 1000).coerceAtLeast(5000.0) else d.jar.full
        return d.copy(schema = 2, jar = d.jar.copy(balance = cash, full = full), accounts = emptyList())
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

    private fun AppData.toJar(delta: Double): AppData = copy(jar = jar.copy(balance = jar.balance + delta))

    /** Money in adds coins to the jar; money out takes them away. */
    fun addTxn(t: Txn) = update { d ->
        d.copy(txns = listOf(t) + d.txns).toJar(if (t.type == TxnType.IN) t.amount else -t.amount)
    }

    fun deleteTxn(id: String) = update { d ->
        val t = d.txns.find { it.id == id } ?: return@update d
        d.copy(txns = d.txns.filter { it.id != id }).toJar(if (t.type == TxnType.IN) -t.amount else t.amount)
    }

    fun setJar(j: Jar) = update { d -> d.copy(jar = j) }
    fun setProfile(p: Profile) = update { d -> d.copy(profile = p) }
    fun setPayPlan(p: PayPlan?) = update { d -> d.copy(payPlan = p) }

    /** "Nothing spent today": keeps the streak going on a no-spend day. */
    fun checkIn(day: Long = today()) = settings { s -> if (day in s.checkIns) s else s.copy(checkIns = (s.checkIns + day).sorted().takeLast(120)) }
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

    /** Marks an installment paid and, if [fromJar], records the payment and takes it out of the jar. */
    fun payInstallment(debtId: String, index: Int, fromJar: Boolean) = update { d ->
        val debt = d.debts.find { it.id == debtId } ?: return@update d
        val inst = debt.schedule().getOrNull(index) ?: return@update d
        var nd = d.copy(debts = d.debts.map { if (it.id == debtId) it.copy(paid = (it.paid + index).distinct()) else it })
        if (fromJar) {
            val t = Txn(epochDay = today(), amount = inst.amount, type = TxnType.OUT, category = "Loan payment",
                note = "${debt.name} · ${index + 1}/${debt.schedule().size}")
            nd = nd.copy(txns = listOf(t) + nd.txns).toJar(-inst.amount)
        }
        nd
    }
    fun unpayInstallment(debtId: String, index: Int) = update { d ->
        d.copy(debts = d.debts.map { if (it.id == debtId) it.copy(paid = it.paid - index) else it })
    }

    fun upsertBill(b: Bill) = update { d ->
        d.copy(bills = if (d.bills.any { it.id == b.id }) d.bills.map { if (it.id == b.id) b else it } else d.bills + b)
    }
    fun deleteBill(id: String) = update { d -> d.copy(bills = d.bills.filter { it.id != id }) }
    fun payBill(id: String, fromJar: Boolean) = update { d ->
        val b = d.bills.find { it.id == id } ?: return@update d
        var nd = d.copy(bills = d.bills.map { if (it.id == id) it.next() else it })
        if (fromJar) {
            val t = Txn(epochDay = today(), amount = b.amount, type = TxnType.OUT, category = b.category, note = b.name)
            nd = nd.copy(txns = listOf(t) + nd.txns).toJar(-b.amount)
        }
        nd
    }

    fun upsertGoal(g: Goal) = update { d ->
        d.copy(goals = if (d.goals.any { it.id == g.id }) d.goals.map { if (it.id == g.id) g else it } else d.goals + g)
    }
    fun deleteGoal(id: String) = update { d -> d.copy(goals = d.goals.filter { it.id != id }) }
    /** Positive = save, negative = withdraw. With [fromJar] the money moves out of / back into the main jar. */
    fun contribute(goalId: String, amount: Double, fromJar: Boolean) = update { d ->
        val g = d.goals.find { it.id == goalId } ?: return@update d
        val real = if (amount < 0) -min(-amount, g.saved) else amount
        val nd = d.copy(goals = d.goals.map {
            if (it.id == goalId) it.copy(saved = it.saved + real, history = it.history + Deposit(today(), real)) else it
        })
        if (fromJar) nd.toJar(-real) else nd
    }

    /**
     * Home's one-tap check-off: the goal gets the money, or the installment/bill is marked paid,
     * and the amount leaves the jar. Returns what changed so [undoCheckOff] can restore it.
     */
    fun checkOff(c: CheckOff, amount: Double = c.amount): CheckUndo? {
        var undo: CheckUndo? = null
        update { d ->
            when (c.kind) {
                CheckOff.Kind.GOAL -> {
                    val g = d.goals.find { it.id == c.refId } ?: return@update d
                    undo = CheckUndo(goal = g, fromJar = amount)
                    d.copy(goals = d.goals.map { if (it.id == g.id) it.copy(saved = it.saved + amount, history = it.history + Deposit(today(), amount)) else it })
                        .toJar(-amount)
                }
                CheckOff.Kind.LOAN -> {
                    val debt = d.debts.find { it.id == c.refId } ?: return@update d
                    val sched = debt.schedule()
                    val inst = sched.getOrNull(c.index)?.takeIf { !it.paid } ?: return@update d
                    val t = Txn(epochDay = today(), amount = inst.amount, type = TxnType.OUT, category = "Loan payment",
                        note = "${debt.name} · ${c.index + 1}/${sched.size}")
                    undo = CheckUndo(debt = debt, txnId = t.id, fromJar = inst.amount)
                    d.copy(debts = d.debts.map { if (it.id == debt.id) it.copy(paid = (it.paid + c.index).distinct()) else it },
                        txns = listOf(t) + d.txns).toJar(-inst.amount)
                }
                CheckOff.Kind.BILL -> {
                    val b = d.bills.find { it.id == c.refId } ?: return@update d
                    val t = Txn(epochDay = today(), amount = b.amount, type = TxnType.OUT, category = b.category, note = b.name)
                    undo = CheckUndo(bill = b, txnId = t.id, fromJar = b.amount)
                    d.copy(bills = d.bills.map { if (it.id == b.id) it.next() else it }, txns = listOf(t) + d.txns).toJar(-b.amount)
                }
            }
        }
        return undo
    }

    fun undoCheckOff(u: CheckUndo) = update { d ->
        d.copy(
            goals = u.goal?.let { g -> d.goals.map { if (it.id == g.id) g else it } } ?: d.goals,
            debts = u.debt?.let { x -> d.debts.map { if (it.id == x.id) x else it } } ?: d.debts,
            bills = u.bill?.let { b -> d.bills.map { if (it.id == b.id) b else it } } ?: d.bills,
            txns = u.txnId?.let { id -> d.txns.filter { it.id != id } } ?: d.txns,
        ).toJar(u.fromJar)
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
