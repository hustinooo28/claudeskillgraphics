package app.bitz.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.bitz.LocalUi
import app.bitz.Route
import app.bitz.data.*

/** Runs what an insight's button promises. */
@Composable
fun rememberInsightAction(): (Do) -> Unit {
    val ui = LocalUi.current
    return remember(ui) {
        { d: Do ->
            when (d) {
                is Do.Pay -> ui.sheet(Sheet.Pay(d.item))
                Do.RepaymentPlan -> ui.go(Route.Planner)
                is Do.StartGoal -> ui.sheet(Sheet.EditGoal(template = GoalTemplate(d.name, d.target, null, d.blurb)))
                is Do.AddToGoal -> ui.sheet(Sheet.Contribute(d.goalId, amount = d.amount.takeIf { it > 0 }))
                Do.AddIncome -> ui.sheet(Sheet.EditProfile)
                Do.AddFunds -> ui.sheet(Sheet.AddTxn(TxnType.IN))
                Do.SeeSpending -> ui.go(Route.Activity)
                Do.SeeBudgets -> ui.go(Route.Budgets)
                Do.SeeAnalysis -> ui.go(Route.Analysis)
                Do.SeeSafe -> ui.sheet(Sheet.SafeToSpend)
                Do.AddSpending -> ui.sheet(Sheet.AddTxn(TxnType.OUT))
                is Do.AddBill -> ui.sheet(Sheet.EditBill(prefill = Bill(name = d.name, amount = d.amount, dueEpochDay = d.due,
                    repeat = if (d.everyDays <= 9) Repeat.WEEKLY else Repeat.MONTHLY, category = d.category)))
            }
        }
    }
}

/**
 * Bitzy's check-up: the few things worth doing now, most important first, each with one button.
 * Home shows the top two; This week shows them all.
 */
@Composable
fun CheckUp(data: AppData, modifier: Modifier = Modifier, limit: Int = 2, onSeeAll: (() -> Unit)? = null) {
    val all = remember(data) { data.insights() }
    val act = rememberInsightAction()
    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BitzyAvatar(26.dp); Spacer(Modifier.width(8.dp))
            Text("Bitzy's check-up", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            if (onSeeAll != null && all.size > limit) Text("See all ${all.size}", style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary, modifier = Modifier.pressable(onClick = onSeeAll).padding(6.dp))
        }
        Spacer(Modifier.height(10.dp))
        all.take(limit).forEach { InsightCard(it, Modifier.padding(bottom = 8.dp)) { d -> act(d) } }
    }
}

@Composable
fun InsightCard(i: Insight, modifier: Modifier = Modifier, onAct: (Do) -> Unit) {
    val (icon, tint) = when (i.tone) {
        Tone.URGENT -> Icons.Outlined.ErrorOutline to extra.negative
        Tone.WARN -> Icons.Outlined.WarningAmber to extra.warn
        Tone.TIP -> Icons.Outlined.Lightbulb to MaterialTheme.colorScheme.primary
        Tone.GOOD -> Icons.Outlined.CheckCircle to extra.positive
    }
    BCard(modifier, padding = 16.dp, color = if (i.tone == Tone.URGENT) extra.tint else MaterialTheme.colorScheme.surfaceContainer,
        onClick = i.action?.let { a -> { onAct(a) } }) {
        Row(verticalAlignment = Alignment.Top) {
            Box(Modifier.size(34.dp).clip(CircleShape).background(tint.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
                Icon(icon, null, tint = tint, modifier = Modifier.size(18.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(i.title, style = MaterialTheme.typography.titleSmall)
                Text(i.body, style = MaterialTheme.typography.bodySmall, color = extra.muted, modifier = Modifier.padding(top = 2.dp),
                    maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                if (i.cta != null && i.action != null) Text(i.cta, style = MaterialTheme.typography.labelLarge, color = Color.White,
                    modifier = Modifier.padding(top = 10.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary)
                        .pressable(scaleTo = 0.94f) { onAct(i.action) }.padding(horizontal = 14.dp, vertical = 8.dp))
            }
        }
    }
}
