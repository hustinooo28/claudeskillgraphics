package app.bitz.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.bitz.LocalUi
import app.bitz.Route
import app.bitz.data.*

/**
 * This week's plan, as one sum: what comes in (from the income you entered), minus what to set aside
 * for loans, bills and goals, leaves what you can spend. Every figure is the user's own: nothing is
 * assumed, and the income line says exactly how its weekly amount was worked out.
 */
@Composable
fun PlanScreen(data: AppData) {
    val ui = LocalUi.current
    val cur = data.settings.currency
    val plan = remember(data) { data.weeklyPlan() }
    val start = weekStartOf(today())
    val incomes = data.profile?.incomes.orEmpty().filter { it.amount > 0 }

    Page {
        item { ScreenTitle("This week", "${start.pretty()} – ${(start + 6).pretty()}", onBack = ui.back) }
        if (plan.health == Health.NO_INCOME) {
            item {
                BCard(radius = 28.dp, padding = 20.dp) {
                    Text("Add your income first", style = MaterialTheme.typography.headlineSmall)
                    Text("Tell Bitz what you get, like your allowance, and it splits it into saving, paying and spending.",
                        style = MaterialTheme.typography.bodyMedium, color = extra.muted, modifier = Modifier.padding(top = 6.dp))
                    Spacer(Modifier.height(16.dp))
                    PrimaryButton("Add income", Modifier.fillMaxWidth()) { ui.sheet(Sheet.EditProfile) }
                }
            }
            return@Page
        }
        item {
            BCard(Modifier.rise(0), radius = 28.dp, padding = 20.dp) {
                val short = plan.free < 0
                Eyebrow(if (short) "Short this week" else "Left to spend this week")
                MoneyText(kotlin.math.abs(plan.free), cur, MaterialTheme.typography.displayMedium,
                    if (short) extra.negative else MaterialTheme.colorScheme.onSurface, decimals = false)
                Spacer(Modifier.height(16.dp))
                // The sum, line by line.
                // One line until tapped: the breakdown and the way to change it sit underneath.
                var open by remember { mutableStateOf(false) }
                SumLine("Coming in (expected)", money(plan.income, cur, false), chevron = if (open) 1 else 0, onClick = { open = !open }) {
                    AnimatedVisibility(open) {
                        Column(Modifier.padding(top = 4.dp)) {
                            incomes.forEach { Text(incomeLine(it, cur), style = MaterialTheme.typography.bodySmall, color = extra.muted) }
                            Text("Change income", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(top = 6.dp).clip(CircleShape).pressable { ui.sheet(Sheet.EditProfile) }.padding(vertical = 6.dp))
                        }
                    }
                }
                if (plan.committed > 0) SumLine("Set aside", "− " + money(plan.committed, cur, false))
                Hairline(); Spacer(Modifier.height(10.dp))
                SumLine(if (short) "Short" else "To spend", money(plan.free, cur, false), bold = true)
            }
        }
        if (plan.lines.isNotEmpty()) {
            item { SectionHeader("Set aside this week") }
            item {
                ListCard(Modifier.rise(2)) {
                    plan.lines.forEachIndexed { i, l ->
                        if (i > 0) Hairline(56.dp)
                        PlanRow(l, cur) {
                            when (l.kind) {
                                PlanLine.Kind.GOAL -> ui.sheet(Sheet.Contribute(l.refId))
                                PlanLine.Kind.LOAN -> ui.go(if (l.refId == PLAN_ID) Route.Planner else Route.DebtDetail(l.refId))
                                PlanLine.Kind.BILL -> data.bills.find { it.id == l.refId }?.let { ui.sheet(Sheet.EditBill(it)) }
                                PlanLine.Kind.SAVE -> ui.sheet(Sheet.EditGoal())
                            }
                        }
                    }
                }
            }
        }
    }
}

/** How one income becomes a weekly amount, in plain words: "Allowance: ₱400 a day × 5 days". */
fun incomeLine(inc: Income, cur: String): String {
    val days = inc.allowanceDays().size
    val m = money(inc.amount, cur, false)
    return when {
        days > 0 -> "${inc.label}: $m a day × $days day${if (days == 1) "" else "s"}"
        inc.freq == Freq.WEEKLY -> "${inc.label}: $m a week"
        else -> "${inc.label}: $m ${inc.freq.label.lowercase()} ≈ ${money(inc.amount * inc.perWeek(), cur, false)} a week"
    }
}

@Composable
private fun SumLine(label: String, value: String, bold: Boolean = false, chevron: Int = -1, onClick: (() -> Unit)? = null, detail: @Composable ColumnScope.() -> Unit = {}) {
    Row(Modifier.fillMaxWidth().then(if (onClick != null) Modifier.pressable(scaleTo = 0.98f, onClick = onClick) else Modifier)
        .padding(bottom = 10.dp), verticalAlignment = Alignment.Top) {
        Column(Modifier.weight(1f)) {
            Text(label, style = if (bold) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyLarge)
            detail()
        }
        Text(value, style = if (bold) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyLarge)
        // -1: nothing to open; 0: closed; 1: open.
        if (chevron >= 0) Icon(if (chevron == 1) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, if (chevron == 1) "Hide details" else "Show details",
            Modifier.padding(start = 4.dp).size(22.dp), tint = extra.muted)
    }
}

@Composable
private fun PlanRow(l: PlanLine, cur: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().pressable(scaleTo = 0.98f, onClick = onClick).padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Monogram(l.title)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(l.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(l.note, style = MaterialTheme.typography.bodySmall, color = extra.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(12.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text(money(l.weekly, cur, false), style = MaterialTheme.typography.titleSmall,
                color = if (l.kind == PlanLine.Kind.GOAL || l.kind == PlanLine.Kind.SAVE) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
        }
    }
}
