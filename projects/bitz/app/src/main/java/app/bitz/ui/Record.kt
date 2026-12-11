package app.bitz.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Backspace
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.bitz.LocalUi
import app.bitz.data.*

/*
 * Recording money, one question at a time: how much (on Bitz's own keypad), what for, then a
 * receipt to check before it's saved. Nothing is recorded until the last step's button says so.
 */

// ---------- amount entry ----------

/** The keypad's key for "delete one digit". */
const val KEY_BACK = '<'

/**
 * What the amount reads after pressing [key] on the keypad: digits, one decimal point, at most two
 * decimals, no leading zeros, and never more than Bitz can record in one entry.
 */
fun keypadInput(current: String, key: Char): String {
    val next = when {
        key == KEY_BACK -> current.dropLast(1)
        key == '.' -> when {
            '.' in current -> current
            current.isEmpty() -> "0."
            else -> "$current."
        }
        key.isDigit() -> when {
            current == "0" -> key.toString()
            '.' in current && current.substringAfter('.').length >= 2 -> current
            else -> current + key
        }
        else -> current
    }
    val whole = next.substringBefore('.')
    return if (whole.length > 9) current else next   // ₱999,999,999 is the most one entry can hold
}

/** "12345.5" as "12,345.5": the amount being typed, grouped so it's easy to read. */
fun groupedAmount(s: String): String {
    if (s.isEmpty()) return "0"
    val whole = s.substringBefore('.').ifEmpty { "0" }
    val grouped = whole.reversed().chunked(3).joinToString(",").reversed()
    return if ('.' in s) grouped + "." + s.substringAfter('.') else grouped
}

/** The amount, big and centred, sized so it always fits; one line under it says what will happen. */
@Composable
/** [warn] is a hard stop (red); [caution] is advice about a choice that is still allowed (amber). */
fun AmountDisplay(value: String, cur: String, label: String, note: String, warn: Boolean = false, caution: Boolean = false) {
    val shown = groupedAmount(value)
    val size = when {
        shown.length <= 6 -> 56.sp
        shown.length <= 8 -> 46.sp
        shown.length <= 10 -> 38.sp
        else -> 32.sp
    }
    val empty = value.isEmpty()
    Column(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, style = MaterialTheme.typography.titleMedium, color = extra.muted, textAlign = TextAlign.Center)
        Row(
            Modifier.fillMaxWidth().padding(vertical = 4.dp).semantics { contentDescription = "$label ${if (empty) "0" else shown}" },
            horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(cur, fontSize = size * 0.55f, fontWeight = FontWeight.SemiBold, color = extra.muted, maxLines = 1)
            Spacer(Modifier.width(4.dp))
            Text(
                shown, fontSize = size, fontWeight = FontWeight.ExtraBold, maxLines = 1, softWrap = false,
                color = if (empty) extra.muted.copy(alpha = 0.45f) else if (warn) extra.negative else MaterialTheme.colorScheme.onSurface,
            )
        }
        Text(note, style = MaterialTheme.typography.bodyMedium, color = if (warn) extra.negative else if (caution) extra.warn else extra.muted, textAlign = TextAlign.Center)
    }
}

/** Bitz's own number pad, so the phone keyboard never covers the form. Hold ⌫ to clear. */
@Composable
fun Keypad(onKey: (Char) -> Unit, onClear: () -> Unit) {
    val keyH = if (LocalConfiguration.current.screenHeightDp < 700) 50.dp else 58.dp
    val feel = rememberFeel()
    val rows = listOf("123", "456", "789", ".0$KEY_BACK")
    Column(Modifier.fillMaxWidth().padding(top = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        rows.forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { k ->
                    val back = k == KEY_BACK
                    Box(
                        Modifier.weight(1f).height(keyH).clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.surfaceContainer)
                            .semantics { role = Role.Button; contentDescription = if (back) "Delete" else if (k == '.') "Point" else k.toString() }
                            .pointerInput(k) {
                                detectTapGestures(
                                    onTap = { feel.tap(); onKey(k) },
                                    onLongPress = { if (back) { feel.pop(); onClear() } },
                                )
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (back) Icon(Icons.AutoMirrored.Outlined.Backspace, null, Modifier.size(22.dp))
                        else Text(k.toString(), fontSize = 24.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

// ---------- categories ----------

/** One picture per category, so "what for" is a glance, not a read. */
fun categoryIcon(name: String): ImageVector = when (name.lowercase()) {
    "food" -> Icons.Outlined.Restaurant
    "groceries" -> Icons.Outlined.LocalGroceryStore
    "transport" -> Icons.Outlined.DirectionsBus
    "bills" -> Icons.AutoMirrored.Outlined.ReceiptLong
    "load & data" -> Icons.Outlined.PhoneAndroid
    "rent" -> Icons.Outlined.House
    "shopping" -> Icons.Outlined.ShoppingBag
    "health" -> Icons.Outlined.HealthAndSafety
    "fun" -> Icons.Outlined.SportsEsports
    "family" -> Icons.Outlined.People
    "education" -> Icons.Outlined.School
    "loan payment" -> Icons.Outlined.CreditCard
    "savings" -> Icons.Outlined.Savings
    "allowance" -> Icons.Outlined.AccountBalanceWallet
    "salary" -> Icons.Outlined.Work
    "projects" -> Icons.Outlined.Laptop
    "sales" -> Icons.Outlined.Storefront
    "gift" -> Icons.Outlined.CardGiftcard
    "refund" -> Icons.Outlined.Replay
    "others" -> Icons.Outlined.MoreHoriz
    else -> Icons.Outlined.Payments
}

/** Big tiles, four across: tap one and the form moves on. */
@Composable
fun CategoryGrid(options: List<String>, selected: String?, onPick: (String) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        options.chunked(4).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { c ->
                    val on = c == selected
                    Column(
                        Modifier.weight(1f).pressable(scaleTo = 0.92f, feedback = { it.select() }) { onPick(c) }
                            .clip(RoundedCornerShape(18.dp))
                            .background(if (on) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f) else androidx.compose.ui.graphics.Color.Transparent)
                            .padding(vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(
                            Modifier.size(52.dp).clip(CircleShape)
                                .background(if (on) MaterialTheme.colorScheme.primary else extra.panel),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(categoryIcon(c), null, Modifier.size(24.dp),
                                tint = if (on) androidx.compose.ui.graphics.Color.White else MaterialTheme.colorScheme.onSurface)
                        }
                        Text(c, style = MaterialTheme.typography.labelMedium, maxLines = 2, textAlign = TextAlign.Center,
                            overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp, start = 2.dp, end = 2.dp))
                    }
                }
                repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

// ---------- the flow's frame ----------

/** Where you are in the flow: a back arrow, the question, and three short bars. */
@Composable
private fun StepTop(step: Int, total: Int, title: String?, onBack: (() -> Unit)?) {
    if (title != null || onBack != null) Row(Modifier.fillMaxWidth().height(44.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
            if (onBack != null) Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back",
                Modifier.clip(CircleShape).pressable(onClick = onBack).padding(8.dp))
        }
        Text(title.orEmpty(), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f),
            textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.size(44.dp))
    }
    if (total > 1) Row(Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 8.dp), horizontalArrangement = Arrangement.Center) {
        repeat(total) { i ->
            val w by animateDpAsState(if (i == step) 26.dp else 10.dp, tween(220), label = "stepW")
            Box(Modifier.padding(horizontal = 3.dp).width(w).height(6.dp).clip(CircleShape)
                .background(if (i <= step) MaterialTheme.colorScheme.primary else extra.hairline))
        }
    }
}

/** A line on the review receipt: what it is, what it's set to, and a way to change it. */
@Composable
private fun ReceiptRow(label: String, value: String, icon: ImageVector? = null, open: Boolean = false, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().pressable(scaleTo = 0.98f, onClick = onClick).padding(vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = extra.muted, modifier = Modifier.width(76.dp))
        if (icon != null) { Icon(icon, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)) }
        Text(value, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Icon(if (open) Icons.Outlined.ExpandLess else Icons.AutoMirrored.Outlined.KeyboardArrowRight, if (open) "Close" else "Change",
            Modifier.size(20.dp), tint = extra.muted)
    }
}

// ---------- the record form ----------

private const val AMOUNT = 0
private const val WHAT_FOR = 1
private const val REVIEW = 2

@Composable
internal fun TxnForm(s: Sheet.AddTxn, data: AppData, startStep: Int? = null) {
    val e = s.edit
    // Loan payments, reversals and reversed entries are part of the ledger: shown, reversible, never edited or deleted.
    if (e != null && !Repo.canDelete(e)) { LedgerEntry(e, data); return }
    var type by remember { mutableStateOf(e?.type ?: s.type) }
    var amount by remember { mutableStateOf((e?.amount ?: s.amount).plain()) }
    val incomeLabels = data.profile?.incomes?.map { it.label }.orEmpty()
    // Spending categories the user picks most come first.
    val outCats = remember { data.categoriesByUse(Categories.expense) }
    val cats = if (type == TxnType.OUT) outCats else (incomeLabels + Categories.income).distinct()
    var category by remember { mutableStateOf(e?.category ?: cats.first()) }
    if (category !in cats) category = cats.first()
    var note by remember { mutableStateOf(e?.note ?: s.note) }
    var day by remember { mutableStateOf(e?.epochDay ?: today()) }
    var repeat by remember { mutableStateOf(Repeat.NONE) }
    // Editing opens on the receipt; a new entry starts at the amount. "picked" is true once "what for" was answered.
    var step by remember { mutableIntStateOf(startStep ?: if (e != null) REVIEW else AMOUNT) }
    var picked by remember { mutableStateOf(e != null || (startStep ?: 0) >= REVIEW) }
    val ui = LocalUi.current
    val cur = data.settings.currency
    val amt = amount.toAmount()
    // Taking out more than the jar holds isn't possible (editing an entry gives its own amount back first).
    val available = data.jar.balance + (e?.let { if (it.type == TxnType.OUT) it.amount else -it.amount } ?: 0.0)
    val tooMuch = type == TxnType.OUT && amt > available + 0.005
    val ready = amt > 0 && !tooMuch
    // After adding money, the same sheet goes straight on to paying and saving with it.
    var added by remember { mutableStateOf<Double?>(null) }
    var opened by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var count by remember { mutableIntStateOf(0) }
    added?.let { PutToWork(it); return }
    val close = LocalClose.current
    val quick = e == null && type == TxnType.OUT
    val spending = type == TxnType.OUT
    val feel = rememberFeel()
    // A new expense saves the moment its category is picked (with Undo). "details" asks for the receipt step first.
    var details by remember { mutableStateOf(false) }
    val direct = quick && !details && count == 0

    // One id per entry: a double tap records it once. A fresh id for each "add another".
    var entryId by remember { mutableStateOf(e?.id ?: newId()) }
    fun save(): String? {
        val t = Txn(id = entryId, epochDay = day, amount = amt, type = type, category = category, note = note.trim(),
            minute = e?.minute ?: if (day == today()) nowMinute() else null)
        (if (e != null) Repo.editTxn(e.id, t) else Repo.addTxn(t))?.let { return it }
        if (quick && repeat == Repeat.NONE) Repo.recordCapture(((System.currentTimeMillis() - opened) / 1000).toInt())
        if (e == null && repeat != Repeat.NONE) {
            val next = if (repeat == Repeat.WEEKLY) day + 7 else addMonths(day, 1)
            if (type == TxnType.OUT) {
                Repo.upsertBill(Bill(name = note.trim().ifBlank { category }, amount = amt, dueEpochDay = next, repeat = repeat, category = category))
                ui.toast("Saved. Next one is planned for ${next.pretty()}.")
            } else {
                val p = Repo.data.value.profile ?: Profile()
                val freq = if (repeat == Repeat.WEEKLY) Freq.WEEKLY else Freq.MONTHLY
                if (p.incomes.none { it.label.equals(category, true) && it.freq == freq })
                    Repo.setProfile(p.copy(incomes = p.incomes + Income(label = category, amount = amt, freq = freq)))
                ui.toast("Saved, and added to your income.")
            }
        }
        return null
    }
    fun afterAmount() { step = if (picked) REVIEW else WHAT_FOR }
    // Saved to the ledger first; only then the sheet closes and says so. Undo deletes that same entry.
    fun saveNow() {
        val id = entryId
        val err = save()
        if (err != null) { feel.error(); ui.toast(err); return }
        feel.coin()
        close()
        ui.toastUndo("Saved ${money(amt, cur, false)} for $category") { Repo.deleteTxn(id)?.let { ui.toast(it) } }
    }
    fun choose(c: String) { category = c; picked = true; if (direct) saveNow() else step = REVIEW }

    val title = when (step) {
        AMOUNT -> if (e != null) "Edit entry" else null
        WHAT_FOR -> if (spending) "What was it for?" else "Where's it from?"
        else -> if (e != null) "Edit entry" else "Check and save"
    }
    StepTop(step, if (e != null) 1 else if (direct) 2 else 3, title, onBack = when {
        step == WHAT_FOR -> { { step = AMOUNT } }
        step == REVIEW && e == null -> { { step = WHAT_FOR } }
        step == AMOUNT && e != null -> { { step = REVIEW } }
        else -> null
    })

    AnimatedContent(
        step,
        transitionSpec = {
            val forward = targetState > initialState
            (slideInHorizontally(tween(260)) { w -> if (forward) w / 3 else -w / 3 } + fadeIn(tween(200))) togetherWith
                (slideOutHorizontally(tween(200)) { w -> if (forward) -w / 3 else w / 3 } + fadeOut(tween(140))) using
                SizeTransform(clip = false)
        },
        label = "recordStep",
    ) { st ->
        Column(Modifier.fillMaxWidth()) {
            when (st) {
                AMOUNT -> {
                    if (e == null) Segmented(listOf(TxnType.OUT, TxnType.IN), type, { if (it == TxnType.OUT) "Expense" else "Add money" }) {
                        type = it; picked = false
                    }
                    val left = available + (if (spending) -amt else amt)
                    AmountDisplay(
                        amount, cur,
                        label = if (spending) "How much did you spend?" else "How much came in?",
                        note = when {
                            count > 0 && amt <= 0 -> "$count saved. Next one?"
                            tooMuch -> "Your jar only has ${money(available, cur, false)}"
                            amt <= 0 -> "Your jar has ${money(available, cur, false)}"
                            else -> "Jar after: ${money(left, cur, false)}"
                        },
                        warn = tooMuch,
                    )
                    // One-tap picks: what you record often (fills everything, straight to the receipt), then round amounts.
                    data class Pick(val label: String, val amount: Double, val category: String? = null, val note: String? = null)
                    val picks = remember(type, data.txns.size) {
                        if (type == TxnType.IN) {
                            data.profile?.incomes.orEmpty().filter { it.amount > 0 }.map { Pick("${it.label} ${money(it.amount, cur, false)}", it.amount, it.label) } +
                                listOf(100.0, 500.0, 1000.0).map { Pick(money(it, cur, false), it) }
                        } else {
                            val last = data.lastSpend()
                            listOfNotNull(last?.let { Pick("Same as last", it.amount, it.category, it.note) }) +
                                data.templates().filter { t -> last == null || !(t.category == last.category && t.amount == last.amount && t.note.equals(last.note.trim(), true)) }
                                    .map { Pick(it.label, it.amount, it.category, it.note) } +
                                quickAmounts.map { Pick(money(it, cur, false), it) }
                        }.take(6)
                    }
                    if (e == null && picks.isNotEmpty()) PickRow(picks, { it.label }) { p ->
                        amount = p.amount.plain()
                        if (p.category != null && (type == TxnType.IN || p.amount <= available + 0.005)) {
                            p.note?.let { note = it }; choose(p.category)
                        }
                    }
                    Keypad({ amount = keypadInput(amount, it) }, { amount = "" })
                    Spacer(Modifier.height(16.dp))
                    PrimaryButton(if (e != null) "Done" else "Next", Modifier.fillMaxWidth(), enabled = ready) { afterAmount() }
                }
                WHAT_FOR -> {
                    Text("${money(amt, cur)}${if (spending) " spent" else " in"}", style = MaterialTheme.typography.bodyLarge,
                        color = extra.muted, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                    CategoryGrid(cats, if (picked) category else null) { choose(it) }
                    if (quick && count == 0) Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Text(if (details) "Tap a category, then check and save" else "Add a note or a date first",
                            style = MaterialTheme.typography.labelLarge,
                            color = if (details) extra.muted else MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(top = 6.dp).clip(CircleShape)
                                .pressable(enabled = !details, feedback = { it.tap() }) { details = true }.padding(10.dp))
                    }
                }
                else -> Receipt(
                    data, e, spending, amt, cur, category, note, day, repeat, available,
                    onAmount = { step = AMOUNT }, onCategory = { step = WHAT_FOR },
                    onNote = { note = it }, onDay = { day = it }, onRepeat = { repeat = it },
                )
            }
        }
    }

    if (step == REVIEW) {
        FormActions(
            if (e != null) "Save changes" else if (spending) "Save expense" else "Add money", ready,
            sound = if (spending) Feel.Kind.COIN else Feel.Kind.INCOME,
            run = { save() },
            onDelete = e?.let { { Repo.deleteTxn(it.id)?.let { err -> ui.toast(err) } } },
            onDone = {
                if (e == null && !spending && Repo.data.value.checkOffs().isNotEmpty()) added = amt else close()
            },
        )
        if (quick && ready) {
            // Catching up on missed entries: save and start the next one in the same sheet.
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { Text(
                "Save and add another", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(top = 12.dp).pressable(feedback = { it.tap() }) {
                    val err = save()
                    if (err != null) { ui.toast(err); feel.error(); return@pressable }
                    feel.coin(); count++
                    ui.toast("Saved ${money(amt, cur, false)} for $category")
                    amount = ""; note = ""; repeat = Repeat.NONE; day = today(); picked = false
                    entryId = newId(); opened = System.currentTimeMillis(); step = AMOUNT
                }.padding(8.dp),
            ) }
        }
    }
}

/** The last step: everything about the entry on one card, each line tappable to change it. */
@Composable
private fun Receipt(
    data: AppData, e: Txn?, spending: Boolean, amt: Double, cur: String, category: String, note: String, day: Long, repeat: Repeat,
    available: Double, onAmount: () -> Unit, onCategory: () -> Unit, onNote: (String) -> Unit, onDay: (Long) -> Unit, onRepeat: (Repeat) -> Unit,
) {
    // One line open at a time.
    var open by remember { mutableStateOf<String?>(null) }
    fun toggle(k: String) { open = if (open == k) null else k }
    Column(
        Modifier.fillMaxWidth().padding(top = 6.dp).pressable(scaleTo = 0.98f, onClick = onAmount),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(56.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
            Icon(categoryIcon(category), null, Modifier.size(26.dp), tint = MaterialTheme.colorScheme.primary)
        }
        Text((if (spending) "−" else "+") + money(amt, cur), fontSize = 40.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1,
            modifier = Modifier.padding(top = 8.dp))
        val after = available + if (spending) -amt else amt
        Text("Jar: ${money(available, cur, false)} → ${money(after, cur, false)}", style = MaterialTheme.typography.bodyMedium, color = extra.muted)
    }
    Spacer(Modifier.height(14.dp))
    ListCard {
        ReceiptRow("Amount", money(amt, cur), onClick = onAmount)
        Hairline()
        ReceiptRow(if (spending) "For" else "From", category, categoryIcon(category), onClick = onCategory)
        Hairline()
        ReceiptRow("When", when (day) { today() -> "Today"; today() - 1 -> "Yesterday"; else -> day.pretty() },
            open = open == "day") { toggle("day") }
        AnimatedVisibility(open == "day") {
            Column(Modifier.padding(bottom = 12.dp)) {
                ChoiceRow(listOf(today(), today() - 1), day.takeIf { it >= today() - 1 }, { if (it == today()) "Today" else "Yesterday" }) { onDay(it) }
                DateField("Another day", day, { onDay(it ?: today()) })
            }
        }
        Hairline()
        ReceiptRow("Note", note.trim().ifBlank { "Add a note" }, open = open == "note") { toggle("note") }
        AnimatedVisibility(open == "note") {
            Column(Modifier.padding(bottom = 12.dp)) { Field(note, onNote, if (spending) "Like \"lunch with Ana\"" else "Like \"May salary\"") }
        }
        if (e == null) {
            Hairline()
            ReceiptRow("Repeats", if (repeat == Repeat.NONE) "Just once" else repeat.label, open = open == "repeat") { toggle("repeat") }
            AnimatedVisibility(open == "repeat") {
                Column(Modifier.padding(bottom = 12.dp)) {
                    // Something regular? Spending becomes a bill (planned and reminded), income becomes an income source.
                    ChoiceRow(listOf(Repeat.NONE, Repeat.WEEKLY, Repeat.MONTHLY), repeat, { if (it == Repeat.NONE) "Just once" else it.label }) { onRepeat(it) }
                    if (repeat != Repeat.NONE) Text(
                        if (spending) "Bitz adds it to your bills, plans for it each ${if (repeat == Repeat.WEEKLY) "week" else "month"} and reminds you before it's due."
                        else "Bitz adds it to your income, so weekly plans count on it.",
                        style = MaterialTheme.typography.bodySmall, color = extra.muted, modifier = Modifier.padding(top = 6.dp))
                }
            }
        }
    }
}

/** One row of picks that scrolls sideways instead of wrapping; centred when it fits. */
@Composable
private fun <T> PickRow(options: List<T>, label: (T) -> String, onPick: (T) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 12.dp)) {
        val w = maxWidth
        Row(Modifier.horizontalScroll(rememberScrollState())) {
            Row(Modifier.widthIn(min = w), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
                options.forEach { o ->
                    Text(
                        label(o), style = MaterialTheme.typography.labelLarge, maxLines = 1,
                        modifier = Modifier.pressable(scaleTo = 0.92f, feedback = { it.select() }) { onPick(o) }
                            .clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainer)
                            .padding(horizontal = 14.dp, vertical = 9.dp),
                    )
                }
            }
        }
    }
}
