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
import app.bitz.link.Sources
import kotlin.math.ceil

@Composable
fun DebtsScreen(data: AppData) {
    val ui = LocalUi.current
    val cur = data.settings.currency
    val open = data.debts.filter { !it.isCleared() }
    val cleared = data.debts.filter { it.isCleared() }
    val thisMonth = data.upcoming((monthEnd() - today()).toInt()).filter { it.kind != DueKind.ORDER }.sumOf { it.amount }
    Page {
        item { ScreenTitle("Pay plans", "Loans, pay-later and bills — paid off bit by bit.") }
        item {
            HeroCard {
                Eyebrow("Total you owe")
                Text(money(data.totalDebt(), cur), style = MaterialTheme.typography.displayMedium)
                Text("${money(thisMonth, cur)} due before ${monthEnd().pretty()}", style = MaterialTheme.typography.bodySmall,
                    color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.85f))
                if (open.size >= 1) {
                    Spacer(Modifier.height(18.dp))
                    HeroButton("Make a payoff plan", Modifier.fillMaxWidth()) { ui.go(Route.Planner) }
                }
            }
        }
        item {
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                AddTile("Loan", Icons.Outlined.AccountBalance, Modifier.weight(1f)) { ui.sheet(Sheet.EditDebt(kind = DebtKind.LOAN)) }
                AddTile("Pay later", Icons.Outlined.CreditCard, Modifier.weight(1f)) { ui.sheet(Sheet.EditDebt(kind = DebtKind.BNPL, source = "shopee", name = "SPayLater")) }
                AddTile("Bill", Icons.Outlined.ReceiptLong, Modifier.weight(1f)) { ui.sheet(Sheet.EditBill()) }
            }
        }
        item { SectionHeader("Loans & pay later") }
        if (open.isEmpty()) item {
            EmptyNote("No active pay plans", "Add a GLoan, SPayLater bill, salary loan, or money you owe a friend. Bitz builds the payment schedule for you.")
        }
        items(open, key = { it.id }) { d -> DebtCard(d, cur) { ui.go(Route.DebtDetail(d.id)) } }

        item { SectionHeader("Bills", "Add") { ui.sheet(Sheet.EditBill()) } }
        val bills = data.bills.filter { !it.done }.sortedBy { it.dueEpochDay }
        if (bills.isEmpty()) item {
            Text("Rent, Meralco, internet, Netflix… add them once and Bitz rolls them over each month.",
                style = MaterialTheme.typography.bodyMedium, color = extra.muted)
        } else item {
            ListCard {
                bills.forEachIndexed { i, b ->
                    if (i > 0) Hairline(56.dp)
                    DueRow(DueItem(DueKind.BILL, b.id, b.name, b.repeat.label, b.amount, b.dueEpochDay, b.source), cur, "Edit ›") {
                        ui.sheet(Sheet.EditBill(b))
                    }
                }
            }
            Text("Pay bills from Coming up on Home when they're due.", style = MaterialTheme.typography.bodySmall,
                color = extra.muted, modifier = Modifier.padding(top = 8.dp))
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
            SourceBadge(d.source, fallback = d.name)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(d.name, style = MaterialTheme.typography.titleMedium)
                Text("${d.kind.label} · ${Sources.name(d.source)}", style = MaterialTheme.typography.bodySmall, color = extra.muted)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(money(d.remaining(), cur), style = MaterialTheme.typography.titleMedium)
                Text("left", style = MaterialTheme.typography.bodySmall, color = extra.muted)
            }
        }
        Spacer(Modifier.height(12.dp))
        Bar((paid / total).toFloat(), extra.positive)
        Spacer(Modifier.height(8.dp))
        Row {
            Text("${d.paid.size} of ${d.schedule().size} paid", style = MaterialTheme.typography.bodySmall, color = extra.muted, modifier = Modifier.weight(1f))
            if (next != null) Text("Next ${money(next.amount, cur)} · ${next.dueEpochDay.relative()}", style = MaterialTheme.typography.bodySmall,
                color = if (next.dueEpochDay < today()) extra.negative else MaterialTheme.colorScheme.onSurface)
        }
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
            ScreenTitle(d.name, "${d.kind.label} · ${Sources.name(d.source)}", onBack = ui.back, actions = {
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
                                inst.amount, inst.dueEpochDay, d.source, inst.index)))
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
                            Text(if (inst.paid) "Paid" else if (late) "Late — ${inst.dueEpochDay.relative()}" else inst.dueEpochDay.relative(),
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

@Composable
fun PlannerScreen(data: AppData) {
    val ui = LocalUi.current
    val cur = data.settings.currency
    val open = data.debts.filter { !it.isCleared() }
    val minNeeded = remember(open) { planPayoff(open, 0.0, Strategy.AVALANCHE).minimumNeeded }
    var monthly by remember { mutableStateOf((ceil(minNeeded / 100) * 100).plain()) }
    var strategy by remember { mutableStateOf(Strategy.AVALANCHE) }
    val m = monthly.toAmount()
    val plan = remember(open, m, strategy) { planPayoff(open, m, strategy) }
    val other = remember(open, m, strategy) {
        planPayoff(open, m, if (strategy == Strategy.AVALANCHE) Strategy.SNOWBALL else Strategy.AVALANCHE)
    }
    val names = open.associate { it.id to it.name }

    Page {
        item { ScreenTitle("Payoff plan", "How much can you put toward debts each month?", onBack = ui.back) }
        if (open.isEmpty()) { item { EmptyNote("No debts to plan", "Add a loan or pay-later first.") }; return@Page }
        item {
            Field(monthly, { monthly = it }, "Monthly amount for debts", number = true, prefix = cur,
                supporting = "Minimum to stay current: ${money(minNeeded, cur)}")
            FieldLabel("Quick picks")
            val base = ceil(minNeeded / 100) * 100
            ChoiceRow(listOf(base, base + 1000, base + 2500, base + 5000), m, { money(it, cur, false) }) { monthly = it.plain() }
            FieldLabel("Strategy")
            Segmented(Strategy.values().toList(), strategy, { it.label }) { strategy = it }
            Text(strategy.blurb, style = MaterialTheme.typography.bodySmall, color = extra.muted, modifier = Modifier.padding(top = 6.dp))
        }
        item {
            Spacer(Modifier.height(16.dp))
            if (m + 0.005 < minNeeded) {
                BCard(color = extra.tint) {
                    Text("That's below your minimum payments", style = MaterialTheme.typography.titleMedium, color = extra.negative)
                    Text("You need at least ${money(minNeeded, cur)} a month to avoid late fees. Consider asking a lender to restructure, or pause a savings goal for now.",
                        style = MaterialTheme.typography.bodyMedium, color = extra.muted, modifier = Modifier.padding(top = 4.dp))
                }
            } else {
                val freeDate = addMonths(today(), plan.months)
                HeroCard {
                    Eyebrow("Debt-free by")
                    Text(freeDate.monthLabel(), style = MaterialTheme.typography.displaySmall)
                    Text("${plan.months} month${if (plan.months != 1) "s" else ""} · about ${money(plan.totalInterest, cur, false)} in interest & fees",
                        style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 4.dp))
                    val diff = other.totalInterest - plan.totalInterest
                    val mdiff = other.months - plan.months
                    if (diff > 1 || mdiff != 0) Text(
                        "vs ${other.strategy.label}: " + listOfNotNull(
                            if (diff > 1) "saves ${money(diff, cur, false)}" else if (diff < -1) "costs ${money(-diff, cur, false)} more" else null,
                            if (mdiff > 0) "$mdiff mo sooner" else if (mdiff < 0) "${-mdiff} mo later" else null,
                        ).joinToString(", "),
                        style = MaterialTheme.typography.bodySmall, color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.85f),
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
            }
        }
        if (m + 0.005 >= minNeeded) {
            item { SectionHeader("Payoff order") }
            item {
                ListCard {
                    plan.order.forEachIndexed { i, p ->
                        if (i > 0) Hairline(56.dp)
                        Row(Modifier.padding(vertical = 10.dp, horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(28.dp).clip(CircleShape), contentAlignment = Alignment.Center) {
                                Text("${i + 1}", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                            }
                            Spacer(Modifier.width(8.dp))
                            Text(p.name, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                            Text(if (p.payoffMonth > 0) "cleared ${addMonths(today(), p.payoffMonth).monthLabel()}" else "—",
                                style = MaterialTheme.typography.bodySmall, color = extra.muted)
                        }
                    }
                }
            }
            item { SectionHeader("Month by month") }
            items(plan.timeline.take(12), key = { it.month }) { pm ->
                BCard(Modifier.padding(bottom = 8.dp), padding = 14.dp) {
                    Row {
                        Text(addMonths(today(), pm.month).monthLabel(), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                        Text("${money(pm.totalLeft, cur, false)} left", style = MaterialTheme.typography.bodySmall, color = extra.muted)
                    }
                    pm.payments.filter { it.value > 0.5 }.forEach { (id, amt) ->
                        Row(Modifier.padding(top = 4.dp)) {
                            Text(names[id] ?: "", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                            Text(money(amt, cur), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
            if (plan.timeline.size > 12) item {
                Text("…and ${plan.timeline.size - 12} more months.", style = MaterialTheme.typography.bodySmall, color = extra.muted)
            }
            item {
                Spacer(Modifier.height(12.dp))
                Text("Note: some pay-later and add-on loans charge the full interest even if you pay early. Ask your lender about pre-termination before paying ahead.",
                    style = MaterialTheme.typography.bodySmall, color = extra.muted)
            }
        }
    }
}
