package app.bitz.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Savings
import androidx.compose.material.icons.outlined.CreditCard
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import kotlin.math.roundToInt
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
    // "By payday" when payday is a few days off; when money comes in nearly every day (an allowance), a
    // chart to tomorrow is a dot, so it looks a week ahead with the allowance days added in.
    val forecast = remember(data) { data.forecast(now)?.let { f -> if (f.until - now < 3) data.forecast(now, minDays = 7) else f } }
    var monthView by remember { mutableStateOf(false) }
    val cmp = remember(data, monthView) { if (monthView) data.compareMonths(now, withLoans = true) else data.compareWeeks(now, withLoans = true) }
    val flow = remember(data, monthView) { data.moneyFlow(monthView, now) }
    val habits = remember(data) { data.habits(now) }
    val repeating = remember(data) { data.repeatingExpenses(now) }
    val unusual = remember(data) { data.unusualSpending(now) }
    val act = rememberInsightAction()

    Page {
        item { ScreenTitle("Analytics", actions = { TabActions() }) }
        item {
            Segmented(listOf(false, true), monthView, { if (it) "This month" else "This week" }) { monthView = it }
            Spacer(Modifier.height(14.dp))
        }
        // 1. What you spent, against the same days before, and on what. Only what you recorded.
        item {
            BCard(Modifier.rise(0), radius = 28.dp, padding = 20.dp) {
                Eyebrow(if (monthView) "Spent this month" else "Spent this week")
                Row(verticalAlignment = Alignment.CenterVertically) {
                    MoneyText(cmp.current, cur, MaterialTheme.typography.displaySmall, decimals = false, modifier = Modifier.weight(1f))
                    cmp.change?.let { ChangeChip(it) }
                }
                // Loan payments are money out too, so they're in the total; this line says how much of it.
                if (cmp.loans > 0) Text("Includes ${money(cmp.loans, cur, false)} paid to loans",
                    style = MaterialTheme.typography.bodySmall, color = extra.muted)
                Text(if (cmp.previous > 0) "${money(cmp.previous, cur, false)} ${cmp.label}" else "Nothing to compare with yet",
                    style = MaterialTheme.typography.bodySmall, color = extra.muted)
                // Where the money went: spending, savings and loans (and what's left of what came in), as shares.
                if (flow.slices.isNotEmpty()) {
                    Text((if (flow.ofIncome) "Of the ${money(flow.base, cur, false)} that came in" else "Of the ${money(flow.base, cur, false)} that went out") +
                        if (monthView) " this month" else " this week",
                        style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 16.dp, bottom = 8.dp))
                    ShareBar(flow.slices.map { it.name to it.amount })
                }
                Spacer(Modifier.height(14.dp)); Hairline(); Spacer(Modifier.height(12.dp))
                val s = remember(data, monthView) { data.summary(monthView) }
                Row {
                    Stat("Money in", s.income, cur, Modifier.weight(1f), extra.positive)
                    Stat("Saved", s.saved, cur, Modifier.weight(1f), MaterialTheme.colorScheme.primary)
                    Stat("Paid to loans", s.paid, cur, Modifier.weight(1f))
                }
            }
        }
        // 2. Where it went: each thing you spent on, savings, loans and what's left, with its share.
        if (flow.slices.isNotEmpty()) item {
            SectionHeader("Where it went")
            ListCard {
                flow.slices.forEachIndexed { i, c ->
                    if (i > 0) Hairline(56.dp)
                    val pct = (flow.share(c) * 100).let { if (it > 0 && it < 1) "<1" else it.roundToInt().toString() }
                    Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(42.dp).clip(CircleShape).background(extra.panel), contentAlignment = Alignment.Center) {
                            Icon(when (c.kind) {
                                FlowSlice.Kind.SAVED -> Icons.Outlined.Savings
                                FlowSlice.Kind.LOANS -> Icons.Outlined.CreditCard
                                FlowSlice.Kind.KEPT -> Icons.Outlined.AccountBalanceWallet
                                FlowSlice.Kind.SPENT -> categoryIcon(c.name)
                            }, null, Modifier.size(20.dp))
                        }
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(c.name, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f), maxLines = 1)
                                Text("$pct%", style = MaterialTheme.typography.labelMedium, color = extra.muted, modifier = Modifier.padding(end = 8.dp))
                                Text(money(c.amount, cur, false), style = MaterialTheme.typography.titleSmall)
                            }
                            Bar(flow.share(c).toFloat().coerceIn(0f, 1f), if (c.kind == FlowSlice.Kind.KEPT) extra.muted else MaterialTheme.colorScheme.primary,
                                Modifier.padding(top = 6.dp), height = 6.dp)
                            if (c.before > 0) Text("${money(c.before, cur, false)} before", style = MaterialTheme.typography.bodySmall,
                                color = extra.muted, modifier = Modifier.padding(top = 4.dp))
                        }
                    }
                }
            }
        } else item {
            Spacer(Modifier.height(16.dp))
            EmptyNote("Nothing recorded yet", "Record what you spend and Bitz shows where it goes.", "Record an expense") { ui.sheet(Sheet.AddTxn(TxnType.OUT)) }
        }

        // 3. Where the jar is heading.
        forecast?.let { f ->
            item {
                SectionHeader("Where your jar is heading")
                HeroCard {
                    val until = when {
                        f.incoming > 0 -> "in a week (${f.until.pretty()})"
                        f.untilWhat != null -> "by ${f.untilWhat} (${f.until.pretty()})"
                        else -> "by ${f.until.pretty()}"
                    }
                    Text("Your jar $until", style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.85f))
                    MoneyText(f.end, cur, MaterialTheme.typography.displayMedium, Color.White, decimals = false)
                    Text(
                        if (f.runsShort) "Runs out around ${f.lowestDay.pretty()} at this pace"
                        else "At about ${money(f.dailySpend, cur, false)} a day" +
                            (if (f.incoming > 0) ", with ${money(f.incoming, cur, false)} coming in" else "") +
                            (if (f.dues > 0) " and ${money(f.dues, cur, false)} due" else ""),
                        style = MaterialTheme.typography.titleSmall, color = Color.White,
                    )
                    Spacer(Modifier.height(14.dp))
                    ForecastChart(f, Modifier.fillMaxWidth().height(100.dp))
                    Text((if (f.early) "An early estimate from ${f.basisDays} day${if (f.basisDays == 1) "" else "s"} of records. It gets better each day you log"
                        else "An estimate from your recent spending") + if (f.incoming > 0 || data.nextIncome(now)?.estimated == true) " and your usual income." else ".",
                        style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.8f), modifier = Modifier.padding(top = 8.dp))
                }
            }
        }

        // 4. The weekly plan, one tap away.
        item {
            SectionHeader("Your weekly plan")
            val plan = remember(data) { data.weeklyPlan() }
            ListCard {
                ListRow(
                    if (plan.health == Health.NO_INCOME) "Add your income" else "This week's plan",
                    if (plan.health == Health.NO_INCOME) "Bitz splits it into saving, paying and spending"
                    else "About ${money(plan.income, cur, false)} expected · ${money(kotlin.math.max(0.0, plan.free), cur, false)} of it for spending",
                    leading = { IconBadge(Icons.Outlined.CalendarMonth, MaterialTheme.colorScheme.primary, 42.dp) },
                ) { if (plan.health == Health.NO_INCOME) ui.sheet(Sheet.EditProfile) else ui.go(app.bitz.Route.Plan) }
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
        val top = pts.maxOf { it.second }; val bottom = pts.minOf { it.second }
        // Scaled to the change itself, so ₱20 off a ₱1,000 jar still shows as a slope; zero comes into
        // view only when the jar gets near it.
        val change = max(top - bottom, max(abs(top), 1.0) * 0.08)
        val hi = top + change * 0.15
        val lo = if (bottom < change * 1.5) min(bottom, 0.0) - change * 0.1 else bottom - change * 0.6
        val span = (hi - lo).coerceAtLeast(1.0)
        val pad = 6.dp.toPx()
        fun x(i: Int) = size.width * i / (pts.size - 1)
        fun y(v: Double) = (pad + (size.height - 2 * pad) * (1 - (v - lo) / span)).toFloat()
        // Zero line (only meaningful when the path gets near it).
        if (lo <= 0) drawLine(line.copy(alpha = 0.5f), Offset(0f, y(0.0)), Offset(size.width, y(0.0)), 2f,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f)))
        val p = Path().apply { pts.forEachIndexed { i, (_, v) -> if (i == 0) moveTo(x(i), y(v)) else lineTo(x(i), y(v)) } }
        val fill = Path().apply { addPath(p); lineTo(size.width, size.height); lineTo(0f, size.height); close() }
        drawPath(fill, Brush.verticalGradient(listOf(line.copy(alpha = 0.28f), line.copy(alpha = 0f))))
        drawPath(p, line, style = Stroke(5f, cap = StrokeCap.Round))
        drawCircle(line, 8f, Offset(x(pts.size - 1), y(pts.last().second)))
    }
}

@Composable
private fun Stat(label: String, v: Double, cur: String, modifier: Modifier, color: Color = Color.Unspecified) {
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = extra.muted, maxLines = 1)
        MoneyText(v, cur, MaterialTheme.typography.titleMedium, color, decimals = false)
    }
}
