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
import androidx.compose.ui.draw.clip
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
    }.sortedByDescending { it.epochDay }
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
            if (q.isEmpty()) Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
                RoundIcon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, "Previous month", ink = false) { month = monthStart(addMonths(month, -1)) }
                Text(month.monthLabel(), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                IconButton(onClick = { month = monthStart(addMonths(month, 1)) }, enabled = month < monthStart()) {
                    Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, "Next month")
                }
            }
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
                            Text("${money(v, cur, false)} · ${(v / out * 100).toInt()}%", style = MaterialTheme.typography.bodySmall, color = extra.muted)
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
        txns.groupBy { it.epochDay }.forEach { (day, list) ->
            item(key = "h$day") {
                Text(day.ago().replaceFirstChar { it.uppercase() } + (if (day.ago() != day.pretty()) " · ${day.pretty()}" else ""),
                    style = MaterialTheme.typography.labelMedium, color = extra.muted, modifier = Modifier.padding(top = 18.dp, bottom = 4.dp))
            }
            items(list, key = { it.id }) { t ->
                ListRow(
                    title = t.note.ifBlank { t.category },
                    subtitle = t.category.takeIf { t.note.isNotBlank() },
                    trailing = (if (t.type == TxnType.IN) "+" else "−") + money(t.amount, cur),
                    trailingColor = if (t.type == TxnType.IN) extra.positive else MaterialTheme.colorScheme.onSurface,
                    leading = { TxnIcon(t.type, t.category) },
                ) { ui.sheet(Sheet.AddTxn(edit = t)) }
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
            ScreenTitle("Budgets", "Spending limits per category", onBack = ui.back, actions = {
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
