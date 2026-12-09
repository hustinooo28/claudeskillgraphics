package app.bitz.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import app.bitz.LocalUi
import app.bitz.Route
import app.bitz.data.*
import java.time.LocalDate
import kotlinx.coroutines.delay

/**
 * Adding a loan, one question at a time:
 * what it is → its name → how you pay it → the amounts → the next due date → a check → what's next.
 *
 * Every step has one decision, most answers are a tap (with typing as the fallback), and the last
 * screen points to the natural next step: a repayment plan for all your loans.
 */
@Composable
fun LoanWizard(s: Sheet.EditDebt, data: AppData, startStep: Int = 0, startEach: String = "", startCount: String = "") {
    val ui = LocalUi.current
    val close = LocalClose.current
    val feel = rememberFeel()
    val cur = data.settings.currency
    val prefilled = s.name.isNotBlank()

    var step by remember { mutableIntStateOf(if (prefilled && startStep == 0) STEP_HOW else startStep) }
    var forward by remember { mutableStateOf(true) }
    var kind by remember { mutableStateOf(s.kind) }
    var name by remember { mutableStateOf(s.name) }
    // Most people know their installment ("₱1,250 × 6"), not the loan's maths: that's the default.
    var monthlyMode by remember { mutableStateOf(true) }
    var each by remember { mutableStateOf(startEach) }
    var count by remember { mutableStateOf(startCount) }
    var borrowed by remember { mutableStateOf(s.amount.plain()) }
    var term by remember { mutableStateOf("") }
    var hasInterest by remember { mutableStateOf(false) }
    var rateType by remember { mutableStateOf(RateType.FLAT_MONTHLY) }
    var rate by remember { mutableStateOf("") }
    var fees by remember { mutableStateOf("") }
    var first by remember { mutableStateOf(s.due ?: addMonths(today(), 1)) }
    var label by remember { mutableStateOf("") }
    var saved by remember { mutableStateOf<Debt?>(null) }

    fun go(to: Int) { forward = to > step; step = to }
    fun next() { feel.tap(); go(step + 1) }
    BackHandler(enabled = step in 1 until STEP_DONE) { feel.close(); go(step - 1) }

    val preview = if (monthlyMode) {
        val n = count.toIntOrNull()?.coerceIn(1, 600) ?: 1
        Debt(name = name.trim(), kind = kind, principal = each.toAmount() * n, rateType = RateType.NONE, termMonths = n, firstDueEpochDay = first)
    } else {
        Debt(name = name.trim(), kind = kind, principal = borrowed.toAmount(),
            rateType = if (hasInterest) rateType else RateType.NONE, ratePct = if (hasInterest) rate.toAmount() else 0.0,
            termMonths = term.toIntOrNull()?.coerceIn(1, 600) ?: 1, firstDueEpochDay = first, fees = if (hasInterest) fees.toAmount() else 0.0)
    }
    val amountsOk = if (monthlyMode) each.toAmount() > 0 && (count.toIntOrNull() ?: 0) >= 1
        else borrowed.toAmount() > 0 && (term.toIntOrNull() ?: 0) >= 1 && (!hasInterest || rate.toAmount() > 0)

    // Header: back, progress, step count.
    if (step < STEP_DONE) {
        Row(Modifier.fillMaxWidth().height(44.dp), verticalAlignment = Alignment.CenterVertically) {
            if (step > 0) RoundIcon(Icons.AutoMirrored.Outlined.ArrowBack, "Back", ink = false, size = 40.dp) { feel.close(); go(step - 1) }
            else Spacer(Modifier.width(40.dp))
            Spacer(Modifier.width(12.dp))
            val p by animateFloatAsState((step + 1f) / STEP_DONE, tween(300), label = "wizard")
            Bar(p, modifier = Modifier.weight(1f), height = 6.dp)
            Spacer(Modifier.width(12.dp))
            Text("${step + 1} of $STEP_DONE", style = MaterialTheme.typography.labelMedium, color = extra.muted)
        }
        Spacer(Modifier.height(14.dp))
    }

    AnimatedContent(
        step,
        transitionSpec = {
            val dir = if (forward) 1 else -1
            (slideInHorizontally(tween(260)) { it / 4 * dir } + fadeIn(tween(220))) togetherWith
                (slideOutHorizontally(tween(200)) { -it / 4 * dir } + fadeOut(tween(150)))
        },
        label = "loanStep",
    ) { st ->
        Column {
            when (st) {
                STEP_KIND -> {
                    Question("What do you owe?", "Pick the closest one. You can change it later.")
                    kinds.forEach { k ->
                        OptionCard(k.icon, k.title, k.example, selected = kind == k.kind) {
                            kind = k.kind
                            if (k.kind == DebtKind.PERSONAL) monthlyMode = false
                            next()
                        }
                    }
                }

                STEP_NAME -> {
                    Question("What do you call it?", "So you'll recognise it in your plan and reminders.")
                    val fr = remember { FocusRequester() }
                    Field(name, { name = it.take(40) }, "Name", modifier = Modifier.focusRequester(fr))
                    AutoFocus(fr)
                    FieldLabel("Or pick one")
                    ChoiceRow(nameIdeas(kind), name.takeIf { it in nameIdeas(kind) }, { it }) { name = it }
                    NextButton(enabled = name.isNotBlank()) { next() }
                }

                STEP_HOW -> {
                    Question("How do you pay it back?", "Choose what you know. Both work.")
                    OptionCard(Icons.Outlined.EventRepeat, "The same amount every month",
                        "Like ${cur}1,250 × 6. Most pay-later and installments work this way.", selected = monthlyMode) {
                        monthlyMode = true; next()
                    }
                    OptionCard(Icons.Outlined.Calculate, "I know how much I borrowed",
                        "Bitz works out the payments, with or without interest.", selected = !monthlyMode) {
                        monthlyMode = false; next()
                    }
                }

                STEP_AMOUNT -> {
                    val fr = remember { FocusRequester() }
                    if (monthlyMode) {
                        Question("How much is each payment?", "Check your app or bill for the amount due.")
                        Field(each, { each = it }, "Each payment", number = true, prefix = cur, modifier = Modifier.focusRequester(fr))
                        FieldLabel("How many payments are left?")
                        ChoiceRow(listOf(1, 2, 3, 4, 6, 12, 24), count.toIntOrNull(), { "$it" }) { count = it.toString() }
                        Spacer(Modifier.height(10.dp))
                        Field(count, { count = it.filter(Char::isDigit).take(3) }, "Payments left", number = true)
                    } else {
                        Question("How much did you borrow?", if (kind == DebtKind.PERSONAL) "Just the amount. No interest unless you agreed on some."
                            else "The amount you got, before interest.")
                        Field(borrowed, { borrowed = it }, "Amount borrowed", number = true, prefix = cur, modifier = Modifier.focusRequester(fr))
                        FieldLabel("Paid back over")
                        ChoiceRow(listOf(1, 3, 6, 12, 24, 36), term.toIntOrNull(), { if (it == 1) "1 month" else "$it months" }) { term = it.toString() }
                        FieldLabel("Is there interest?")
                        Segmented(listOf(false, true), hasInterest, { if (it) "Yes" else "No interest" }) { hasInterest = it }
                        AnimatedVisibility(hasInterest, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                            Column {
                                Spacer(Modifier.height(10.dp))
                                ChoiceRow(listOf(RateType.FLAT_MONTHLY, RateType.ANNUAL_AMORTIZED), rateType,
                                    { if (it == RateType.FLAT_MONTHLY) "% per month" else "% per year" }) { rateType = it }
                                Text(rateType.hint, style = MaterialTheme.typography.bodySmall, color = extra.muted, modifier = Modifier.padding(top = 6.dp))
                                Spacer(Modifier.height(10.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Field(rate, { rate = it }, "Rate (%)", number = true, modifier = Modifier.weight(1f))
                                    Field(fees, { fees = it }, "Fees (optional)", number = true, prefix = cur, modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }
                    AutoFocus(fr)
                    if (amountsOk) Text(
                        "${money(preview.schedule().first().amount, cur)} a month · ${money(preview.totalCost(), cur, false)} in total",
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 14.dp),
                    )
                    NextButton(enabled = amountsOk) { next() }
                }

                STEP_DUE -> {
                    Question("When is the next payment due?", "Bitz reminds you a day before.")
                    val picks = duePicks()
                    picks.forEach { (lbl, day) ->
                        OptionCard(Icons.Outlined.Event, lbl, day.pretty(), selected = first == day, compact = true) { first = day; next() }
                    }
                    DateField("Another date", first.takeIf { d -> picks.none { it.second == d } }, { it?.let { d -> first = d } })
                    NextButton(enabled = true) { next() }
                }

                STEP_CHECK -> {
                    Question("Does this look right?", "Tap a line to change it.")
                    val sch = preview.schedule()
                    BCard(color = extra.tint) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Monogram(name.ifBlank { "?" })
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(name, style = MaterialTheme.typography.titleMedium)
                                Text(kinds.first { it.kind == kind }.title, style = MaterialTheme.typography.bodySmall, color = extra.muted)
                            }
                        }
                        Spacer(Modifier.height(14.dp))
                        Text("${money(sch.first().amount, cur)} × ${sch.size}", style = MaterialTheme.typography.headlineSmall)
                        Text("Every month, from ${first.pretty()} to ${sch.last().dueEpochDay.pretty()}",
                            style = MaterialTheme.typography.bodyMedium, color = extra.muted)
                    }
                    Spacer(Modifier.height(10.dp))
                    ListCard {
                        CheckRow("What", kinds.first { it.kind == kind }.title) { go(STEP_KIND) }
                        Hairline(); CheckRow("Name", name) { go(STEP_NAME) }
                        Hairline(); CheckRow("Total to pay", money(preview.totalCost(), cur, false) +
                            if (preview.totalCost() - preview.principal > 0.5) " (incl. ${money(preview.totalCost() - preview.principal, cur, false)} interest & fees)" else "") { go(STEP_AMOUNT) }
                        Hairline(); CheckRow("First payment", first.pretty()) { go(STEP_DUE) }
                    }
                    if (!monthlyMode && hasInterest && rateType == RateType.FLAT_MONTHLY && preview.ratePct > 0)
                        Text("That's about ${"%.0f".format(preview.approxApr())}% a year in real terms.", style = MaterialTheme.typography.bodySmall,
                            color = extra.negative, modifier = Modifier.padding(top = 8.dp))
                    FieldLabel("Label (optional)")
                    ChoiceRow(listOf("") + Labels.presets, label, { it.ifBlank { "None" } }) { label = it }
                    Spacer(Modifier.height(20.dp))
                    PrimaryButton("Save loan", Modifier.fillMaxWidth()) {
                        val d = preview.copy(id = newId(), label = label)
                        Repo.upsertDebt(d)
                        saved = d
                        feel.success()
                        go(STEP_DONE)
                    }
                }

                else -> Done(data, saved, cur,
                    plan = { close(); ui.go(Route.Planner) },
                    another = {
                        name = ""; each = ""; count = ""; borrowed = ""; term = ""; rate = ""; fees = ""; hasInterest = false
                        label = ""; first = addMonths(today(), 1); saved = null; feel.tap(); go(STEP_KIND)
                    },
                    finish = close)
            }
        }
    }
}

private const val STEP_KIND = 0
private const val STEP_NAME = 1
private const val STEP_HOW = 2
private const val STEP_AMOUNT = 3
private const val STEP_DUE = 4
private const val STEP_CHECK = 5
private const val STEP_DONE = 6

private class KindOption(val kind: DebtKind, val icon: ImageVector, val title: String, val example: String)

private val kinds = listOf(
    KindOption(DebtKind.BNPL, Icons.Outlined.ShoppingBag, "Pay later or installment", "SPayLater, GGives, TikTok PayLater, Home Credit, a phone plan"),
    KindOption(DebtKind.LOAN, Icons.Outlined.AccountBalance, "A loan", "Salary, SSS, Pag-IBIG, bank or lending-app loan"),
    KindOption(DebtKind.CREDIT_CARD, Icons.Outlined.CreditCard, "Credit card", "A card balance you're paying down"),
    KindOption(DebtKind.PERSONAL, Icons.Outlined.People, "Money from someone", "Family, a friend, your Tita"),
    KindOption(DebtKind.OTHER, Icons.Outlined.MoreHoriz, "Something else", "Tuition, a bill split into parts…"),
)

private fun nameIdeas(k: DebtKind) = when (k) {
    DebtKind.BNPL -> listOf("SPayLater", "GGives", "TikTok PayLater", "Home Credit", "Phone installment")
    DebtKind.LOAN -> listOf("Salary loan", "SSS loan", "Pag-IBIG loan", "GLoan", "Bank loan")
    DebtKind.CREDIT_CARD -> listOf("Credit card", "Card installment")
    DebtKind.PERSONAL -> listOf("Mom", "Dad", "Tita", "A friend")
    DebtKind.OTHER -> listOf("Tuition", "Gadget", "Repairs")
}

/** Common due dates, so picking one is a tap: a week from now, the 15th, the 30th (or month end), a month from now. */
private fun duePicks(): List<Pair<String, Long>> {
    val now = LocalDate.now()
    val d15 = (if (now.dayOfMonth < 15) now else now.plusMonths(1)).withDayOfMonth(15)
    val end = now.withDayOfMonth(minOf(30, now.lengthOfMonth())).let { if (it.isAfter(now)) it else now.plusMonths(1).let { n -> n.withDayOfMonth(minOf(30, n.lengthOfMonth())) } }
    return listOf(
        "In a week" to now.plusDays(7).toEpochDay(),
        "On the 15th" to d15.toEpochDay(),
        (if (end.dayOfMonth == 30) "On the 30th" else "End of the month") to end.toEpochDay(),
        "A month from today" to now.plusMonths(1).toEpochDay(),
    ).distinctBy { it.second }.sortedBy { it.second }
}

@Composable
private fun Question(title: String, sub: String) {
    Text(title, style = MaterialTheme.typography.headlineMedium)
    Text(sub, style = MaterialTheme.typography.bodyMedium, color = extra.muted, modifier = Modifier.padding(top = 4.dp, bottom = 16.dp))
}

@Composable
private fun NextButton(enabled: Boolean, onClick: () -> Unit) {
    Spacer(Modifier.height(22.dp))
    PrimaryButton("Next", Modifier.fillMaxWidth(), enabled = enabled, onClick = onClick)
}

@Composable
private fun AutoFocus(fr: FocusRequester) {
    if (!Motion.entrance) return // static previews and tests
    LaunchedEffect(fr) { delay(320); runCatching { fr.requestFocus() } }
}

/** A big, tappable answer: icon, title, one line of examples. */
@Composable
fun OptionCard(icon: ImageVector, title: String, sub: String, selected: Boolean = false, compact: Boolean = false, onClick: () -> Unit) {
    BCard(Modifier.padding(bottom = 8.dp), onClick = onClick, padding = if (compact) 12.dp else 16.dp,
        color = if (selected) extra.tint else MaterialTheme.colorScheme.surfaceContainer) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(icon, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface, size = if (compact) 36.dp else 42.dp)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall, color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                Text(sub, style = MaterialTheme.typography.bodySmall, color = extra.muted)
            }
            Icon(Icons.Outlined.ChevronRight, null, tint = extra.muted)
        }
    }
}

@Composable
private fun CheckRow(label: String, value: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().pressable(scaleTo = 0.98f, onClick = onClick).padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = extra.muted, modifier = Modifier.width(110.dp))
        Text(value, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
        Icon(Icons.Outlined.Edit, "Change $label", tint = extra.muted, modifier = Modifier.size(16.dp))
    }
}

/** After saving: say what happened, then offer the one obvious next step. */
@Composable
private fun Done(data: AppData, d: Debt?, cur: String, plan: () -> Unit, another: () -> Unit, finish: () -> Unit) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Spacer(Modifier.height(8.dp))
        Box(Modifier.size(72.dp).clip(CircleShape).background(Palette.Gradient), contentAlignment = Alignment.Center) {
            Icon(Icons.Outlined.Check, null, tint = Color.White, modifier = Modifier.size(36.dp))
        }
        Text("Loan added", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(top = 14.dp))
        if (d != null) Text("${d.name} · ${money(d.schedule().first().amount, cur)} a month · next ${d.firstDueEpochDay.pretty()}",
            style = MaterialTheme.typography.bodyMedium, color = extra.muted, modifier = Modifier.padding(top = 4.dp))
    }
    Spacer(Modifier.height(20.dp))
    val open = data.debts.count { !it.isCleared() }
    BCard(color = extra.tint) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BitzyAvatar(30.dp); Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Eyebrow("Next step")
                Text(if (data.payPlan != null) "Check your repayment plan" else "Make a repayment plan", style = MaterialTheme.typography.titleSmall)
            }
        }
        Text(
            if (data.payPlan != null) "This loan is part of your weekly plan now. See if the weekly amount still fits."
            else "Bitzy turns ${if (open > 1) "your $open loans" else "your loans"} into one amount to set aside each week, sized so you still have enough to live on.",
            style = MaterialTheme.typography.bodySmall, color = extra.muted, modifier = Modifier.padding(top = 8.dp),
        )
    }
    Spacer(Modifier.height(16.dp))
    PrimaryButton(if (data.payPlan != null) "See my repayment plan" else "Make a repayment plan", Modifier.fillMaxWidth(), onClick = plan)
    Spacer(Modifier.height(10.dp))
    GhostButton("Add another loan", Modifier.fillMaxWidth(), onClick = another)
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Text("Done for now", style = MaterialTheme.typography.labelLarge, color = extra.muted,
            modifier = Modifier.padding(top = 10.dp).pressable(onClick = finish).padding(10.dp))
    }
}
