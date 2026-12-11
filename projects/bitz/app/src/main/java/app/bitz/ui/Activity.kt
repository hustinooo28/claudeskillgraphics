package app.bitz.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.PieChart
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.bitz.LocalUi
import app.bitz.Route
import app.bitz.data.*

@Composable
fun ActivityScreen(data: AppData) {
    val ui = LocalUi.current
    val cur = data.settings.currency
    var month by remember { mutableStateOf(monthStart()) }
    var query by remember { mutableStateOf("") }
    var kind by remember { mutableStateOf<TxnType?>(null) }
    val start = month; val end = monthEnd(month)
    val q = query.trim().lowercase()
    // Searching looks through everything; otherwise it's one month at a time.
    val txns = data.txns.filter { t ->
        (if (q.isEmpty()) t.epochDay in start..end
        else t.note.lowercase().contains(q) || t.category.lowercase().contains(q) || money(t.amount, "", false).replace(",", "").contains(q.replace(",", "")))
            && (kind == null || t.type == kind)
    }.sortedWith(compareByDescending<Txn> { it.epochDay }.thenByDescending { it.minute ?: -1 })
    val out = txns.filter { it.type == TxnType.OUT }.sumOf { it.amount }
    val inn = txns.filter { it.type == TxnType.IN }.sumOf { it.amount }
    val byCat = txns.filter { it.type == TxnType.OUT }.groupBy { it.category }
        .mapValues { e -> e.value.sumOf { it.amount } }.toList().sortedByDescending { it.second }

    Page {
        item {
            ScreenTitle("Activity", actions = {
                RoundIcon(Icons.Outlined.Insights, "Your money", ink = false) { ui.go(Route.Analysis) }
                Spacer(Modifier.width(8.dp))
                RoundIcon(Icons.Outlined.PieChart, "Budgets", ink = false) { ui.go(Route.Budgets) }
            })
            Field(query, { query = it }, "Search notes, categories, amounts")
            Spacer(Modifier.height(10.dp))
            ChoiceRow(listOf<TxnType?>(null, TxnType.IN, TxnType.OUT), kind, { when (it) { null -> "All"; TxnType.IN -> "Money in"; TxnType.OUT -> "Taken out" } }) { kind = it }
            // Month switcher: the same round button on both sides, the month centred between them.
            if (q.isEmpty()) Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 14.dp)) {
                RoundIcon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, "Previous month", size = 40.dp) { month = monthStart(addMonths(month, -1)) }
                Text(month.monthLabel(), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
                val canGoOn = month < monthStart()
                Box(Modifier.alpha(if (canGoOn) 1f else 0.35f)) {
                    RoundIcon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, "Next month", size = 40.dp) { if (canGoOn) month = monthStart(addMonths(month, 1)) }
                }
            } else Spacer(Modifier.height(14.dp))
        }
        item {
            BCard {
                Row {
                    Column(Modifier.weight(1f)) { Eyebrow("Taken out"); Text(money(out, cur), style = MaterialTheme.typography.headlineSmall) }
                    Column(Modifier.weight(1f)) { Eyebrow("Added"); Text(money(inn, cur), style = MaterialTheme.typography.headlineSmall, color = extra.positive) }
                }
                if (byCat.isNotEmpty()) {
                    Spacer(Modifier.height(14.dp))
                    Row(Modifier.fillMaxWidth().height(10.dp).clip(CircleShape)) {
                        byCat.forEachIndexed { i, (_, v) ->
                            Box(Modifier.weight((v / out).toFloat().coerceAtLeast(0.01f)).fillMaxHeight()
                                .background(Palette.series[i % Palette.series.size]))
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    byCat.take(6).forEachIndexed { i, (c, v) ->
                        Row(Modifier.padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(8.dp).clip(CircleShape).background(Palette.series[i % Palette.series.size]))
                            Text(c, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(start = 8.dp).weight(1f))
                            Text("${money(v, cur, false)} · ${shareLabel(v, out)}", style = MaterialTheme.typography.bodySmall, color = extra.muted)
                        }
                    }
                }
            }
        }
        if (txns.isEmpty()) item {
            Spacer(Modifier.height(16.dp))
            if (q.isNotEmpty()) EmptyNote("Nothing matches \"$query\"", "Try a shorter word, a category like Food, or an amount like 150.")
            else EmptyNote("No entries this month", "Every time you add funds or take some out of your jar, it shows up here.",
                "Add money") { ui.sheet(Sheet.AddTxn(TxnType.IN)) }
        }
        // One card per day: a header with the day's totals, then each entry with its time.
        txns.groupBy { it.epochDay }.forEach { (day, list) ->
            item(key = "d$day") {
                val dayIn = list.filter { it.type == TxnType.IN }.sumOf { it.amount }
                val dayOut = list.filter { it.type == TxnType.OUT }.sumOf { it.amount }
                Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 22.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(day.ago().replaceFirstChar { it.uppercase() } + (if (day.ago() != day.pretty()) " · ${day.pretty()}" else ""),
                        style = MaterialTheme.typography.labelLarge, color = extra.muted, modifier = Modifier.weight(1f))
                    Text(listOfNotNull(
                        ("+" + money(dayIn, cur)).takeIf { dayIn > 0 },
                        ("−" + money(dayOut, cur)).takeIf { dayOut > 0 },
                    ).joinToString("  "), style = MaterialTheme.typography.labelMedium, color = extra.muted)
                }
                ListCard {
                    list.forEachIndexed { i, t ->
                        if (i > 0) Hairline(inset = 56.dp)
                        ListRow(
                            title = t.note.ifBlank { t.category },
                            // Every row has a second line, so rows line up: the time, and what it was for. Entries from before
                            // times were kept (or recorded for an earlier day) say what kind of entry they are instead.
                            subtitle = listOfNotNull(t.minute?.let { clockLabel(it) }, t.category.takeIf { t.note.isNotBlank() }).joinToString(" · ")
                                .ifBlank { if (t.type == TxnType.IN) "Money in" else "Expense" },
                            trailing = (if (t.type == TxnType.IN) "+" else "−") + money(t.amount, cur),
                            trailingColor = if (t.type == TxnType.IN) extra.positive else MaterialTheme.colorScheme.onSurface,
                            leading = { TxnIcon(t.type, t.category) },
                        ) { ui.sheet(Sheet.AddTxn(edit = t)) }
                    }
                }
            }
        }
    }
}

@Composable
fun BudgetsScreen(data: AppData) {
    val ui = LocalUi.current
    val cur = data.settings.currency
    val status = remember(data) { data.budgets.map { data.budgetStatus(it) } }
    Page {
        item {
            ScreenTitle("Budgets", onBack = ui.back, actions = {
                RoundIcon(Icons.Outlined.Add, "Add budget", ink = false) { ui.sheet(Sheet.EditBudget()) }
            })
        }
        if (data.budgets.isEmpty()) item {
            EmptyNote("No budgets yet", "Try Food ₱1,500 a week, Transport ₱100 a day, Shopping ₱1,500 a month. Bitzy warns you at 80%, before it's gone.",
                "Set a budget") { ui.sheet(Sheet.EditBudget()) }
        } else {
            item {
                val left = status.sumOf { max(0.0, it.left) }
                val near = status.count { it.used >= 0.8 }
                HeroCard {
                    Text("Left in your budgets", style = MaterialTheme.typography.bodyMedium, color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.85f))
                    MoneyText(left, cur, MaterialTheme.typography.displayLarge, androidx.compose.ui.graphics.Color.White, decimals = false)
                    Text(if (near == 0) "All ${status.size} on track" else "$near of ${status.size} at 80% or more",
                        style = MaterialTheme.typography.bodySmall, color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.85f))
                }
                Spacer(Modifier.height(12.dp))
            }
            BudgetPeriod.values().forEach { p ->
                val list = status.filter { it.budget.period == p }
                if (list.isNotEmpty()) {
                    item { SectionHeader(p.label) }
                    items(list, key = { it.budget.id }) { st ->
                        BCard(Modifier.padding(bottom = 10.dp)) { BudgetLine(st, cur) { ui.sheet(Sheet.EditBudget(st.budget)) } }
                    }
                }
            }
        }
    }
}

private fun max(a: Double, b: Double) = kotlin.math.max(a, b)

/** "2:05 pm" from minutes after midnight. */
fun clockLabel(minute: Int): String {
    val h = (minute / 60) % 24
    return "%d:%02d %s".format(if (h % 12 == 0) 12 else h % 12, minute % 60, if (h < 12) "am" else "pm")
}

/** A category's share of spending: "<1%" rather than a misleading "0%" for small amounts. */
fun shareLabel(part: Double, whole: Double): String {
    if (whole <= 0 || part <= 0) return "0%"
    val pct = part / whole * 100
    return if (pct < 1) "<1%" else "${kotlin.math.round(pct).toInt()}%"
}
