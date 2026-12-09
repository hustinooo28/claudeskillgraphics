package app.bitz.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.bitz.LocalUi
import app.bitz.data.*
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * "Did you do these?" on Home. One tap on the check runs the real operation (a loan payment through
 * the ledger, a bill paid, a goal saved), validated and saved before the row shows as done; while
 * it's saving the check spins, and if it can't be done the reason shows under the row. Unticking a
 * done row never quietly undoes a payment: it asks first, then reverses it as its own operation,
 * keeping the original in your history. Tapping the words opens the full form to change the amount.
 */
@Composable
fun CheckOffCard(data: AppData, modifier: Modifier = Modifier, preview: Map<String, Double> = emptyMap()) {
    val ui = LocalUi.current
    val feel = rememberFeel()
    val scope = rememberCoroutineScope()
    val cur = data.settings.currency
    val live = remember(data) { data.checkOffs() }
    // Rows done while this screen is open: key → (question, what to reverse).
    val checked = remember { mutableStateMapOf<String, Pair<CheckOff, CheckUndo>>() }
    val busy = remember { mutableStateListOf<String>() }
    val errors = remember { mutableStateMapOf<String, String>() }
    // One request id per row: a double tap or retry can't record a payment twice.
    val requestIds = remember { mutableMapOf<String, String>() }
    var reverse by remember { mutableStateOf<String?>(null) }
    var confirm by remember { mutableStateOf<String?>(null) }
    val order = remember { mutableStateListOf<String>() }
    val byKey = live.associateBy { it.key } + checked.mapValues { it.value.first }
    SideEffect { live.forEach { if (it.key !in order) order.add(it.key) } }
    val keys = (order.filter { it in byKey } + live.map { it.key }.filter { it !in order }).distinct()
    if (keys.isEmpty()) { CheckOffEmpty(data, modifier); return }
    var more by remember { mutableStateOf(false) }
    val shown = if (more) keys else keys.take(4)
    val left = keys.count { it !in checked && it !in preview }
    val streak = Streaks.current(data)

    Column(modifier.animateContentSize()) {
        Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f)) {
                Text(if (left == 0) "All done for now" else "To do today", style = MaterialTheme.typography.titleLarge)
                Text("Tap ✓ when you've paid or saved it.", style = MaterialTheme.typography.bodySmall, color = extra.muted)
            }
            val late = keys.count { k -> k !in checked && k !in preview && byKey.getValue(k).late }
            if (left > 0) Text(
                if (late > 0) "$late late" else "$left left",
                style = MaterialTheme.typography.labelLarge, color = if (late > 0) Color.White else MaterialTheme.colorScheme.primary,
                modifier = Modifier.clip(CircleShape).background(if (late > 0) extra.negative else extra.tint).padding(horizontal = 12.dp, vertical = 6.dp),
            ) else StreakFlip(streak)
        }
        ListCard {
            shown.forEachIndexed { i, k ->
                val c = byKey.getValue(k)
                val done = checked[k] != null || k in preview
                if (i > 0) Hairline(56.dp)
                CheckRow(c, cur, done, busy = k in busy, error = errors[k],
                    onCheck = {
                        if (k in busy) return@CheckRow
                        errors.remove(k)
                        if (done) { reverse = k; feel.select(); return@CheckRow }
                        if (data.jar.balance.cents() < c.amount.cents()) {
                            feel.error()
                            errors[k] = "Your jar has ${money(data.jar.balance.coerceAtLeast(0.0), cur, false)}. Add money first" +
                                (if (c.kind == CheckOff.Kind.PLAN) "; your streak is paused, not broken, until you can pay." else ", or tap the name to pay less.")
                            return@CheckRow
                        }
                        // Money moves only after the person has seen what it leaves in the jar.
                        confirm = k; feel.select()
                    },
                    onOpen = { if (!done) open(ui, c) })
            }
            if (keys.size > 4) {
                Hairline(56.dp)
                Text(if (more) "Show less" else "Show ${keys.size - 4} more", style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.fillMaxWidth().pressable(scaleTo = 0.97f) { more = !more }.padding(vertical = 14.dp, horizontal = 56.dp))
            }
        }
    }

    // Before a check-off moves money: what it is, how much, and what stays in the jar.
    confirm?.let { k ->
        val c = byKey[k] ?: run { confirm = null; return }
        val isPayment = c.kind != CheckOff.Kind.GOAL
        val after = (data.jar.balance.cents() - c.amount.cents()).pesos()
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text(if (isPayment) "Pay ${money(c.amount, cur, false)} for ${c.name}?" else "Save ${money(c.amount, cur, false)} to ${c.name}?") },
            text = {
                Text("This takes ${money(c.amount, cur)} out of your jar and leaves ${money(after, cur)}." +
                    if (isPayment) " Only tap this once you've actually paid." else "")
            },
            confirmButton = {
                TextButton(onClick = {
                    confirm = null; busy.add(k)
                    scope.launch {
                        val r = withContext(Dispatchers.IO) { Repo.checkOff(c, requestId = requestIds.getOrPut(k) { newId() }) }
                        busy.remove(k)
                        when (r) {
                            is CheckResult.Done -> {
                                checked[k] = c to r.undo; requestIds.remove(k)
                                if (c.kind == CheckOff.Kind.GOAL) feel.coin() else feel.success()
                            }
                            is CheckResult.Failed -> { errors[k] = r.message; feel.error() }
                        }
                    }
                }) { Text(if (isPayment) "Yes, I paid" else "Save it") }
            },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("Not now") } },
        )
    }

    // Reversing is its own, confirmed operation: the original record stays, a reversal is added.
    reverse?.let { k ->
        val (c, undo) = checked[k] ?: run { reverse = null; return }
        val isPayment = c.kind != CheckOff.Kind.GOAL
        AlertDialog(
            onDismissRequest = { reverse = null },
            title = { Text(if (isPayment) "Reverse this payment?" else "Take it back out of ${c.name}?") },
            text = {
                Text(if (isPayment) "${money(undo.fromJar, cur)} goes back into your jar and ${c.name} is open again. " +
                    "The payment stays in your history with a reversal next to it."
                else "${money(undo.fromJar, cur)} goes back into your jar. It shows in ${c.name}'s history as a withdrawal.")
            },
            confirmButton = {
                TextButton(onClick = {
                    reverse = null; busy.add(k)
                    scope.launch {
                        val r = withContext(Dispatchers.IO) { Repo.reverseCheckOff(undo) }
                        busy.remove(k)
                        when (r) {
                            is CheckResult.Done -> { checked.remove(k); feel.select(); ui.toast("Reversed. ${money(undo.fromJar, cur, false)} is back in your jar.") }
                            is CheckResult.Failed -> { errors[k] = r.message; feel.error() }
                        }
                    }
                }) { Text("Reverse", color = extra.negative) }
            },
            dismissButton = { TextButton(onClick = { reverse = null }) { Text("Keep it") } },
        )
    }
}

/** The streak count, flipping over like a card when it goes up. */
@Composable
fun StreakFlip(days: Int) {
    if (days <= 0) return
    var last by remember { mutableIntStateOf(days) }
    val turn = remember { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(days) {
        if (days > last) { turn.snapTo(0f); turn.animateTo(360f, androidx.compose.animation.core.tween(600)) }
        last = days
    }
    Row(
        Modifier.graphicsLayer { rotationX = turn.value; cameraDistance = 12f * density }
            .clip(CircleShape).background(extra.tint).padding(horizontal = 12.dp, vertical = 6.dp)
            .semantics { contentDescription = "$days day streak" },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.LocalFireDepartment, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(4.dp))
        Text("$days", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
    }
}

/** Never a blank space: says why there's nothing to tick, or how to get started. */
@Composable
private fun CheckOffEmpty(data: AppData, modifier: Modifier) {
    val ui = LocalUi.current
    val cur = data.settings.currency
    val nothingYet = data.goals.none { it.saved < it.target } && data.debts.none { !it.isCleared() } && data.bills.none { !it.done }
    Column(modifier) {
        Text(if (nothingYet) "Pay and save from here" else "All done for now", style = MaterialTheme.typography.titleLarge)
        Text(
            if (nothingYet) "Add a goal or a loan. Bitz then asks here when it's time to save or pay, and one tap moves the money from your jar."
            else data.upcoming(120).firstOrNull()?.let { "Nothing to pay or save right now. Next: ${it.title}, ${money(it.amount, cur, false)} on ${it.epochDay.pretty()}." }
                ?: "Nothing to pay or save right now.",
            style = MaterialTheme.typography.bodySmall, color = extra.muted, modifier = Modifier.padding(bottom = 10.dp),
        )
        if (nothingYet) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SoftButton("New goal", Icons.Outlined.Flag, Modifier.weight(1f)) { ui.sheet(Sheet.EditGoal()) }
            SoftButton("Add a loan", Icons.Outlined.CreditCard, Modifier.weight(1f)) { ui.sheet(Sheet.EditDebt()) }
        }
    }
}

private fun open(ui: app.bitz.Ui, c: CheckOff) = when (c.kind) {
    CheckOff.Kind.GOAL -> ui.sheet(Sheet.Contribute(c.refId, amount = c.amount))
    CheckOff.Kind.PLAN -> ui.go(app.bitz.Route.Debts)
    CheckOff.Kind.LOAN -> ui.sheet(Sheet.Pay(DueItem(DueKind.DEBT, c.refId, c.name, "", c.amount, c.day ?: today(), installmentIndex = c.index)))
    CheckOff.Kind.BILL -> ui.sheet(Sheet.Pay(DueItem(DueKind.BILL, c.refId, c.name, "", c.amount, c.day ?: today())))
}

@Composable
private fun CheckRow(c: CheckOff, cur: String, done: Boolean, busy: Boolean, error: String?, onCheck: () -> Unit, onOpen: () -> Unit) {
    val icon = when (c.kind) {
        CheckOff.Kind.GOAL -> Icons.Outlined.Flag
        CheckOff.Kind.LOAN -> Icons.Outlined.CreditCard
        CheckOff.Kind.PLAN -> Icons.Outlined.Payments
        CheckOff.Kind.BILL -> Icons.Outlined.ReceiptLong
    }
    val paused = !c.blocking && !done
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(42.dp).clip(CircleShape).background(extra.panel), contentAlignment = Alignment.Center) {
                Icon(icon, null, modifier = Modifier.size(20.dp), tint = if (c.late && !done) extra.negative else MaterialTheme.colorScheme.onSurface)
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f).pressable(scaleTo = 0.98f, onClick = onOpen)) {
                // The header already asks "Did you do these?", so each row just names the thing: short and on one line.
                Text(
                    if (!done) when (c.kind) {
                        CheckOff.Kind.GOAL -> "Save for ${c.name}"
                        CheckOff.Kind.PLAN -> "Pay this week's loans"
                        else -> "Pay ${c.name}"
                    } else when (c.kind) {
                        CheckOff.Kind.GOAL -> "Saved to ${c.name}"
                        CheckOff.Kind.PLAN -> "Paid this week's loans"
                        else -> "Paid ${c.name}"
                    },
                    style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    color = if (done) extra.muted else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.semantics { contentDescription = c.question },
                )
                Text(
                    when {
                        done -> "From your jar · tap ✓ to reverse"
                        paused && c.kind == CheckOff.Kind.PLAN -> "Paused · not enough in your jar yet"
                        else -> c.sub
                    },
                    style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    color = if (paused) extra.warn else if (c.late && !done) extra.negative else extra.muted,
                )
                if (c.requiredForStreak && !done) Text("Required for streak", style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 4.dp).clip(CircleShape).background(extra.tint).padding(horizontal = 8.dp, vertical = 3.dp))
            }
            Spacer(Modifier.width(10.dp))
            Text(money(c.amount, cur, false), style = MaterialTheme.typography.titleSmall,
                color = if (done) extra.muted else MaterialTheme.colorScheme.onSurface)
            Spacer(Modifier.width(10.dp))
            val fill by animateColorAsState(if (done) MaterialTheme.colorScheme.primary else Color.Transparent, label = "check")
            Box(
                Modifier.size(40.dp).pressable(scaleTo = 0.85f, enabled = !busy, onClick = onCheck).clip(CircleShape).background(fill)
                    .border(2.dp, if (done) MaterialTheme.colorScheme.primary else extra.hairline, CircleShape)
                    .semantics {
                        role = Role.Checkbox
                        stateDescription = if (busy) "Saving" else if (done) "Done" else "Not done"
                    },
                contentAlignment = Alignment.Center,
            ) {
                if (busy) CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                else Icon(Icons.Outlined.Check, if (done) "Reverse ${c.name}" else "Yes, done: ${c.name}",
                    tint = if (done) Color.White else extra.muted, modifier = Modifier.size(20.dp))
            }
        }
        if (error != null) ErrorNote(error, Modifier.padding(start = 56.dp, bottom = 10.dp))
    }
}

/**
 * Payday split, right after money comes in: "Your money is here." with a suggested allocation.
 * Payments due soon are ticked to pay now; the rest stay reserved (worked out, never stored).
 * Essentials are kept back automatically. Goal and set-aside amounts can be changed.
 * Bitz only records what the user does: nothing is paid or moved anywhere outside the app.
 */
@Composable
fun PutToWork(added: Double) {
    val ui = LocalUi.current
    val close = app.bitz.ui.LocalClose.current
    val feel = rememberFeel()
    val data by Repo.data.collectAsState()
    val cur = data.settings.currency
    val now = remember { today() }
    val items = remember { data.checkOffs(now) }
    val sts = remember { data.safeToSpend(now) }
    val payments = items.filter { it.kind != CheckOff.Kind.GOAL }
    val goals = items.filter { it.kind == CheckOff.Kind.GOAL }
    val amounts = remember { mutableStateMapOf<String, String>().apply { goals.forEach { put(it.key, it.amount.plain()) } } }
    val picked = remember {
        mutableStateListOf<String>().apply {
            var room = data.jar.balance
            // Late or due within 3 days: pay now. Later payments stay reserved until they're due.
            for (c in payments) if ((c.day ?: now) <= now + 3 && c.amount <= room + 0.005) { add(c.key); room -= c.amount }
            for (c in goals) if (c.amount <= room + 0.005) { add(c.key); room -= c.amount }
        }
    }
    fun amountOf(c: CheckOff) = if (c.kind == CheckOff.Kind.GOAL) amounts[c.key]?.toAmount() ?: 0.0 else c.amount
    val chosen = items.filter { it.key in picked }.map { it to amountOf(it) }.filter { it.second > 0 }
    val total = chosen.sumOf { it.second }
    val over = total > data.jar.balance + 0.005
    val after = remember(chosen) { data.previewAllocation(chosen, now) }

    // At first just Bitzy's suggestion in a few lines; the full editor only if you want to change it.
    var change by remember { mutableStateOf(false) }
    // All of it is validated and saved together, or nothing is moved.
    fun confirm(): String? = if (chosen.isEmpty()) null else (Repo.checkOffAll(chosen) as? CheckResult.Failed)?.message
    fun doneToast() {
        val paid = chosen.count { it.first.kind != CheckOff.Kind.GOAL }; val saved = chosen.size - paid
        if (chosen.isNotEmpty()) ui.toast(listOfNotNull(
            paid.takeIf { it > 0 }?.let { "$it paid" }, saved.takeIf { it > 0 }?.let { "$it saved" }).joinToString(", ").replaceFirstChar { it.uppercase() } + ". Nice!")
        close()
    }
    if (!change) {
        val stays = data.jar.balance - total
        Row(verticalAlignment = Alignment.CenterVertically) {
            BitzyCharacter(if (chosen.isEmpty()) app.bitz.assistant.Bitzy.Mood.IDLE else app.bitz.assistant.Bitzy.Mood.HAPPY, 56.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("${money(added, cur, false)} added", style = MaterialTheme.typography.headlineSmall)
                Text(if (chosen.isEmpty()) "Nothing needs it right now. It stays in your jar." else "Here's where I'd put it.",
                    style = MaterialTheme.typography.bodyMedium, color = extra.muted)
            }
        }
        Spacer(Modifier.height(16.dp))
        // The split at a glance: what gets paid, what gets saved, what stays in the jar.
        val paying = chosen.filter { it.first.kind != CheckOff.Kind.GOAL }.sumOf { it.second }
        val saving = total - paying
        val whole = maxOf(data.jar.balance, 1.0)
        Row(Modifier.fillMaxWidth().height(12.dp).clip(CircleShape).background(extra.panel)) {
            val p = (paying / whole).toFloat().coerceIn(0f, 1f); val sv = (saving / whole).toFloat().coerceIn(0f, 1f - p)
            if (p > 0f) Box(Modifier.weight(p).fillMaxHeight().background(Palette.Deep))
            if (sv > 0f) Box(Modifier.weight(sv).fillMaxHeight().background(MaterialTheme.colorScheme.primary))
            if (1f - p - sv > 0.001f) Box(Modifier.weight(1f - p - sv).fillMaxHeight().background(extra.tint))
        }
        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            @Composable fun Key(c: Color, t: String) = Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(c)); Spacer(Modifier.width(5.dp))
                Text(t, style = MaterialTheme.typography.labelSmall, color = extra.muted)
            }
            if (paying > 0) Key(Palette.Deep, "Pay ${money(paying, cur, false)}")
            if (saving > 0) Key(MaterialTheme.colorScheme.primary, "Save ${money(saving, cur, false)}")
            Key(extra.tint, "Stays ${money(stays, cur, false)}")
        }
        Spacer(Modifier.height(14.dp))
        ListCard {
            chosen.take(4).forEachIndexed { i, (c, a) ->
                if (i > 0) Hairline(52.dp)
                Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(38.dp).clip(CircleShape).background(if (c.kind == CheckOff.Kind.GOAL) extra.tint else extra.panel), contentAlignment = Alignment.Center) {
                        Icon(when (c.kind) { CheckOff.Kind.GOAL -> Icons.Outlined.Flag; CheckOff.Kind.BILL -> Icons.Outlined.ReceiptLong; CheckOff.Kind.PLAN -> Icons.Outlined.Payments; else -> Icons.Outlined.CreditCard },
                            null, Modifier.size(18.dp), tint = if (c.late) extra.negative else if (c.kind == CheckOff.Kind.GOAL) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(when (c.kind) { CheckOff.Kind.GOAL -> "Save for "; CheckOff.Kind.PLAN -> "Pay this week's "; else -> "Pay " } + c.name, style = MaterialTheme.typography.titleSmall,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(c.sub.replace(Regex(" \\(([A-Z][a-z]{2} \\d+)\\)"), ""), style = MaterialTheme.typography.bodySmall,
                            color = if (c.late) extra.negative else extra.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Text(money(a, cur, false), style = MaterialTheme.typography.titleSmall)
                }
            }
            if (chosen.size > 4) Text("and ${chosen.size - 4} more", style = MaterialTheme.typography.bodySmall, color = extra.muted,
                modifier = Modifier.padding(start = 50.dp, bottom = 8.dp))
            if (chosen.isNotEmpty()) Hairline(52.dp)
            Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(38.dp).clip(CircleShape).background(extra.panel), contentAlignment = Alignment.Center) {
                    Icon(Icons.Outlined.Savings, null, Modifier.size(18.dp), tint = extra.muted)
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Stays in your jar", style = MaterialTheme.typography.titleSmall)
                    Text(if (after.short > 0) "${money(after.short, cur, false)} short for what's due" else "Can still spend ${money(after.safe, cur, false)}",
                        style = MaterialTheme.typography.bodySmall, color = if (after.short > 0) extra.negative else extra.muted)
                }
                Text(money(stays, cur, false), style = MaterialTheme.typography.titleSmall)
            }
        }
        FormActions(if (chosen.isNotEmpty()) "Do it" else "Done", true, sound = Feel.Kind.COIN, run = { confirm() }, onDone = { doneToast() })
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.Center) {
            if (items.isNotEmpty()) Text("Change", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.pressable(scaleTo = 0.95f) { change = true }.padding(12.dp))
            Text("Not now", style = MaterialTheme.typography.labelLarge, color = extra.muted,
                modifier = Modifier.pressable(scaleTo = 0.95f) { close() }.padding(12.dp))
        }
        return
    }

    FormTitle("Your money is here.", "${money(added, cur, false)} added. Tick what to pay and save now.")

    @Composable
    fun PickRow(c: CheckOff, title: String, sub: String, editable: Boolean) {
        val on = c.key in picked
        Row(Modifier.fillMaxWidth().pressable(scaleTo = 0.98f) { if (on) picked.remove(c.key) else picked.add(c.key); feel.select() }
            .padding(vertical = 10.dp).semantics { role = Role.Checkbox; stateDescription = if (on) "Ticked" else "Not ticked" },
            verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(26.dp).clip(CircleShape).background(if (on) MaterialTheme.colorScheme.primary else Color.Transparent)
                .border(2.dp, if (on) MaterialTheme.colorScheme.primary else extra.hairline, CircleShape), contentAlignment = Alignment.Center) {
                if (on) Icon(Icons.Outlined.Check, null, tint = Color.White, modifier = Modifier.size(16.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(sub, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    color = if (c.late) extra.negative else extra.muted)
            }
            Spacer(Modifier.width(8.dp))
            if (editable && on) Field(amounts[c.key] ?: "", { amounts[c.key] = it }, "", number = true, prefix = cur, modifier = Modifier.width(118.dp))
            else Text(money(amountOf(c).takeIf { it > 0 } ?: c.amount, cur, false), style = MaterialTheme.typography.titleSmall)
        }
    }

    if (payments.isNotEmpty()) {
        FieldLabel("Payments")
        ListCard {
            payments.forEachIndexed { i, c ->
                if (i > 0) Hairline(38.dp)
                val on = c.key in picked
                // Only payments due before the next income are held back from Safe to spend.
                val held = (c.day ?: now) <= sts.until
                PickRow(c, (if (on) "Pay " else if (held) "Keep for " else "") + c.name,
                    (if (on) "Paying now · " else if (held) "Reserved · " else "Later · ") + c.sub.substringBefore(" · "), editable = false)
            }
        }
    }
    if (sts.reservedEssentials > 0) {
        FieldLabel("Essentials")
        ListCard { ListRow("Kept for ${sts.essentials.joinToString { it.name.lowercase() }}", "From your budgets, ${sts.untilText}",
            money(sts.reservedEssentials, cur, false)) }
    }
    if (goals.isNotEmpty()) {
        FieldLabel("Goals and set-asides")
        ListCard {
            goals.forEachIndexed { i, c ->
                if (i > 0) Hairline(38.dp)
                PickRow(c, c.name, c.sub.substringBefore(" · "), editable = true)
            }
        }
    }
    FieldLabel("Keep available")
    BCard(color = extra.tint, padding = 14.dp) {
        if (over) Text("That's more than your jar has (${money(data.jar.balance, cur, false)}). Untick something or lower an amount.",
            style = MaterialTheme.typography.bodyMedium, color = extra.negative)
        else {
            Text("${money(data.jar.balance - total, cur, false)} stays in your jar", style = MaterialTheme.typography.titleSmall)
            Text(if (after.short > 0) "${money(after.short, cur, false)} short for what's still due ${after.untilText}"
                else "Can still spend ${money(after.safe, cur, false)} · about ${money(after.perDay, cur, false)} a day ${after.untilText}",
                style = MaterialTheme.typography.bodySmall, color = if (after.short > 0) extra.negative else extra.muted, modifier = Modifier.padding(top = 2.dp))
        }
    }
    FormActions(
        if (chosen.isNotEmpty()) "Confirm allocation" else "Done", !over, sound = Feel.Kind.COIN,
        run = { confirm() }, onDone = { doneToast() },
    )
    Text("Not now", style = MaterialTheme.typography.labelLarge, color = extra.muted,
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp).pressable(scaleTo = 0.95f) { close() }.padding(12.dp),
        textAlign = androidx.compose.ui.text.style.TextAlign.Center)
}
