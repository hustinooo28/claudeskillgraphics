package app.bitz.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.*
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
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
import app.bitz.assistant.AiModels
import app.bitz.assistant.Bitzy
import app.bitz.assistant.BitzyAi
import app.bitz.assistant.LocalAi
import app.bitz.data.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** One chat line. Kept in memory only: the conversation is never saved or sent anywhere. */
data class ChatLine(val id: Long, val fromUser: Boolean, val text: String, val action: Bitzy.Action? = null,
                    val chips: List<String> = emptyList(), val done: String? = null,
                    val mood: Bitzy.Mood = Bitzy.Mood.IDLE, val topic: String = "",
                    /** Set when Bitzy's on-device AI shaped this answer: "reworded" or "general". */
                    val ai: String? = null)

object BitzyChat {
    val lines = mutableStateListOf<ChatLine>()
    private var nextId = 0L
    fun id() = nextId++
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BitzyScreen(data: AppData) {
    val ui = LocalUi.current
    val feel = rememberFeel()
    val scope = rememberCoroutineScope()
    val list = rememberLazyListState()
    var input by remember { mutableStateOf("") }
    var typing by remember { mutableStateOf(false) }
    // The character's reaction to the latest thing that happened; it settles back to idle after a while.
    var react by remember { mutableStateOf(Bitzy.Mood.IDLE) }
    LaunchedEffect(react) { if (react != Bitzy.Mood.IDLE) { delay(4500); react = Bitzy.Mood.IDLE } }
    val lines = BitzyChat.lines

    LaunchedEffect(Unit) {
        if (lines.isEmpty()) {
            val hello = Bitzy.reply("hi", data)
            lines += ChatLine(BitzyChat.id(), false, hello.text, chips = hello.chips, mood = Bitzy.Mood.HAPPY)
            lines += ChatLine(BitzyChat.id(), false, Bitzy.insight(data))
            react = Bitzy.Mood.HAPPY
        }
    }
    // Bitzy's on-device AI, if the user downloaded it: loaded while this screen is open, unloaded after.
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val aiState by LocalAi.state.collectAsState()
    LaunchedEffect(data.settings.aiModel) {
        LocalAi.refresh(ctx, data.settings.aiModel)
        (LocalAi.state.value as? LocalAi.State.Ready)?.let { LocalAi.warmUp(ctx, it.model) }
    }
    DisposableEffect(Unit) { onDispose { LocalAi.unload() } }
    LaunchedEffect(lines.size, typing) { if (lines.isNotEmpty()) list.animateScrollToItem(lines.size + if (typing) 1 else 0) }

    fun run(line: ChatLine) {
        val a = line.action ?: return
        val idx = lines.indexOfFirst { it.id == line.id }
        val cur = data.settings.currency
        val done: String = when (a) {
            is Bitzy.Action.AddTxn -> {
                // The chat line's id: tapping the button twice records it once.
                val err = Repo.addTxn(Txn(id = "bitzy-${line.id}", epochDay = today(), amount = a.amount, type = a.type, category = a.category, note = a.note, minute = nowMinute()))
                if (err != null) { feel.error(); "I couldn't record that: $err" }
                else { feel.play(if (a.type == TxnType.IN) Feel.Kind.INCOME else Feel.Kind.COIN)
                if (a.type == TxnType.IN) "Added ${money(a.amount, cur, false)}. Listen to those coins!" else "Done. ${money(a.amount, cur, false)} out of your jar." }
            }
            is Bitzy.Action.Save -> {
                val g = data.goals.find { it.id == a.goalId }
                val err = Repo.contribute(a.goalId, a.amount, true)
                if (err != null) { feel.error(); "I couldn't save that: $err" }
                else {
                    feel.play(if (g?.milestoneMessage(g.saved, g.saved + a.amount) != null) Feel.Kind.SUCCESS else Feel.Kind.SAVE)
                    "Saved ${money(a.amount, cur, false)} to ${a.goalName}."
                }
            }
            is Bitzy.Action.NewGoal -> {
                Repo.upsertGoal(Goal(name = a.name, target = a.target, deadlineEpochDay = a.deadline))
                feel.success()
                "Started \"${a.name}\". It's in Goals with its own jar."
            }
            is Bitzy.Action.Pay -> {
                val failed = when (a.item.kind) {
                    DueKind.BILL -> Repo.payBill(a.item.refId, true)
                    DueKind.DEBT -> (Repo.payInstallment(a.item.refId, a.item.installmentIndex, true) as? RepayResult.Rejected)?.message
                }
                if (failed != null) { feel.error(); "I couldn't record that: $failed" }
                else { feel.coin(); "Paid ${a.item.title}. One less thing to worry about." }
            }
            is Bitzy.Action.UsePayPlan -> {
                Repo.setPayPlan(a.plan)
                feel.success()
                Repo.data.value.payEvery().let { e -> "Plan saved: ${money(e.of(a.plan.weekly), cur, false)} ${e.each}. It's in This week and Loans." }
            }
            is Bitzy.Action.SetJar -> {
                val j = Repo.data.value.jar
                Repo.setJar(j.copy(full = a.full ?: j.full, name = a.name ?: j.name, lid = a.lid ?: j.lid))
                feel.play(Feel.Kind.POP)
                when {
                    a.full != null -> "Done. Your jar now fills at ${money(a.full, cur, false)}."
                    a.name != null -> "Done. Your jar is \"${a.name}\" now."
                    else -> "Done. New lid on."
                }
            }
            is Bitzy.Action.SetPref -> {
                Repo.settings { st ->
                    when (a.key) {
                        "theme" -> st.copy(theme = a.theme ?: st.theme)
                        "recap" -> st.copy(recapOn = a.on)
                        "reminders" -> st.copy(remindersOn = a.on)
                        "alerts" -> st.copy(alertsOn = a.on)
                        "streak" -> st.copy(streakNudgeOn = a.on)
                        "payday" -> st.copy(paydayOn = a.on)
                        "morning" -> st.copy(morningOn = a.on)
                        "sounds" -> st.copy(sounds = a.on)
                        "haptics" -> st.copy(haptics = a.on)
                        "clinks" -> st.copy(jarFeedback = a.on)
                        "screenshots" -> st.copy(blockScreenshots = a.on)
                        else -> st
                    }
                }
                feel.select()
                if (a.key == "theme") "Done." else "Done. It's ${if (a.on) "on" else "off"}. You can change it in Settings too."
            }
            is Bitzy.Action.UseIncomeAndPlan -> {
                val d = Repo.data.value
                Repo.setProfile((d.profile ?: Profile()).copy(incomes = listOf(a.income)))
                a.plan?.let { Repo.setPayPlan(it) }
                feel.success()
                val e = a.income.freq.payEvery()
                "Saved: you earn ${money(a.income.amount, cur, false)} ${e.each}." +
                    (a.plan?.let { " Plan: ${money(e.of(it.weekly), cur, false)} ${e.each} for loans. It's in This week and Loans." } ?: "")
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
                        CheckOff.Kind.PLAN -> ui.go(app.bitz.Route.Debts)
                    }
                    "Your jar has ${money(live.jar.balance, cur, false)}, so I opened it for you to change the amount."
                } else when (val r = Repo.checkOff(c)) {
                    is CheckResult.Failed -> { feel.error(); r.message }
                    is CheckResult.Done -> {
                        if (c.kind == CheckOff.Kind.GOAL) { feel.play(Feel.Kind.SAVE); "Saved ${money(c.amount, cur, false)} to ${c.name}." }
                        else { feel.coin(); "Recorded: ${money(c.amount, cur, false)} to ${c.name}, out of your jar." }
                    }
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
                    "coins" -> ui.go(Route.Coins)
                    "jar" -> ui.sheet(Sheet.EditJar)
                    "settings" -> ui.go(Route.Settings)
                    "addcart" -> ui.sheet(Sheet.AddToCart)
                    "home" -> ui.go(Route.Home)
                    else -> if (a.where.startsWith("loan:")) ui.go(Route.DebtDetail(a.where.removePrefix("loan:")))
                }
                "Opened."
            }
        }
        if (idx >= 0) lines[idx] = line.copy(done = done)
        react = when {
            done.startsWith("Your jar has") || done.startsWith("That one's") -> Bitzy.Mood.WORRIED
            a is Bitzy.Action.Open -> Bitzy.Mood.IDLE
            else -> Bitzy.Mood.CELEBRATE
        }
        // Money just came in: go straight on to paying and saving with it.
        if (a is Bitzy.Action.AddTxn && a.type == TxnType.IN && Repo.data.value.checkOffs().isNotEmpty()) {
            val next = Bitzy.reply("is there something i should pay", Repo.data.value)
            lines += ChatLine(BitzyChat.id(), false, "Want to put it to work?\n" + next.text, next.action, next.chips)
        }
    }

    fun send(text: String) {
        val q = text.trim(); if (q.isEmpty()) return
        input = ""
        feel.tap()
        lines += ChatLine(BitzyChat.id(), true, q)
        // "Yes" / "sige" / "do it" right after a suggestion: do the suggested thing.
        val last = lines.dropLast(1).lastOrNull { !it.fromUser }
        if (last?.action != null && last.done == null && Bitzy.isYes(q)) { run(last); return }
        scope.launch {
            typing = true
            val prev = last?.topic?.takeIf { it.isNotEmpty() }
            var r = Bitzy.reply(q, Repo.data.value, prev = prev)
            var ai: String? = null
            val model = (LocalAi.state.value as? LocalAi.State.Ready)?.model
            if (model != null) {
                // The engine's figures always win; the model only helps it understand and speak.
                if (r.topic == "UNKNOWN" || r.mood == Bitzy.Mood.CONFUSED) {
                    val route = BitzyAi.parseRoute(LocalAi.ask(ctx, model, BitzyAi.routePrompt, q, 6))
                    if (route != null) r = Bitzy.reply(route, Repo.data.value, prev = prev)
                    else BitzyAi.checkGeneral(q, LocalAi.ask(ctx, model, BitzyAi.GENERAL_PROMPT, q, 160))?.let {
                        r = Bitzy.Reply(it, chips = r.chips, mood = Bitzy.Mood.IDLE, topic = "GENERAL"); ai = "general"
                    }
                }
                // Short, single-paragraph answers get reworded in the user's language, numbers untouched.
                if (ai == null && r.text.length <= 320 && '\n' !in r.text && r.mood != Bitzy.Mood.CONFUSED) {
                    kotlinx.coroutines.withTimeoutOrNull(15_000) {
                        BitzyAi.checkReword(r.text, LocalAi.ask(ctx, model, BitzyAi.REWORD_PROMPT, BitzyAi.rewordInput(q, r.text), 160))
                    }?.let { r = r.copy(text = it); ai = "reworded" }
                }
            } else {
                // A moment to "think": longer answers take a little longer, never more than about a second.
                delay(if (Motion.entrance) 380L + minOf(700, r.text.length * 3).toLong() else 0)
            }
            typing = false
            lines += ChatLine(BitzyChat.id(), false, r.text, r.action, r.chips, mood = r.mood, topic = r.topic, ai = ai)
            react = r.mood
            if (r.mood == Bitzy.Mood.WORRIED) feel.tap() else feel.select()
        }
    }

    Column(Modifier.fillMaxSize().imePadding()) {
        Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 20.dp, top = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = ui.back) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") }
            val mood = when {
                typing -> Bitzy.Mood.THINKING
                react != Bitzy.Mood.IDLE -> react
                input.isNotBlank() -> Bitzy.Mood.LISTENING
                else -> Bitzy.Mood.IDLE
            }
            BitzyCharacter(mood, 64.dp, onTap = { feel.play(Feel.Kind.POP) })
            Spacer(Modifier.width(6.dp))
            Column(Modifier.weight(1f)) {
                Text("Bitzy", style = MaterialTheme.typography.titleMedium)
                Text(
                    when (mood) {
                        Bitzy.Mood.THINKING -> "Thinking…"
                        Bitzy.Mood.LISTENING -> "Listening…"
                        else -> if (aiState is LocalAi.State.Ready) "Your money buddy · AI on your phone" else "Your money buddy · runs on your phone"
                    },
                    style = MaterialTheme.typography.bodySmall, color = extra.muted,
                )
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
        // Wrapped, not scrolled: every suggestion is readable without sliding off the edge.
        FlowRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Bitzy.suggestions(data).filter { it !in offered }.take(3).forEach { s -> SuggestionChip(s) { send(s) } }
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
fun BitzyAvatar(size: androidx.compose.ui.unit.Dp, mood: Bitzy.Mood = Bitzy.Mood.IDLE) {
    BitzyCharacter(mood, size, still = true)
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
    // Bitzy's newest answer types itself out; everything else shows at once.
    val reveal = remember { Animatable(if (Motion.entrance && latest && !l.fromUser) 0f else 1f) }
    LaunchedEffect(Unit) { reveal.animateTo(1f, tween(minOf(1400, 200 + l.text.length * 12), easing = LinearEasing)) }
    Row(
        Modifier.fillMaxWidth().graphicsLayer { alpha = appear.value; translationY = (1 - appear.value) * 16.dp.toPx() },
        horizontalArrangement = if (l.fromUser) Arrangement.End else Arrangement.Start,
    ) {
        if (!l.fromUser) { BitzyAvatar(28.dp, l.mood); Spacer(Modifier.width(8.dp)) }
        Column(Modifier.widthIn(max = 300.dp), horizontalAlignment = if (l.fromUser) Alignment.End else Alignment.Start) {
            Text(
                if (reveal.value >= 1f) l.text else l.text.take((l.text.length * reveal.value).toInt()), style = MaterialTheme.typography.bodyMedium,
                color = if (l.fromUser) Color.White else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.clip(RoundedCornerShape(20.dp, 20.dp, if (l.fromUser) 6.dp else 20.dp, if (l.fromUser) 20.dp else 6.dp))
                    .background(if (l.fromUser) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainer)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
            )
            if (l.ai != null && reveal.value >= 1f) Text(
                if (l.ai == "general") "✨ General tip from Bitzy's AI, not from your records" else "✨ Worded by Bitzy's AI · figures from your records",
                style = MaterialTheme.typography.labelSmall, color = extra.muted, modifier = Modifier.padding(start = 6.dp, top = 4.dp))
            val a = l.action
            if (a != null && reveal.value >= 1f) {
                Spacer(Modifier.height(6.dp))
                if (l.done != null) Text("✓ ${l.done}", style = MaterialTheme.typography.bodySmall, color = extra.positive)
                else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(a.label, style = MaterialTheme.typography.labelLarge, color = Color.White,
                        modifier = Modifier.pressable(scaleTo = 0.94f, onClick = onAction).clip(CircleShape)
                            .background(Palette.Gradient).padding(horizontal = 16.dp, vertical = 9.dp))
                }
            }
            if (latest && l.chips.isNotEmpty() && reveal.value >= 1f) {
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
        BitzyAvatar(28.dp, Bitzy.Mood.THINKING); Spacer(Modifier.width(8.dp))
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
