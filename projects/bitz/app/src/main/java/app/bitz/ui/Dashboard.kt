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
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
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
import androidx.compose.ui.text.withStyle
import app.bitz.LocalUi
import app.bitz.Route
import app.bitz.data.*

/*
 * Home's progress cards. Every figure comes from the same domain functions the Loans and Goals
 * screens use (debtSummary, goalSummary, planWeek, activePaySim, weeklyPlan): nothing here adds
 * money up on its own, so Home can never disagree with the rest of the app.
 */

private fun pct(p: Float) = "${(p.coerceIn(0f, 1f) * 100).toInt()}%"

/** Debts at a glance: what's left, how far along, and the next two things to pay. Tap for Loans. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DebtProgressCard(data: AppData, modifier: Modifier = Modifier) {
    val ui = LocalUi.current
    val cur = data.settings.currency
    val sum = remember(data) { data.debtSummary() }
    val week = remember(data) { data.planWeek() }
    val sim = remember(data) { data.activePaySim() }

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
        FlowRow(Modifier.padding(top = 12.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            sum.next?.let { n ->
                val late = n.epochDay < today()
                Pill(Icons.Outlined.Event, "${money(n.amount, cur, false)} · ${if (late) "late" else n.epochDay.short()}", warn = late,
                    description = "Next installment ${money(n.amount, cur, false)}, ${n.title}, ${n.epochDay.pretty()}") { ui.go(Route.DebtDetail(n.refId)) }
            }
            val plan = data.payPlan
            if (plan != null && week != null) {
                val day = weekdayName(plan.payDay).take(3)
                val (text, warn) = when (week.status) {
                    WeekStatus.PAID -> "✓ paid" to false
                    WeekStatus.PARTIALLY_PAID -> "${money(week.left, cur, false)} left" to false
                    WeekStatus.PAUSED -> "paused" to true
                    WeekStatus.MISSED -> "missed" to true
                    WeekStatus.PENDING -> (if (week.isDue(today())) "today" else day) to false
                }
                Pill(Icons.Outlined.Payments, "${money(week.due, cur, false)} · $text", warn = warn,
                    description = "Weekly repayment ${money(week.due, cur, false)} every ${weekdayName(plan.payDay)}, $text") { ui.go(Route.Debts) }
            }
            // Debt-free date is always an estimate: the "~" says so, and the description spells it out.
            (sim?.doneDay ?: sum.debtFreeDay)?.let { free ->
                Pill(Icons.Outlined.SportsScore, "~${free.monthYear()}", quiet = true,
                    description = "Estimated debt-free around ${free.monthLabel()}" + if (sim != null) ", if every weekly payment is made" else ", on the lender's schedule") { ui.go(Route.Debts) }
            }
        }
    }
}

/** Savings at a glance: saved against the targets, the next contribution, and each goal's bar. */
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
        sum.next?.let { n ->
            Row(Modifier.padding(top = 12.dp)) {
                Pill(Icons.Outlined.Flag, "${money(n.amount, cur, false)} → ${n.goal.name} · ${n.day.short()}",
                    description = "Next contribution ${money(n.amount, cur, false)} to ${n.goal.name}, ${n.day.relative()}") {
                    ui.sheet(Sheet.Contribute(n.goal.id, amount = n.amount))
                }
            }
        }
        // One goal is already the big bar; with more, each gets a slim line.
        if (sum.ordered.size > 1) Column(Modifier.padding(top = 6.dp)) {
            sum.ordered.take(3).forEach { g -> GoalLine(g) { ui.sheet(Sheet.EditGoal(g)) } }
        }
    }
}

/** Title on the left, the percentage big on the right. */
@Composable
private fun HeadlineRow(title: String, progress: Float, word: String) {
    Row(verticalAlignment = Alignment.Bottom) {
        Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
        Text(pct(progress), style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
        Text(" $word", style = MaterialTheme.typography.bodySmall, color = extra.muted, modifier = Modifier.padding(bottom = 3.dp))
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

/** A small tappable chip: an icon and a few words. */
@Composable
private fun Pill(
    icon: androidx.compose.ui.graphics.vector.ImageVector, text: String, warn: Boolean = false, quiet: Boolean = false,
    description: String = text, onClick: () -> Unit,
) {
    val tint = when { warn -> extra.warn; quiet -> extra.muted; else -> MaterialTheme.colorScheme.primary }
    Row(Modifier.clip(CircleShape).pressable(scaleTo = 0.96f, onClick = onClick)
        .background(if (warn) extra.warn.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceContainer)
        .semantics { contentDescription = description }
        .padding(horizontal = 11.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(if (warn) Icons.Outlined.WarningAmber else icon, null, Modifier.size(15.dp), tint = tint)
        Text(text, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
            color = if (quiet) extra.muted else MaterialTheme.colorScheme.onSurface, modifier = Modifier.padding(start = 6.dp))
    }
}

private val shortFmt = java.time.format.DateTimeFormatter.ofPattern("MMM d")
private val monthYearFmt = java.time.format.DateTimeFormatter.ofPattern("MMM yyyy")

/** "today", "tmrw" or "Jan 5": fits in a chip. */
private fun Long.short(): String = when (this - today()) {
    0L -> "today"
    1L -> "tmrw"
    else -> java.time.LocalDate.ofEpochDay(this).format(shortFmt)
}

private fun Long.monthYear(): String = java.time.LocalDate.ofEpochDay(this).format(monthYearFmt)

@Composable
private fun GoalLine(g: Goal, onClick: () -> Unit) {
    val done = g.saved >= g.target
    Column(Modifier.fillMaxWidth().pressable(scaleTo = 0.98f, onClick = onClick).padding(vertical = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(g.name, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            if (done) { Spacer(Modifier.width(8.dp)); ReachedChip() }
            Spacer(Modifier.weight(1f))
            Text(pct(g.progress()), style = MaterialTheme.typography.labelLarge, color = extra.muted)
        }
        Bar(g.progress(), MaterialTheme.colorScheme.primary, Modifier.padding(top = 5.dp), height = 4.dp)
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

/**
 * Analytics at a glance: what you spent this week, on what, and how that compares with last week.
 * Only from what you recorded (compareWeeks), never from the income you planned. Tap for the full page.
 */
@Composable
fun AnalyticsCard(
    data: AppData, modifier: Modifier = Modifier,
    brush: androidx.compose.ui.graphics.Brush? = null, radius: androidx.compose.ui.unit.Dp = 26.dp, onClick: () -> Unit,
) {
    val cur = data.settings.currency
    val cmp = remember(data) { data.compareWeeks(withLoans = true) }
    // Where the week's money went: spending, savings, loans (the same split as Analytics).
    val slices = remember(data) { data.moneyFlow(false, maxCategories = 2).slices.map { it.name to it.amount } }
    BCard(modifier, onClick = onClick, brush = brush, radius = radius) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Analytics", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            Icon(Icons.AutoMirrored.Outlined.ArrowForward, "Open analytics", Modifier.size(20.dp), tint = extra.muted)
        }
        if (slices.isEmpty()) {
            Text("Nothing spent this week yet. Record what you buy and it shows up here.",
                style = MaterialTheme.typography.bodyMedium, color = extra.muted, modifier = Modifier.padding(top = 8.dp))
            return@BCard
        }
        Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.Bottom) {
            MoneyText(cmp.current, cur, MaterialTheme.typography.headlineMedium, decimals = false)
            Text(" spent this week", style = MaterialTheme.typography.bodyMedium, color = extra.muted, modifier = Modifier.padding(bottom = 4.dp).weight(1f))
            cmp.change?.let { ChangeChip(it) }
        }
        ShareBar(slices, Modifier.padding(top = 12.dp))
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
 * Shades of the one brand orange, biggest slice darkest. On an orange card the slices are white and
 * cream instead, so they stand out from the card (orange on orange can't be told apart).
 */
@Composable
fun sliceColors(): List<Color> = if (LocalOnHero.current)
    listOf(Color.White, Color(0xFFFFE6A0), Color.White.copy(alpha = 0.62f), Color(0xFF5A1E00).copy(alpha = 0.55f), Color.White.copy(alpha = 0.32f))
else listOf(Palette.Burnt, MaterialTheme.colorScheme.primary, Palette.OrangeBright.copy(alpha = 0.6f),
    MaterialTheme.colorScheme.primary.copy(alpha = 0.35f), extra.muted.copy(alpha = 0.35f))

/** One bar split by category, with the names and amounts under it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ShareBar(slices: List<Pair<String, Double>>, modifier: Modifier = Modifier, cur: String? = null) {
    val total = slices.sumOf { it.second }.coerceAtLeast(0.01)
    val colors = sliceColors()
    Column(modifier) {
        Row(Modifier.fillMaxWidth().height(12.dp).clip(CircleShape).background(extra.panel), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            slices.forEachIndexed { i, (_, v) -> if (v / total > 0.004) Box(Modifier.weight((v / total).toFloat()).fillMaxHeight().background(colors[i % colors.size])) }
        }
        FlowRow(Modifier.padding(top = 10.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            slices.forEachIndexed { i, (name, v) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(colors[i % colors.size]))
                    Text(name, style = MaterialTheme.typography.bodySmall, color = extra.muted, maxLines = 1, modifier = Modifier.padding(start = 5.dp))
                    Text(" ${(v / total * 100).let { if (it > 0 && it < 1) "<1" else kotlin.math.round(it).toInt().toString() }}%", style = MaterialTheme.typography.labelMedium)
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
        o.nextDue?.let { n ->
            val late = n.epochDay < today()
            Spacer(Modifier.height(14.dp)); Hairline()
            Row(Modifier.fillMaxWidth().padding(top = 12.dp).pressable(scaleTo = 0.98f) {
                if (n.kind == DueKind.DEBT && n.refId != PLAN_ID) ui.go(Route.DebtDetail(n.refId)) else ui.go(Route.Debts)
            }.semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically) {
                Icon(if (late) Icons.Outlined.WarningAmber else Icons.Outlined.Event, null, Modifier.size(20.dp),
                    tint = if (late) extra.negative else MaterialTheme.colorScheme.primary)
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Text(if (late) "Late payment" else "Next payment", style = MaterialTheme.typography.bodySmall,
                        color = if (late) extra.negative else extra.muted)
                    Text(n.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(money(n.amount, cur, false), style = MaterialTheme.typography.titleSmall)
                    Text(
                        if (late) (if (o.lateCount > 1) "${o.lateCount} late" else "since ${n.epochDay.short()}")
                        else n.epochDay.relative().replaceFirstChar { it.uppercase() },
                        style = MaterialTheme.typography.bodySmall, color = if (late) extra.negative else extra.muted,
                    )
                }
            }
        }
    }
}
