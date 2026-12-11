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
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.withStyle
import app.bitz.LocalUi
import app.bitz.Route
import app.bitz.data.*

/*
 * Home's progress cards. Every figure comes from the same domain functions the Loans and Goals
 * screens use (debtSummary, goalSummary, planWeek, activePaySim, weeklyPlan): nothing here adds
 * money up on its own, so Home can never disagree with the rest of the app.
 */

// Something saved or paid never reads as "0%": below 1 % it says "<1%".
private fun pct(p: Float): String {
    val v = p.coerceIn(0f, 1f) * 100
    return if (v > 0f && v < 1f) "<1%" else "${v.toInt()}%"
}

/** Debts at a glance: what's left and how far along; a warning only when something is late. Tap for Loans. */
@Composable
fun DebtProgressCard(data: AppData, modifier: Modifier = Modifier) {
    val ui = LocalUi.current
    val cur = data.settings.currency
    val sum = remember(data) { data.debtSummary() }
    val week = remember(data) { data.planWeek() }

    BCard(modifier, onClick = { ui.go(Route.Debts) }) {
        if (sum.openLoans == 0) {
            CardHeading("Debt left to pay")
            if (data.debts.isEmpty()) EmptyRow("No loans recorded", "Add a loan") { ui.sheet(Sheet.EditDebt()) }
            else EmptyRow("All paid off 🎉", null) {}
            return@BCard
        }
        // Everything still owed (interest included, as the lender's schedule has it) and how much of it is
        // paid: both from the payments you recorded, so a ticked box alone never moves this.
        HeadlineRow("Debt left to pay", sum.progress, "paid")
        BigFigure(sum.remaining, cur, "of ${money(sum.total, cur, false)}", Modifier.padding(top = 8.dp))
        Bar(sum.progress, MaterialTheme.colorScheme.primary, Modifier.padding(top = 10.dp)
            .semantics { contentDescription = "${pct(sum.progress)} paid, ${money(sum.remaining, cur, false)} left to pay" }, height = 10.dp)
        // Only what needs attention stays on Home: a late installment or a missed weekly payment.
        // The next due date, the weekly plan and the debt-free estimate are one tap away on Loans.
        val lateNext = sum.next?.takeIf { it.epochDay < today() }
        if (lateNext != null) Attention("${money(lateNext.amount, cur, false)} late · ${lateNext.title}") { ui.go(Route.DebtDetail(lateNext.refId)) }
        else if (week?.status == WeekStatus.MISSED) Attention("Missed this week's ${money(week.due, cur, false)} payment") { ui.go(Route.Debts) }
    }
}

/** Savings at a glance: saved against the targets. Each goal and the next contribution are on Goals. */
@Composable
fun SavingsProgressCard(data: AppData, modifier: Modifier = Modifier) {
    val ui = LocalUi.current
    val cur = data.settings.currency
    val sum = remember(data) { data.goalSummary() }

    BCard(modifier, onClick = { ui.go(Route.Goals) }) {
        if (sum.ordered.isEmpty()) {
            CardHeading("Savings")
            if (data.goals.isEmpty()) EmptyRow("No goals yet", "New goal") { ui.sheet(Sheet.EditGoal()) }
            else EmptyRow("Every goal reached 🎉", "New goal") { ui.sheet(Sheet.EditGoal()) }
            return@BCard
        }
        HeadlineRow("Savings", sum.progress, "saved")
        BigFigure(sum.saved, cur, "of ${money(sum.target, cur, false)}", Modifier.padding(top = 8.dp))
        Bar(sum.progress, MaterialTheme.colorScheme.primary, Modifier.padding(top = 10.dp)
            .semantics { contentDescription = "${pct(sum.progress)} saved" }, height = 10.dp)
        // The next contribution and each goal's bar are on Goals, one tap away.
    }
}

/** Title on the left, the percentage big on the right. */
@Composable
private fun HeadlineRow(title: String, progress: Float, word: String) {
    Row(verticalAlignment = Alignment.Bottom) {
        Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
        Text(pct(progress), style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
        Text(" $word", style = MaterialTheme.typography.bodySmall, color = extra.muted, modifier = Modifier.padding(bottom = 3.dp))
        MoreChevron()
    }
}

/** The quiet "›" that says a card opens more. */
@Composable
private fun MoreChevron() = Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, Modifier.padding(start = 4.dp, bottom = 2.dp).size(20.dp), tint = extra.muted)

/** One line under a card's bar, only when something is late. */
@Composable
private fun Attention(text: String, onClick: () -> Unit) {
    Row(Modifier.padding(top = 14.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp)).pressable(scaleTo = 0.98f, onClick = onClick)
        .background(extra.negative.copy(alpha = 0.12f)).padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Outlined.WarningAmber, null, Modifier.size(18.dp), tint = extra.negative)
        Text(text, style = MaterialTheme.typography.labelLarge, color = extra.negative, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 8.dp))
    }
}

/** "₱3,185 left": the figure that matters, with one muted word after it. */
@Composable
private fun BigFigure(value: Double, cur: String, tail: String, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.Bottom) {
        MoneyText(value, cur, MaterialTheme.typography.headlineSmall, Color.Unspecified, decimals = false)
        Text(" $tail", style = MaterialTheme.typography.bodyMedium, color = extra.muted, maxLines = 1,
            overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(bottom = 3.dp))
    }
}

/**
 * Analytics at a glance: what you spent this week, and where the week's money went (spending,
 * savings, loans, what's left). Only from what you recorded. Tap for the full page.
 */
@Composable
fun AnalyticsCard(data: AppData, modifier: Modifier = Modifier, radius: androidx.compose.ui.unit.Dp = 26.dp, onClick: () -> Unit) {
    val cur = data.settings.currency
    val cmp = remember(data) { data.compareWeeks(withLoans = true) }
    val flow = remember(data) { data.moneyFlow(false) }
    BCard(modifier, onClick = onClick, radius = radius) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Analytics", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, "Open analytics", Modifier.size(20.dp), tint = extra.muted)
        }
        if (flow.slices.isEmpty()) {
            Text("Nothing spent this week yet. Record what you buy and it shows up here.",
                style = MaterialTheme.typography.bodyMedium, color = extra.muted, modifier = Modifier.padding(top = 8.dp))
            return@BCard
        }
        Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.Bottom) {
            MoneyText(cmp.current, cur, MaterialTheme.typography.headlineMedium, decimals = false)
            Text(" spent this week", style = MaterialTheme.typography.bodyMedium, color = extra.muted, modifier = Modifier.padding(bottom = 4.dp).weight(1f))
            cmp.change?.let { ChangeChip(it) }
        }
        FlowBar(flow.byKind(), Modifier.padding(top = 14.dp))
    }
}

/** "▲ 12%" (spent more, red) or "▼ 8%" (spent less, green) against the same days before. */
@Composable
fun ChangeChip(change: Double) {
    val up = change > 0
    val c = if (up) extra.negative else extra.positive
    Row(Modifier.clip(CircleShape).background(c.copy(alpha = 0.12f)).padding(horizontal = 9.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Icon(if (up) Icons.Outlined.ArrowUpward else Icons.Outlined.ArrowDownward, null, Modifier.size(13.dp), tint = c)
        Text("${kotlin.math.abs(change * 100).toInt()}%", style = MaterialTheme.typography.labelMedium, color = c)
    }
}

/**
 * One colour per kind, the same on every screen: spending brand orange, savings teal, loans violet.
 * "Left over" has no colour: it is the empty part of the bar. Checked for colour-blind separation
 * and against the card in light and dark mode.
 */
@Composable
fun kindColor(k: FlowSlice.Kind): Color {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    return when (k) {
        FlowSlice.Kind.SPENT -> if (dark) Color(0xFFE76624) else Color(0xFFE85002)
        FlowSlice.Kind.SAVED -> if (dark) Color(0xFF00A888) else Color(0xFF00B894)
        FlowSlice.Kind.LOANS -> if (dark) Color(0xFF9887EF) else Color(0xFF6A4CE2)
        FlowSlice.Kind.KEPT -> extra.panel
    }
}

/** Where the money went, as one bar: a segment per kind, what's left as the empty track; names and shares under it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FlowBar(parts: List<FlowSlice>, modifier: Modifier = Modifier) {
    val total = parts.sumOf { it.amount }.coerceAtLeast(0.01)
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val track = if (dark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.07f)
    fun pct(v: Double) = (v / total * 100).let { if (it > 0 && it < 1) "<1" else kotlin.math.round(it).toInt().toString() }
    Column(modifier) {
        Row(Modifier.fillMaxWidth().height(12.dp).clip(CircleShape).background(track), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            parts.forEach { p ->
                val w = (p.amount / total).toFloat()
                if (w > 0.004) Box(Modifier.weight(w).fillMaxHeight()
                    .then(if (p.kind == FlowSlice.Kind.KEPT) Modifier else Modifier.background(kindColor(p.kind))))
            }
        }
        FlowRow(Modifier.padding(top = 10.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            parts.forEach { p ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    // Left over is drawn as an empty ring, like the empty end of the bar.
                    Box(Modifier.size(9.dp).clip(CircleShape).then(
                        if (p.kind == FlowSlice.Kind.KEPT) Modifier.border(1.5.dp, extra.muted, CircleShape) else Modifier.background(kindColor(p.kind))))
                    Text(p.name, style = MaterialTheme.typography.bodySmall, color = extra.muted, maxLines = 1, modifier = Modifier.padding(start = 6.dp))
                    Text(" ${pct(p.amount)}%", style = MaterialTheme.typography.labelMedium)
                }
            }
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
            LegendStat("Spending", living, cur, cLiving, Modifier.weight(1f))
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
private fun CardHeading(title: String) {
    Text(title, style = MaterialTheme.typography.titleLarge)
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

/**
 * This week at a glance: the spending money the weekly plan leaves, what's been spent of it, and the
 * next payment (late ones first). Figures come from [homeOverview], the same functions behind the
 * Plan and Loans tabs.
 */
@Composable
fun WeekMoneyCard(data: AppData, modifier: Modifier = Modifier) {
    val ui = LocalUi.current
    val cur = data.settings.currency
    val o = remember(data) { data.homeOverview() }
    BCard(modifier, onClick = { ui.go(Route.Plan) }) {
        val budget = o.weekBudget
        val left = o.weekLeft
        if (budget == null || left == null) {
            CardHeading("Spending money this week")
            EmptyRow("Add what you earn and Bitz works out a weekly budget.", "Add income") { ui.sheet(Sheet.EditProfile) }
        } else {
            val used = if (budget > 0) (o.weekSpent / budget).toFloat() else if (o.weekSpent > 0) 1f else 0f
            Row(verticalAlignment = Alignment.Bottom) {
                Text("Spending money this week", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                MoreChevron()
            }
            if (left >= 0) BigFigure(left, cur, "left of ${money(budget, cur, false)}", Modifier.padding(top = 8.dp))
            else Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.Bottom) {
                MoneyText(-left, cur, MaterialTheme.typography.headlineSmall, extra.negative, decimals = false)
                Text(" over your ${money(budget, cur, false)}", style = MaterialTheme.typography.bodyMedium, color = extra.muted,
                    modifier = Modifier.padding(bottom = 3.dp))
            }
            Bar(used, when { used >= 1f -> extra.negative; used >= 0.8f -> extra.warn; else -> MaterialTheme.colorScheme.primary },
                Modifier.padding(top = 10.dp).semantics {
                    contentDescription = "${money(o.weekSpent, cur, false)} spent of ${money(budget, cur, false)} this week"
                }, height = 10.dp)
        }
        // A late payment is the one thing worth showing here; what's next is on Home's to-do and on Plan.
        o.nextDue?.takeIf { it.epochDay < today() }?.let { n ->
            Attention("${money(n.amount, cur, false)} late · ${n.title}" + if (o.lateCount > 1) " (+${o.lateCount - 1} more)" else "") {
                if (n.kind == DueKind.DEBT && n.refId != PLAN_ID) ui.go(Route.DebtDetail(n.refId)) else ui.go(Route.Debts)
            }
        }
    }
}
