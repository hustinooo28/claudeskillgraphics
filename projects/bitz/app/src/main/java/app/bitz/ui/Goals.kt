package app.bitz.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
    val streak = data.savingStreakWeeks()
    Page {
        item {
            ScreenTitle("Goals", actions = {
                RoundIcon(Icons.Outlined.Add, "New goal") { ui.sheet(Sheet.EditGoal()) }
            })
        }
        item {
            val saved = data.goals.sumOf { it.saved }; val target = data.goals.sumOf { it.target }
            HeroCard(Modifier.rise(0)) {
                Text("Saved across goals", style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.85f))
                MoneyText(saved, cur, MaterialTheme.typography.displayLarge, Color.White, decimals = false, modifier = Modifier.padding(top = 4.dp))
                if (target > 0) Text("of ${money(target, cur, false)}", style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.8f))
                Spacer(Modifier.height(18.dp))
                StreakRow(streak)
            }
            Text(dailyMotivation(), style = MaterialTheme.typography.bodyMedium, color = extra.muted,
                modifier = Modifier.padding(top = 14.dp, start = 4.dp, end = 4.dp).rise(1))
        }

        if (data.goals.isEmpty()) {
            item { SectionHeader("Start a challenge") }
            items(goalTemplates) { t -> TemplateRow(t, cur) { ui.sheet(Sheet.EditGoal(template = t)) } }
        } else {
            item { SectionHeader("Your goals", "New") { ui.sheet(Sheet.EditGoal()) } }
            items(data.goals, key = { it.id }) { g -> GoalCard(g, cur, Modifier.rise(2)) }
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
private fun GoalCard(g: Goal, cur: String, modifier: Modifier) {
    val ui = LocalUi.current
    val pace = g.pace()
    BCard(modifier.padding(bottom = 12.dp), onClick = { ui.sheet(Sheet.EditGoal(g)) }, padding = 20.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(g.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            val (label, color) = when (pace.pace) {
                Pace.DONE -> "Reached" to MaterialTheme.colorScheme.primary
                Pace.AHEAD -> "Ahead" to MaterialTheme.colorScheme.primary
                Pace.ON_TRACK -> "On track" to extra.muted
                Pace.BEHIND -> "Behind" to extra.negative
                Pace.NO_DEADLINE -> "" to extra.muted
            }
            if (label.isNotEmpty()) Text(label, style = MaterialTheme.typography.labelMedium, color = color)
        }
        Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.Bottom) {
            MoneyText(g.saved, cur, MaterialTheme.typography.headlineMedium, decimals = false)
            Text("  of ${money(g.target, cur, false)}", style = MaterialTheme.typography.bodyMedium, color = extra.muted,
                modifier = Modifier.padding(bottom = 3.dp))
        }
        Spacer(Modifier.height(12.dp))
        Bar(g.progress(), height = 6.dp)
        Text(
            when (pace.pace) {
                Pace.DONE -> "Goal reached"
                Pace.NO_DEADLINE -> "${money(g.target - g.saved, cur, false)} to go"
                else -> "${money(g.monthlyNeeded(), cur, false)}/month · by ${g.deadlineEpochDay!!.pretty()}"
            },
            style = MaterialTheme.typography.bodySmall, color = extra.muted, modifier = Modifier.padding(top = 8.dp),
        )
        Spacer(Modifier.height(16.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            PrimaryButton("Add money", Modifier.weight(1f)) { ui.sheet(Sheet.Contribute(g.id)) }
            Spacer(Modifier.width(10.dp))
            Box(
                Modifier.size(50.dp).pressable(scaleTo = 0.88f) { ui.sheet(Sheet.Contribute(g.id, withdraw = true)) }.clip(CircleShape).background(extra.panel),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Filled.Remove, "Withdraw", modifier = Modifier.size(20.dp)) }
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
