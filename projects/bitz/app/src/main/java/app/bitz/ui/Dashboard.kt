package app.bitz.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.bitz.LocalUi
import app.bitz.Route
import app.bitz.data.*

/*
 * Home's progress cards. Every figure comes from the same domain functions the Loans and Goals
 * screens use (debtSummary, goalSummary, planWeek, activePaySim, weeklyPlan): nothing here adds
 * money up on its own, so Home can never disagree with the rest of the app.
 */

private fun pct(p: Float) = "${(p.coerceIn(0f, 1f) * 100).toInt()}%"

/** "Your Debt Progress": principal repaid against the principal of the loans still open. */
@Composable
fun DebtProgressCard(data: AppData, modifier: Modifier = Modifier) {
    val ui = LocalUi.current
    val cur = data.settings.currency
    val sum = remember(data) { data.debtSummary() }
    val week = remember(data) { data.planWeek() }
    val sim = remember(data) { data.activePaySim() }
    var open by rememberSaveable { mutableStateOf(false) }

    BCard(modifier, onClick = { ui.go(Route.Debts) }) {
        CardHeading("Your Debt Progress", "Every payment brings you closer to debt-free.")
        if (sum.openLoans == 0) {
            EmptyRow(
                if (data.debts.isEmpty()) "No loans tracked. Add one and Bitz plans the payoff." else "Every loan is paid off. Debt-free!",
                if (data.debts.isEmpty()) "Add a loan" else null,
            ) { ui.sheet(Sheet.EditDebt()) }
            return@BCard
        }
        Row(Modifier.padding(top = 14.dp)) {
            Stat("Principal left", sum.outstandingPrincipal, cur, Modifier.weight(1f))
            Stat("Principal repaid", sum.principalRepaid, cur, Modifier.weight(1f), MaterialTheme.colorScheme.primary)
        }
        // The bar opens a per-loan breakdown.
        Column(
            Modifier.padding(top = 12.dp).fillMaxWidth().pressable(scaleTo = 0.98f) { open = !open }
                .semantics { contentDescription = "${pct(sum.principalProgress)} of principal repaid. Tap for each loan." },
        ) {
            Bar(sum.principalProgress, MaterialTheme.colorScheme.primary, height = 10.dp)
            Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("${pct(sum.principalProgress)} of ${money(sum.principal, cur, false)} repaid · ${sum.openLoans} active loan${if (sum.openLoans == 1) "" else "s"}",
                    style = MaterialTheme.typography.bodySmall, color = extra.muted, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Icon(if (open) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, null, Modifier.size(18.dp), tint = extra.muted)
            }
        }
        AnimatedVisibility(open, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
            Column(Modifier.padding(top = 6.dp)) {
                data.debts.filter { !it.isCleared() }.forEach { d ->
                    val p = if (d.principal > 0) (d.principalRepaid() / d.principal).toFloat() else 0f
                    Row(Modifier.fillMaxWidth().pressable(scaleTo = 0.98f) { ui.go(Route.DebtDetail(d.id)) }.padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(d.name, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Bar(p, MaterialTheme.colorScheme.primary, Modifier.padding(top = 4.dp), height = 4.dp)
                        }
                        Spacer(Modifier.width(12.dp))
                        Text("${money(d.outstandingPrincipal(), cur, false)} left", style = MaterialTheme.typography.bodySmall, color = extra.muted)
                    }
                }
            }
        }
        // Next installment (what's left of it) and the weekly payment.
        sum.next?.let { n ->
            InfoRow(Icons.Outlined.Event, "Next installment",
                "${money(n.amount, cur, false)} · ${n.title} · ${if (n.epochDay < today()) "late" else n.epochDay.relative()}",
                warn = n.epochDay < today()) { ui.go(Route.DebtDetail(n.refId)) }
        }
        val plan = data.payPlan
        if (plan != null && week != null) {
            val status = when (week.status) {
                WeekStatus.PAID -> "paid this week"
                WeekStatus.PARTIALLY_PAID -> "${money(week.left, cur, false)} left this week"
                WeekStatus.PAUSED -> "paused: jar is short"
                WeekStatus.MISSED -> "missed this week"
                WeekStatus.PENDING -> if (week.isDue(today())) "due today" else "pending"
            }
            InfoRow(Icons.Outlined.Repeat, "Weekly repayment", "${money(week.due, cur, false)} every ${weekdayName(plan.payDay)} · $status",
                warn = week.status == WeekStatus.PAUSED || week.status == WeekStatus.MISSED) { ui.go(Route.Debts) }
        }
        // Debt-free date: from the plan if there is one, otherwise the lender's schedule. Always an estimate.
        val free = sim?.doneDay ?: sum.debtFreeDay
        if (free != null) Text(
            "Estimated debt-free by ${free.pretty()}" + if (sim != null) " (if every weekly payment is made)" else " (on the lender's schedule)",
            style = MaterialTheme.typography.bodySmall, color = extra.muted, modifier = Modifier.padding(top = 10.dp),
        )
    }
}

/** "Your Savings Goals": what's saved across goals, the next weekly amount and the closest finish. */
@Composable
fun SavingsProgressCard(data: AppData, modifier: Modifier = Modifier) {
    val ui = LocalUi.current
    val cur = data.settings.currency
    val sum = remember(data) { data.goalSummary() }

    BCard(modifier, onClick = { ui.go(Route.Goals) }) {
        CardHeading("Your Savings Goals", "Small contributions, meaningful progress.")
        if (sum.ordered.isEmpty()) {
            EmptyRow("No savings goals yet. Start one, even ₱20 a week adds up.", "New goal") { ui.sheet(Sheet.EditGoal()) }
            return@BCard
        }
        Row(Modifier.padding(top = 14.dp)) {
            Stat("Saved", sum.saved, cur, Modifier.weight(1f), MaterialTheme.colorScheme.primary)
            Stat("Target", sum.target, cur, Modifier.weight(1f))
        }
        Bar(sum.progress, MaterialTheme.colorScheme.primary, Modifier.padding(top = 12.dp), height = 10.dp)
        Text(
            "${pct(sum.progress)} saved · ${sum.active} active goal${if (sum.active == 1) "" else "s"}" +
                (if (sum.completed > 0) " · ${sum.completed} reached" else ""),
            style = MaterialTheme.typography.bodySmall, color = extra.muted, modifier = Modifier.padding(top = 6.dp),
        )
        sum.next?.let { n ->
            InfoRow(Icons.Outlined.Savings, "Next contribution",
                "${money(n.amount, cur, false)} to ${n.goal.name} · ${n.day.relative()}") {
                ui.sheet(Sheet.Contribute(n.goal.id, amount = n.amount))
            }
        }
        sum.nearest?.let { (g, day) ->
            InfoRow(Icons.Outlined.Flag, "Closest to done", "${g.name} · about ${day.pretty()} (estimate)") { ui.sheet(Sheet.EditGoal(g)) }
        }
        Column(Modifier.padding(top = 8.dp)) {
            sum.ordered.take(3).forEach { g -> GoalLine(g, cur) { ui.sheet(Sheet.EditGoal(g)) } }
        }
        if (sum.ordered.size > 3) Text(
            "View all ${sum.ordered.size} goals ›", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(top = 6.dp).pressable { ui.go(Route.Goals) }.padding(vertical = 6.dp),
        )
    }
}

@Composable
private fun GoalLine(g: Goal, cur: String, onClick: () -> Unit) {
    val done = g.saved >= g.target
    Column(Modifier.fillMaxWidth().pressable(scaleTo = 0.98f, onClick = onClick).padding(vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                Text(g.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                if (done) { Spacer(Modifier.width(8.dp)); ReachedChip() }
            }
            Spacer(Modifier.width(8.dp))
            Text(pct(g.progress()), style = MaterialTheme.typography.labelLarge, color = if (done) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primary)
        }
        Bar(g.progress(), if (done) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primary, Modifier.padding(top = 6.dp), height = 6.dp)
        Text(
            if (done) "${money(g.saved, cur, false)} saved. Goal reached!"
            else "${money(g.saved, cur, false)} of ${money(g.target, cur, false)} · ${money(g.target - g.saved, cur, false)} to go",
            style = MaterialTheme.typography.bodySmall, color = extra.muted, modifier = Modifier.padding(top = 4.dp), maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}

/** A finished goal gets a little pop the first time it shows. */
@Composable
private fun ReachedChip() {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    AnimatedVisibility(shown, enter = scaleIn(spring(dampingRatio = Spring.DampingRatioMediumBouncy)) + fadeIn()) {
        Row(Modifier.clip(CircleShape).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)).padding(horizontal = 8.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.Celebration, null, Modifier.size(12.dp), tint = MaterialTheme.colorScheme.primary)
            Text(" Reached", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
        }
    }
}

/** Where this week's income goes: living, loans and bills, goals. Same numbers as the Plan tab. */
@Composable
fun AllocationCard(plan: WeeklyPlan, cur: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    BCard(modifier, onClick = onClick) {
        if (plan.health == Health.NO_INCOME) {
            Text("This week's plan", style = MaterialTheme.typography.titleMedium)
            Text("Add your allowance or salary and Bitz splits it into living, loans and goals.",
                style = MaterialTheme.typography.bodySmall, color = extra.muted, modifier = Modifier.padding(top = 4.dp))
            return@BCard
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("This week's plan", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Text("of ${money(plan.income, cur, false)}", style = MaterialTheme.typography.bodySmall, color = extra.muted)
        }
        AllocationBar(plan, cur, Modifier.padding(top = 12.dp))
        if (plan.health == Health.OVER || plan.health == Health.TIGHT) Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.WarningAmber, null, Modifier.size(16.dp), tint = if (plan.health == Health.OVER) extra.negative else extra.warn)
            Text(" ${plan.health.title}: ${plan.tip}", style = MaterialTheme.typography.bodySmall,
                color = if (plan.health == Health.OVER) extra.negative else extra.muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Segmented bar plus legend. Over-committed plans show living as zero, never negative. */
@Composable
fun AllocationBar(plan: WeeklyPlan, cur: String, modifier: Modifier = Modifier) {
    val living = kotlin.math.max(0.0, plan.free)
    val loans = plan.toPay
    val goals = plan.toSave
    val total = kotlin.math.max(living + loans + goals, 0.01)
    // Three shades of the one brand orange.
    val cLiving = MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)
    val cLoans = Palette.Burnt
    val cGoals = MaterialTheme.colorScheme.primary
    Column(modifier) {
        Row(Modifier.fillMaxWidth().height(12.dp).clip(CircleShape).background(extra.panel),
            horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            listOf(living to cLiving, loans to cLoans, goals to cGoals).forEach { (v, c) ->
                if (v > 0.005) Box(Modifier.weight((v / total).toFloat()).fillMaxHeight().background(c))
            }
        }
        Row(Modifier.padding(top = 10.dp).fillMaxWidth()) {
            LegendStat("Living", living, cur, cLiving, Modifier.weight(1f))
            LegendStat("Loans & bills", loans, cur, cLoans, Modifier.weight(1f))
            LegendStat("Goals", goals, cur, cGoals, Modifier.weight(1f))
        }
    }
}

@Composable
private fun LegendStat(label: String, value: Double, cur: String, c: Color, modifier: Modifier) {
    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(c))
            Text(label, style = MaterialTheme.typography.bodySmall, color = extra.muted, maxLines = 1, modifier = Modifier.padding(start = 5.dp))
        }
        Text(money(value, cur, false), style = MaterialTheme.typography.titleSmall, maxLines = 1)
    }
}

@Composable
private fun CardHeading(title: String, sub: String) {
    Text(title, style = MaterialTheme.typography.titleLarge)
    Text(sub, style = MaterialTheme.typography.bodySmall, color = extra.muted, modifier = Modifier.padding(top = 2.dp))
}

@Composable
private fun Stat(label: String, value: Double, cur: String, modifier: Modifier, color: Color = Color.Unspecified) {
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = extra.muted)
        MoneyText(value, cur, MaterialTheme.typography.headlineSmall, color, decimals = false)
    }
}

@Composable
private fun InfoRow(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, value: String, warn: Boolean = false, onClick: () -> Unit) {
    Row(Modifier.padding(top = 10.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp)).pressable(scaleTo = 0.98f, onClick = onClick)
        .background(if (warn) extra.warn.copy(alpha = 0.12f) else MaterialTheme.colorScheme.surfaceContainer)
        .padding(horizontal = 12.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(if (warn) Icons.Outlined.WarningAmber else icon, null, Modifier.size(18.dp), tint = if (warn) extra.warn else extra.muted)
        Column(Modifier.weight(1f).padding(start = 10.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = extra.muted)
            Text(value, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Icon(Icons.Outlined.ChevronRight, null, Modifier.size(16.dp), tint = extra.muted)
    }
}

@Composable
private fun EmptyRow(text: String, action: String?, onAction: () -> Unit) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = extra.muted, modifier = Modifier.padding(top = 12.dp))
    if (action != null) Text(action, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 8.dp).pressable(onClick = onAction).padding(vertical = 6.dp))
}

/** Dashed empty card with one clear next step. */
@Composable
fun DashedEmpty(text: String, action: String, modifier: Modifier = Modifier, onAction: () -> Unit) {
    val edge = extra.muted.copy(alpha = 0.5f)
    Column(
        modifier.fillMaxWidth().drawBehind {
            drawRoundRect(edge, style = Stroke(width = 1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))),
                cornerRadius = CornerRadius(22.dp.toPx()))
        }.padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(Icons.Outlined.ReceiptLong, null, Modifier.size(26.dp), tint = extra.muted)
        Text(text, style = MaterialTheme.typography.bodyMedium, color = extra.muted, modifier = Modifier.padding(top = 8.dp))
        Text(action, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(top = 8.dp).pressable(onClick = onAction).padding(vertical = 6.dp, horizontal = 10.dp))
    }
}
