package app.bitz.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import kotlinx.coroutines.launch
import app.bitz.LocalUi
import app.bitz.data.*
import app.bitz.link.Sources

sealed interface Sheet {
    data class AddTxn(
        val type: TxnType = TxnType.OUT, val amount: Double = 0.0, val note: String = "",
        val source: String? = null, val captureId: String? = null, val edit: Txn? = null,
    ) : Sheet
    data class EditAccount(val account: Account? = null, val source: String? = null) : Sheet
    data class EditDebt(
        val debt: Debt? = null, val name: String = "", val amount: Double = 0.0, val due: Long? = null,
        val source: String? = null, val kind: DebtKind = DebtKind.LOAN, val captureId: String? = null,
    ) : Sheet
    data class EditBill(
        val bill: Bill? = null, val name: String = "", val amount: Double = 0.0, val due: Long? = null,
        val source: String? = null, val captureId: String? = null,
    ) : Sheet
    data class EditGoal(val goal: Goal? = null, val template: GoalTemplate? = null) : Sheet
    data class Contribute(val goalId: String, val withdraw: Boolean = false) : Sheet
    data class EditOrder(
        val order: Order? = null, val item: String = "", val amount: Double = 0.0, val eta: Long? = null,
        val source: String? = null, val captureId: String? = null,
    ) : Sheet
    data class EditBudget(val budget: Budget? = null) : Sheet
    data class Pay(val item: DueItem) : Sheet
    data object Transfer : Sheet
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SheetHost(sheet: Sheet, data: AppData, dismiss: () -> Unit) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val feel = rememberFeel()
    val close: () -> Unit = { scope.launch { state.hide() }.invokeOnCompletion { dismiss() } }
    ModalBottomSheet(
        onDismissRequest = { feel.close(); dismiss() }, sheetState = state,
        containerColor = MaterialTheme.colorScheme.background,
        shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
        dragHandle = { Box(Modifier.padding(top = 12.dp, bottom = 6.dp).size(width = 40.dp, height = 5.dp).clip(CircleShape).background(extra.hairline)) },
    ) {
      CompositionLocalProvider(LocalClose provides close) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp).padding(bottom = 28.dp).imePadding(),
        ) {
            when (sheet) {
                is Sheet.AddTxn -> TxnForm(sheet, data, dismiss)
                is Sheet.EditAccount -> AccountForm(sheet, data, dismiss)
                is Sheet.EditDebt -> DebtForm(sheet, data, dismiss)
                is Sheet.EditBill -> BillForm(sheet, data, dismiss)
                is Sheet.EditGoal -> GoalForm(sheet, dismiss)
                is Sheet.Contribute -> ContributeForm(sheet, data, dismiss)
                is Sheet.EditOrder -> OrderForm(sheet, dismiss)
                is Sheet.EditBudget -> BudgetForm(sheet, data, dismiss)
                is Sheet.Pay -> PayForm(sheet, data, dismiss)
                Sheet.Transfer -> TransferForm(data, dismiss)
            }
        }
      }
    }
}

@Composable
private fun FormTitle(title: String, sub: String? = null) {
    Text(title, style = MaterialTheme.typography.headlineMedium)
    if (sub != null) Text(sub, style = MaterialTheme.typography.bodyMedium, color = extra.muted, modifier = Modifier.padding(top = 4.dp))
    Spacer(Modifier.height(8.dp))
}

val LocalClose = staticCompositionLocalOf<() -> Unit> { {} }

@Composable
private fun FormActions(save: String, enabled: Boolean, sound: Feel.Kind = Feel.Kind.SELECT, onSave: () -> Unit, onDelete: (() -> Unit)? = null) {
    val close = LocalClose.current
    val feel = rememberFeel()
    Spacer(Modifier.height(22.dp))
    MorphButton(save, enabled = enabled, sound = sound, onDone = close, action = onSave)
    if (onDelete != null) {
        var confirm by remember { mutableStateOf(false) }
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { Text(
            if (confirm) "Tap again to delete" else "Delete",
            style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.error,
            modifier = Modifier.padding(top = 14.dp)
                .pressable(feedback = { if (confirm) it.error() else it.tap() }) { if (confirm) { onDelete(); close() } else confirm = true }
                .padding(8.dp),
        ) }
    }
}

private fun AppData.accountFor(source: String?): String? =
    accounts.firstOrNull { it.source == source && source != null && it.kind != AccountKind.CREDIT }?.id

@Composable
private fun TxnForm(s: Sheet.AddTxn, data: AppData, dismiss: () -> Unit) {
    val ui = LocalUi.current
    val e = s.edit
    var type by remember { mutableStateOf(e?.type ?: s.type) }
    var amount by remember { mutableStateOf((e?.amount ?: s.amount).plain()) }
    var cats = if (type == TxnType.OUT) Categories.expense else Categories.income
    var category by remember { mutableStateOf(e?.category ?: if (s.type == TxnType.OUT) "Food" else "Salary") }
    if (category !in cats) category = cats.first()
    var account by remember { mutableStateOf(e?.accountId ?: data.accountFor(s.source) ?: data.accounts.firstOrNull { it.kind != AccountKind.CREDIT }?.id) }
    var note by remember { mutableStateOf(e?.note ?: s.note) }
    var day by remember { mutableStateOf(e?.epochDay ?: today()) }

    FormTitle(if (e != null) "Edit entry" else if (type == TxnType.OUT) "Money out" else "Money in")
    Segmented(listOf(TxnType.OUT, TxnType.IN), type, { if (it == TxnType.OUT) "Expense" else "Income" }) { type = it }
    Spacer(Modifier.height(12.dp))
    Field(amount, { amount = it }, "Amount", number = true, prefix = data.settings.currency)
    FieldLabel("Category")
    ChoiceRow(cats, category, { it }) { category = it }
    AccountChooser(data.accounts.filter { it.kind != AccountKind.CREDIT }, account, { account = it },
        if (type == TxnType.OUT) "Paid from" else "Received in")
    Spacer(Modifier.height(12.dp))
    Field(note, { note = it }, "Note (optional)")
    DateField("Date", day, { day = it ?: today() })
    FormActions(
        "Save", amount.toAmount() > 0, sound = if (type == TxnType.IN) Feel.Kind.INCOME else Feel.Kind.SELECT,
        onSave = {
            if (e != null) Repo.deleteTxn(e.id)
            Repo.addTxn(Txn(id = e?.id ?: newId(), epochDay = day, amount = amount.toAmount(), type = type,
                category = category, accountId = account, note = note.trim()))
            s.captureId?.let { Repo.dismissCapture(it) }
            
        },
        onDelete = e?.let { { Repo.deleteTxn(it.id) } },
    )
}

@Composable
private fun AccountForm(s: Sheet.EditAccount, data: AppData, dismiss: () -> Unit) {
    val a = s.account
    var name by remember { mutableStateOf(a?.name ?: Sources.byKey(s.source)?.name ?: "") }
    var kind by remember { mutableStateOf(a?.kind ?: if (s.source != null) AccountKind.EWALLET else AccountKind.CASH) }
    var source by remember { mutableStateOf(a?.source ?: s.source) }
    var balance by remember { mutableStateOf(a?.balance?.plain() ?: "") }
    var limit by remember { mutableStateOf(a?.creditLimit?.plain() ?: "") }

    FormTitle(if (a == null) "Add account" else "Edit account", "Balances are entered by you — update them anytime.")
    Field(name, { name = it }, "Name", supporting = "e.g. GCash, GoTyme savings, SPayLater, Wallet cash")
    FieldLabel("Type")
    ChoiceRow(AccountKind.values().toList(), kind, { it.label }) { kind = it }
    FieldLabel("Linked app")
    ChoiceRow(listOf<String?>(null) + Sources.all.map { it.key }, source, { Sources.byKey(it)?.name ?: "None" }) { source = it }
    Spacer(Modifier.height(12.dp))
    if (kind == AccountKind.CREDIT) {
        Field(limit, { limit = it }, "Credit limit", number = true, prefix = data.settings.currency)
        Spacer(Modifier.height(8.dp))
        Field(balance, { balance = it }, "Available credit", number = true, prefix = data.settings.currency,
            supporting = "Track what you owe on it under Pay plans")
    } else {
        Field(balance, { balance = it }, "Current balance", number = true, prefix = data.settings.currency)
    }
    FormActions(
        "Save", name.isNotBlank(),
        onSave = {
            Repo.upsertAccount(Account(id = a?.id ?: newId(), name = name.trim(), kind = kind, source = source,
                balance = balance.toAmount(), creditLimit = limit.toAmount()))
        },
        onDelete = a?.let { { Repo.deleteAccount(it.id) } },
    )
}

@Composable
private fun DebtForm(s: Sheet.EditDebt, data: AppData, dismiss: () -> Unit) {
    val ui = LocalUi.current
    val d = s.debt
    var name by remember { mutableStateOf(d?.name ?: s.name) }
    var kind by remember { mutableStateOf(d?.kind ?: s.kind) }
    var source by remember { mutableStateOf(d?.source ?: s.source) }
    var principal by remember { mutableStateOf((d?.principal ?: s.amount).plain()) }
    var rateType by remember { mutableStateOf(d?.rateType ?: if (s.kind == DebtKind.BNPL) RateType.FLAT_MONTHLY else RateType.NONE) }
    var rate by remember { mutableStateOf(d?.ratePct?.plain() ?: "") }
    var term by remember { mutableStateOf((d?.termMonths ?: 1).toString()) }
    var first by remember { mutableStateOf(d?.firstDueEpochDay ?: s.due ?: addMonths(today(), 1)) }
    var fees by remember { mutableStateOf(d?.fees?.plain() ?: "") }
    val cur = data.settings.currency

    FormTitle(if (d == null) "New pay plan" else "Edit pay plan", "A loan, pay-later purchase, or money you owe.")
    Field(name, { name = it }, "What is it?", supporting = "e.g. SPayLater – Dec bill, GLoan, iPhone installment")
    FieldLabel("Type")
    ChoiceRow(DebtKind.values().toList(), kind, { it.label }) { kind = it }
    FieldLabel("From")
    ChoiceRow(listOf<String?>(null) + Sources.all.map { it.key }, source, { Sources.byKey(it)?.name ?: "Other" }) { source = it }
    Spacer(Modifier.height(12.dp))
    Field(principal, { principal = it }, "Amount borrowed / total to pay", number = true, prefix = cur)
    FieldLabel("Interest")
    ChoiceRow(RateType.values().toList(), rateType, { it.label }) { rateType = it }
    Text(rateType.hint, style = MaterialTheme.typography.bodySmall, color = extra.muted, modifier = Modifier.padding(top = 4.dp))
    if (rateType != RateType.NONE) {
        Spacer(Modifier.height(8.dp))
        Field(rate, { rate = it }, if (rateType == RateType.FLAT_MONTHLY) "Rate per month (%)" else "Rate per year (%)", number = true)
    }
    Spacer(Modifier.height(8.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Field(term, { term = it.filter(Char::isDigit) }, "Months to pay", number = true, modifier = Modifier.weight(1f))
        Field(fees, { fees = it }, "One-time fees", number = true, prefix = cur, modifier = Modifier.weight(1f))
    }
    FieldLabel("Quick terms")
    ChoiceRow(listOf(1, 3, 6, 12, 24, 36), term.toIntOrNull(), { "${it} mo" }) { term = it.toString() }
    DateField("First payment due", first, { first = it ?: first })

    val preview = Debt(name = name, principal = principal.toAmount(), rateType = rateType, ratePct = rate.toAmount(),
        termMonths = term.toIntOrNull()?.coerceIn(1, 600) ?: 1, firstDueEpochDay = first, fees = fees.toAmount())
    if (preview.principal > 0) {
        Spacer(Modifier.height(14.dp))
        BCard(color = extra.tint) {
            val sch = preview.schedule()
            Eyebrow("Your plan")
            Text("${money(sch.first().amount, cur)} × ${sch.size}", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(top = 4.dp))
            Text("Total ${money(preview.totalCost(), cur)} · interest & fees ${money(preview.totalCost() - preview.principal, cur)}",
                style = MaterialTheme.typography.bodySmall, color = extra.muted)
            if (rateType == RateType.FLAT_MONTHLY && preview.ratePct > 0)
                Text("≈ ${"%.0f".format(preview.approxApr())}% a year in real terms", style = MaterialTheme.typography.bodySmall, color = extra.negative)
        }
    }
    FormActions(
        "Save plan", name.isNotBlank() && principal.toAmount() > 0,
        onSave = {
            Repo.upsertDebt(preview.copy(id = d?.id ?: newId(), name = name.trim(), kind = kind, source = source,
                paid = d?.paid?.filter { it < preview.termMonths } ?: emptyList(), note = d?.note ?: ""))
            s.captureId?.let { Repo.dismissCapture(it) }
            ui.toast("Pay plan saved")
        },
        onDelete = d?.let { { Repo.deleteDebt(it.id); ui.back() } },
    )
}

@Composable
private fun BillForm(s: Sheet.EditBill, data: AppData, dismiss: () -> Unit) {
    val b = s.bill
    var name by remember { mutableStateOf(b?.name ?: s.name) }
    var amount by remember { mutableStateOf((b?.amount ?: s.amount).plain()) }
    var due by remember { mutableStateOf(b?.dueEpochDay ?: s.due ?: today()) }
    var repeat by remember { mutableStateOf(b?.repeat ?: Repeat.MONTHLY) }
    var category by remember { mutableStateOf(b?.category ?: "Bills") }
    var source by remember { mutableStateOf(b?.source ?: s.source) }

    FormTitle(if (b == null) "New bill" else "Edit bill", "Rent, electricity, internet, subscriptions…")
    Field(name, { name = it }, "Bill name")
    Spacer(Modifier.height(8.dp))
    Field(amount, { amount = it }, "Amount", number = true, prefix = data.settings.currency)
    DateField("Next due date", due, { due = it ?: due })
    FieldLabel("Repeats")
    ChoiceRow(Repeat.values().toList(), repeat, { it.label }) { repeat = it }
    FieldLabel("Category")
    ChoiceRow(Categories.expense, category, { it }) { category = it }
    FieldLabel("Paid through")
    ChoiceRow(listOf<String?>(null) + Sources.all.map { it.key }, source, { Sources.byKey(it)?.name ?: "Any" }) { source = it }
    FormActions(
        "Save bill", name.isNotBlank() && amount.toAmount() > 0,
        onSave = {
            Repo.upsertBill(Bill(id = b?.id ?: newId(), name = name.trim(), amount = amount.toAmount(), dueEpochDay = due,
                repeat = repeat, category = category, source = source))
            s.captureId?.let { Repo.dismissCapture(it) }
        },
        onDelete = b?.let { { Repo.deleteBill(it.id) } },
    )
}

@Composable
private fun GoalForm(s: Sheet.EditGoal, dismiss: () -> Unit) {
    val g = s.goal
    val tpl = s.template
    var name by remember { mutableStateOf(g?.name ?: tpl?.name ?: "") }
    var target by remember { mutableStateOf(g?.target?.plain() ?: tpl?.target?.plain() ?: "") }
    var saved by remember { mutableStateOf(g?.saved?.plain() ?: "") }
    var deadline by remember { mutableStateOf(g?.deadlineEpochDay ?: tpl?.months?.let { addMonths(today(), it) }) }
    FormTitle(if (g == null) "New savings goal" else "Edit goal", tpl?.blurb ?: "Emergency fund, new phone, travel, tuition…")
    if (g == null && tpl == null) {
        FieldLabel("Start from a challenge")
        ChoiceRow(goalTemplates, null, { it.name }) { t ->
            name = t.name; target = t.target.plain(); deadline = t.months?.let { addMonths(today(), it) }
        }
        Spacer(Modifier.height(8.dp))
    }
    Field(name, { name = it }, "Goal name")
    Spacer(Modifier.height(10.dp))
    Field(target, { target = it }, "Target amount", number = true, prefix = "₱")
    Spacer(Modifier.height(10.dp))
    Field(saved, { saved = it }, "Already saved", number = true, prefix = "₱")
    DateField("Target date (optional)", deadline, { deadline = it }, allowClear = true)
    val preview = Goal(name = name, target = target.toAmount(), saved = saved.toAmount(), deadlineEpochDay = deadline)
    if (preview.target > 0 && deadline != null && preview.saved < preview.target) {
        Spacer(Modifier.height(14.dp))
        BCard(color = extra.tint) {
            Eyebrow("Your plan")
            Text("${money(preview.monthlyNeeded(), "₱", false)} a month", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(top = 4.dp))
            Text("≈ ${money(preview.monthlyNeeded() / 4.33, "₱", false)} a week, or ${money(preview.monthlyNeeded() / 30.4, "₱", false)} a day",
                style = MaterialTheme.typography.bodySmall, color = extra.muted)
        }
    }
    FormActions(
        "Save goal", name.isNotBlank() && target.toAmount() > 0,
        onSave = {
            val start = saved.toAmount()
            Repo.upsertGoal(
                (g ?: Goal(name = "", target = 0.0)).copy(
                    name = name.trim(), target = target.toAmount(), saved = start, deadlineEpochDay = deadline,
                    history = g?.history ?: if (start > 0) listOf(Deposit(today(), start)) else emptyList(),
                )
            )
        },
        onDelete = g?.let { { Repo.deleteGoal(it.id) } },
    )
}

@Composable
private fun ContributeForm(s: Sheet.Contribute, data: AppData, dismiss: () -> Unit) {
    val ui = LocalUi.current
    val g = data.goals.find { it.id == s.goalId } ?: return
    var amount by remember { mutableStateOf(if (s.withdraw) "" else g.monthlyNeeded().takeIf { it > 0 }?.let { "%.0f".format(it) } ?: "") }
    var account by remember { mutableStateOf<String?>(null) }
    FormTitle(if (s.withdraw) "Take out from ${g.name}" else "Add to ${g.name}",
        "${money(g.saved, data.settings.currency)} of ${money(g.target, data.settings.currency)} saved")
    Field(amount, { amount = it }, "Amount", number = true, prefix = data.settings.currency)
    if (!s.withdraw) {
        FieldLabel("Quick amounts")
        ChoiceRow(listOf(50.0, 100.0, 500.0, 1000.0, 2000.0), amount.toAmount(), { money(it, "₱", false) }) { amount = it.plain() }
    }
    AccountChooser(data.accounts.filter { it.kind != AccountKind.CREDIT }, account, { account = it },
        if (s.withdraw) "Put back into" else "Move from")
    val milestone = if (s.withdraw) null else g.milestoneMessage(g.saved, g.saved + amount.toAmount())
    val sound = when { s.withdraw -> Feel.Kind.SELECT; milestone != null -> Feel.Kind.SUCCESS; else -> Feel.Kind.SAVE }
    FormActions(if (s.withdraw) "Withdraw" else "Save it", amount.toAmount() > 0, sound = sound, onSave = {
        val delta = if (s.withdraw) -amount.toAmount() else amount.toAmount()
        Repo.contribute(g.id, delta, account)
        if (!s.withdraw) ui.toast(g.milestoneMessage(g.saved, g.saved + delta) ?: "Saved ${money(delta, "₱", false)}. ${dailyMotivation()}")
    })
}

@Composable
private fun OrderForm(s: Sheet.EditOrder, dismiss: () -> Unit) {
    val o = s.order
    var item by remember { mutableStateOf(o?.item ?: s.item) }
    var amount by remember { mutableStateOf((o?.amount ?: s.amount).plain()) }
    var pay by remember { mutableStateOf(o?.pay ?: OrderPay.COD) }
    var status by remember { mutableStateOf(o?.status ?: OrderStatus.TO_SHIP) }
    var eta by remember { mutableStateOf(o?.etaEpochDay ?: s.eta) }
    var source by remember { mutableStateOf<String?>(o?.source ?: s.source ?: "shopee") }
    FormTitle(if (o == null) "Track an order" else "Edit order", "So cash-on-delivery never catches you short.")
    Field(item, { item = it }, "Item")
    FieldLabel("Store")
    ChoiceRow(listOf("shopee", "tiktok", "lazada", null), source, { Sources.byKey(it)?.name ?: "Other" }) { source = it }
    Spacer(Modifier.height(12.dp))
    Field(amount, { amount = it }, "Amount", number = true, prefix = "₱")
    FieldLabel("Payment")
    ChoiceRow(OrderPay.values().toList(), pay, { it.label }) { pay = it }
    FieldLabel("Status")
    ChoiceRow(OrderStatus.values().toList(), status, { it.label }) { status = it }
    DateField("Expected delivery", eta, { eta = it }, allowClear = true)
    FormActions(
        "Save order", item.isNotBlank(),
        onSave = {
            Repo.upsertOrder(Order(id = o?.id ?: newId(), item = item.trim(), source = source, amount = amount.toAmount(),
                pay = pay, status = status, etaEpochDay = eta))
            s.captureId?.let { Repo.dismissCapture(it) }
        },
        onDelete = o?.let { { Repo.deleteOrder(it.id) } },
    )
}

@Composable
private fun BudgetForm(s: Sheet.EditBudget, data: AppData, dismiss: () -> Unit) {
    val b = s.budget
    var category by remember { mutableStateOf(b?.category ?: Categories.expense.first { c -> data.budgets.none { it.category == c } }) }
    var limit by remember { mutableStateOf(b?.monthlyLimit?.plain() ?: "") }
    FormTitle(if (b == null) "Set a budget" else "Edit budget", "A monthly spending cap for one category.")
    FieldLabel("Category")
    ChoiceRow(Categories.expense, category, { it }) { category = it }
    Spacer(Modifier.height(12.dp))
    Field(limit, { limit = it }, "Monthly limit", number = true, prefix = data.settings.currency,
        supporting = "Spent so far this month: ${money(data.spentThisMonth(category), data.settings.currency)}")
    FormActions(
        "Save budget", limit.toAmount() > 0,
        onSave = { Repo.upsertBudget(Budget(id = b?.id ?: newId(), category = category, monthlyLimit = limit.toAmount())) },
        onDelete = b?.let { { Repo.deleteBudget(it.id) } },
    )
}

@Composable
private fun PayForm(s: Sheet.Pay, data: AppData, dismiss: () -> Unit) {
    val ui = LocalUi.current
    val it = s.item
    var account by remember { mutableStateOf(data.accountFor(it.source) ?: data.accounts.firstOrNull { a -> a.kind != AccountKind.CREDIT }?.id) }
    val cur = data.settings.currency
    FormTitle(
        when (it.kind) { DueKind.ORDER -> "Order received?"; else -> "Mark as paid" },
        "${it.title} · ${money(it.amount, cur)} · due ${it.epochDay.relative()}",
    )
    AccountChooser(data.accounts.filter { a -> a.kind != AccountKind.CREDIT }, account, { account = it },
        "Paid from (deducts the balance)")
    FormActions(if (it.kind == DueKind.ORDER) "Received & paid" else "Pay ${money(it.amount, cur)}", true, sound = Feel.Kind.COIN, onSave = {
        when (it.kind) {
            DueKind.BILL -> Repo.payBill(it.refId, account)
            DueKind.DEBT -> Repo.payInstallment(it.refId, it.installmentIndex, account)
            DueKind.ORDER -> Repo.receiveOrder(it.refId, account)
        }
        ui.toast("Nice — one less thing to pay")
    })
}

@Composable
private fun TransferForm(data: AppData, dismiss: () -> Unit) {
    val list = data.accounts.filter { it.kind != AccountKind.CREDIT }
    var from by remember { mutableStateOf(list.getOrNull(0)?.id) }
    var to by remember { mutableStateOf(list.getOrNull(1)?.id) }
    var amount by remember { mutableStateOf("") }
    FormTitle("Move money", "e.g. GoTyme → GCash, or cash-in to your wallet.")
    Field(amount, { amount = it }, "Amount", number = true, prefix = data.settings.currency)
    AccountChooser(list, from, { from = it }, "From", allowNone = false)
    AccountChooser(list, to, { to = it }, "To", allowNone = false)
    FormActions("Move", amount.toAmount() > 0 && from != null && to != null && from != to, onSave = {
        Repo.transfer(from!!, to!!, amount.toAmount())
    })
}
