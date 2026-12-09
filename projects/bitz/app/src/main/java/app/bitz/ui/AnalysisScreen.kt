package app.bitz.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import app.bitz.LocalUi
import app.bitz.data.*
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * "Your money": where your jar is heading, how this week and month compare with the last,
 * habits, things that repeat, and anything unusual. All from your own entries.
 */
@Composable
fun AnalysisScreen(data: AppData) {
    val ui = LocalUi.current
    val cur = data.settings.currency
    val now = today()
    val forecast = remember(data) { data.forecast(now) }
    var monthView by remember { mutableStateOf(false) }
    val cmp = remember(data, monthView) { if (monthView) data.compareMonths(now) else data.compareWeeks(now) }
    val habits = remember(data) { data.habits(now) }
    val repeating = remember(data) { data.repeatingExpenses(now) }
    val unusual = remember(data) { data.unusualSpending(now) }
    val act = rememberInsightAction()

    Page {
        item { ScreenTitle("Your money", "What Bitzy sees in your entries", onBack = ui.back) }

        // Where the jar is heading.
        item {
            if (forecast == null) EmptyNote("Not enough entries yet", "Log what you spend for about a week and Bitzy can forecast where your jar is heading.",
                "Take out") { ui.sheet(Sheet.AddTxn(TxnType.OUT)) }
            else HeroCard {
                val f = forecast
                val until = f.untilWhat?.let { "by $it (${f.until.pretty()})" } ?: "by ${f.until.pretty()}"
                Text("Your jar $until", style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.85f))
                MoneyText(f.end, cur, MaterialTheme.typography.displayLarge, Color.White, decimals = false)
                Text(
                    if (f.runsShort) "Runs out around ${f.lowestDay.pretty()} at this pace"
                    else "At about ${money(f.dailySpend, cur, false)} a day" + if (f.dues > 0) ", with ${money(f.dues, cur, false)} due" else "",
                    style = MaterialTheme.typography.titleSmall, color = Color.White,
                )
                Spacer(Modifier.height(14.dp))
                ForecastChart(f, Modifier.fillMaxWidth().height(110.dp))
                Spacer(Modifier.height(6.dp))
                Row {
                    Text("Today ${money(f.start, cur, false)}", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.8f), modifier = Modifier.weight(1f))
                    Text(f.until.pretty(), style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.8f))
                }
                if (f.untilWhat == null) Text("Add your income in Settings → You to forecast up to your next payday.",
                    style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.85f), modifier = Modifier.padding(top = 8.dp))
                else if (data.nextIncome(now)?.estimated == true) Text("Payday is estimated from your income settings. Log your income when it arrives and it gets sharper.",
                    style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.75f), modifier = Modifier.padding(top = 8.dp))
            }
        }

        // This vs last.
        item {
            SectionHeader("Compared with before")
            Segmented(listOf(false, true), monthView, { if (it) "This month" else "This week" }) { monthView = it }
            Spacer(Modifier.height(10.dp))
            BCard {
                Row(verticalAlignment = Alignment.Bottom) {
                    Column(Modifier.weight(1f)) {
                        Eyebrow(if (monthView) "Spent this month" else "Spent this week")
                        Text(money(cmp.current, cur, false), style = MaterialTheme.typography.headlineSmall)
                    }
                    cmp.change?.let { ch ->
                        val up = ch > 0
                        Row(verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.clip(CircleShape).background((if (up) extra.negative else extra.positive).copy(alpha = 0.12f)).padding(horizontal = 10.dp, vertical = 5.dp)) {
                            Icon(if (up) Icons.Outlined.ArrowUpward else Icons.Outlined.ArrowDownward, null, tint = if (up) extra.negative else extra.positive, modifier = Modifier.size(14.dp))
                            Text("${abs(ch * 100).toInt()}%", style = MaterialTheme.typography.labelLarge, color = if (up) extra.negative else extra.positive)
                        }
                    }
                }
                Text("${money(cmp.previous, cur, false)} ${cmp.label}", style = MaterialTheme.typography.bodySmall, color = extra.muted)
                val rows = cmp.byCategory.filter { abs(it.diff) >= 1 }.take(5)
                if (rows.isNotEmpty()) Spacer(Modifier.height(10.dp))
                val scale = rows.maxOfOrNull { max(it.now, it.before) }?.coerceAtLeast(1.0) ?: 1.0
                rows.forEach { c ->
                    Column(Modifier.padding(vertical = 6.dp)) {
                        Row {
                            Text(c.category, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                            Text((if (c.diff > 0) "+" else "−") + money(abs(c.diff), cur, false), style = MaterialTheme.typography.bodyMedium,
                                color = if (c.diff > 0) extra.negative else extra.positive)
                        }
                        Spacer(Modifier.height(4.dp))
                        Bar((c.now / scale).toFloat(), MaterialTheme.colorScheme.primary, height = 6.dp)
                        Spacer(Modifier.height(3.dp))
                        Bar((c.before / scale).toFloat(), extra.muted.copy(alpha = 0.45f), height = 6.dp)
                    }
                }
                if (rows.isNotEmpty()) Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    LegendDot(MaterialTheme.colorScheme.primary, "Now"); LegendDot(extra.muted.copy(alpha = 0.45f), "Before")
                }
                if (cmp.current == 0.0 && cmp.previous == 0.0) Text("Nothing logged in either period yet.", style = MaterialTheme.typography.bodySmall, color = extra.muted)
            }
        }

        if (habits.isNotEmpty()) item {
            SectionHeader("Your habits")
            ListCard {
                habits.forEachIndexed { i, h ->
                    if (i > 0) Hairline()
                    Row(Modifier.padding(vertical = 12.dp), verticalAlignment = Alignment.Top) {
                        Icon(Icons.Outlined.Lightbulb, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(10.dp))
                        Text(h, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }

        if (repeating.isNotEmpty()) item {
            SectionHeader("Things that repeat")
            ListCard {
                repeating.take(5).forEachIndexed { i, r ->
                    if (i > 0) Hairline(56.dp)
                    ListRow(r.name, "${money(r.amount, cur, false)} ${r.interval} · seen ${r.times}×", money(r.perMonth, cur, false), "a month",
                        leading = { Monogram(r.name) }) { act(Do.AddBill(r.name, r.amount, r.category, r.next, r.everyDays)) }
                }
            }
            Text("Tap one to add it as a bill, so it's planned for and reminded. Not needed anymore? Now's a good time to cancel it.",
                style = MaterialTheme.typography.bodySmall, color = extra.muted, modifier = Modifier.padding(top = 6.dp))
        }

        if (unusual.isNotEmpty()) item {
            SectionHeader("Stood out")
            ListCard {
                unusual.take(4).forEachIndexed { i, u ->
                    if (i > 0) Hairline(56.dp)
                    ListRow(u.txn.note.ifBlank { u.txn.category }, "${u.txn.epochDay.pretty()} · ${u.times.toInt()}× your usual ${u.txn.category.lowercase()} (${money(u.typical, cur, false)})",
                        money(u.txn.amount, cur, false), leading = { TxnIcon(TxnType.OUT) }) { ui.sheet(Sheet.AddTxn(edit = u.txn)) }
                }
            }
        }

        item {
            Spacer(Modifier.height(16.dp))
            Text("Bitzy works this out on your phone from the entries you log. The more you log, the sharper it gets.",
                style = MaterialTheme.typography.bodySmall, color = extra.muted)
        }
    }
}

@Composable
private fun LegendDot(c: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(c)); Spacer(Modifier.width(5.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = extra.muted)
    }
}

/** The jar's balance day by day until the next income, with a zero line when it gets close. */
@Composable
fun ForecastChart(f: Forecast, modifier: Modifier = Modifier, line: Color = Color.White) {
    val pts = f.path
    Canvas(modifier) {
        if (pts.size < 2) return@Canvas
        val hi = max(pts.maxOf { it.second }, 1.0)
        val lo = min(pts.minOf { it.second }, 0.0)
        val span = (hi - lo).coerceAtLeast(1.0)
        fun x(i: Int) = size.width * i / (pts.size - 1)
        fun y(v: Double) = (size.height * (1 - (v - lo) / span)).toFloat()
        // Zero line (only meaningful when the path gets near it).
        if (lo < 0 || pts.minOf { it.second } < hi * 0.2) drawLine(line.copy(alpha = 0.5f), Offset(0f, y(0.0)), Offset(size.width, y(0.0)), 2f,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f)))
        val p = Path().apply { pts.forEachIndexed { i, (_, v) -> if (i == 0) moveTo(x(i), y(v)) else lineTo(x(i), y(v)) } }
        val fill = Path().apply { addPath(p); lineTo(size.width, size.height); lineTo(0f, size.height); close() }
        drawPath(fill, Brush.verticalGradient(listOf(line.copy(alpha = 0.28f), line.copy(alpha = 0f))))
        drawPath(p, line, style = Stroke(5f, cap = StrokeCap.Round))
        drawCircle(line, 8f, Offset(x(pts.size - 1), y(pts.last().second)))
    }
}

/**
 * The dashboard on Home: money in, spent, saved and budget left for this week or month,
 * plus where the jar is heading. Tapping it opens the full picture.
 */
@Composable
fun SummaryCard(data: AppData, modifier: Modifier = Modifier) {
    val ui = LocalUi.current
    val cur = data.settings.currency
    var month by remember { mutableStateOf(false) }
    val s = remember(data, month) { data.summary(month) }
    val budgets = remember(data, month) {
        data.budgets.filter { it.period == (if (month) BudgetPeriod.MONTH else BudgetPeriod.WEEK) }.map { data.budgetStatus(it) }
    }
    val f = remember(data) { data.forecast() }
    val plan = remember(data) { data.weeklyPlan() }
    BCard(modifier, onClick = { ui.go(app.bitz.Route.Analysis) }, padding = 18.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Summary", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Segmented(listOf(false, true), month, { if (it) "Month" else "Week" }, Modifier.width(160.dp)) { month = it }
        }
        Spacer(Modifier.height(14.dp))
        Row {
            Stat("Money in", s.income, cur, Modifier.weight(1f), extra.positive)
            Stat("Spent", s.spent, cur, Modifier.weight(1f))
            Stat("Saved", s.saved, cur, Modifier.weight(1f), MaterialTheme.colorScheme.primary)
        }
        Spacer(Modifier.height(12.dp))
        Row {
            if (budgets.isNotEmpty()) Stat("Budget left", budgets.sumOf { it.left }, cur, Modifier.weight(1f))
            else Stat("Free / day", plan.perDay, cur, Modifier.weight(1f))
            Stat("Paid to loans", s.paid, cur, Modifier.weight(1f))
            Stat("Due in 7 days", data.upcoming(7).sumOf { it.amount }, cur, Modifier.weight(1f), if (data.upcoming(7).sumOf { it.amount } > data.jar.balance) extra.negative else Color.Unspecified)
        }
        if (f != null) {
            Spacer(Modifier.height(14.dp))
            Hairline()
            Spacer(Modifier.height(12.dp))
            Text(
                (if (f.runsShort) "⚠ " else "") + "At your current pace, your jar may be at ${money(f.end, cur, false)} " +
                    (f.untilWhat?.let { "before $it (${f.until.pretty()})." } ?: "by ${f.until.pretty()}."),
                style = MaterialTheme.typography.bodySmall, color = if (f.runsShort) extra.negative else extra.muted,
            )
        }
    }
}

@Composable
private fun Stat(label: String, v: Double, cur: String, modifier: Modifier, color: Color = Color.Unspecified) {
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = extra.muted, maxLines = 1)
        MoneyText(v, cur, MaterialTheme.typography.titleMedium, color, decimals = false)
    }
}
