package app.bitz.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Close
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

/** One thing to set up: done or not, what tapping it does, and an optional "skip" answer. */
private class GuideStep(val title: String, val sub: String, val done: Boolean, val go: () -> Unit,
                        val skip: Pair<String, () -> Unit>? = null)

/**
 * "Get started" on Home: the few things that make Bitz useful, in order, with the next one
 * highlighted. It counts what's already done (the jar) and disappears once everything is set up.
 */
@Composable
fun GetStarted(data: AppData, modifier: Modifier = Modifier) {
    val ui = LocalUi.current
    val s = data.settings
    if (s.guideHidden) return
    val hasLoans = data.debts.isNotEmpty()
    val steps = buildList {
        add(GuideStep("Set up your jar", "Done when you started", true, { ui.sheet(Sheet.EditJar) }))
        add(GuideStep("Record an expense", "Tap Expense on your jar after you buy something",
            data.txns.any { it.type == TxnType.OUT }, { ui.sheet(Sheet.AddTxn(TxnType.OUT)) }))
        add(GuideStep("Add what you earn", "So Bitz knows what fits each week", !data.profile?.incomes.isNullOrEmpty(), { ui.sheet(Sheet.EditProfile) }))
        add(GuideStep("Set a savings goal", "Something to save toward", data.goals.isNotEmpty(), { ui.sheet(Sheet.EditGoal()) }))
        add(GuideStep("Add your loans", "Pay-later, loans, money you owe", hasLoans || s.noLoans, { ui.sheet(Sheet.EditDebt()) },
            skip = "I have none" to { Repo.settings { it.copy(noLoans = true) } }))
        if (hasLoans) add(GuideStep("Make a repayment plan", "One weekly amount for all your loans", data.payPlan != null, { ui.go(Route.Planner) }))
    }
    val done = steps.count { it.done }
    if (done == steps.size) return
    val next = steps.indexOfFirst { !it.done }

    BCard(modifier, padding = 18.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Get started", style = MaterialTheme.typography.titleMedium)
                Text("$done of ${steps.size} done", style = MaterialTheme.typography.bodySmall, color = extra.muted)
            }
            Icon(Icons.Outlined.Close, "Hide this list", tint = extra.muted,
                modifier = Modifier.clip(CircleShape).pressable { Repo.settings { it.copy(guideHidden = true) } }.padding(8.dp).size(18.dp))
        }
        Spacer(Modifier.height(10.dp))
        Bar(done / steps.size.toFloat(), height = 6.dp)
        Spacer(Modifier.height(6.dp))
        steps.forEachIndexed { i, st -> StepRow(i + 1, st.title, st.sub, st.done, i == next, st.go, st.skip) }
    }
}

/**
 * The loan path in two steps, on the Loans tab: add each loan, then make a plan for all of them.
 * Shown until there's a plan, so it's always clear what comes next.
 */
@Composable
fun LoanSteps(data: AppData, modifier: Modifier = Modifier) {
    val ui = LocalUi.current
    val cur = data.settings.currency
    val open = data.debts.filter { !it.isCleared() }
    BCard(modifier, color = extra.tint, padding = 18.dp) {
        Text("Pay off your loans in 2 steps", style = MaterialTheme.typography.titleMedium)
        Text("Bitz plans one weekly amount that fits your income.", style = MaterialTheme.typography.bodySmall, color = extra.muted)
        Spacer(Modifier.height(8.dp))
        StepRow(1, "Add each loan you're paying",
            if (open.isEmpty()) "Pay-later, loans, money you owe someone"
            else "${open.size} added · ${money(open.sumOf { it.remaining() }, cur, false)} left · tap to add more",
            done = open.isNotEmpty(), current = open.isEmpty(), onClick = { ui.sheet(Sheet.EditDebt()) })
        StepRow(2, "Make a repayment plan",
            if (open.isEmpty()) "After you add a loan" else "See how much to set aside each week",
            done = data.payPlan != null, current = open.isNotEmpty(), enabled = open.isNotEmpty(), onClick = { ui.go(Route.Planner) })
        Spacer(Modifier.height(8.dp))
        PrimaryButton(if (open.isEmpty()) "Add your first loan" else "Make my repayment plan", Modifier.fillMaxWidth()) {
            if (open.isEmpty()) ui.sheet(Sheet.EditDebt()) else ui.go(Route.Planner)
        }
    }
}

@Composable
private fun StepRow(
    n: Int, title: String, sub: String, done: Boolean, current: Boolean, onClick: () -> Unit,
    skip: Pair<String, () -> Unit>? = null, enabled: Boolean = true,
) {
    val primary = MaterialTheme.colorScheme.primary
    Row(
        Modifier.fillMaxWidth().then(if (enabled) Modifier.pressable(scaleTo = 0.98f, onClick = onClick) else Modifier).padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(30.dp).clip(CircleShape).background(
                when { done -> extra.positive; current -> primary; else -> extra.panel }
            ),
            contentAlignment = Alignment.Center,
        ) {
            if (done) Icon(Icons.Outlined.Check, "Done", tint = Color.White, modifier = Modifier.size(16.dp))
            else Text("$n", style = MaterialTheme.typography.labelLarge, color = if (current) Color.White else extra.muted)
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall,
                color = when { done -> extra.muted; !enabled -> extra.muted; else -> MaterialTheme.colorScheme.onSurface })
            Text(sub, style = MaterialTheme.typography.bodySmall, color = extra.muted)
            if (!done && current && skip != null) Text(skip.first, style = MaterialTheme.typography.labelMedium, color = primary,
                modifier = Modifier.padding(top = 4.dp).pressable(onClick = skip.second).padding(vertical = 4.dp))
        }
        if (current && !done) Pill("Next")
        else if (enabled && !done) Icon(Icons.Outlined.ChevronRight, null, tint = extra.muted)
    }
}
