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
            HeroCard {
                Text("Total you owe", style = MaterialTheme.typography.bodyMedium, color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.85f))
                MoneyText(data.totalDebt(), cur, MaterialTheme.typography.displayLarge, androidx.compose.ui.graphics.Color.White, decimals = false,
                    modifier = Modifier.padding(top = 4.dp))
                Text(if (open.isEmpty() && thisMonth == 0.0) "No loans yet. Add one and Bitz plans the rest."
                    else "${money(thisMonth, cur, false)} due before ${monthEnd().pretty()}", style = MaterialTheme.typography.bodySmall,
                    color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.8f))
                Spacer(Modifier.height(20.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    HeroPill("Add a loan", Icons.Outlined.Add, solid = true) { ui.sheet(Sheet.EditDebt()) }
                    if (open.isNotEmpty()) HeroPill("Repayment plan", Icons.Outlined.Insights) { ui.go(Route.Planner) }
                }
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
                    Text("Pick a weekly budget or a finish date. Bitzy fits it to your income so you're never short.",
                        style = MaterialTheme.typography.bodySmall, color = extra.muted)
                } else {
                    Eyebrow("Your repayment plan")
                    Text("${money(sim.weekly, cur, false)} a week", style = MaterialTheme.typography.titleSmall)
                    Text(sim.doneDay?.let { "All loans done by ${it.pretty()}" } ?: "Not enough to finish. Tap to adjust.",
                        style = MaterialTheme.typography.bodySmall, color = if (sim.lateCount > 0 || sim.doneDay == null) extra.negative else extra.muted)
                }
            }
            Icon(Icons.Outlined.ChevronRight, null, tint = extra.muted)
        }
    }
}
