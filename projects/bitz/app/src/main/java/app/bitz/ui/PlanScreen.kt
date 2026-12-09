package app.bitz.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material.icons.outlined.Person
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

@Composable
fun PlanScreen(data: AppData) {
    val ui = LocalUi.current
    val cur = data.settings.currency
    val plan = remember(data) { data.weeklyPlan() }
    val labels = plan.lines.map { it.label }.distinct()
    var filter by remember { mutableStateOf<String?>(null) }
    val shown = plan.lines.filter { filter == null || it.label == filter }
    val start = today() - (today().date().dayOfWeek.value - 1)

    Page {
        item {
            ScreenTitle("This week", "${start.pretty()} – ${(start + 6).pretty()}", actions = {
                RoundIcon(Icons.Outlined.Person, "Your income") { ui.sheet(Sheet.EditProfile) }
                TabActions()
            })
        }
        item {
            // A plain card, not the orange hero: that is kept for the jar and safe to spend.
            BCard(Modifier.rise(0), radius = 28.dp, padding = 20.dp) {
                if (plan.health == Health.NO_INCOME) {
                    Text("Let's plan your week", style = MaterialTheme.typography.headlineMedium)
                    Text("Add your allowance, salary or other income and Bitz suggests what to save and pay every week.",
                        style = MaterialTheme.typography.bodyMedium, color = extra.muted, modifier = Modifier.padding(top = 6.dp))
                    Spacer(Modifier.height(16.dp))
                    PrimaryButton("Add income", Modifier.fillMaxWidth()) { ui.sheet(Sheet.EditProfile) }
                    return@BCard
                }
                // The income plan: what this week's income should cover. What's safe to spend from the jar
                // right now is one number, on Home and below; this is the plan behind it.
                Text("Left for living from this week's income", style = MaterialTheme.typography.bodyMedium, color = extra.muted)
                MoneyText(kotlin.math.max(0.0, plan.free), cur, MaterialTheme.typography.displayLarge, decimals = false,
                    modifier = Modifier.padding(top = 4.dp))
                val sts = remember(data) { data.safeToSpend() }
                Row(Modifier.pressable { ui.sheet(Sheet.SafeToSpend) }.padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (sts.short > 0) Icon(Icons.Outlined.WarningAmber, "Warning", Modifier.size(14.dp), tint = extra.negative)
                    Text(
                        "Safe to spend now: " + (if (sts.short > 0) "${money(sts.short, cur, false)} short" else "${money(sts.safe, cur, false)} (${money(sts.perDay, cur, false)}/day)") + " ›",
                        style = MaterialTheme.typography.bodySmall, color = if (sts.short > 0) extra.negative else extra.muted)
                }
                AllocationBar(plan, cur, Modifier.padding(top = 16.dp))
                Spacer(Modifier.height(14.dp))
                val hc = when (plan.health) { Health.OVER -> extra.negative; Health.TIGHT -> extra.warn; else -> MaterialTheme.colorScheme.primary }
                Text("${plan.health.title} · ${money(plan.income, cur, false)} coming in", style = MaterialTheme.typography.labelLarge, color = hc,
                    modifier = Modifier.clip(CircleShape).background(hc.copy(alpha = 0.12f)).padding(horizontal = 12.dp, vertical = 7.dp))
            }
        }
        item { CheckUp(data, Modifier.padding(top = 20.dp).rise(1), limit = 6) }
        if (plan.lines.isNotEmpty()) {
            item {
                SectionHeader("Set aside this week")
                if (labels.size > 1) {
                    ChoiceRow(listOf<String?>(null) + labels, filter, { it ?: "All" }) { filter = if (filter == it) null else it }
                    Spacer(Modifier.height(10.dp))
                }
            }
            item {
                ListCard(Modifier.rise(2)) {
                    shown.forEachIndexed { i, l ->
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
        } else if (plan.health != Health.NO_INCOME) item {
            Spacer(Modifier.height(16.dp))
            EmptyNote("Nothing to set aside", "Add a savings goal or a loan and Bitz will split it into weekly amounts.", "New goal") { ui.sheet(Sheet.EditGoal()) }
        }
        data.profile?.takeIf { it.incomes.isNotEmpty() }?.let { p ->
            item {
                SectionHeader("Your income", "Edit") { ui.sheet(Sheet.EditProfile) }
                ListCard {
                    p.incomes.forEachIndexed { i, inc ->
                        if (i > 0) Hairline()
                        ListRow(inc.label, inc.freq.label, money(inc.amount, cur, false), "≈ ${money(inc.amount * inc.perWeek(), cur, false)}/week") { ui.sheet(Sheet.EditProfile) }
                    }
                }
                Text("${p.kind.label}: Bitz suggests saving ${(p.kind.savePct * 100).toInt()}% of what comes in.",
                    style = MaterialTheme.typography.bodySmall, color = extra.muted, modifier = Modifier.padding(top = 8.dp))
            }
        }
        plan.spending?.let { sp ->
            item {
                SectionHeader("Your spending")
                BCard {
                    Text("About ${money(sp, cur, false)} a week", style = MaterialTheme.typography.titleMedium)
                    Text("Average of the last 4 weeks, not counting savings and loan payments.", style = MaterialTheme.typography.bodySmall, color = extra.muted)
                    Spacer(Modifier.height(10.dp))
                    Bar((sp / kotlin.math.max(plan.free, 1.0)).toFloat(), if (sp > plan.free) extra.negative else MaterialTheme.colorScheme.primary, height = 6.dp)
                    Text(if (sp > plan.free) "More than what's free after your plan" else "Within what's free after your plan",
                        style = MaterialTheme.typography.bodySmall, color = if (sp > plan.free) extra.negative else extra.muted, modifier = Modifier.padding(top = 6.dp))
                }
            }
        }
    }
}

@Composable
private fun PlanRow(l: PlanLine, cur: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().pressable(scaleTo = 0.98f, onClick = onClick).padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Monogram(l.title)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(l.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                Spacer(Modifier.width(6.dp)); LabelChip(l.label)
            }
            Text(l.note, style = MaterialTheme.typography.bodySmall, color = extra.muted, maxLines = 2)
        }
        Spacer(Modifier.width(12.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text(money(l.weekly, cur, false), style = MaterialTheme.typography.titleSmall,
                color = if (l.kind == PlanLine.Kind.GOAL || l.kind == PlanLine.Kind.SAVE) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
            Text("/ week", style = MaterialTheme.typography.bodySmall, color = extra.muted)
        }
    }
}
