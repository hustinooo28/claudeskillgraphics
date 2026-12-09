package app.bitz.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance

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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.Repeat
import kotlinx.coroutines.launch
import app.bitz.LocalUi
import app.bitz.data.*

sealed interface Sheet {
    data class AddTxn(val type: TxnType = TxnType.OUT, val amount: Double = 0.0, val note: String = "", val edit: Txn? = null) : Sheet
    data class EditDebt(val debt: Debt? = null, val name: String = "", val amount: Double = 0.0, val due: Long? = null,
                        val kind: DebtKind = DebtKind.LOAN) : Sheet
    data class EditBill(val bill: Bill? = null, val prefill: Bill? = null) : Sheet
    data class EditGoal(val goal: Goal? = null, val template: GoalTemplate? = null) : Sheet
    data class Contribute(val goalId: String, val withdraw: Boolean = false, val amount: Double? = null) : Sheet
    data class EditBudget(val budget: Budget? = null) : Sheet
    data class Pay(val item: DueItem) : Sheet
    data object EditProfile : Sheet
    data object EditJar : Sheet
    data object SafeToSpend : Sheet
    data class EditSetAside(val goal: Goal? = null) : Sheet
    data class UseSetAside(val goalId: String) : Sheet
    /** A day on the streak calendar: that day and week, and the week's cart. */
    data class Day(val day: Long) : Sheet
    data object AddToCart : Sheet
    data class CartItem(val id: String) : Sheet
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SheetHost(sheet: Sheet, data: AppData, dismiss: () -> Unit) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val feel = rememberFeel()
    val close: () -> Unit = { scope.launch { state.hide() }.invokeOnCompletion { dismiss() } }
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    ModalBottomSheet(
        onDismissRequest = { feel.close(); dismiss() }, sheetState = state,
        // Dark mode: the sheet sits on a lifted surface over a deeper scrim, so it stands out like it does in light mode.
        containerColor = if (dark) Palette.Coal else MaterialTheme.colorScheme.background,
        scrimColor = Color.Black.copy(alpha = if (dark) 0.62f else 0.32f),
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
                is Sheet.EditDebt -> if (sheet.debt == null) LoanWizard(sheet, data) else DebtForm(sheet, data)
                is Sheet.EditBill -> BillForm(sheet, data)
                is Sheet.EditGoal -> if (sheet.goal == null) GoalWizard(sheet, data) else GoalForm(sheet, data)
                is Sheet.Contribute -> ContributeForm(sheet, data)
                is Sheet.EditSetAside -> SetAsideForm(sheet, data)
                is Sheet.UseSetAside -> UseSetAsideForm(sheet, data)
                is Sheet.EditBudget -> BudgetForm(sheet, data)
                is Sheet.Pay -> PayForm(sheet, data)
                is Sheet.Day -> DayForm(sheet, data)
                is Sheet.AddToCart -> AddToCartForm(data)
                is Sheet.CartItem -> CartItemForm(sheet, data)
                Sheet.EditProfile -> ProfileForm(data)
                Sheet.EditJar -> JarForm(data)
                Sheet.SafeToSpend -> SafeToSpendSheet(data)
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
fun FormActions(save: String, enabled: Boolean, sound: Feel.Kind = Feel.Kind.SELECT, onSave: () -> Unit = {}, onDelete: (() -> Unit)? = null,
                onDone: (() -> Unit)? = null, run: (() -> String?)? = null) {
    val close = LocalClose.current
    val feel = rememberFeel()
    Spacer(Modifier.height(22.dp))
    // Money operations are validated and saved before they show as done.
    if (run != null) SubmitButton(save, enabled = enabled, sound = sound, onDone = onDone ?: close, run = run)
    else MorphButton(save, enabled = enabled, sound = sound, onDone = onDone ?: close, action = onSave)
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
internal fun TxnForm(s: Sheet.AddTxn, data: AppData) {
    val e = s.edit
    // Loan payments, reversals and reversed entries are part of the ledger: shown, reversible, never edited or deleted.
    if (e != null && !Repo.canDelete(e)) { LedgerEntry(e, data); return }
    var type by remember { mutableStateOf(e?.type ?: s.type) }
    var amount by remember { mutableStateOf((e?.amount ?: s.amount).plain()) }
    val incomeLabels = data.profile?.incomes?.map { it.label }.orEmpty()
    // Spending categories the user picks most come first.
    val outCats = remember { data.categoriesByUse(Categories.expense) }
    val cats = if (type == TxnType.OUT) outCats else (incomeLabels + Categories.income).distinct()
    var category by remember { mutableStateOf(e?.category ?: if (s.type == TxnType.OUT) outCats.first() else cats.first()) }
    if (category !in cats) category = cats.first()
    var note by remember { mutableStateOf(e?.note ?: s.note) }
    var day by remember { mutableStateOf(e?.epochDay ?: today()) }
    var repeat by remember { mutableStateOf(Repeat.NONE) }
    val ui = LocalUi.current
    val cur = data.settings.currency
    val amt = amount.toAmount()
    // Taking out more than the jar holds isn't possible (editing an entry gives its own amount back first).
    val available = data.jar.balance + (e?.let { if (it.type == TxnType.OUT) it.amount else -it.amount } ?: 0.0)
    val tooMuch = type == TxnType.OUT && amt > available + 0.005
    // After adding funds, the same sheet goes straight on to paying and saving with it.
    var added by remember { mutableStateOf<Double?>(null) }
    var opened by remember { mutableStateOf(System.currentTimeMillis()) }
    var count by remember { mutableStateOf(0) }
    added?.let { PutToWork(it); return }
    val close = LocalClose.current
    val quick = e == null && type == TxnType.OUT

    // One id per sheet: a double tap records the entry once.
    val entryId = remember { e?.id ?: newId() }
    fun save(): String? {
        val t = Txn(id = entryId, epochDay = day, amount = amt, type = type, category = category, note = note.trim(),
            minute = e?.minute ?: if (day == today()) nowMinute() else null)
        (if (e != null) Repo.editTxn(e.id, t) else Repo.addTxn(t))?.let { return it }
        if (quick && repeat == Repeat.NONE) Repo.recordCapture(((System.currentTimeMillis() - opened) / 1000).toInt())
        if (e == null && repeat != Repeat.NONE) {
            val next = if (repeat == Repeat.WEEKLY) day + 7 else addMonths(day, 1)
            if (type == TxnType.OUT) {
                Repo.upsertBill(Bill(name = note.trim().ifBlank { category }, amount = amt, dueEpochDay = next, repeat = repeat, category = category))
                ui.toast("Saved. Next one is planned for ${next.pretty()}.")
            } else {
                val p = data.profile ?: Profile()
                val freq = if (repeat == Repeat.WEEKLY) Freq.WEEKLY else Freq.MONTHLY
                if (p.incomes.none { it.label.equals(category, true) && it.freq == freq })
                    Repo.setProfile(p.copy(incomes = p.incomes + Income(label = category, amount = amt, freq = freq)))
                ui.toast("Saved, and added to your income.")
            }
        }
        return null
    }

    // One purpose: the amount. The switch on top, a big number in the middle, one row of picks, details folded away.
    if (e != null) FormTitle("Edit entry")
    else Segmented(listOf(TxnType.IN, TxnType.OUT), type, { if (it == TxnType.OUT) "Take out" else "Add money" }) { type = it }
    Spacer(Modifier.height(18.dp))
    val left = available + (if (type == TxnType.IN) amt else -amt)
    BigAmount(
        amount, { amount = it }, cur,
        note = when {
            count > 0 && amt <= 0 -> "$count added. Next one?"
            tooMuch -> "Your jar only has ${money(available, cur, false)}"
            amt <= 0 -> if (type == TxnType.IN) "Coins drop into your jar" else "Your jar has ${money(available, cur, false)}"
            else -> "Jar after: ${money(left, cur, false)}"
        },
        warn = tooMuch,
    )
    // One-tap picks: things recorded before (or your usual income), then round amounts.
    data class Pick(val label: String, val amount: Double, val category: String? = null, val note: String? = null)
    val picks = remember(type, data.txns.size) {
        if (type == TxnType.IN) {
            data.profile?.incomes.orEmpty().filter { it.amount > 0 }.map { Pick("${it.label} ${money(it.amount, cur, false)}", it.amount, it.label) } +
                listOf(100.0, 500.0, 1000.0).map { Pick(money(it, cur, false), it) }
        } else {
            val last = data.lastSpend()
            listOfNotNull(last?.let { Pick("Same as last", it.amount, it.category, it.note) }) +
                data.templates().filter { t -> last == null || !(t.category == last.category && t.amount == last.amount && t.note.equals(last.note.trim(), true)) }
                    .map { Pick(it.label, it.amount, it.category, it.note) } +
                quickAmounts.map { Pick(money(it, cur, false), it) }
        }.take(6)
    }
    if (e == null && picks.isNotEmpty()) {
        Spacer(Modifier.height(14.dp))
        PickChips(picks, { it.label }) { p -> amount = p.amount.plain(); p.category?.let { category = it }; p.note?.let { note = it } }
    }
    if (type == TxnType.OUT) {
        FieldLabel("What for")
        ChoiceRow(cats, category, { it }) { category = it }
    }
    var more by remember { mutableStateOf(e != null) }
    DetailChips(
        listOfNotNull(
            if (type == TxnType.IN) Icons.Outlined.Payments to category else null,
            Icons.Outlined.CalendarToday to (if (day == today()) "Today" else day.pretty()),
            Icons.Outlined.EditNote to note.trim().ifBlank { "Add a note" },
            if (e == null) Icons.Outlined.Repeat to (if (repeat == Repeat.NONE) "Once" else repeat.label) else null,
        ),
        more,
    ) { more = !more }
    androidx.compose.animation.AnimatedVisibility(more) {
        Column {
            if (type == TxnType.IN) {
                FieldLabel("From")
                ChoiceRow(cats, category, { it }) { category = it }
                Spacer(Modifier.height(12.dp))
            }
            Field(note, { note = it }, "Note (optional)")
            DateField("Date", day, { day = it ?: today() })
            if (e == null) {
                // Something regular? Spending becomes a bill (planned and reminded), income becomes an income source.
                FieldLabel("Does it repeat?")
                ChoiceRow(listOf(Repeat.NONE, Repeat.WEEKLY, Repeat.MONTHLY), repeat, { if (it == Repeat.NONE) "Just once" else it.label }) { repeat = it }
                if (repeat != Repeat.NONE) Text(
                    if (type == TxnType.OUT) "Bitz adds it to your bills, plans for it each ${if (repeat == Repeat.WEEKLY) "week" else "month"} and reminds you before it's due."
                    else "Bitz adds it to your income, so weekly plans and forecasts count on it.",
                    style = MaterialTheme.typography.bodySmall, color = extra.muted, modifier = Modifier.padding(top = 6.dp))
            }
        }
    }
    FormActions(
        if (type == TxnType.IN) "Add money" else "Save expense", amt > 0 && !tooMuch,
        sound = if (type == TxnType.IN) Feel.Kind.INCOME else Feel.Kind.COIN,
        run = { save() },
        onDelete = e?.let { { Repo.deleteTxn(it.id)?.let { err -> ui.toast(err) } } },
        onDone = {
            if (e == null && type == TxnType.IN && Repo.data.value.checkOffs().isNotEmpty()) added = amt else close()
        },
    )
    if (quick && amt > 0 && !tooMuch) {
        // Catching up on missed entries: save and keep the sheet open for the next one.
        val feel = rememberFeel()
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { Text(
            "Save and add another", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(top = 12.dp).pressable(feedback = { it.tap() }) {
                save(); feel.coin(); count++
                ui.toast("Saved ${money(amt, cur, false)} for $category")
                amount = ""; note = ""; repeat = Repeat.NONE; opened = System.currentTimeMillis()
            }.padding(8.dp),
        ) }
    }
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

    FormTitle(if (d == null) "New loan" else "Edit loan", "A loan, pay-later purchase, or money you owe.")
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
        "Save loan", name.isNotBlank() && principal.toAmount() > 0,
        onSave = {
            Repo.upsertDebt(preview.copy(id = d?.id ?: newId(), name = name.trim(), kind = kind, label = label.trim(),
                paid = d?.paid?.filter { it < preview.termMonths } ?: emptyList(), note = d?.note ?: ""))
            ui.toast("Loan saved")
        },
        onDelete = d?.let { { Repo.deleteDebt(it.id); ui.back() } },
    )
}

@Composable
private fun BillForm(s: Sheet.EditBill, data: AppData) {
    val b = s.bill
    val f = b ?: s.prefill
    var name by remember { mutableStateOf(f?.name ?: "") }
    var amount by remember { mutableStateOf(f?.amount?.plain() ?: "") }
    var due by remember { mutableStateOf(f?.dueEpochDay ?: today()) }
    var repeat by remember { mutableStateOf(f?.repeat ?: Repeat.MONTHLY) }
    var category by remember { mutableStateOf(f?.category ?: "Bills") }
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
    if (target.toAmount() > saved.toAmount()) {
        val advice = remember(target, saved, deadline, data) { data.goalAdvice(target.toAmount(), saved.toAmount(), deadline, name, exceptGoal = g?.id) }
        Spacer(Modifier.height(14.dp))
        GoalAdviceCard(advice, data.settings.currency, deadline) { deadline = it }
    }
    LabelPicker(label) { label = it }
    FieldLabel("Jar lid")
    ChoiceRow(LidStyle.values().toList(), lid, { it.label }) { lid = it }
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
    var amount by remember { mutableStateOf(if (s.withdraw) "" else s.amount?.let { "%.0f".format(it) } ?: weekly.takeIf { it > 0 }?.let { "%.0f".format(kotlin.math.ceil(it)) } ?: "") }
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
    FormActions(if (s.withdraw) "Withdraw" else "Save it", amount.toAmount() > 0 && !short, sound = sound, run = {
        val delta = if (s.withdraw) -amount.toAmount() else amount.toAmount()
        Repo.contribute(g.id, delta, fromJar) ?: run {
            if (!s.withdraw) ui.toast(g.milestoneMessage(g.saved, g.saved + delta) ?: "Saved ${money(delta, "₱", false)}. ${dailyMotivation()}")
            null
        }
    })
}

@Composable
private fun BudgetForm(s: Sheet.EditBudget, data: AppData) {
    val b = s.budget
    var category by remember { mutableStateOf(b?.category ?: Categories.expense.first { c -> data.budgets.none { it.category == c } }) }
    var limit by remember { mutableStateOf(b?.monthlyLimit?.plain() ?: "") }
    var period by remember { mutableStateOf(b?.period ?: BudgetPeriod.MONTH) }
    var rollover by remember { mutableStateOf(b?.rollover ?: false) }
    val cur = data.settings.currency
    FormTitle(if (b == null) "Set a budget" else "Edit budget", "A spending limit for one category. Bitzy warns you at 80%.")
    FieldLabel("Category")
    ChoiceRow(Categories.expense, category, { it }) { category = it }
    FieldLabel("Every")
    Segmented(BudgetPeriod.values().toList(), period, { it.label }) { period = it }
    Spacer(Modifier.height(12.dp))
    val st = data.budgetStatus(Budget(category = category, monthlyLimit = limit.toAmount().coerceAtLeast(0.01), period = period))
    // A starting point from what you actually spend: the last four weeks, scaled to the period.
    val usual = data.recentCategorySpend(category)?.let { it * when (period) { BudgetPeriod.DAY -> 1.0 / 7; BudgetPeriod.WEEK -> 1.0; BudgetPeriod.MONTH -> 4.33 } }
    Field(limit, { limit = it }, "Limit ${period.per}", number = true, prefix = cur,
        supporting = "Spent so far ${when (period) { BudgetPeriod.DAY -> "today"; BudgetPeriod.WEEK -> "this week"; BudgetPeriod.MONTH -> "this month" }}: ${money(st.spent, cur, false)}" +
            (usual?.let { " · you usually spend ${money(it, cur, false)} ${period.per}" } ?: ""))
    if (usual != null && usual > 0) {
        FieldLabel("Suggestions")
        val picks = listOf("Same as usual" to usual, "10% less" to usual * 0.9, "20% less" to usual * 0.8)
            .map { it.first to kotlin.math.ceil(it.second / 10) * 10 }.distinctBy { it.second }
        ChoiceRow(picks, picks.firstOrNull { it.second == limit.toAmount() }, { "${it.first} ${money(it.second, cur, false)}" }) { limit = it.second.plain() }
    }
    Spacer(Modifier.height(8.dp))
    val unit = when (period) { BudgetPeriod.DAY -> "day"; BudgetPeriod.WEEK -> "week"; BudgetPeriod.MONTH -> "month" }
    ToggleRow("Roll over what's left", "What you don't spend one $unit is added to the next", rollover) { rollover = it }
    FormActions(
        "Save budget", limit.toAmount() > 0,
        onSave = { Repo.upsertBudget(Budget(id = b?.id ?: newId(), category = category, monthlyLimit = limit.toAmount(), period = period, rollover = rollover)) },
        onDelete = b?.let { { Repo.deleteBudget(it.id) } },
    )
}

/**
 * A ledger entry: where a loan payment went (installment by installment) and, for one that
 * isn't reversed yet, a separate, confirmed "Reverse" operation. Nothing here deletes history.
 */
@Composable
private fun LedgerEntry(t: Txn, data: AppData) {
    val ui = LocalUi.current
    val close = LocalClose.current
    val cur = data.settings.currency
    val rep = data.repayments.find { t.ref == "repay:${it.id}" || t.ref == "reverse:${it.id}" }
    val isReversal = t.reversalOf != null
    FormTitle(if (isReversal) "Reversal" else if (rep != null) "Loan payment" else t.category,
        "${money(t.amount, cur)} · ${t.epochDay.pretty()}" + (t.minute?.let { " · %d:%02d".format(it / 60, it % 60) } ?: ""))
    if (t.note.isNotBlank()) Text(t.note, style = MaterialTheme.typography.bodyMedium)
    if (rep != null && !isReversal) {
        FieldLabel("Credited to")
        ListCard {
            rep.allocations.forEachIndexed { i, a ->
                if (i > 0) Hairline()
                val d = data.debts.find { it.id == a.debtId }
                ListRow(d?.name ?: "A loan you removed", "Installment ${a.index + 1}" +
                    if (a.principalCents > 0) " · ${money(a.principalCents.pesos(), cur)} of it pays back the loan" else " · interest and fees first",
                    money(a.cents.pesos(), cur))
            }
        }
        Text("A Bitz-tracked contribution: it left your jar and was credited to these installments. It isn't a lender-confirmed payment.",
            style = MaterialTheme.typography.bodySmall, color = extra.muted, modifier = Modifier.padding(top = 8.dp))
    }
    Spacer(Modifier.height(12.dp))
    when {
        isReversal -> Text("This entry reversed an earlier payment. Both stay in your history.",
            style = MaterialTheme.typography.bodySmall, color = extra.muted)
        rep?.reversed == true || t.id in data.reversedTxnIds() -> Pill("Reversed" + (rep?.reversedOn?.let { " ${it.pretty()}" } ?: ""), extra.muted)
        rep != null -> {
            var confirm by remember { mutableStateOf(false) }
            if (!confirm) GhostButton("Reverse this payment", Modifier.fillMaxWidth()) { confirm = true }
            else {
                BCard(color = extra.tint) {
                    Text("Reverse ${money(rep.amount, cur)}?", style = MaterialTheme.typography.titleSmall)
                    Text("It goes back into your jar and the installments lose this credit. A reversal entry is added; this payment stays in your history.",
                        style = MaterialTheme.typography.bodySmall, color = extra.muted, modifier = Modifier.padding(top = 4.dp))
                }
                FormActions("Yes, reverse it", true, sound = Feel.Kind.SELECT,
                    run = { (Repo.reverseRepayment(rep.id) as? RepayResult.Rejected)?.message },
                    onDone = { ui.toast("Reversed. ${money(rep.amount, cur, false)} is back in your jar."); close() })
            }
        }
    }
}

@Composable
private fun PayForm(s: Sheet.Pay, data: AppData) {
    val ui = LocalUi.current
    val it = s.item
    val cur = data.settings.currency
    val close = LocalClose.current
    var fromJar by remember { mutableStateOf(data.jar.balance + 0.005 >= it.amount) }
    // One id per opened sheet: a retry or a double tap can't record the payment twice.
    val requestId = remember { newId() }
    FormTitle("Mark as paid", "${it.title} · ${money(it.amount, cur)} · due ${it.epochDay.relative()}")
    JarSwitch(data, it.amount, fromJar, "Pay from ${data.jar.name}") { fromJar = it }
    Text(
        if (!fromJar) "Paid with money that isn't in your jar (e.g. someone paid for you). It's marked as paid to the lender; your jar won't change."
        else if (it.kind == DueKind.DEBT) "Recorded as a Bitz-tracked contribution: it leaves your jar and is credited to this installment. Bitz doesn't pay the lender for you."
        else "It leaves your jar and the bill moves to its next due date.",
        style = MaterialTheme.typography.bodySmall, color = extra.muted, modifier = Modifier.padding(top = 8.dp))
    val short = fromJar && it.amount > data.jar.balance + 0.005
    FormActions("Pay ${money(it.amount, cur)}", !short, sound = Feel.Kind.COIN, run = {
        val err = when {
            it.kind == DueKind.BILL -> Repo.payBill(it.refId, fromJar)
            !fromJar -> { Repo.confirmInstallment(it.refId, it.installmentIndex, true); null }
            else -> (Repo.repay(RepayRequest(requestId, RepaymentKind.INSTALLMENT, it.amount.cents(), debtId = it.refId,
                index = it.installmentIndex, expectedLeftCents = it.amount.cents())) as? RepayResult.Rejected)?.message
        }
        err
    }, onDone = { ui.toast("Nice, one less thing to pay"); close() })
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
            ChoiceRow(Freq.values().toList(), inc.freq, { it.label }) { f -> incomes[i] = inc.copy(freq = f, days = emptyList()) }
            // Daily or school-day allowance: which days does it actually come? Plans, Safe to spend and streaks follow these days.
            if (inc.freq == Freq.DAILY || inc.freq == Freq.SCHOOL_DAYS) {
                FieldLabel("Which days does it come?")
                WeekdayPicker(inc.allowanceDays()) { on ->
                    incomes[i] = when {
                        on.size == 7 -> inc.copy(freq = Freq.DAILY, days = emptyList())
                        on == (1..5).toSet() -> inc.copy(freq = Freq.SCHOOL_DAYS, days = emptyList())
                        else -> inc.copy(freq = Freq.DAILY, days = on.sorted())
                    }
                }
                Text("${money(inc.amount, cur, false)} × ${inc.allowanceDays().size} day${if (inc.allowanceDays().size == 1) "" else "s"} = ${money(inc.amount * inc.perWeek(), cur, false)} a week",
                    style = MaterialTheme.typography.bodySmall, color = extra.muted, modifier = Modifier.padding(top = 6.dp))
            }
            if (incomes.size > 1) Text("Remove", style = MaterialTheme.typography.labelMedium, color = extra.muted,
                modifier = Modifier.padding(top = 6.dp).pressable { incomes.removeAt(i) }.padding(4.dp))
        }
    }
    GhostButton("Add another source", Modifier.fillMaxWidth()) {
        incomes += Income(label = if (incomes.isEmpty()) kind.incomeLabel else "", amount = 0.0, freq = Freq.MONTHLY)
    }
    val weekly = incomes.sumOf { it.amount * it.perWeek() }
    if (weekly > 0) Text("About ${money(weekly, cur, false)} a week · ${money(weekly * 52 / 12, cur, false)} a month",
        style = MaterialTheme.typography.bodySmall, color = extra.muted, modifier = Modifier.padding(top = 8.dp))
}

/** Seven round toggles, Monday first. At least one day stays on. */
@Composable
fun WeekdayPicker(on: Set<Int>, onChange: (Set<Int>) -> Unit) {
    val names = listOf("M", "T", "W", "T", "F", "S", "S")
    val full = listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday")
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        (1..7).forEach { d ->
            val sel = d in on
            Box(
                Modifier.size(38.dp).pressable(scaleTo = 0.88f, feedback = { it.select() }) {
                    val next = if (sel) on - d else on + d
                    if (next.isNotEmpty()) onChange(next)
                }.clip(CircleShape).background(if (sel) MaterialTheme.colorScheme.primary else extra.panel)
                    .semantics { contentDescription = full[d - 1] + if (sel) ", on" else ", off" },
                contentAlignment = Alignment.Center,
            ) { Text(names[d - 1], style = MaterialTheme.typography.labelLarge, color = if (sel) androidx.compose.ui.graphics.Color.White else MaterialTheme.colorScheme.onSurface) }
        }
    }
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
