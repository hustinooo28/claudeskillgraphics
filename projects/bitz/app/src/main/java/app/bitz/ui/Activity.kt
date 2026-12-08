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
    val start = month; val end = monthEnd(month)
    val txns = data.txns.filter { it.epochDay in start..end }.sortedByDescending { it.epochDay }
    val out = txns.filter { it.type == TxnType.OUT }.sumOf { it.amount }
    val inn = txns.filter { it.type == TxnType.IN }.sumOf { it.amount }
    val byCat = txns.filter { it.type == TxnType.OUT }.groupBy { it.category }
        .mapValues { e -> e.value.sumOf { it.amount } }.toList().sortedByDescending { it.second }

    Page {
        item {
            ScreenTitle("Activity", actions = {
                RoundIcon(Icons.Outlined.PieChart, "Budgets", ink = false) { ui.go(Route.Budgets) }
            })
            Row(verticalAlignment = Alignment.CenterVertically) {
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
                    Column(Modifier.weight(1f)) { Eyebrow("Out"); Text(money(out, cur), style = MaterialTheme.typography.headlineSmall) }
                    Column(Modifier.weight(1f)) { Eyebrow("In"); Text(money(inn, cur), style = MaterialTheme.typography.headlineSmall, color = extra.positive) }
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
            EmptyNote("No entries this month", "Log what you spend and receive — or let Bitz pick them up from GCash, GoTyme and Shopee notifications.",
                "Add an entry") { ui.sheet(Sheet.AddTxn()) }
        }
        txns.groupBy { it.epochDay }.forEach { (day, list) ->
            item(key = "h$day") {
                Text(day.relative().replaceFirstChar { it.uppercase() } + (if (day.relative() != day.pretty()) " · ${day.pretty()}" else ""),
                    style = MaterialTheme.typography.labelMedium, color = extra.muted, modifier = Modifier.padding(top = 18.dp, bottom = 4.dp))
            }
            items(list, key = { it.id }) { t ->
                val acc = data.accounts.find { it.id == t.accountId }
                ListRow(
                    title = t.note.ifBlank { t.category },
                    subtitle = listOfNotNull(t.category.takeIf { t.note.isNotBlank() }, acc?.name).joinToString(" · ").ifBlank { null },
                    trailing = (if (t.type == TxnType.IN) "+" else "−") + money(t.amount, cur),
                    trailingColor = if (t.type == TxnType.IN) extra.positive else MaterialTheme.colorScheme.onSurface,
                    leading = { SourceBadge(acc?.source, fallback = t.category) },
                ) { ui.sheet(Sheet.AddTxn(edit = t)) }
            }
        }
    }
}

@Composable
fun BudgetsScreen(data: AppData) {
    val ui = LocalUi.current
    val cur = data.settings.currency
    val total = data.budgets.sumOf { it.monthlyLimit }
    val spent = data.budgets.sumOf { data.spentThisMonth(it.category) }
    Page {
        item {
            ScreenTitle("Budgets", "Monthly caps per category · ${monthStart().monthLabel()}", onBack = ui.back, actions = {
                RoundIcon(Icons.Outlined.Add, "Add budget", ink = false) { ui.sheet(Sheet.EditBudget()) }
            })
        }
        if (data.budgets.isEmpty()) item {
            EmptyNote("No budgets yet", "Try Food ₱6,000, Transport ₱2,500, Shopping ₱1,500 — then watch the bars.",
                "Set a budget") { ui.sheet(Sheet.EditBudget()) }
        } else {
            item {
                HeroCard {
                    Eyebrow("Left to spend in budgets")
                    Text(money(total - spent, cur), style = MaterialTheme.typography.displaySmall)
                    Spacer(Modifier.height(8.dp))
                    Bar((spent / total).toFloat())
                    Text("${money(spent, cur, false)} of ${money(total, cur, false)} used", style = MaterialTheme.typography.bodySmall,
                        color = extra.muted, modifier = Modifier.padding(top = 6.dp))
                }
                Spacer(Modifier.height(12.dp))
            }
            items(data.budgets, key = { it.id }) { b ->
                BCard(Modifier.padding(bottom = 10.dp)) { BudgetLine(b, data.spentThisMonth(b.category), cur) { ui.sheet(Sheet.EditBudget(b)) } }
            }
        }
    }
}
