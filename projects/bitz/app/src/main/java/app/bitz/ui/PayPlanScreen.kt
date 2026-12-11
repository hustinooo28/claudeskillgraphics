package app.bitz.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.Icons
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
 * One amount for all your loans, set aside as often as you get paid (₱25 a day for a daily allowance). The screen asks one question (when do you want to be done?),
 * shows Bitzy's answer, and has one button to use it. Fine-tuning and the week-by-week detail are
 * there for those who want them, folded away for everyone else.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PayPlanScreen(data: AppData, chooseOwn: Boolean = false) {
    val ui = LocalUi.current
    val feel = rememberFeel()
    val cur = data.settings.currency
    val now = today()
    val all = remember(data) { data.openDues() }
    val saved = data.payPlan
    val every = remember(data) { data.payEvery() }
    val room = remember(data) { data.loanRoom(now) }
    val jarRoom = remember(data) { data.jarForLoans(now) }
    // The jar choice only means something if the jar can cover at least one installment.
    val jarHelps = remember(data) { payNowFrom(all, jarRoom).isNotEmpty() }

    var strategy by remember { mutableStateOf(saved?.strategy ?: Strategy.AVALANCHE) }
    // Default to the jar only when it actually keeps more due dates than income alone.
    val jarDefault = remember(data) {
        jarHelps && (data.optimizePayPlan(null, Strategy.AVALANCHE, now, true)?.sim?.lateCount ?: 0) <
            (data.optimizePayPlan(null, Strategy.AVALANCHE, now, false)?.sim?.lateCount ?: 0)
    }
    var useJar by remember { mutableStateOf(jarHelps && (saved?.useJar ?: jarDefault)) }
    val payNow = remember(data, useJar) { if (useJar) payNowFrom(all, jarRoom) else emptyList() }
    val dues = remember(all, payNow) { all - payNow.toSet() }
    val presets = remember(data, dues) { data.payPresets(now, dues) }
    // No plan yet: start from Bitzy's comfortable suggestion, so there's an answer before any input.
    val first = remember { if (saved == null && all.isNotEmpty()) data.optimizePayPlan(null, strategy, now, useJar) else null }
    var frame by remember { mutableIntStateOf(if (first != null) 0 else -1) }
    var advice by remember { mutableStateOf(first) }
    // The amount is typed and shown per day / per payday; stored per week.
    var each by remember { mutableStateOf(every.of(saved?.weekly ?: first?.weekly ?: presets.balanced).plain()) }
    var tune by remember { mutableStateOf(false) }
    // "Choose my own amount": the keypad, right under the answer.
    var own by remember { mutableStateOf(chooseOwn) }
    var payDay by remember { mutableIntStateOf(saved?.payDay ?: DEFAULT_PAY_DAY) }
    var weeks by remember { mutableStateOf(false) }
    val w = every.weekly(each.toAmount())
    val sim = remember(dues, w, strategy) { simulatePayPlan(dues, w, strategy, now) }
    val isSaved = saved != null && kotlin.math.abs(saved.weekly - w) < 0.01 && saved.strategy == strategy && saved.useJar == useJar && saved.payDay == payDay
    // The plan is never more than your income can carry after living costs, bills and the buffer.
    val overCap = room != null && w > room.cap + 0.5
    val day = weekdayName(payDay)
    val openLoans = data.debts.filter { !it.isCleared() }
    val per = { v: Double -> "${money(every.of(v), cur, false)} ${every.each}" }
    fun ask(i: Int = frame) {
        if (i < 0) return
        advice = data.optimizePayPlan(frames[i].first?.let { addMonths(now, it) }, strategy, now, useJar)
        advice?.let { each = it.each.plain() }
    }

    Page {
        item { ScreenTitle("Repayment plan", onBack = ui.back) }
        if (all.isEmpty()) {
            item {
                EmptyNote("Add a loan first", "Tell Bitz what you're paying (pay-later, loans, money you owe someone). Then come back here and Bitzy plans one amount for all of them, matched to how you get paid.",
                    "Add a loan") { ui.sheet(Sheet.EditDebt()) }
            }
            return@Page
        }

        // The answer: what to set aside and when you're done.
        item {
            BCard(Modifier.rise(0), radius = 28.dp, padding = 20.dp) {
                // What matters first: the amount, when you're done, what leaves the jar today, and how far along.
                // The rest (per day, what's left to live on, the next due date) opens on a tap.
                Text("Pay every $day", style = MaterialTheme.typography.bodyMedium, color = extra.muted)
                MoneyText(w, cur, MaterialTheme.typography.displayLarge, decimals = false, modifier = Modifier.padding(top = 4.dp))
                Text(
                    sim.doneDay?.let { "${if (openLoans.size > 1) "All ${openLoans.size} loans" else "Loan"} done by ${it.pretty()}" } ?: "Not enough to clear your loans",
                    style = MaterialTheme.typography.titleSmall,
                )
                if (payNow.isNotEmpty())
                    Text("+ ${money(payNow.sumOf { it.amount }, cur, false)} from your jar now", style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 2.dp))
                Spacer(Modifier.height(16.dp))
                val paidSoFar = data.debts.sumOf { it.paidAmount() }
                val total = paidSoFar + all.sumOf { it.amount }
                Bar((paidSoFar / total).toFloat(), MaterialTheme.colorScheme.primary, height = 8.dp)
                val thisWeek = remember(data) { data.planWeek(now) }
                val details = buildList {
                    if (every != PayEvery.WEEK) add("About ${per(w)}")
                    room?.let { r -> add("Leaves about ${per((r.income - r.bills - w).coerceAtLeast(0.0))} for everything else") }
                    // When the next installment is actually due: paying each week gets it ready early.
                    dues.minByOrNull { it.day }?.takeIf { it.day > now + 7 }?.let { d -> add("Next due ${d.day.pretty()} (${money(d.amount, cur, false)})") }
                    // A plan started mid-week only asks for the allowance days that are left this week.
                    if (isSaved && thisWeek != null && thisWeek.dueCents < w.cents() && thisWeek.leftCents > 0)
                        add("This week: ${money(thisWeek.left, cur, false)}, for the days left since you started")
                }
                var more by remember { mutableStateOf(false) }
                Row(Modifier.fillMaxWidth().padding(top = 6.dp).then(if (details.isNotEmpty()) Modifier.pressable(scaleTo = 0.98f) { more = !more } else Modifier),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text("${money(paidSoFar, cur, false)} paid of ${money(total, cur, false)}", style = MaterialTheme.typography.bodySmall,
                        color = extra.muted, modifier = Modifier.weight(1f))
                    if (details.isNotEmpty()) {
                        Text(if (more) "Less" else "Details", style = MaterialTheme.typography.labelLarge, color = extra.muted)
                        Icon(if (more) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, null, Modifier.size(18.dp), tint = extra.muted)
                    }
                }
                AnimatedVisibility(more, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                    Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        details.forEach { Text(it, style = MaterialTheme.typography.bodySmall, color = extra.muted) }
                    }
                }
                Spacer(Modifier.height(14.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                    // A short status on a neutral chip (orange on pale orange was hard to read).
                    Row(Modifier.weight(1f, fill = false).clip(CircleShape).background(extra.panel).padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        if (isSaved) Icon(Icons.Outlined.Check, null, Modifier.size(16.dp).padding(end = 2.dp), tint = extra.positive)
                        Text(if (isSaved) " Your plan" else if (saved != null) "Changed, not saved" else "Not saved yet",
                            style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface, maxLines = 1)
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(if (own) "Done" else "Choose my amount", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, maxLines = 1,
                        modifier = Modifier.clip(CircleShape).pressable { own = !own; feel.select() }.padding(horizontal = 10.dp, vertical = 7.dp))
                }
                if (!isSaved && saved != null) Text("Saved plan: ${per(saved.weekly)}", style = MaterialTheme.typography.bodySmall,
                    color = extra.muted, modifier = Modifier.padding(top = 6.dp, start = 4.dp))
            }
        }

        // You decide: type what you can pay, and see right away when you'd be done (or what you'd miss).
        item {
            AnimatedVisibility(own, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                BCard(Modifier.padding(top = 12.dp), radius = 28.dp, padding = 18.dp) {
                    AmountDisplay(
                        each, cur, label = "How much can you pay ${every.each}?",
                        note = when {
                            w <= 0 -> "Type an amount"
                            // It's your amount: say how to fix it, calmly, rather than flag it red.
                            sim.lateCount > 0 && presets.gentle <= presets.fastest + 0.5 ->
                                "Raise to ${money(every.of(presets.gentle), cur, false)} to pay every due date on time"
                            sim.lateCount > 0 -> "${sim.lateCount} due date${if (sim.lateCount == 1) "" else "s"} would be late"
                            sim.doneDay != null -> "Loan-free by ${sim.doneDay!!.pretty()}" + if (overCap) " · more than feels comfortable" else ""
                            else -> "Not enough to clear your loans"
                        },
                        warn = overCap,
                        caution = sim.lateCount > 0,
                    )
                    val picks = listOf("Gentle" to presets.gentle, "Balanced" to presets.balanced, "Fastest" to presets.fastest).distinctBy { it.second }
                    // Wraps onto a second line on narrow phones instead of sliding off the edge.
                    FlowRow(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                        verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        picks.forEach { (label, v) ->
                            val on = kotlin.math.abs(v - w) < 0.01
                            Text("$label ${money(every.of(v), cur, false)}", style = MaterialTheme.typography.labelMedium, maxLines = 1,
                                color = if (on) extra.onInk else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.clip(CircleShape).background(if (on) extra.ink else extra.panel)
                                    .pressable { each = every.of(v).plain(); frame = -1; advice = null; feel.select() }
                                    .padding(horizontal = 10.dp, vertical = 8.dp))
                        }
                    }
                    Keypad({ k -> each = keypadInput(each, k); frame = -1; advice = null }, { each = ""; frame = -1; advice = null })
                }
            }
        }

        // The questions: where the money comes from, and when you want to be done.
        item {
            BCard(Modifier.padding(top = 12.dp).rise(1), color = MaterialTheme.colorScheme.surfaceContainer) {
                if (jarHelps) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        BitzyAvatar(30.dp); Spacer(Modifier.width(10.dp))
                        Text("Pay with what?", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                    }
                    Spacer(Modifier.height(10.dp))
                    Segmented(listOf(false, true), useJar, { if (it) "Jar now + income" else "Income only" }) { v ->
                        useJar = v; ask(); feel.select()
                    }
                    Text(
                        if (useJar) "Uses up to ${money(jarRoom, cur, false)} of your jar. The rest stays for food, fare and bills until your next income."
                        else "Your jar stays as it is. Everything comes from what you earn ${every.every}.",
                        style = MaterialTheme.typography.bodySmall, color = extra.muted, modifier = Modifier.padding(top = 6.dp, bottom = 14.dp),
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (!jarHelps) { BitzyAvatar(30.dp); Spacer(Modifier.width(10.dp)) }
                    Text("When do you want to be loan-free?", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                }
                Spacer(Modifier.height(12.dp))
                ChoiceRow(frames.indices.toList(), frame.takeIf { it >= 0 }, { frames[it].second }) { i ->
                    frame = i; ask(i)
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

        // From the jar now: the exact installments, each recorded only when you actually pay it.
        if (payNow.isNotEmpty()) item {
            SectionHeader("Pay now from your jar")
            ListCard {
                payNow.forEachIndexed { i, d ->
                    if (i > 0) Hairline(56.dp)
                    ListRow(
                        d.name, (if (d.day < now) "Late since " else "Due ") + d.day.pretty() + " · #${d.index + 1}",
                        money(d.amount, cur, false), "Record",
                        leading = { Monogram(d.name) },
                    ) {
                        ui.sheet(Sheet.Pay(DueItem(DueKind.DEBT, d.debtId, d.name, "Installment ${d.index + 1}", d.amount, d.day, installmentIndex = d.index)))
                    }
                }
            }
        }

        if (overCap) item {
            ErrorNote("That's more than your income comfortably carries. After daily needs, bills and a ${((data.settings.bufferPct) * 100).toInt()}% buffer, " +
                "Bitz would suggest at most ${money(room!!.cap, cur, false)} a week. You can still choose it: it's your plan.", Modifier.padding(top = 12.dp))
        }
        if (room != null && room.cap <= 0.5) item {
            ErrorNote("Your income doesn't leave room for a weekly plan right now. Pay what's due as it comes, and talk to your lender early about a payment arrangement.",
                Modifier.padding(top = 12.dp))
        }

        if (sim.lateCount > 0) item {
            BCard(Modifier.padding(top = 12.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
                Text("${sim.lateCount} due date${if (sim.lateCount == 1) "" else "s"} would be late", style = MaterialTheme.typography.titleSmall, color = extra.warn)
                if (presets.gentle <= presets.fastest + 0.5) {
                    Text("The gentlest amount that never misses one is ${per(presets.gentle)}.",
                        style = MaterialTheme.typography.bodySmall, color = extra.muted, modifier = Modifier.padding(top = 2.dp))
                    Spacer(Modifier.height(10.dp))
                    HeroPill("Use ${money(every.of(presets.gentle), cur, false)}", solid = false) { each = every.of(presets.gentle).plain(); frame = -1; advice = null; feel.select() }
                } else {
                    Text("Your income can't cover every due date on time. Pay the oldest first and ask your lender early about a payment arrangement." +
                        (if (jarHelps && !useJar) " Using your jar now helps too." else ""),
                        style = MaterialTheme.typography.bodySmall, color = extra.muted, modifier = Modifier.padding(top = 2.dp))
                }
            }
        }

        // The one action.
        item {
            Spacer(Modifier.height(16.dp))
            if (isSaved) {
                BCard(color = MaterialTheme.colorScheme.surfaceContainer) {
                    Text("You're set", style = MaterialTheme.typography.titleSmall)
                    Text("Pay ${money(w, cur, false)} every $day. On that day it's on your \"To do today\" list: one tap takes it from your jar and credits your loans.",
                        style = MaterialTheme.typography.bodySmall, color = extra.muted)
                }
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Text("Stop this plan", style = MaterialTheme.typography.labelLarge, color = extra.muted,
                        modifier = Modifier.padding(top = 6.dp).pressable {
                            Repo.setPayPlan(null); feel.close(); ui.toast("Plan stopped. Loans are back to their own due dates.")
                        }.padding(10.dp))
                }
            } else {
                FieldLabel("Pay day")
                ChoiceRow((1..7).toList(), payDay, { weekdayName(it).take(3) }) { payDay = it; feel.select() }
                Spacer(Modifier.height(12.dp))
                PrimaryButton(if (saved != null) "Update to ${money(w, cur, false)} every $day" else "Use this plan", Modifier.fillMaxWidth(), enabled = w > 0 || dues.isEmpty()) {
                    Repo.setPayPlan(PayPlan(w, strategy, frames.getOrNull(frame)?.first?.let { addMonths(now, it) }, useJar, payDay, saved?.since))
                    feel.success(); ui.toast("Plan saved. It's in This week now.")
                }
            }
        }

        // Fine-tuning, folded away.
        item {
            Disclosure("Fine-tune", "Which loan gets extra money", tune) { tune = !tune }
            AnimatedVisibility(tune, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                Column {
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
            Disclosure("Week by week", "Where each pay day's payment goes", weeks) { weeks = !weeks }
            AnimatedVisibility(weeks, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                Column {
                    val shown = sim.weeks.take(14)
                    ListCard {
                        shown.forEachIndexed { i, wk ->
                            if (i > 0) Hairline()
                            WeekRow(wk, cur)
                        }
                    }
                    if (shown.size < sim.weeks.size)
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
            Text(if (wk.week == 0) "This week · ${wk.start.pretty()}" else wk.start.date().dayOfWeek.name.take(3).lowercase().replaceFirstChar { it.uppercase() } + " ${wk.start.pretty()}",
                style = MaterialTheme.typography.titleSmall)
            wk.credits.forEach { c ->
                Row(Modifier.padding(top = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("${c.due.name} #${c.due.index + 1}" + if (c.completes) " · covered" else " · part", style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f, fill = false))
                    if (c.early) { Spacer(Modifier.width(6.dp)); Pill("early") }
                    Spacer(Modifier.width(6.dp))
                    Text(money(c.cents.pesos(), cur, false), style = MaterialTheme.typography.bodySmall, color = extra.muted)
                }
            }
            wk.late.forEach { d ->
                Text("${d.name} #${d.index + 1} short, due ${d.day.pretty()}", style = MaterialTheme.typography.bodySmall, color = extra.negative,
                    modifier = Modifier.padding(top = 3.dp))
            }
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(money(wk.paid, cur, false), style = MaterialTheme.typography.titleSmall)
            Text("paid", style = MaterialTheme.typography.bodySmall, color = extra.muted)
        }
    }
}
