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
                ?.let(::applyRetention) ?: AppData()
            loaded = true
            if (legacy.exists()) { save(_data.value); legacy.delete() }
        }
    }

    /** Test-only: show [d] without touching storage. */
    fun setForPreview(d: AppData) { synchronized(this) { _data.value = d; loaded = true } }

    fun update(block: (AppData) -> AppData) {
        synchronized(this) { _data.value = block(_data.value) }
        val snapshot = _data.value
        io.launch { save(snapshot) }
        appCtx?.let { app.bitz.widget.Widgets.refresh(it) }
    }

    @Synchronized private fun save(d: AppData) {
        val tmp = File(file.parentFile, "bitz.dat.tmp")
        tmp.writeBytes(Vault.encrypt(json.encodeToString(AppData.serializer(), d).encodeToByteArray()))
        tmp.renameTo(file)
    }

    /** Automatic deletion: captured notifications after 30 days, security log after 90 days. */
    private fun applyRetention(d: AppData): AppData {
        val now = System.currentTimeMillis()
        return d.copy(
            inbox = d.inbox.filter { it.postedAt > now - 30L * 86_400_000 },
            audit = d.audit.filter { it.at > now - 90L * 86_400_000 }.take(300),
        )
    }

    fun log(event: String) = update { d -> d.copy(audit = (listOf(Audit(System.currentTimeMillis(), event)) + d.audit).take(300)) }

    /** Consent given for one source: start capturing from it. */
    fun link(source: String) = update { d ->
        d.copy(
            settings = d.settings.copy(
                captureSources = (d.settings.captureSources + source).distinct(),
                consents = d.settings.consents + (source to System.currentTimeMillis()),
            ),
            audit = listOf(Audit(System.currentTimeMillis(), "Linked ${app.bitz.link.Sources.name(source)} (consent given)")) + d.audit,
        )
    }

    /** Consent withdrawn: stop capturing and delete everything captured from that source. */
    fun unlink(source: String) = update { d ->
        d.copy(
            settings = d.settings.copy(captureSources = d.settings.captureSources - source, consents = d.settings.consents - source),
            inbox = d.inbox.filter { it.source != source },
            lastCapture = d.lastCapture - source,
            audit = listOf(Audit(System.currentTimeMillis(), "Cleared ${app.bitz.link.Sources.name(source)} Inbox items")) + d.audit,
        )
    }

    /** Wipes everything: data file, encryption key and all in-memory state. */
    fun eraseAll() {
        synchronized(this) { _data.value = AppData() }
        io.launch {
            synchronized(this@Repo) { file.delete(); File(file.parentFile, "bitz.dat.tmp").delete(); Vault.destroyKey() }
        }
    }

    fun exportJson(): String = Json { encodeDefaults = true; prettyPrint = true }
        .encodeToString(AppData.serializer(), _data.value)

    /**
     * Restores a backup only after checking it: size cap, every number finite and within a sane
     * range, no oversized strings or lists, and inbox snippets re-screened for codes / long numbers.
     */
    fun importJson(text: String): Boolean = runCatching {
        require(text.length <= 5_000_000) { "Backup too large" }
        validateBackup(json.parseToJsonElement(text))
        val raw = json.decodeFromString(AppData.serializer(), text)
        val d = raw.copy(inbox = raw.inbox
            .filterNot { app.bitz.link.Parser.isSensitive(it.text) }
            .map { it.copy(text = app.bitz.link.Parser.redact(it.text).take(220)) })
        update { applyRetention(d) }
        log("Backup restored")
    }.isSuccess

    // ---------- actions ----------

    private fun AppData.adjust(accountId: String?, delta: Double): AppData =
        if (accountId == null) this
        else copy(accounts = accounts.map { if (it.id == accountId) it.copy(balance = it.balance + delta) else it })

    fun addTxn(t: Txn) = update { d ->
        d.copy(txns = listOf(t) + d.txns).adjust(t.accountId, if (t.type == TxnType.IN) t.amount else -t.amount)
    }

    fun deleteTxn(id: String) = update { d ->
        val t = d.txns.find { it.id == id } ?: return@update d
        d.copy(txns = d.txns.filter { it.id != id })
            .adjust(t.accountId, if (t.type == TxnType.IN) -t.amount else t.amount)
    }

    fun transfer(fromId: String, toId: String, amount: Double) = update { d ->
        d.adjust(fromId, -amount).adjust(toId, amount)
    }

    fun upsertAccount(a: Account) = update { d ->
        d.copy(accounts = if (d.accounts.any { it.id == a.id }) d.accounts.map { if (it.id == a.id) a else it } else d.accounts + a)
    }
    fun deleteAccount(id: String) = update { d -> d.copy(accounts = d.accounts.filter { it.id != id }) }

    fun upsertBudget(b: Budget) = update { d ->
        d.copy(budgets = d.budgets.filter { it.id != b.id && it.category != b.category } + b)
    }
    fun deleteBudget(id: String) = update { d -> d.copy(budgets = d.budgets.filter { it.id != id }) }

    fun upsertDebt(x: Debt) = update { d ->
        d.copy(debts = if (d.debts.any { it.id == x.id }) d.debts.map { if (it.id == x.id) x else it } else d.debts + x)
    }
    fun deleteDebt(id: String) = update { d -> d.copy(debts = d.debts.filter { it.id != id }) }

    /** Marks an installment paid and, if an account is given, records the payment as an expense. */
    fun payInstallment(debtId: String, index: Int, accountId: String?) = update { d ->
        val debt = d.debts.find { it.id == debtId } ?: return@update d
        val inst = debt.schedule().getOrNull(index) ?: return@update d
        var nd = d.copy(debts = d.debts.map { if (it.id == debtId) it.copy(paid = (it.paid + index).distinct()) else it })
        if (accountId != null) {
            val t = Txn(epochDay = today(), amount = inst.amount, type = TxnType.OUT, category = "Loan payment",
                accountId = accountId, note = "${debt.name} · ${index + 1}/${debt.schedule().size}")
            nd = nd.copy(txns = listOf(t) + nd.txns).adjust(accountId, -inst.amount)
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
    fun payBill(id: String, accountId: String?) = update { d ->
        val b = d.bills.find { it.id == id } ?: return@update d
        var nd = d.copy(bills = d.bills.map { if (it.id == id) it.next() else it })
        if (accountId != null) {
            val t = Txn(epochDay = today(), amount = b.amount, type = TxnType.OUT, category = b.category,
                accountId = accountId, note = b.name)
            nd = nd.copy(txns = listOf(t) + nd.txns).adjust(accountId, -b.amount)
        }
        nd
    }

    fun upsertGoal(g: Goal) = update { d ->
        d.copy(goals = if (d.goals.any { it.id == g.id }) d.goals.map { if (it.id == g.id) g else it } else d.goals + g)
    }
    fun deleteGoal(id: String) = update { d -> d.copy(goals = d.goals.filter { it.id != id }) }
    /** Positive = save, negative = withdraw. Money moves out of / back into the chosen account. */
    fun contribute(goalId: String, amount: Double, accountId: String?) = update { d ->
        if (d.goals.none { it.id == goalId }) return@update d
        val nd = d.copy(goals = d.goals.map {
            if (it.id == goalId) it.copy(saved = maxOf(0.0, it.saved + amount), history = it.history + Deposit(today(), amount)) else it
        })
        nd.adjust(accountId, -amount)
    }

    fun upsertOrder(o: Order) = update { d ->
        d.copy(orders = if (d.orders.any { it.id == o.id }) d.orders.map { if (it.id == o.id) o else it } else d.orders + o)
    }
    fun deleteOrder(id: String) = update { d -> d.copy(orders = d.orders.filter { it.id != id }) }
    fun receiveOrder(id: String, accountId: String?) = update { d ->
        val o = d.orders.find { it.id == id } ?: return@update d
        var nd = d.copy(orders = d.orders.map { if (it.id == id) it.copy(status = OrderStatus.DELIVERED) else it })
        if (o.pay == OrderPay.COD && accountId != null) {
            val t = Txn(epochDay = today(), amount = o.amount, type = TxnType.OUT, category = "Shopping",
                accountId = accountId, note = o.item)
            nd = nd.copy(txns = listOf(t) + nd.txns).adjust(accountId, -o.amount)
        }
        nd
    }

    fun addCapture(c: Capture) = update { d ->
        // de-duplicate identical notifications and keep at most 30 days / 200 items
        if (d.inbox.any { it.text == c.text && it.source == c.source }) return@update d
        val cutoff = System.currentTimeMillis() - 30L * 86_400_000
        d.copy(
            inbox = (listOf(c) + d.inbox).filter { it.postedAt > cutoff }.take(200),
            lastCapture = d.lastCapture + (c.source to c.postedAt),
        )
    }
    fun dismissCapture(id: String) = update { d -> d.copy(inbox = d.inbox.filter { it.id != id }) }
    fun clearInbox() = update { d -> d.copy(inbox = emptyList()) }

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
