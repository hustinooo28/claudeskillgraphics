package app.bitz.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.bitz.LocalUi
import app.bitz.data.*

@Composable
fun GoalsScreen(data: AppData) {
    val ui = LocalUi.current
    val cur = data.settings.currency
    val (asides, savings) = data.goals.filter { !it.archived }.partition { it.isSetAside }
    val faces = rememberCoinFaces(data.settings)
    val weekly = remember(data) { data.weeklyPlan().lines.filter { it.kind == PlanLine.Kind.GOAL }.associate { it.refId to it.weekly } }
    Page {
        item {
            ScreenTitle("Goals", actions = {
                RoundIcon(Icons.Outlined.Add, "New goal") { ui.sheet(Sheet.EditGoal()) }
                TabActions()
            })
        }
        item {
            // Same totals as Home's savings card: archived goals and set-asides aren't savings progress.
            val sum = remember(data) { data.goalSummary() }
            BCard(Modifier.rise(0), radius = 28.dp, padding = 20.dp) {
                Text("Saved across goals", style = MaterialTheme.typography.bodyMedium, color = extra.muted)
                MoneyText(sum.saved, cur, MaterialTheme.typography.displayLarge, decimals = false, modifier = Modifier.padding(top = 4.dp))
                if (sum.targetCents > 0) {
                    Bar(sum.progress, MaterialTheme.colorScheme.primary, Modifier.padding(top = 10.dp), height = 8.dp)
                    Text("${(sum.progress * 100).toInt()}% of ${money(sum.target, cur, false)}", style = MaterialTheme.typography.bodySmall,
                        color = extra.muted, modifier = Modifier.padding(top = 6.dp))
                }
                // The next planned contribution (shown on Home's card before; it lives here now). Tap to add it.
                sum.next?.let { n ->
                    Text("Next: ${money(n.amount, cur, false)} to ${n.goal.name} · ${n.day.relative()}", style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 10.dp)
                            .pressable(scaleTo = 0.97f) { ui.sheet(Sheet.Contribute(n.goal.id, amount = n.amount)) })
                }
                val kept = asides.sumOf { it.saved }
                if (kept > 0) Text("+ ${money(kept, cur, false)} set aside", style = MaterialTheme.typography.bodySmall,
                    color = extra.muted, modifier = Modifier.padding(top = 2.dp))
            }
            Text(dailyMotivation(), style = MaterialTheme.typography.bodyMedium, color = extra.muted,
                modifier = Modifier.padding(top = 14.dp, start = 4.dp, end = 4.dp).rise(1))
        }

        // Set-asides in use come first; until then the invitation sits at the end.
        if (asides.isNotEmpty()) {
            item { SectionHeader("Set aside", "New") { ui.sheet(Sheet.EditSetAside()) } }
            item { SetAsideList(asides, cur) }
        }
        if (savings.isEmpty()) {
            item { SectionHeader("Start a challenge") }
            items(goalTemplates) { t -> TemplateRow(t, cur) { ui.sheet(Sheet.EditGoal(template = t)) } }
        } else {
            item { SectionHeader("Your goals", "New") { ui.sheet(Sheet.EditGoal()) } }
            items(savings, key = { it.id }) { g -> GoalCard(g, cur, weekly[g.id], faces, Modifier.rise(2)) }
            item {
                SectionHeader("Try a challenge")
                ListCard {
                    goalTemplates.forEachIndexed { i, t ->
                        if (i > 0) Hairline()
                        ListRow(t.name, t.blurb, money(t.target, cur, false)) { ui.sheet(Sheet.EditGoal(template = t)) }
                    }
                }
            }
        }
        if (asides.isEmpty()) {
            item { SectionHeader("Set aside") }
            item { SetAsideList(asides, cur) }
        }
    }
}

/** Streak as a small white pill on the hero. */
@Composable
fun StreakRow(streak: Int) {
    Row(
        Modifier.clip(CircleShape).background(Color.White.copy(alpha = 0.2f)).padding(start = 10.dp, end = 14.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.LocalFireDepartment, null, tint = Color.White, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(if (streak > 0) "$streak-week streak" else "Start a streak this week", style = MaterialTheme.typography.labelLarge, color = Color.White)
    }
}

@Composable
private fun TemplateRow(t: GoalTemplate, cur: String, onClick: () -> Unit) {
    BCard(Modifier.padding(bottom = 12.dp).rise(2), onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(t.name, style = MaterialTheme.typography.titleMedium)
                Text(t.blurb, style = MaterialTheme.typography.bodySmall, color = extra.muted, modifier = Modifier.padding(top = 2.dp))
            }
            Spacer(Modifier.width(12.dp))
            Text(money(t.target, cur, false), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
private fun GoalCard(g: Goal, cur: String, weekly: Double?, faces: List<app.bitz.jar.CoinFace>, modifier: Modifier) {
    val ui = LocalUi.current
    val pace = g.pace()
    BCard(modifier.padding(bottom = 12.dp), onClick = { ui.sheet(Sheet.EditGoal(g)) }, padding = 18.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            // Every goal is its own little jar.
            CoinJar(
                "goal-${g.id}", fill = if (g.target > 0) (g.saved / g.target).toFloat() else 0f, lid = g.lid, faces = faces,
                modifier = Modifier.width(92.dp).height(118.dp), coinsAcross = 4.5f,
                description = "${g.name} jar, ${(g.progress() * 100).toInt()} percent full",
            )
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(g.name, style = MaterialTheme.typography.titleMedium, maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    if (g.label.isNotBlank()) { Spacer(Modifier.width(6.dp)); LabelChip(g.label) }
                }
                val (label, color) = when (pace.pace) {
                    Pace.DONE -> "Reached" to MaterialTheme.colorScheme.primary
                    Pace.AHEAD -> "Ahead" to MaterialTheme.colorScheme.primary
                    Pace.ON_TRACK -> "On track" to extra.muted
                    Pace.BEHIND -> "Behind" to extra.negative
                    Pace.NO_DEADLINE -> "" to extra.muted
                }
                if (label.isNotEmpty()) Text(label, style = MaterialTheme.typography.labelMedium, color = color, modifier = Modifier.padding(top = 2.dp))
                Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.Bottom) {
                    MoneyText(g.saved, cur, MaterialTheme.typography.headlineSmall, decimals = false)
                    Text("  of ${money(g.target, cur, false)}", style = MaterialTheme.typography.bodySmall, color = extra.muted,
                        modifier = Modifier.padding(bottom = 3.dp))
                }
                Spacer(Modifier.height(8.dp))
                Bar(g.progress(), height = 6.dp)
                Text(
                    when {
                        pace.pace == Pace.DONE -> "Goal reached"
                        weekly != null && weekly > 0 -> "Save ${money(weekly, cur, false)} a week" +
                            (g.deadlineEpochDay?.let { " · by ${it.pretty()}" } ?: "")
                        pace.pace == Pace.NO_DEADLINE -> "${money(g.target - g.saved, cur, false)} to go"
                        else -> "${money(g.monthlyNeeded(), cur, false)}/month · by ${g.deadlineEpochDay!!.pretty()}"
                    },
                    style = MaterialTheme.typography.bodySmall, color = extra.muted, modifier = Modifier.padding(top = 6.dp),
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            PrimaryButton("Add to jar", Modifier.weight(1f)) { ui.sheet(Sheet.Contribute(g.id)) }
            Spacer(Modifier.width(10.dp))
            Box(
                Modifier.size(50.dp).pressable(scaleTo = 0.88f) { ui.sheet(Sheet.Contribute(g.id, withdraw = true)) }.clip(CircleShape).background(extra.panel),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Outlined.Remove, "Take out of this goal", modifier = Modifier.size(20.dp)) }
        }
    }
}

/** 25 / 50 / 75 / 100 % checkpoints; reached ones fill with orange. */
@Composable
fun MilestoneRow(reached: Int) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("25%", "50%", "75%", "100%").forEachIndexed { i, label ->
            val on = i < reached
            val bg by animateColorAsState(if (on) MaterialTheme.colorScheme.primary else extra.panel, tween(300), label = "ms")
            Row(
                Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(bg).padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
            ) {
                if (on) Icon(Icons.Outlined.Check, null, tint = Color.White, modifier = Modifier.size(14.dp).padding(end = 2.dp))
                Text(label, style = MaterialTheme.typography.labelMedium, color = if (on) Color.White else extra.muted)
            }
        }
    }
}
