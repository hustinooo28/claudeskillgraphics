package app.bitz.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.bitz.LocalUi
import app.bitz.data.*

/** Timeframes Bitzy can plan for. Null = "whatever is comfortable". */
private val frames = listOf<Pair<Int?, String>>(null to "Comfortable pace", 3 to "3 months", 6 to "6 months", 12 to "1 year")

/**
 * One weekly amount for all your loans. The screen asks one question (when do you want to be done?),
 * shows Bitzy's answer, and has one button to use it. Fine-tuning and the week-by-week detail are
 * there for those who want them, folded away for everyone else.
 */
@Composable
fun PayPlanScreen(data: AppData) {
    val ui = LocalUi.current
    val feel = rememberFeel()
    val cur = data.settings.currency
    val now = today()
    val dues = remember(data) { data.openDues() }
    val saved = data.payPlan
    val presets = remember(data) { data.payPresets(now) }
    val room = remember(data) { data.loanRoom(now) }

    var strategy by remember { mutableStateOf(saved?.strategy ?: Strategy.AVALANCHE) }
    // No plan yet: start from Bitzy's comfortable suggestion, so there's an answer before any input.
    val first = remember { if (saved == null && dues.isNotEmpty()) data.optimizePayPlan(null, strategy, now) else null }
    var frame by remember { mutableIntStateOf(if (first != null) 0 else -1) }
    var advice by remember { mutableStateOf(first) }
    var weekly by remember { mutableStateOf((saved?.weekly ?: first?.weekly ?: presets.balanced).plain()) }
    var tune by remember { mutableStateOf(false) }
    var weeks by remember { mutableStateOf(false) }
    val w = weekly.toAmount()
    val sim = remember(dues, w, strategy) { simulatePayPlan(dues, w, strategy, now) }
    val isSaved = saved != null && saved.weekly == w && saved.strategy == strategy
    val openLoans = data.debts.filter { !it.isCleared() }

    Page {
        item { ScreenTitle("Repayment plan", "One weekly amount for all your loans", onBack = ui.back) }
        if (dues.isEmpty()) {
            item {
                EmptyNote("Add a loan first", "Tell Bitz what you're paying (pay-later, loans, money you owe someone). Then come back here and Bitzy plans one weekly amount for all of them.",
                    "Add a loan") { ui.sheet(Sheet.EditDebt()) }
            }
            return@Page
        }

        // The answer: what to set aside and when you're done.
        item {
            HeroCard(Modifier.rise(0)) {
                Text("Set aside every week", style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.85f))
                MoneyText(w, cur, MaterialTheme.typography.displayLarge, Color.White, decimals = false, modifier = Modifier.padding(top = 4.dp))
                Text(
                    sim.doneDay?.let { "${if (openLoans.size > 1) "All ${openLoans.size} loans" else "Loan"} done by ${it.pretty()}" } ?: "Not enough to clear your loans",
                    style = MaterialTheme.typography.titleSmall, color = Color.White,
                )
                room?.let { r ->
                    val leftover = r.income - r.bills - w
                    Text("Leaves about ${money(leftover.coerceAtLeast(0.0), cur, false)} a week for everything else",
                        style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.85f), modifier = Modifier.padding(top = 2.dp))
                }
                Spacer(Modifier.height(16.dp))
                val paidSoFar = data.debts.sumOf { it.paidAmount() }
                val total = paidSoFar + dues.sumOf { it.amount }
                Bar((paidSoFar / total).toFloat(), Color.White, height = 8.dp)
                Text("${money(paidSoFar, cur, false)} paid of ${money(total, cur, false)}", style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.85f), modifier = Modifier.padding(top = 6.dp))
                Spacer(Modifier.height(14.dp))
                Text(if (isSaved) "✓ This is your plan" else if (saved != null) "Changed · your plan is ${money(saved.weekly, cur, false)}/week" else "Not saved yet",
                    style = MaterialTheme.typography.labelLarge, color = Color.White,
                    modifier = Modifier.clip(CircleShape).background(Color.White.copy(alpha = 0.2f)).padding(horizontal = 12.dp, vertical = 7.dp))
            }
        }

        // The one question.
        item {
            BCard(Modifier.padding(top = 12.dp).rise(1), color = extra.tint) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BitzyAvatar(30.dp); Spacer(Modifier.width(10.dp))
                    Text("When do you want to be loan-free?", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                }
                Spacer(Modifier.height(12.dp))
                ChoiceRow(frames.indices.toList(), frame.takeIf { it >= 0 }, { frames[it].second }) { i ->
                    frame = i
                    advice = data.optimizePayPlan(frames[i].first?.let { addMonths(now, it) }, strategy, now)
                    advice?.let { weekly = it.weekly.plain() }
                    feel.play(Feel.Kind.POP)
                }
                AnimatedVisibility(advice != null, enter = fadeIn() + expandVertically()) {
                    advice?.let { a ->
                        Text(a.text, style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(top = 12.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(18.dp))
                                .background(MaterialTheme.colorScheme.surface).padding(14.dp))
                    }
                }
            }
        }

        if (sim.lateCount > 0) item {
            BCard(Modifier.padding(top = 12.dp), color = extra.tint) {
                Text("${sim.lateCount} due date${if (sim.lateCount == 1) "" else "s"} would be missed", style = MaterialTheme.typography.titleSmall, color = extra.negative)
                Text("The gentlest amount that never misses one is ${money(presets.gentle, cur, false)} a week.",
                    style = MaterialTheme.typography.bodySmall, color = extra.muted, modifier = Modifier.padding(top = 2.dp))
                Spacer(Modifier.height(10.dp))
                HeroPill("Use ${money(presets.gentle, cur, false)}", solid = false) { weekly = presets.gentle.plain(); frame = -1; advice = null; feel.select() }
            }
        }

        // The one action.
        item {
            Spacer(Modifier.height(16.dp))
            if (isSaved) {
                BCard(color = MaterialTheme.colorScheme.surfaceContainer) {
                    Text("You're set", style = MaterialTheme.typography.titleSmall)
                    Text("Set aside ${money(w, cur, false)} each week. It's in This week, and Bitz reminds you before each payment.",
                        style = MaterialTheme.typography.bodySmall, color = extra.muted)
                }
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Text("Stop this plan", style = MaterialTheme.typography.labelLarge, color = extra.muted,
                        modifier = Modifier.padding(top = 6.dp).pressable {
                            Repo.setPayPlan(null); feel.close(); ui.toast("Plan stopped. Loans are back to their own due dates.")
                        }.padding(10.dp))
                }
            } else {
                PrimaryButton(if (saved != null) "Update my plan to ${money(w, cur, false)} a week" else "Use this plan", Modifier.fillMaxWidth(), enabled = w > 0) {
                    Repo.setPayPlan(PayPlan(w, strategy, frames.getOrNull(frame)?.first?.let { addMonths(now, it) }))
                    feel.success(); ui.toast("Plan saved. It's in This week now.")
                }
            }
        }

        // Fine-tuning, folded away.
        item {
            Disclosure("Fine-tune", "Pick your own weekly amount, or which loan gets extra money", tune) { tune = !tune }
            AnimatedVisibility(tune, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                Column {
                    Field(weekly, { weekly = it; frame = -1; advice = null }, "Per week", number = true, prefix = cur,
                        supporting = room?.let { "Most that still feels comfortable: ${money(presets.fastest, cur, false)}" }
                            ?: "Add what you earn (Settings → You) to see what's comfortable")
                    FieldLabel("Quick picks")
                    val picks = listOf("Gentle" to presets.gentle, "Balanced" to presets.balanced, "Fastest" to presets.fastest).distinctBy { it.second }
                    ChoiceRow(picks, picks.firstOrNull { it.second == w }, { "${it.first} ${money(it.second, cur, false)}" }) { weekly = it.second.plain(); frame = -1; advice = null }
                    FieldLabel("Extra money goes to")
                    Segmented(Strategy.values().toList(), strategy, { it.label }) { strategy = it; advice = null }
                    Text(strategy.blurb, style = MaterialTheme.typography.bodySmall, color = extra.muted, modifier = Modifier.padding(top = 6.dp))
                }
            }
        }

        item {
            SectionHeader("When each loan is done")
            ListCard {
                openLoans.forEachIndexed { i, d ->
                    if (i > 0) Hairline(56.dp)
                    val done = sim.debtDone[d.id]
                    val sched = d.schedule().last().dueEpochDay
                    val ahead = done?.let { ((sched - it) / 7).toInt() } ?: 0
                    ListRow(
                        d.name, if (ahead > 0) "$ahead week${if (ahead == 1) "" else "s"} ahead of schedule" else "On its schedule",
                        done?.pretty() ?: "—", money(d.remaining(), cur, false) + " left",
                        leading = { Monogram(d.name) },
                    ) { ui.go(app.bitz.Route.DebtDetail(d.id)) }
                }
            }
            Spacer(Modifier.height(10.dp))
            GhostButton("Add another loan", Modifier.fillMaxWidth()) { ui.sheet(Sheet.EditDebt()) }
        }

        item {
            Spacer(Modifier.height(8.dp))
            Disclosure("Week by week", "Which payment comes out of which week", weeks) { weeks = !weeks }
            AnimatedVisibility(weeks, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                Column {
                    val shown = sim.weeks.filter { it.payments.isNotEmpty() || it.late.isNotEmpty() || it.week < 2 }.take(14)
                    ListCard {
                        shown.forEachIndexed { i, wk ->
                            if (i > 0) Hairline()
                            WeekRow(wk, cur)
                        }
                    }
                    if (sim.weeks.size > 0 && shown.size < sim.weeks.count { it.payments.isNotEmpty() || it.late.isNotEmpty() })
                        Text("…and more after that.", style = MaterialTheme.typography.bodySmall, color = extra.muted, modifier = Modifier.padding(top = 6.dp))
                    Spacer(Modifier.height(12.dp))
                    Text("Paying early ends a loan sooner, but some lenders (most pay-later and add-on loans) still charge the full interest. " +
                        "Ask yours about early payment before paying ahead.",
                        style = MaterialTheme.typography.bodySmall, color = extra.muted)
                }
            }
        }
    }
}

/** A row that opens and closes the section under it. */
@Composable
fun Disclosure(title: String, sub: String, open: Boolean, onToggle: () -> Unit) {
    val turn by androidx.compose.animation.core.animateFloatAsState(if (open) 180f else 0f, label = "chev")
    Row(Modifier.fillMaxWidth().padding(top = 16.dp).pressable(scaleTo = 0.98f, onClick = onToggle).padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(sub, style = MaterialTheme.typography.bodySmall, color = extra.muted)
        }
        androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Outlined.ExpandMore, if (open) "Hide" else "Show", tint = extra.muted,
            modifier = Modifier.graphicsLayer { rotationZ = turn })
    }
}

@Composable
private fun WeekRow(wk: PayWeek, cur: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.Top) {
        Column(Modifier.weight(1f)) {
            Text(if (wk.week == 0) "This week" else "Week of ${wk.start.pretty()}", style = MaterialTheme.typography.titleSmall)
            if (wk.payments.isEmpty() && wk.late.isEmpty())
                Text("Set aside ${money(wk.setAside, cur, false)}, nothing to pay", style = MaterialTheme.typography.bodySmall, color = extra.muted)
            wk.payments.forEach { (d, early) ->
                Row(Modifier.padding(top = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Pay ${d.name} #${d.index + 1}", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f, fill = false))
                    if (early) { Spacer(Modifier.width(6.dp)); Pill("early") }
                    Spacer(Modifier.width(6.dp))
                    Text(money(d.amount, cur, false), style = MaterialTheme.typography.bodySmall, color = extra.muted)
                }
            }
            wk.late.forEach { d ->
                Text("${d.name} #${d.index + 1} short, due ${d.day.pretty()}", style = MaterialTheme.typography.bodySmall, color = extra.negative,
                    modifier = Modifier.padding(top = 3.dp))
            }
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(money(wk.fund, cur, false), style = MaterialTheme.typography.titleSmall)
            Text("in fund", style = MaterialTheme.typography.bodySmall, color = extra.muted)
        }
    }
}
