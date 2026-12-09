package app.bitz.ui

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
            })
        }
        item {
            val sum = remember(data) { data.debtSummary() }
            val white = androidx.compose.ui.graphics.Color.White
            HeroCard {
                Text("Left to pay", style = MaterialTheme.typography.bodyMedium, color = white.copy(alpha = 0.85f))
                MoneyText(sum.remaining, cur, MaterialTheme.typography.displayLarge, white, decimals = false, modifier = Modifier.padding(top = 4.dp))
                if (sum.openLoans == 0) Text(if (thisMonth == 0.0) "No loans yet. Add one and Bitz plans the rest."
                    else "${money(thisMonth, cur, false)} in bills before ${monthEnd().pretty()}", style = MaterialTheme.typography.bodySmall, color = white.copy(alpha = 0.8f))
                else {
                    Text("${money(sum.repaid, cur, false)} repaid · ${(sum.progress * 100).toInt()}%", style = MaterialTheme.typography.bodySmall, color = white.copy(alpha = 0.85f))
                    Spacer(Modifier.height(10.dp))
                    Bar(sum.progress, color = white, height = 6.dp)
                    sum.next?.let { n ->
                        Text((if (n.epochDay < today()) "Late: " else "Next: ") + "${n.title} ${money(n.amount, cur, false)} · ${n.epochDay.relative()}",
                            style = MaterialTheme.typography.bodyMedium, color = white, modifier = Modifier.padding(top = 12.dp))
                    }
                    sum.debtFreeDay?.let {
                        Text("Debt-free by ${it.pretty()} if you pay on schedule", style = MaterialTheme.typography.bodySmall, color = white.copy(alpha = 0.8f))
                    }
                }
                Spacer(Modifier.height(18.dp))
                // One action here; the repayment plan has its own card right below.
                val n = sum.next
                if (n != null) HeroPill("Record payment", Icons.Outlined.Check, solid = true) { ui.sheet(Sheet.Pay(n)) }
                else HeroPill("Add a loan", Icons.Outlined.Add, solid = true) { ui.sheet(Sheet.EditDebt()) }
            }
        }
        // The way to a repayment plan stays in view until there is one; then the plan itself does.
        item {
            if (data.payPlan == null || open.isEmpty()) LoanSteps(data, Modifier.padding(top = 12.dp))
            else PayPlanCard(data, Modifier.padding(top = 12.dp))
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

@Composable
private fun DebtCard(d: Debt, cur: String, onClick: () -> Unit) {
    val total = d.totalCost(); val paid = d.paidAmount()
    val next = d.nextDue()
    BCard(Modifier.padding(bottom = 12.dp), onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Monogram(d.name)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(d.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${d.paid.size} of ${d.schedule().size} paid", style = MaterialTheme.typography.bodySmall, color = extra.muted)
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
        Spacer(Modifier.height(14.dp))
        Bar((paid / total).toFloat(), height = 6.dp)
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
            HeroCard {
                Eyebrow("Left to pay")
                Text(money(d.remaining(), cur), style = MaterialTheme.typography.displayMedium)
                Spacer(Modifier.height(10.dp))
                Bar((d.paidAmount() / d.totalCost()).toFloat(), extra.positive)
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
                        Modifier.fillMaxWidth().clickable {
                            if (inst.paid) Repo.unpayInstallment(d.id, inst.index)
                            else ui.sheet(Sheet.Pay(DueItem(DueKind.DEBT, d.id, d.name, "Installment ${i + 1} of ${sched.size}",
                                inst.amount, inst.dueEpochDay, d.label, inst.index)))
                        }.padding(horizontal = 8.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            if (inst.paid) Icons.Outlined.CheckCircle else Icons.Outlined.RadioButtonUnchecked, null,
                            tint = if (inst.paid) extra.positive else if (late) extra.negative else extra.muted,
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text("${i + 1}. ${inst.dueEpochDay.pretty()}", style = MaterialTheme.typography.titleSmall)
                            Text(if (inst.paid) "Paid" else if (late) "Late · was due ${inst.dueEpochDay.pretty()}" else inst.dueEpochDay.relative(),
                                style = MaterialTheme.typography.bodySmall, color = if (late) extra.negative else extra.muted)
                        }
                        Text(money(inst.amount, cur), style = MaterialTheme.typography.titleSmall,
                            color = if (inst.paid) extra.muted else MaterialTheme.colorScheme.onSurface)
                    }
                }
            }
            Text("Tap an installment to pay it. Tap a paid one to undo.", style = MaterialTheme.typography.bodySmall,
                color = extra.muted, modifier = Modifier.padding(top = 8.dp))
        }
    }
}

/** The repayment plan at a glance (or an invitation to make one). */
@Composable
fun PayPlanCard(data: AppData, modifier: Modifier = Modifier) {
    val ui = LocalUi.current
    val cur = data.settings.currency
    val sim = remember(data) { data.activePaySim() }
    BCard(modifier, color = extra.tint, onClick = { ui.go(Route.Planner) }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BitzyAvatar(30.dp); Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                if (sim == null) {
                    Text("Make a repayment plan", style = MaterialTheme.typography.titleSmall)
                    Text("Pick a finish date. Bitzy fits it to how much and how often you earn.",
                        style = MaterialTheme.typography.bodySmall, color = extra.muted)
                } else {
                    Eyebrow("Your repayment plan")
                    val every = data.payEvery()
                    Text("${money(every.of(sim.weekly), cur, false)} ${every.each}", style = MaterialTheme.typography.titleSmall)
                    Text(sim.doneDay?.let { "All loans done by ${it.pretty()}" } ?: "Not enough to finish. Tap to adjust.",
                        style = MaterialTheme.typography.bodySmall, color = if (sim.lateCount > 0 || sim.doneDay == null) extra.negative else extra.muted)
                }
            }
            Icon(Icons.Outlined.ChevronRight, null, tint = extra.muted)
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
