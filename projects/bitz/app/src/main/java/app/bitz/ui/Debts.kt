package app.bitz.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import app.bitz.LocalUi
import app.bitz.Route
import app.bitz.data.*

@Composable
fun DebtsScreen(data: AppData) {
    val ui = LocalUi.current
    val cur = data.settings.currency
    val open = data.debts.filter { !it.isCleared() }
    val cleared = data.debts.filter { it.isCleared() }
    val thisMonth = data.upcoming((monthEnd() - today()).toInt()).sumOf { it.amount }
    Page {
        item {
            ScreenTitle("Loans & bills", actions = {
                RoundIcon(Icons.Outlined.Add, "Add a loan") { ui.sheet(Sheet.EditDebt()) }
                TabActions()
            })
        }
        item {
            val sum = remember(data) { data.debtSummary() }
            // A plain card: the orange hero is kept for the jar and safe to spend.
            BCard(radius = 28.dp, padding = 20.dp) {
                Text("Debt left to pay", style = MaterialTheme.typography.bodyMedium, color = extra.muted)
                MoneyText(sum.remaining, cur, MaterialTheme.typography.displayLarge, decimals = false, modifier = Modifier.padding(top = 4.dp))
                if (sum.openLoans == 0) Text(if (thisMonth == 0.0) "No loans yet. Add one and Bitz plans the rest."
                    else "${money(thisMonth, cur, false)} in bills before ${monthEnd().pretty()}", style = MaterialTheme.typography.bodySmall, color = extra.muted)
                else {
                    Spacer(Modifier.height(12.dp))
                    Bar(sum.progress, MaterialTheme.colorScheme.primary, height = 8.dp)
                    Text("${money(sum.repaid, cur, false)} of ${money(sum.total, cur, false)} paid · ${(sum.progress * 100).toInt()}%",
                        style = MaterialTheme.typography.bodySmall, color = extra.muted, modifier = Modifier.padding(top = 6.dp))
                    sum.next?.let { n ->
                        val late = n.epochDay < today()
                        // What and when on the left, the amount on the right: nothing wraps mid-amount.
                        Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(n.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                                Text((if (late) "Late · " else "Next · ") + n.epochDay.relative(), style = MaterialTheme.typography.bodySmall,
                                    color = if (late) extra.negative else extra.muted)
                            }
                            Text(money(n.amount, cur, false), style = MaterialTheme.typography.titleSmall,
                                color = if (late) extra.negative else MaterialTheme.colorScheme.onSurface, modifier = Modifier.padding(start = 12.dp))
                        }
                    }
                    // Without a repayment plan, the end date on the lenders' schedules (the plan banner shows its own).
                    if (data.payPlan == null) sum.debtFreeDay?.let { free ->
                        Text("Debt-free around ${free.monthLabel()} on your lenders' schedules (estimate)",
                            style = MaterialTheme.typography.bodySmall, color = extra.muted, modifier = Modifier.padding(top = 4.dp))
                    }
                }
                Spacer(Modifier.height(16.dp))
                // One action here; the repayment plan has its own banner right below.
                val n = sum.next
                if (n != null) PrimaryButton("Record payment", Modifier.fillMaxWidth()) { ui.sheet(Sheet.Pay(n)) }
                else PrimaryButton("Add a loan", Modifier.fillMaxWidth()) { ui.sheet(Sheet.EditDebt()) }
            }
        }
        // The way to a repayment plan stays in view until there is one; then the plan itself does.
        item {
            if (data.payPlan == null || open.isEmpty()) LoanSteps(data, Modifier.padding(top = 12.dp))
            else RepaymentBanner(data, Modifier.padding(top = 12.dp))
        }
        if (open.isNotEmpty()) item { SectionHeader("Your loans", "Add") { ui.sheet(Sheet.EditDebt()) } }
        items(open, key = { it.id }) { d -> DebtCard(d, cur) { ui.go(Route.DebtDetail(d.id)) } }

        item { SectionHeader("Bills", "Add bill") { ui.sheet(Sheet.EditBill()) } }
        val bills = data.bills.filter { !it.done }.sortedBy { it.dueEpochDay }
        if (bills.isEmpty()) item {
            Text("Rent, Meralco, internet, Netflix… add them once and Bitz rolls them over each month.",
                style = MaterialTheme.typography.bodyMedium, color = extra.muted)
        } else item {
            ListCard {
                bills.forEachIndexed { i, b ->
                    if (i > 0) Hairline(56.dp)
                    DueRow(DueItem(DueKind.BILL, b.id, b.name, b.repeat.label, b.amount, b.dueEpochDay, b.label), cur) {
                        ui.sheet(Sheet.EditBill(b))
                    }
                }
            }
        }
        if (cleared.isNotEmpty()) {
            item { SectionHeader("Paid off 🎉") }
            items(cleared, key = { it.id }) { d -> DebtCard(d, cur) { ui.go(Route.DebtDetail(d.id)) } }
        }
    }
}

/**
 * A loan at a glance, with two bars: how much of the next installment is already covered, and how
 * much of the principal is repaid.
 */
@Composable
private fun DebtCard(d: Debt, cur: String, onClick: () -> Unit) {
    val sched = d.schedule()
    val next = sched.firstOrNull { !it.paid }
    val principalP = if (d.principal > 0) (d.principalRepaid() / d.principal).toFloat().coerceIn(0f, 1f) else 0f
    BCard(Modifier.padding(bottom = 12.dp), onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Monogram(d.name)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(d.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${sched.count { it.paid }} of ${sched.size} covered", style = MaterialTheme.typography.bodySmall, color = extra.muted)
                    if (d.label.isNotBlank()) { Spacer(Modifier.width(6.dp)); LabelChip(d.label) }
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text(money(d.remaining(), cur), style = MaterialTheme.typography.titleSmall)
                if (next != null) Text(
                    if (next.dueEpochDay < today()) "Late" else "Next " + next.dueEpochDay.relative(),
                    style = MaterialTheme.typography.bodySmall, color = if (next.dueEpochDay < today()) extra.negative else extra.muted,
                )
            }
        }
        if (next != null) {
            Spacer(Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Next installment", style = MaterialTheme.typography.labelMedium, color = extra.muted, modifier = Modifier.weight(1f))
                if (next.coveredRatio >= 1f) CoveredChip()
                else Text("${money(next.credited, cur, false)} of ${money(next.amount, cur, false)}", style = MaterialTheme.typography.labelMedium)
            }
            Bar(next.coveredRatio, MaterialTheme.colorScheme.primary, Modifier.padding(top = 5.dp), height = 6.dp)
        }
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Borrowed amount paid back", style = MaterialTheme.typography.labelMedium, color = extra.muted, modifier = Modifier.weight(1f))
            Text("${money(d.principalRepaid(), cur, false)} of ${money(d.principal, cur, false)}", style = MaterialTheme.typography.labelMedium)
        }
        Bar(principalP, MaterialTheme.colorScheme.primary, Modifier.padding(top = 5.dp), height = 6.dp)
    }
}

@Composable
private fun CoveredChip() {
    Row(Modifier.clip(CircleShape).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)).padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Outlined.Check, null, Modifier.size(12.dp), tint = MaterialTheme.colorScheme.primary)
        Text(" Covered", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
    }
}

@Composable
fun DebtDetailScreen(data: AppData, id: String) {
    val ui = LocalUi.current
    val cur = data.settings.currency
    val d = data.debts.find { it.id == id } ?: run { LaunchedEffect(Unit) { ui.back() }; return }
    val sched = d.schedule()
    Page {
        item {
            ScreenTitle(d.name, listOf(d.kind.label, d.label).filter { it.isNotBlank() }.joinToString(" · "), onBack = ui.back, actions = {
                RoundIcon(Icons.Outlined.Edit, "Edit", ink = false) { ui.sheet(Sheet.EditDebt(d)) }
            })
        }
        item {
            BCard(radius = 28.dp, padding = 20.dp) {
                Eyebrow("Debt left to pay")
                Text(money(d.remaining(), cur), style = MaterialTheme.typography.displayMedium)
                Spacer(Modifier.height(10.dp))
                Bar(if (d.principal > 0) (d.principalRepaid() / d.principal).toFloat() else 0f, MaterialTheme.colorScheme.primary)
                Text("${money(d.principalRepaid(), cur, false)} of the ${money(d.principal, cur, false)} borrowed paid back",
                    style = MaterialTheme.typography.bodySmall, color = extra.muted, modifier = Modifier.padding(top = 6.dp))
                Spacer(Modifier.height(12.dp))
                Row {
                    Column(Modifier.weight(1f)) { Eyebrow("Borrowed"); Text(money(d.principal, cur, false), style = MaterialTheme.typography.titleMedium) }
                    Column(Modifier.weight(1f)) { Eyebrow("Interest+fees"); Text(money(d.totalCost() - d.principal, cur, false), style = MaterialTheme.typography.titleMedium) }
                    Column(Modifier.weight(1f)) { Eyebrow("Real rate/yr"); Text("${"%.1f".format(d.approxApr())}%", style = MaterialTheme.typography.titleMedium) }
                }
            }
        }
        if (!d.isCleared()) item { ExtraPaymentCard(d, cur) }
        item { SectionHeader("Payment schedule") }
        item {
            ListCard {
                sched.forEachIndexed { i, inst ->
                    if (i > 0) Hairline(56.dp)
                    val late = !inst.paid && inst.dueEpochDay < today()
                    Row(
                        Modifier.fillMaxWidth().pressable(scaleTo = 0.98f) {
                            when {
                                // Lender-confirmed: tapping takes the confirmation back. Money moved by Bitz is untouched.
                                inst.confirmed -> Repo.confirmInstallment(d.id, inst.index, false)
                                // Covered by contributions: tapping records that the lender confirmed it. No money moves.
                                inst.paid -> { Repo.confirmInstallment(d.id, inst.index, true); ui.toast("Marked as confirmed by ${d.name}") }
                                else -> ui.sheet(Sheet.Pay(DueItem(DueKind.DEBT, d.id, d.name, "Installment ${i + 1} of ${sched.size}",
                                    inst.left, inst.dueEpochDay, d.label, inst.index)))
                            }
                        }.padding(horizontal = 8.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            when { inst.confirmed -> Icons.Outlined.Verified; inst.paid -> Icons.Outlined.CheckCircle; else -> Icons.Outlined.RadioButtonUnchecked }, null,
                            tint = if (inst.paid) extra.positive else if (late) extra.negative else extra.muted,
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text("${i + 1}. ${inst.dueEpochDay.pretty()}", style = MaterialTheme.typography.titleSmall)
                            Text(
                                when {
                                    inst.confirmed -> "Confirmed by lender"
                                    inst.paid -> "Covered by Bitz"
                                    inst.credited > 0 -> "${money(inst.credited, cur, false)} covered · ${money(inst.left, cur, false)} to go" +
                                        if (late) " · late" else " · ${inst.dueEpochDay.relative()}"
                                    late -> "Late · was due ${inst.dueEpochDay.pretty()}"
                                    else -> inst.dueEpochDay.relative()
                                },
                                style = MaterialTheme.typography.bodySmall, color = if (late) extra.negative else extra.muted)
                            if (!inst.paid && inst.credited > 0) Bar(inst.coveredRatio, MaterialTheme.colorScheme.primary, Modifier.padding(top = 4.dp), height = 4.dp)
                        }
                        Spacer(Modifier.width(8.dp))
                        Text(money(inst.amount, cur), style = MaterialTheme.typography.titleSmall,
                            color = if (inst.paid) extra.muted else MaterialTheme.colorScheme.onSurface)
                    }
                }
            }
            Text("Tap to pay · tap a covered one when the lender confirms", style = MaterialTheme.typography.bodySmall,
                color = extra.muted, modifier = Modifier.padding(top = 8.dp))
        }
    }
}
/** "What if I pay extra?" Ends sooner; interest saving only shown when it's certain. */
@Composable
private fun ExtraPaymentCard(d: Debt, cur: String) {
    val unpaid = d.schedule().filter { !it.paid }
    val options = listOf(500.0, 1000.0, 2000.0, 5000.0).filter { it < d.remaining() + unpaid.lastOrNull()?.amount.orZero() }.ifEmpty { listOf(d.remaining()) }
    var pick by remember(d.id) { mutableStateOf(options.first()) }
    val p = remember(d, pick) { d.extraPaymentPreview(pick) }
    SectionHeader("Pay extra?")
    BCard {
        ChoiceRow(options, pick, { money(it, cur, false) }) { pick = it }
        Spacer(Modifier.height(12.dp))
        Text(
            when {
                p.installmentsSooner == 0 -> "${money(pick, cur, false)} is less than one installment, so the end date stays ${p.oldDoneDay?.pretty() ?: "the same"}. It still lowers what's left."
                p.newDoneDay == null -> "That clears ${d.name} completely."
                else -> "You'd finish ${p.installmentsSooner} installment${if (p.installmentsSooner > 1) "s" else ""} sooner: ${p.newDoneDay.pretty()} instead of ${p.oldDoneDay?.pretty()}."
            },
            style = MaterialTheme.typography.bodyMedium,
        )
        Text(
            if (p.interestSaved != null) "No interest on this one, so paying early saves time, not money."
            else "Estimate. Whether paying early lowers the interest depends on ${d.name}'s own rules. Check with them before paying ahead.",
            style = MaterialTheme.typography.bodySmall, color = extra.muted, modifier = Modifier.padding(top = 6.dp),
        )
    }
}

private fun Double?.orZero() = this ?: 0.0

/**
 * The plan as one line ("₱1,200 every Friday · Debt-free by Mar 3"), the pay day you can change in
 * place, and this week's payment. The payment is recorded only through the ledger: the button shows
 * success after it's saved, and says why if it wasn't.
 */
@Composable
fun RepaymentBanner(data: AppData, modifier: Modifier = Modifier) {
    val ui = LocalUi.current
    val cur = data.settings.currency
    val plan = data.payPlan ?: return
    val sim = remember(data) { data.activePaySim() }
    val week = remember(data) { data.planWeek() }
    val missed = remember(data) { data.lastWeekMissed() }
    var editDay by remember { mutableStateOf(false) }
    // One id per state of this week: a double tap can't pay twice, a later payment gets a new id.
    val requestId = remember(week?.weekStart, week?.paidCents) { newId() }
    BCard(modifier, color = extra.tint) {
        Row(Modifier.pressable(scaleTo = 0.98f) { ui.go(Route.Planner) }, verticalAlignment = Alignment.CenterVertically) {
            BitzyAvatar(30.dp); Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Eyebrow("Your repayment plan")
                Text(
                    "${money(plan.weekly, cur, false)} every ${weekdayName(plan.payDay)}" +
                        (sim?.doneDay?.let { " · Debt-free ~${it.pretty()}" } ?: ""),
                    style = MaterialTheme.typography.titleSmall,
                )
                // "~" marks the date as an estimate; only a plan that falls short needs words.
                if (sim?.doneDay == null) Text("Doesn't clear your loans. Tap to adjust.",
                    style = MaterialTheme.typography.bodySmall, color = extra.negative)
            }
            Icon(Icons.Outlined.ChevronRight, null, tint = extra.muted)
        }
        Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.Event, null, Modifier.size(16.dp), tint = extra.muted)
            Text(" Pay day: ${weekdayName(plan.payDay)}", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            Text(if (editDay) "Done" else "Change", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.pressable { editDay = !editDay }.padding(6.dp))
        }
        if (editDay) ChoiceRow((1..7).toList(), plan.payDay, { weekdayName(it).take(3) }) { Repo.setPayDay(it); editDay = false }

        missed?.let { m ->
            Notice("Last week's payment was missed: ${money(m.paid, cur, false)} of ${money(m.due, cur, false)} recorded. " +
                "What's left stays on your loans; this week's plan carries on from there.")
        }
        if (week != null) {
            Spacer(Modifier.height(12.dp))
            when {
                week.status == WeekStatus.PAID -> Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.CheckCircle, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                    Text(" This week's ${money(week.paid, cur, false)} is paid", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                }
                else -> {
                    Text(
                        "This week: ${money(week.left, cur, false)} " + (if (week.paidCents > 0) "left (${money(week.paid, cur, false)} paid) " else "") +
                            when (week.status) {
                                WeekStatus.PAUSED -> "· paused until your jar has enough"
                                WeekStatus.MISSED -> "· past the grace days"
                                else -> if (week.isDue(today())) "· due today" else "· due ${week.payDay.relative()}"
                            },
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    if (week.jarShort) Notice("Your jar has ${money(data.jar.balance, cur, false)}. Add funds first; Bitz won't record a payment the jar can't cover.")
                    Spacer(Modifier.height(10.dp))
                    SubmitButton("Pay ${money(week.left, cur, false)} now", enabled = !week.jarShort,
                        onDone = { ui.toast("Recorded. ${money(week.left, cur, false)} went to your loans") }) {
                        (Repo.repay(RepayRequest(requestId, RepaymentKind.PLAN, week.leftCents, weekStart = week.weekStart,
                            expectedLeftCents = week.leftCents)) as? RepayResult.Rejected)?.message
                    }
                }
            }
        }
    }
}

@Composable
private fun Notice(text: String) {
    Row(Modifier.padding(top = 10.dp).fillMaxWidth().clip(androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
        .background(extra.warn.copy(alpha = 0.12f)).padding(10.dp)) {
        Icon(Icons.Outlined.WarningAmber, "Warning", Modifier.size(16.dp), tint = extra.warn)
        Text(" $text", style = MaterialTheme.typography.bodySmall)
    }
}
