package app.bitz.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.*
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import app.bitz.LocalUi
import app.bitz.Route
import app.bitz.assistant.Bitzy
import app.bitz.data.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** One chat line. Kept in memory only: the conversation is never saved or sent anywhere. */
data class ChatLine(val id: Long, val fromUser: Boolean, val text: String, val action: Bitzy.Action? = null,
                    val chips: List<String> = emptyList(), val done: String? = null)

object BitzyChat {
    val lines = mutableStateListOf<ChatLine>()
    private var nextId = 0L
    fun id() = nextId++
}

@Composable
fun BitzyScreen(data: AppData) {
    val ui = LocalUi.current
    val feel = rememberFeel()
    val scope = rememberCoroutineScope()
    val list = rememberLazyListState()
    var input by remember { mutableStateOf("") }
    var typing by remember { mutableStateOf(false) }
    val lines = BitzyChat.lines

    LaunchedEffect(Unit) {
        if (lines.isEmpty()) {
            val hello = Bitzy.reply("hi", data)
            lines += ChatLine(BitzyChat.id(), false, hello.text, chips = hello.chips)
            lines += ChatLine(BitzyChat.id(), false, Bitzy.insight(data))
        }
    }
    LaunchedEffect(lines.size, typing) { if (lines.isNotEmpty()) list.animateScrollToItem(lines.size + if (typing) 1 else 0) }

    fun send(text: String) {
        val q = text.trim(); if (q.isEmpty()) return
        input = ""
        feel.tap()
        lines += ChatLine(BitzyChat.id(), true, q)
        scope.launch {
            typing = true
            delay(if (Motion.entrance) 420 else 0)
            val r = Bitzy.reply(q, Repo.data.value)
            typing = false
            lines += ChatLine(BitzyChat.id(), false, r.text, r.action, r.chips)
            feel.select()
        }
    }

    fun run(line: ChatLine) {
        val a = line.action ?: return
        val idx = lines.indexOfFirst { it.id == line.id }
        val cur = data.settings.currency
        val done: String = when (a) {
            is Bitzy.Action.AddTxn -> {
                Repo.addTxn(Txn(epochDay = today(), amount = a.amount, type = a.type, category = a.category, note = a.note))
                feel.play(if (a.type == TxnType.IN) Feel.Kind.INCOME else Feel.Kind.COIN)
                if (a.type == TxnType.IN) "Added ${money(a.amount, cur, false)}. Listen to those coins!" else "Done. ${money(a.amount, cur, false)} out of your jar."
            }
            is Bitzy.Action.Save -> {
                val g = data.goals.find { it.id == a.goalId }
                Repo.contribute(a.goalId, a.amount, true)
                feel.play(if (g?.milestoneMessage(g.saved, g.saved + a.amount) != null) Feel.Kind.SUCCESS else Feel.Kind.SAVE)
                "Saved ${money(a.amount, cur, false)} to ${a.goalName}. ${dailyMotivation()}"
            }
            is Bitzy.Action.NewGoal -> {
                Repo.upsertGoal(Goal(name = a.name, target = a.target, deadlineEpochDay = a.deadline))
                feel.success()
                "Started \"${a.name}\". It's in Goals with its own jar."
            }
            is Bitzy.Action.Pay -> {
                when (a.item.kind) {
                    DueKind.BILL -> Repo.payBill(a.item.refId, true)
                    DueKind.DEBT -> Repo.payInstallment(a.item.refId, a.item.installmentIndex, true)
                }
                feel.coin()
                "Paid ${a.item.title}. One less thing to worry about."
            }
            is Bitzy.Action.UsePayPlan -> {
                Repo.setPayPlan(a.plan)
                feel.success()
                "Plan saved: ${money(a.plan.weekly, cur, false)} a week. It's in This week and Loans."
            }
            is Bitzy.Action.Check -> {
                val c = a.item
                val live = Repo.data.value
                if (live.jar.balance + 0.005 < c.amount) {
                    feel.error()
                    when (c.kind) {
                        CheckOff.Kind.GOAL -> ui.sheet(Sheet.Contribute(c.refId, amount = c.amount))
                        CheckOff.Kind.LOAN -> ui.sheet(Sheet.Pay(DueItem(DueKind.DEBT, c.refId, c.name, "", c.amount, c.day ?: today(), installmentIndex = c.index)))
                        CheckOff.Kind.BILL -> ui.sheet(Sheet.Pay(DueItem(DueKind.BILL, c.refId, c.name, "", c.amount, c.day ?: today())))
                    }
                    "Your jar has ${money(live.jar.balance, cur, false)}, so I opened it for you to change the amount."
                } else if (Repo.checkOff(c) == null) "That one's already done."
                else {
                    if (c.kind == CheckOff.Kind.GOAL) { feel.play(Feel.Kind.SAVE); "Saved ${money(c.amount, cur, false)} to ${c.name}." }
                    else { feel.coin(); "Marked ${c.name} paid. ${money(c.amount, cur, false)} out of your jar." }
                }
            }
            is Bitzy.Action.Open -> {
                when (a.where) {
                    "newloan" -> ui.sheet(Sheet.EditDebt())
                    "profile" -> ui.sheet(Sheet.EditProfile)
                    "newgoal" -> ui.sheet(Sheet.EditGoal())
                    "plan" -> ui.go(Route.Plan)
                    "payplan" -> ui.go(Route.Planner)
                    "analysis" -> ui.go(Route.Analysis)
                    "safe" -> ui.sheet(Sheet.SafeToSpend)
                    "budget" -> ui.sheet(Sheet.EditBudget())
                    "setaside" -> ui.sheet(Sheet.EditSetAside())
                    "goals" -> ui.go(Route.Goals)
                    "addfunds" -> ui.sheet(Sheet.AddTxn(TxnType.IN))
                }
                "Opened."
            }
        }
        if (idx >= 0) lines[idx] = line.copy(done = done)
        // Money just came in: go straight on to paying and saving with it.
        if (a is Bitzy.Action.AddTxn && a.type == TxnType.IN && Repo.data.value.checkOffs().isNotEmpty()) {
            val next = Bitzy.reply("is there something i should pay", Repo.data.value)
            lines += ChatLine(BitzyChat.id(), false, "Want to put it to work?\n" + next.text, next.action, next.chips)
        }
    }

    Column(Modifier.fillMaxSize().imePadding()) {
        Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 20.dp, top = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = ui.back) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") }
            BitzyAvatar(36.dp)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text("Bitzy", style = MaterialTheme.typography.titleMedium)
                Text("Runs on your phone", style = MaterialTheme.typography.bodySmall, color = extra.muted)
            }
            if (lines.size > 2) TextButton(onClick = { lines.clear(); BitzyChat.lines.clear() }) { Text("Clear") }
        }
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth(), state = list,
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(lines, key = { it.id }) { l -> Bubble(l, latest = l.id == lines.lastOrNull()?.id, onAction = { run(l) }, onChip = { send(it) }) }
            if (typing) item(key = "typing") { TypingBubble() }
        }
        // Starter chips + input.
        // Only questions not already offered under the latest answer, so nothing shows twice.
        val offered = lines.lastOrNull()?.takeIf { !it.fromUser }?.chips?.take(4).orEmpty()
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Bitzy.suggestions(data).filter { it !in offered }.forEach { s -> SuggestionChip(s) { send(s) } }
        }
        Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                input, { input = it.take(200) }, Modifier.weight(1f),
                placeholder = { Text("Try \"spent 85 on jeep\"") }, singleLine = true, shape = RoundedCornerShape(26.dp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send), keyboardActions = KeyboardActions(onSend = { send(input) }),
                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = MaterialTheme.colorScheme.primary, unfocusedBorderColor = extra.hairline),
            )
            Spacer(Modifier.width(10.dp))
            Box(Modifier.size(52.dp).pressable(scaleTo = 0.88f) { send(input) }.clip(CircleShape).background(Palette.Gradient), contentAlignment = Alignment.Center) {
                Icon(Icons.AutoMirrored.Outlined.Send, "Send", tint = Color.White, modifier = Modifier.size(22.dp))
            }
        }
    }
}

@Composable
fun BitzyAvatar(size: androidx.compose.ui.unit.Dp) {
    Box(Modifier.size(size).clip(CircleShape).background(Palette.Gradient), contentAlignment = Alignment.Center) {
        Icon(Icons.Outlined.AutoAwesome, null, tint = Color.White, modifier = Modifier.size(size * 0.55f))
    }
}

@Composable
private fun SuggestionChip(text: String, onClick: () -> Unit) {
    Text(text, style = MaterialTheme.typography.labelMedium, maxLines = 1,
        modifier = Modifier.pressable(scaleTo = 0.94f, onClick = onClick).clip(CircleShape).background(extra.tint)
            .padding(horizontal = 12.dp, vertical = 8.dp), color = MaterialTheme.colorScheme.primary)
}

@Composable
private fun Bubble(l: ChatLine, latest: Boolean, onAction: () -> Unit, onChip: (String) -> Unit) {
    val appear = remember { Animatable(if (Motion.entrance) 0f else 1f) }
    LaunchedEffect(Unit) { appear.animateTo(1f, spring(dampingRatio = 0.8f, stiffness = 500f)) }
    Row(
        Modifier.fillMaxWidth().graphicsLayer { alpha = appear.value; translationY = (1 - appear.value) * 16.dp.toPx() },
        horizontalArrangement = if (l.fromUser) Arrangement.End else Arrangement.Start,
    ) {
        if (!l.fromUser) { BitzyAvatar(28.dp); Spacer(Modifier.width(8.dp)) }
        Column(Modifier.widthIn(max = 300.dp), horizontalAlignment = if (l.fromUser) Alignment.End else Alignment.Start) {
            Text(
                l.text, style = MaterialTheme.typography.bodyMedium,
                color = if (l.fromUser) Color.White else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.clip(RoundedCornerShape(20.dp, 20.dp, if (l.fromUser) 6.dp else 20.dp, if (l.fromUser) 20.dp else 6.dp))
                    .background(if (l.fromUser) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainer)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
            )
            val a = l.action
            if (a != null) {
                Spacer(Modifier.height(6.dp))
                if (l.done != null) Text("✓ ${l.done}", style = MaterialTheme.typography.bodySmall, color = extra.positive)
                else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(a.label, style = MaterialTheme.typography.labelLarge, color = Color.White,
                        modifier = Modifier.pressable(scaleTo = 0.94f, onClick = onAction).clip(CircleShape)
                            .background(Palette.Gradient).padding(horizontal = 16.dp, vertical = 9.dp))
                }
            }
            if (latest && l.chips.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) { l.chips.take(4).forEach { SuggestionChip(it) { onChip(it) } } }
            }
        }
    }
}

@Composable
private fun TypingBubble() {
    val t = rememberInfiniteTransition(label = "typing")
    Row(verticalAlignment = Alignment.CenterVertically) {
        BitzyAvatar(28.dp); Spacer(Modifier.width(8.dp))
        Row(Modifier.clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceContainer).padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            repeat(3) { i ->
                val a by t.animateFloat(0.3f, 1f, infiniteRepeatable(tween(420, delayMillis = i * 140), RepeatMode.Reverse), label = "dot$i")
                Box(Modifier.size(7.dp).graphicsLayer { alpha = a }.clip(CircleShape).background(extra.muted))
            }
        }
    }
}

/** Home card: Bitzy's one useful thing to know right now. */
@Composable
fun BitzyNudge(data: AppData, modifier: Modifier = Modifier) {
    val ui = LocalUi.current
    val text = remember(data) { Bitzy.insight(data) }
    BCard(modifier, onClick = { ui.go(Route.Bitzy) }, padding = 16.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BitzyAvatar(36.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Bitzy", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                Text(text, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}
