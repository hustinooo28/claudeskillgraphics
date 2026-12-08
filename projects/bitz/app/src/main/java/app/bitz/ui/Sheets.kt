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

sealed interface Sheet {
    data class AddTxn(val type: TxnType = TxnType.OUT, val amount: Double = 0.0, val note: String = "", val edit: Txn? = null) : Sheet
    data class EditDebt(val debt: Debt? = null, val name: String = "", val amount: Double = 0.0, val due: Long? = null,
                        val kind: DebtKind = DebtKind.LOAN) : Sheet
    data class EditBill(val bill: Bill? = null) : Sheet
    data class EditGoal(val goal: Goal? = null, val template: GoalTemplate? = null) : Sheet
    data class Contribute(val goalId: String, val withdraw: Boolean = false) : Sheet
    data class EditBudget(val budget: Budget? = null) : Sheet
    data class Pay(val item: DueItem) : Sheet
    data object EditProfile : Sheet
    data object EditJar : Sheet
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
                is Sheet.AddTxn -> TxnForm(sheet, data)
                is Sheet.EditDebt -> DebtForm(sheet, data)
                is Sheet.EditBill -> BillForm(sheet, data)
                is Sheet.EditGoal -> GoalForm(sheet, data)
                is Sheet.Contribute -> ContributeForm(sheet, data)
                is Sheet.EditBudget -> BudgetForm(sheet, data)
                is Sheet.Pay -> PayForm(sheet, data)
                Sheet.EditProfile -> ProfileForm(data)
                Sheet.EditJar -> JarForm(data)
            }
        }
      }
    }
}

@Composable
fun FormTitle(title: String, sub: String? = null) {
    Text(title, style = MaterialTheme.typography.headlineMedium)
    if (sub != null) Text(sub, style = MaterialTheme.typography.bodyMedium, color = extra.muted, modifier = Modifier.padding(top = 4.dp))
    Spacer(Modifier.height(8.dp))
}

val LocalClose = staticCompositionLocalOf<() -> Unit> { {} }

@Composable
fun FormActions(save: String, enabled: Boolean, sound: Feel.Kind = Feel.Kind.SELECT, onSave: () -> Unit, onDelete: (() -> Unit)? = null) {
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

/** "Take it from my jar" switch with the jar's balance, and a warning when there isn't enough. */
@Composable
fun JarSwitch(data: AppData, amount: Double, on: Boolean, title: String, onChange: (Boolean) -> Unit) {
    val cur = data.settings.currency
    Spacer(Modifier.height(12.dp))
    BCard(padding = 14.dp) {
        ToggleRow(title, "${data.jar.name} has ${money(data.jar.balance, cur)}", on, onChange = onChange)
        if (on && amount > data.jar.balance + 0.005) Text("That's more than what's in your jar.", style = MaterialTheme.typography.bodySmall,
            color = extra.negative, modifier = Modifier.padding(bottom = 6.dp))
    }
}

@Composable
private fun TxnForm(s: Sheet.AddTxn, data: AppData) {
    val e = s.edit
    var type by remember { mutableStateOf(e?.type ?: s.type) }
    var amount by remember { mutableStateOf((e?.amount ?: s.amount).plain()) }
    val incomeLabels = data.profile?.incomes?.map { it.label }.orEmpty()
    val cats = if (type == TxnType.OUT) Categories.expense else (incomeLabels + Categories.income).distinct()
    var category by remember { mutableStateOf(e?.category ?: if (s.type == TxnType.OUT) "Food" else cats.first()) }
    if (category !in cats) category = cats.first()
    var note by remember { mutableStateOf(e?.note ?: s.note) }
    var day by remember { mutableStateOf(e?.epochDay ?: today()) }
    val cur = data.settings.currency
    val amt = amount.toAmount()
    // Taking out more than the jar holds isn't possible (editing an entry gives its own amount back first).
    val available = data.jar.balance + (e?.let { if (it.type == TxnType.OUT) it.amount else -it.amount } ?: 0.0)
    val tooMuch = type == TxnType.OUT && amt > available + 0.005

    FormTitle(if (e != null) "Edit entry" else if (type == TxnType.OUT) "Take out" else "Add funds",
        if (type == TxnType.OUT) "Coins leave your jar." else "Coins drop into your jar.")
    Segmented(listOf(TxnType.IN, TxnType.OUT), type, { if (it == TxnType.OUT) "Take out" else "Add funds" }) { type = it }
    Spacer(Modifier.height(12.dp))
    Field(amount, { amount = it }, "Amount", number = true, prefix = cur,
        supporting = if (tooMuch) "Your jar only has ${money(available, cur)}" else "In your jar: ${money(data.jar.balance, cur)}")
    FieldLabel(if (type == TxnType.OUT) "What for" else "From")
    ChoiceRow(cats, category, { it }) { category = it }
    Spacer(Modifier.height(12.dp))
    Field(note, { note = it }, "Note (optional)")
    DateField("Date", day, { day = it ?: today() })
    FormActions(
        if (type == TxnType.IN) "Add to jar" else "Take out", amt > 0 && !tooMuch,
        sound = if (type == TxnType.IN) Feel.Kind.INCOME else Feel.Kind.COIN,
        onSave = {
            if (e != null) Repo.deleteTxn(e.id)
            Repo.addTxn(Txn(id = e?.id ?: newId(), epochDay = day, amount = amt, type = type, category = category, note = note.trim()))
        },
        onDelete = e?.let { { Repo.deleteTxn(it.id) } },
    )
}

@Composable
private fun DebtForm(s: Sheet.EditDebt, data: AppData) {
    val ui = LocalUi.current
    val d = s.debt
    var name by remember { mutableStateOf(d?.name ?: s.name) }
    var kind by remember { mutableStateOf(d?.kind ?: s.kind) }
    var label by remember { mutableStateOf(d?.label ?: "") }
    var principal by remember { mutableStateOf((d?.principal ?: s.amount).plain()) }
    var rateType by remember { mutableStateOf(d?.rateType ?: if (s.kind == DebtKind.BNPL) RateType.FLAT_MONTHLY else RateType.NONE) }
    var rate by remember { mutableStateOf(d?.ratePct?.plain() ?: "") }
    var term by remember { mutableStateOf((d?.termMonths ?: 1).toString()) }
    var first by remember { mutableStateOf(d?.firstDueEpochDay ?: s.due ?: addMonths(today(), 1)) }
    var fees by remember { mutableStateOf(d?.fees?.plain() ?: "") }
    val cur = data.settings.currency

    FormTitle(if (d == null) "New pay plan" else "Edit pay plan", "A loan, pay-later purchase, or money you owe.")
    Field(name, { name = it }, "What is it?", supporting = "e.g. Phone installment, tuition loan, money owed to Tita")
    FieldLabel("Type")
    ChoiceRow(DebtKind.values().toList(), kind, { it.label }) { kind = it }
    LabelPicker(label) { label = it }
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
            Repo.upsertDebt(preview.copy(id = d?.id ?: newId(), name = name.trim(), kind = kind, label = label.trim(),
                paid = d?.paid?.filter { it < preview.termMonths } ?: emptyList(), note = d?.note ?: ""))
            ui.toast("Pay plan saved")
        },
        onDelete = d?.let { { Repo.deleteDebt(it.id); ui.back() } },
    )
}

@Composable
private fun BillForm(s: Sheet.EditBill, data: AppData) {
    val b = s.bill
    var name by remember { mutableStateOf(b?.name ?: "") }
    var amount by remember { mutableStateOf(b?.amount?.plain() ?: "") }
    var due by remember { mutableStateOf(b?.dueEpochDay ?: today()) }
    var repeat by remember { mutableStateOf(b?.repeat ?: Repeat.MONTHLY) }
    var category by remember { mutableStateOf(b?.category ?: "Bills") }
    var label by remember { mutableStateOf(b?.label ?: "") }

    FormTitle(if (b == null) "New bill" else "Edit bill", "Rent, load, internet, tuition, subscriptions…")
    Field(name, { name = it }, "Bill name")
    Spacer(Modifier.height(8.dp))
    Field(amount, { amount = it }, "Amount", number = true, prefix = data.settings.currency)
    DateField("Next due date", due, { due = it ?: due })
    FieldLabel("Repeats")
    ChoiceRow(Repeat.values().toList(), repeat, { it.label }) { repeat = it }
    FieldLabel("Category")
    ChoiceRow(Categories.expense, category, { it }) { category = it }
    LabelPicker(label) { label = it }
    FormActions(
        "Save bill", name.isNotBlank() && amount.toAmount() > 0,
        onSave = {
            Repo.upsertBill(Bill(id = b?.id ?: newId(), name = name.trim(), amount = amount.toAmount(), dueEpochDay = due,
                repeat = repeat, category = category, label = label.trim()))
        },
        onDelete = b?.let { { Repo.deleteBill(it.id) } },
    )
}

@Composable
private fun GoalForm(s: Sheet.EditGoal, data: AppData) {
    val g = s.goal
    val tpl = s.template
    var name by remember { mutableStateOf(g?.name ?: tpl?.name ?: "") }
    var target by remember { mutableStateOf(g?.target?.plain() ?: tpl?.target?.plain() ?: "") }
    var saved by remember { mutableStateOf(g?.saved?.plain() ?: "") }
    var deadline by remember { mutableStateOf(g?.deadlineEpochDay ?: tpl?.months?.let { addMonths(today(), it) }) }
    var label by remember { mutableStateOf(g?.label ?: "") }
    var lid by remember { mutableStateOf(g?.lid ?: LidStyle.WOOD) }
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
    LabelPicker(label) { label = it }
    FieldLabel("Jar lid")
    ChoiceRow(LidStyle.values().toList(), lid, { it.label }) { lid = it }
    val preview = Goal(name = name, target = target.toAmount(), saved = saved.toAmount(), deadlineEpochDay = deadline)
    if (preview.target > 0 && deadline != null && preview.saved < preview.target) {
        Spacer(Modifier.height(14.dp))
        BCard(color = extra.tint) {
            Eyebrow("Your plan")
            Text("${money(preview.monthlyNeeded() / 4.33, "₱", false)} a week", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(top = 4.dp))
            Text("≈ ${money(preview.monthlyNeeded(), "₱", false)} a month, or ${money(preview.monthlyNeeded() / 30.4, "₱", false)} a day",
                style = MaterialTheme.typography.bodySmall, color = extra.muted)
        }
    }
    FormActions(
        "Save goal", name.isNotBlank() && target.toAmount() > 0,
        onSave = {
            val start = saved.toAmount()
            Repo.upsertGoal(
                (g ?: Goal(name = "", target = 0.0)).copy(
                    name = name.trim(), target = target.toAmount(), saved = start, deadlineEpochDay = deadline, label = label.trim(), lid = lid,
                    history = g?.history ?: if (start > 0) listOf(Deposit(today(), start)) else emptyList(),
                )
            )
        },
        onDelete = g?.let { { Repo.deleteGoal(it.id); JarSims.forget("goal-${it.id}") } },
    )
}

@Composable
private fun ContributeForm(s: Sheet.Contribute, data: AppData) {
    val ui = LocalUi.current
    val g = data.goals.find { it.id == s.goalId } ?: return
    val weekly = remember { data.weeklyPlan().lines.find { it.refId == g.id }?.weekly ?: 0.0 }
    var amount by remember { mutableStateOf(if (s.withdraw) "" else weekly.takeIf { it > 0 }?.let { "%.0f".format(kotlin.math.ceil(it)) } ?: "") }
    var fromJar by remember { mutableStateOf(true) }
    FormTitle(if (s.withdraw) "Take out from ${g.name}" else "Add to ${g.name}",
        "${money(g.saved, data.settings.currency)} of ${money(g.target, data.settings.currency)} saved")
    Field(amount, { amount = it }, "Amount", number = true, prefix = data.settings.currency)
    if (!s.withdraw) {
        FieldLabel("Quick amounts")
        ChoiceRow(listOf(50.0, 100.0, 500.0, 1000.0, 2000.0), amount.toAmount(), { money(it, "₱", false) }) { amount = it.plain() }
    }
    JarSwitch(data, if (s.withdraw) 0.0 else amount.toAmount(), fromJar, if (s.withdraw) "Put it back in ${data.jar.name}" else "Take it from ${data.jar.name}") { fromJar = it }
    val short = fromJar && !s.withdraw && amount.toAmount() > data.jar.balance + 0.005
    val milestone = if (s.withdraw) null else g.milestoneMessage(g.saved, g.saved + amount.toAmount())
    val sound = when { s.withdraw -> Feel.Kind.SELECT; milestone != null -> Feel.Kind.SUCCESS; else -> Feel.Kind.SAVE }
    FormActions(if (s.withdraw) "Withdraw" else "Save it", amount.toAmount() > 0 && !short, sound = sound, onSave = {
        val delta = if (s.withdraw) -amount.toAmount() else amount.toAmount()
        Repo.contribute(g.id, delta, fromJar)
        if (!s.withdraw) ui.toast(g.milestoneMessage(g.saved, g.saved + delta) ?: "Saved ${money(delta, "₱", false)}. ${dailyMotivation()}")
    })
}

@Composable
private fun BudgetForm(s: Sheet.EditBudget, data: AppData) {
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
private fun PayForm(s: Sheet.Pay, data: AppData) {
    val ui = LocalUi.current
    val it = s.item
    val cur = data.settings.currency
    var fromJar by remember { mutableStateOf(data.jar.balance + 0.005 >= it.amount) }
    FormTitle("Mark as paid", "${it.title} · ${money(it.amount, cur)} · due ${it.epochDay.relative()}")
    JarSwitch(data, it.amount, fromJar, "Pay from ${data.jar.name}") { fromJar = it }
    if (!fromJar) Text("Paid with money that isn't in your jar (e.g. someone paid for you). Your jar won't change.",
        style = MaterialTheme.typography.bodySmall, color = extra.muted, modifier = Modifier.padding(top = 8.dp))
    val short = fromJar && it.amount > data.jar.balance + 0.005
    FormActions("Pay ${money(it.amount, cur)}", !short, sound = Feel.Kind.COIN, onSave = {
        when (it.kind) {
            DueKind.BILL -> Repo.payBill(it.refId, fromJar)
            DueKind.DEBT -> Repo.payInstallment(it.refId, it.installmentIndex, fromJar)
        }
        ui.toast("Nice, one less thing to pay")
    })
}

@Composable
private fun ProfileForm(data: AppData) {
    val p = data.profile ?: Profile()
    var kind by remember { mutableStateOf(p.kind) }
    var name by remember { mutableStateOf(p.name) }
    val incomes = remember { mutableStateListOf<Income>().apply { addAll(p.incomes) } }
    FormTitle("You", "Bitz uses this to suggest what to save and pay each week.")
    ProfileEditor(kind, { kind = it }, name, { name = it }, incomes, data.settings.currency)
    FormActions("Save", true, onSave = {
        Repo.setProfile(Profile(kind, name.trim(), incomes.filter { it.amount > 0 && it.label.isNotBlank() }))
    })
}

/** Shared by onboarding and Settings: who you are + where your money comes from. */
@Composable
fun ProfileEditor(
    kind: ProfileKind, onKind: (ProfileKind) -> Unit,
    name: String, onName: (String) -> Unit,
    incomes: MutableList<Income>, cur: String,
    showName: Boolean = true,
) {
    if (showName) { Field(name, onName, "What should Bitz call you? (optional)"); Spacer(Modifier.height(4.dp)) }
    FieldLabel("You are a…")
    ProfileKind.values().forEach { k ->
        val on = k == kind
        BCard(Modifier.padding(bottom = 8.dp), padding = 14.dp, color = if (on) extra.tint else MaterialTheme.colorScheme.surface, onClick = {
            onKind(k)
            if (incomes.isEmpty()) incomes += Income(label = k.incomeLabel, amount = 0.0, freq = defaultFreq(k))
        }) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(k.label, style = MaterialTheme.typography.titleSmall, color = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                    Text(k.blurb, style = MaterialTheme.typography.bodySmall, color = extra.muted)
                }
                RadioButton(on, { onKind(k) }, colors = RadioButtonDefaults.colors(selectedColor = MaterialTheme.colorScheme.primary))
            }
        }
    }
    IncomeEditor(incomes, cur, kind)
}

fun defaultFreq(k: ProfileKind) = when (k) {
    ProfileKind.STUDENT -> Freq.WEEKLY
    ProfileKind.EMPLOYEE -> Freq.SEMI_MONTHLY
    ProfileKind.FREELANCER -> Freq.VARIES
    ProfileKind.BUSINESS -> Freq.WEEKLY
    ProfileKind.OTHER -> Freq.MONTHLY
}

@Composable
fun IncomeEditor(incomes: MutableList<Income>, cur: String, kind: ProfileKind) {
    FieldLabel("Your money comes from")
    incomes.forEachIndexed { i, inc ->
        BCard(Modifier.padding(bottom = 8.dp), padding = 14.dp) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Field(inc.label, { v -> incomes[i] = inc.copy(label = v.take(24)) }, "Source", modifier = Modifier.weight(1f))
                Field(inc.amount.plain(), { v -> incomes[i] = inc.copy(amount = v.toAmount()) }, "Amount", number = true, prefix = cur, modifier = Modifier.weight(1f))
            }
            Spacer(Modifier.height(6.dp))
            ChoiceRow(Freq.values().toList(), inc.freq, { it.label }) { f -> incomes[i] = inc.copy(freq = f) }
            if (incomes.size > 1) Text("Remove", style = MaterialTheme.typography.labelMedium, color = extra.muted,
                modifier = Modifier.padding(top = 6.dp).pressable { incomes.removeAt(i) }.padding(4.dp))
        }
    }
    GhostButton("Add another source", Modifier.fillMaxWidth()) {
        incomes += Income(label = if (incomes.isEmpty()) kind.incomeLabel else "", amount = 0.0, freq = Freq.MONTHLY)
    }
    val weekly = incomes.sumOf { it.amount * it.freq.perWeek }
    if (weekly > 0) Text("About ${money(weekly, cur, false)} a week · ${money(weekly * 52 / 12, cur, false)} a month",
        style = MaterialTheme.typography.bodySmall, color = extra.muted, modifier = Modifier.padding(top = 8.dp))
}

@Composable
private fun JarForm(data: AppData) {
    val j = data.jar
    val cur = data.settings.currency
    var name by remember { mutableStateOf(j.name) }
    var full by remember { mutableStateOf(j.full.plain()) }
    var lid by remember { mutableStateOf(j.lid) }
    FormTitle("Your jar", "Set how much makes it full. Coins scale to match.")
    Field(name, { name = it.take(24) }, "Name")
    Spacer(Modifier.height(10.dp))
    Field(full, { full = it }, "Full at", number = true, prefix = cur, supporting = "Now: ${money(j.balance, cur)}")
    FieldLabel("Quick picks")
    val weekly = data.profile?.weeklyIncome() ?: 0.0
    val picks = (listOfNotNull((weekly * 52 / 12).takeIf { it > 0 }?.let { kotlin.math.ceil(it / 500) * 500 }) +
        listOf(5000.0, 10000.0, 20000.0, 50000.0)).distinct()
    ChoiceRow(picks, full.toAmount(), { money(it, cur, false) }) { full = it.plain() }
    FieldLabel("Lid")
    ChoiceRow(LidStyle.values().toList(), lid, { it.label }) { lid = it }
    Spacer(Modifier.height(12.dp))
    val fill = if (full.toAmount() > 0) (j.balance / full.toAmount()).toFloat() else 0f
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        CoinJar("jar-preview", fill, lid, rememberCoinFaces(data.settings), Modifier.size(150.dp, 190.dp), coinsAcross = 6f)
    }
    FormActions("Save", name.isNotBlank() && full.toAmount() > 0, onSave = {
        Repo.setJar(j.copy(name = name.trim(), full = full.toAmount(), lid = lid))
    })
}
