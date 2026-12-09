package app.bitz.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import app.bitz.LocalUi
import app.bitz.data.*
import kotlinx.coroutines.delay

/**
 * A new savings goal in four short steps: what for → how much → how fast → how it looks.
 * "How fast" is where Bitzy helps: it shows what's really free in your week after living costs,
 * bills, loans and other goals, and offers paces that fit.
 */
@Composable
fun GoalWizard(s: Sheet.EditGoal, data: AppData, startStep: Int = 0) {
    val ui = LocalUi.current
    val close = LocalClose.current
    val feel = rememberFeel()
    val cur = data.settings.currency
    val tpl = s.template

    var step by remember { mutableIntStateOf(if (tpl != null && startStep == 0) 1 else startStep) }
    var forward by remember { mutableStateOf(true) }
    var name by remember { mutableStateOf(tpl?.name ?: "") }
    var target by remember { mutableStateOf(tpl?.target?.plain() ?: "") }
    var saved by remember { mutableStateOf("") }
    var deadline by remember { mutableStateOf<Long?>(null) }
    var noDate by remember { mutableStateOf(false) }
    var label by remember { mutableStateOf(if (tpl?.name?.contains("Emergency") == true) "Emergency" else "") }
    var lid by remember { mutableStateOf(LidStyle.WOOD) }

    fun go(to: Int) { forward = to > step; step = to }
    fun next() { feel.tap(); go(step + 1) }
    BackHandler(enabled = step > 0) { feel.close(); go(step - 1) }

    Row(Modifier.fillMaxWidth().height(44.dp), verticalAlignment = Alignment.CenterVertically) {
        if (step > 0) RoundIcon(Icons.AutoMirrored.Outlined.ArrowBack, "Back", ink = false, size = 40.dp) { feel.close(); go(step - 1) }
        else Spacer(Modifier.width(40.dp))
        Spacer(Modifier.width(12.dp))
        val p by animateFloatAsState((step + 1f) / 4f, tween(300), label = "goalWizard")
        Bar(p, modifier = Modifier.weight(1f), height = 6.dp)
        Spacer(Modifier.width(12.dp))
        Text("${step + 1} of 4", style = MaterialTheme.typography.labelMedium, color = extra.muted)
    }
    Spacer(Modifier.height(14.dp))

    AnimatedContent(
        step,
        transitionSpec = {
            val dir = if (forward) 1 else -1
            (slideInHorizontally(tween(260)) { it / 4 * dir } + fadeIn(tween(220))) togetherWith
                (slideOutHorizontally(tween(200)) { -it / 4 * dir } + fadeOut(tween(150)))
        },
        label = "goalStep",
    ) { st ->
        Column {
            when (st) {
                0 -> {
                    GoalQuestion("What are you saving for?", "Start from an idea, or make your own.")
                    goalTemplates.forEach { t ->
                        OptionCard(templateIcon(t.name), t.name, t.blurb, selected = name == t.name) {
                            name = t.name; target = t.target.plain()
                            if (t.name.contains("Emergency")) label = "Emergency"
                            next()
                        }
                    }
                    OptionCard(Icons.Outlined.Edit, "Something else", "A gadget, tuition, a gift, a rainy-day fund…",
                        selected = name.isNotBlank() && goalTemplates.none { it.name == name }) {
                        if (goalTemplates.any { it.name == name }) { name = ""; target = "" }
                        next()
                    }
                }

                1 -> {
                    GoalQuestion("How much do you need?", "A rough number is fine. You can change it anytime.")
                    val fr = remember { FocusRequester() }
                    Field(name, { name = it.take(40) }, "Goal name")
                    Spacer(Modifier.height(10.dp))
                    Field(target, { target = it }, "Amount you need", number = true, prefix = cur,
                        modifier = Modifier.focusRequester(fr))
                    if (Motion.entrance) LaunchedEffect(Unit) { delay(320); runCatching { fr.requestFocus() } }
                    Spacer(Modifier.height(10.dp))
                    Field(saved, { saved = it }, "Already saved (optional)", number = true, prefix = cur)
                    Spacer(Modifier.height(22.dp))
                    PrimaryButton("Next", Modifier.fillMaxWidth(), enabled = name.isNotBlank() && target.toAmount() > saved.toAmount()) { next() }
                }

                2 -> {
                    GoalQuestion("How fast?", "Bitzy works around your loans, bills and daily needs.")
                    val advice = remember(target, saved, deadline, data) {
                        data.goalAdvice(target.toAmount(), saved.toAmount(), deadline, name)
                    }
                    GoalAdviceCard(advice, cur, deadline) { deadline = it; noDate = false; feel.select() }
                    DateField("Or pick your own date", deadline.takeIf { d -> advice.paces.none { it.doneDay == d } }, { deadline = it; noDate = false })
                    Text("No date — save when I can", style = MaterialTheme.typography.labelLarge,
                        color = if (noDate) MaterialTheme.colorScheme.primary else extra.muted,
                        modifier = Modifier.padding(top = 10.dp).pressable { noDate = true; deadline = null; feel.select() }.padding(vertical = 6.dp))
                    Spacer(Modifier.height(18.dp))
                    PrimaryButton("Next", Modifier.fillMaxWidth(), enabled = deadline != null || noDate) { next() }
                }

                else -> {
                    GoalQuestion("Make it yours", "Every goal gets its own little jar.")
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val fill = (saved.toAmount() / target.toAmount().coerceAtLeast(1.0)).toFloat()
                        CoinJar("goal-new", fill, lid, rememberCoinFaces(data.settings), Modifier.size(110.dp, 140.dp), coinsAcross = 4.5f)
                        Spacer(Modifier.width(16.dp))
                        Column(Modifier.weight(1f)) {
                            Text(name, style = MaterialTheme.typography.titleMedium)
                            Text(money(target.toAmount(), cur, false), style = MaterialTheme.typography.headlineSmall)
                            val goal = Goal(name = name, target = target.toAmount(), saved = saved.toAmount(), deadlineEpochDay = deadline)
                            Text(deadline?.let { "${money(ceil0(goal.monthlyNeeded() / 4.33), cur, false)} a week · by ${it.pretty()}" } ?: "No date · save when you can",
                                style = MaterialTheme.typography.bodySmall, color = extra.muted)
                        }
                    }
                    FieldLabel("Lid")
                    ChoiceRow(LidStyle.values().toList(), lid, { it.label }) { lid = it }
                    FieldLabel("Label (optional)")
                    ChoiceRow(listOf("") + Labels.presets, label, { it.ifBlank { "None" } }) { label = it }
                    Spacer(Modifier.height(22.dp))
                    PrimaryButton("Save goal", Modifier.fillMaxWidth()) {
                        val start = saved.toAmount()
                        val g = Goal(name = name.trim(), target = target.toAmount(), saved = start, deadlineEpochDay = deadline, label = label, lid = lid,
                            history = if (start > 0) listOf(Deposit(today(), start)) else emptyList())
                        Repo.upsertGoal(g)
                        JarSims.forget("goal-new")
                        feel.success()
                        val weekly = deadline?.let { ceil0(g.monthlyNeeded() / 4.33) }
                        ui.toast(weekly?.let { "Goal added. Save ${money(it, cur, false)} a week and you're there by ${deadline!!.pretty()}." } ?: "Goal added. ${dailyMotivation()}")
                        close()
                    }
                }
            }
        }
    }
}

private fun ceil0(v: Double) = kotlin.math.ceil(v)

private fun templateIcon(name: String): ImageVector = when {
    name.contains("Emergency") -> Icons.Outlined.HealthAndSafety
    name.contains("52") -> Icons.Outlined.CalendarMonth
    name.contains("day") -> Icons.Outlined.Bolt
    name.contains("Travel") -> Icons.Outlined.Flight
    name.contains("phone") -> Icons.Outlined.PhoneAndroid
    else -> Icons.Outlined.Savings
}

@Composable
private fun GoalQuestion(title: String, sub: String) {
    Text(title, style = MaterialTheme.typography.headlineMedium)
    Text(sub, style = MaterialTheme.typography.bodyMedium, color = extra.muted, modifier = Modifier.padding(top = 4.dp, bottom = 16.dp))
}

/**
 * Where your week goes, what's free, and paces that fit. Tapping a pace sets the goal's date.
 * Shared by the new-goal steps and the edit form.
 */
@Composable
fun GoalAdviceCard(a: GoalAdvice, cur: String, chosen: Long?, onPick: (Long) -> Unit) {
    BCard(color = extra.tint) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BitzyAvatar(30.dp); Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(if (a.room != null && a.free >= 1) "About ${money(a.free, cur, false)} a week is free" else "Bitzy's take",
                    style = MaterialTheme.typography.titleSmall)
                if (a.room != null) Text("after daily needs, bills${if (a.loans > 0) ", loans" else ""}${if (a.otherGoals > 0) " and other goals" else ""}",
                    style = MaterialTheme.typography.bodySmall, color = extra.muted)
            }
        }
        a.room?.let { r -> Spacer(Modifier.height(12.dp)); WeekBar(r, a, cur) }
        Text(a.text, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 12.dp))
        if (a.paces.isNotEmpty()) Spacer(Modifier.height(10.dp))
        a.paces.forEach { p ->
            val on = chosen == p.doneDay
            Row(
                Modifier.fillMaxWidth().padding(top = 6.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(16.dp))
                    .background(if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface)
                    .pressable(scaleTo = 0.98f) { onPick(p.doneDay) }.padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(p.name, style = MaterialTheme.typography.titleSmall, color = if (on) Color.White else MaterialTheme.colorScheme.onSurface)
                        if (p.pick) { Spacer(Modifier.width(8.dp)); Text("Bitzy's pick", style = MaterialTheme.typography.labelSmall,
                            color = if (on) Color.White else MaterialTheme.colorScheme.primary,
                            modifier = Modifier.clip(CircleShape).background(if (on) Color.White.copy(alpha = 0.2f) else extra.tint).padding(horizontal = 8.dp, vertical = 3.dp)) }
                    }
                    Text("Done by ${p.doneDay.pretty()}", style = MaterialTheme.typography.bodySmall, color = if (on) Color.White.copy(alpha = 0.85f) else extra.muted)
                }
                Text("${money(p.weekly, cur, false)}/wk", style = MaterialTheme.typography.titleSmall, color = if (on) Color.White else MaterialTheme.colorScheme.onSurface)
            }
        }
        a.wanted?.let { w ->
            if (a.paces.none { it.doneDay == w.doneDay } && a.fit != GoalFit.NO_INCOME) {
                val (msg, c) = when (a.fit) {
                    GoalFit.FITS -> "Your date: ${money(w.weekly, cur, false)} a week. Fits comfortably." to extra.positive
                    GoalFit.TIGHT -> "Your date: ${money(w.weekly, cur, false)} a week. Fits, but tight." to extra.warn
                    else -> "Your date: ${money(w.weekly, cur, false)} a week. More than you have free." to extra.negative
                }
                Text(msg, style = MaterialTheme.typography.labelLarge, color = c, modifier = Modifier.padding(top = 10.dp))
            }
        }
    }
}

/** A week of income as one bar: needs, bills, loans, other goals, and what's free. */
@Composable
private fun WeekBar(r: Room, a: GoalAdvice, cur: String) {
    val parts = listOf(
        Triple("Needs", r.living, extra.muted.copy(alpha = 0.45f)),
        Triple("Bills", r.bills, Palette.Sand),
        Triple("Loans", a.loans, Palette.Red),
        Triple("Goals", a.otherGoals, Palette.Gold),
        Triple("Cushion", r.safety, extra.hairline),
        Triple("Free", a.free, MaterialTheme.colorScheme.primary),
    ).filter { it.second > 0.5 }
    val total = parts.sumOf { it.second }.coerceAtLeast(r.income)
    Row(Modifier.fillMaxWidth().height(12.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surface)) {
        parts.forEach { (_, v, c) -> Box(Modifier.weight((v / total).toFloat().coerceAtLeast(0.001f)).fillMaxHeight().background(c)) }
        val rest = (1 - parts.sumOf { it.second } / total).toFloat()
        if (rest > 0.001f) Spacer(Modifier.weight(rest))
    }
    Spacer(Modifier.height(8.dp))
    // Legend, three per line.
    parts.chunked(3).forEach { row ->
        Row(Modifier.fillMaxWidth().padding(top = 2.dp)) {
            row.forEach { (n, v, c) ->
                Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(c))
                    Spacer(Modifier.width(5.dp))
                    Text("$n ${money(v, cur, false)}", style = MaterialTheme.typography.labelSmall, color = extra.muted, maxLines = 1)
                }
            }
            repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}
