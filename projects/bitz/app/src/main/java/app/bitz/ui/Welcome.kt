package app.bitz.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Savings
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import app.bitz.R
import app.bitz.data.*
import kotlin.math.ceil
import kotlin.math.max

/** The first-run screens, in order. One question each. */
object WelcomeStep { const val INTRO = 0; const val NAME = 1; const val KIND = 2; const val OFTEN = 3; const val AMOUNT = 4; const val HAVE = 5; const val REMIND = 6 }

/** How often money comes, in the words people use. */
private val oftenChoices = listOf(
    Freq.DAILY to "Every day", Freq.SCHOOL_DAYS to "School or work days (Mon–Fri)", Freq.WEEKLY to "Once a week",
    Freq.BIWEEKLY to "Every 2 weeks", Freq.SEMI_MONTHLY to "Twice a month (15th & 30th)", Freq.MONTHLY to "Once a month",
    Freq.VARIES to "It varies",
)

/** "each day", "each week"…: what one amount covers. */
fun Freq.each(): String = when (this) {
    Freq.DAILY, Freq.SCHOOL_DAYS -> "each day"
    Freq.WEEKLY -> "each week"
    Freq.BIWEEKLY -> "every 2 weeks"
    Freq.SEMI_MONTHLY -> "each payday"
    Freq.MONTHLY -> "each month"
    Freq.VARIES -> "in a usual month"
}

/**
 * First run, straight through, one question per screen:
 * Get started → your name → what you do → how often money comes → how much → what you have now
 * → (Android 13+) what Bitz would remind you about, before Android asks.
 * Income is asked as "how often" first and "how much each time" second, and the weekly total is
 * shown right there, so ₱400 a day can't silently become ₱2,000 a week.
 */
@Composable
fun Welcome(startStep: Int = WelcomeStep.INTRO) {
    var step by rememberSaveable { mutableIntStateOf(startStep) }
    var kind by rememberSaveable { mutableStateOf(ProfileKind.STUDENT) }
    var name by rememberSaveable { mutableStateOf("") }
    var freq by rememberSaveable { mutableStateOf<Freq?>(null) }
    var amount by rememberSaveable { mutableStateOf("") }
    var have by rememberSaveable { mutableStateOf("") }
    val feel = rememberFeel()
    val cur = "₱"
    // Android 13+ asks before an app can notify; explain first, then ask. Older phones need no step.
    val askNotifs = android.os.Build.VERSION.SDK_INT >= 33
    val last = if (askNotifs) WelcomeStep.REMIND else WelcomeStep.HAVE

    fun back() { feel.close(); step = if (step == WelcomeStep.HAVE && freq == null) WelcomeStep.OFTEN else step - 1 }
    BackHandler(enabled = step > 0) { back() }

    fun income(): Income? = freq?.let { f -> amount.toAmount().takeIf { it > 0 }?.let { Income(label = kind.incomeLabel, amount = it, freq = f) } }

    fun finish() {
        val bal = have.toAmount()
        val incomes = listOfNotNull(income())
        Repo.update { d ->
            d.copy(
                schema = 2,
                profile = Profile(kind, name.trim(), incomes),
                jar = Jar(balance = bal, full = suggestFull(bal, incomes), lid = d.jar.lid),
                settings = d.settings.copy(onboarded = true),
            )
        }
    }
    fun next() { feel.select(); if (step >= last) { feel.success(); finish() } else step++ }

    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
            if (step > WelcomeStep.INTRO) Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp).height(44.dp),
                verticalAlignment = Alignment.CenterVertically) {
                RoundIcon(Icons.AutoMirrored.Outlined.ArrowBack, "Back", ink = false) { back() }
                Spacer(Modifier.width(16.dp))
                // How far along: a bar, not a count of questions to dread.
                val progress by animateFloatAsState(step / last.toFloat(), spring(dampingRatio = 0.8f, stiffness = 300f), label = "progress")
                Bar(progress, MaterialTheme.colorScheme.primary, Modifier.weight(1f), height = 6.dp,
                    track = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.1f))
                Spacer(Modifier.width(60.dp))
            }
            AnimatedContent(
                step,
                transitionSpec = {
                    val dir = if (targetState > initialState) 1 else -1
                    val spec = spring<IntOffset>(dampingRatio = 0.9f, stiffness = 380f)
                    (slideInHorizontally(spec) { dir * it / 3 } + fadeIn()) togetherWith (slideOutHorizontally(spec) { -dir * it / 3 } + fadeOut())
                },
                label = "welcome",
                modifier = Modifier.weight(1f),
            ) { s ->
                Column(Modifier.fillMaxSize().padding(horizontal = 24.dp)) {
                    when (s) {
                        WelcomeStep.INTRO -> Intro()
                        WelcomeStep.NAME -> {
                            // In the middle of the space left above the keyboard, where a thumb reaches.
                            Spacer(Modifier.weight(1f))
                            Question("What should Bitz call you?", "Just a first name or a nickname. It stays on this phone.")
                            val focus = remember { FocusRequester() }
                            LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
                            OutlinedTextField(
                                name, { name = it.take(24) }, Modifier.fillMaxWidth().focusRequester(focus),
                                placeholder = { Text("Your name") }, singleLine = true, shape = RoundedCornerShape(18.dp),
                                textStyle = MaterialTheme.typography.headlineSmall,
                                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Next),
                                keyboardActions = KeyboardActions(onNext = { next() }),
                            )
                            Spacer(Modifier.weight(1f))
                        }
                        WelcomeStep.KIND -> Column(Modifier.verticalScroll(rememberScrollState())) {
                            Question(name.trim().takeIf { it.isNotEmpty() }?.let { "Hi, $it! What do you do?" } ?: "What do you do?",
                                "So Bitz knows where your money comes from.")
                            ProfileKind.values().forEach { k ->
                                Choice(k.label, k.blurb, k == kind) { kind = k; next() }
                            }
                        }
                        WelcomeStep.OFTEN -> Column(Modifier.verticalScroll(rememberScrollState())) {
                            Question("How often do you get your ${kind.incomeLabel.lowercase()}?", "Pick the one closest to how it comes.")
                            oftenChoices.forEach { (f, label) -> Choice(label, null, f == freq) { freq = f; next() } }
                            TextButton(onClick = { freq = null; amount = ""; feel.select(); step = WelcomeStep.HAVE },
                                modifier = Modifier.padding(top = 4.dp).align(Alignment.CenterHorizontally)) { Text("I'll add it later") }
                        }
                        WelcomeStep.AMOUNT -> {
                            val f = freq ?: Freq.WEEKLY
                            val inc = income()
                            AmountDisplay(
                                amount, cur, "How much do you get ${f.each()}?",
                                note = inc?.let {
                                    val d = it.allowanceDays().size
                                    (if (d > 0) "${money(it.amount, cur, false)} × $d days = " else "That's about ") + "${money(it.amount * it.perWeek(), cur, false)} a week"
                                } ?: "Type an amount to continue. You can change it later.",
                            )
                            Spacer(Modifier.weight(1f))
                            Keypad({ amount = keypadInput(amount, it) }, { amount = "" })
                        }
                        WelcomeStep.HAVE -> {
                            AmountDisplay(have, cur, "How much money do you have right now?", "Cash, e-wallet and bank, all together")
                            Spacer(Modifier.weight(1f))
                            Keypad({ have = keypadInput(have, it) }, { have = "" })
                        }
                        else -> Column(Modifier.verticalScroll(rememberScrollState())) { RemindStep() }
                    }
                }
            }
            Column(Modifier.padding(horizontal = 24.dp).padding(top = 12.dp, bottom = 16.dp)) {
                val notifs = androidx.activity.compose.rememberLauncherForActivityResult(
                    androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
                ) { feel.success(); finish() }
                when (step) {
                    WelcomeStep.INTRO -> PrimaryButton("Get started", Modifier.fillMaxWidth()) { next() }
                    WelcomeStep.NAME -> {
                        PrimaryButton("Continue", Modifier.fillMaxWidth(), enabled = name.isNotBlank()) { next() }
                        if (name.isBlank()) TextButton(onClick = { next() }, modifier = Modifier.padding(top = 4.dp).align(Alignment.CenterHorizontally)) {
                            Text("Skip")
                        }
                    }
                    WelcomeStep.KIND, WelcomeStep.OFTEN -> {}
                    WelcomeStep.AMOUNT -> {
                        PrimaryButton("Continue", Modifier.fillMaxWidth(), enabled = amount.toAmount() > 0) { next() }
                        // Continue waits for an amount; this says so, and lets it wait for later instead.
                        if (amount.toAmount() <= 0) TextButton(onClick = { freq = null; amount = ""; feel.select(); step = WelcomeStep.HAVE },
                            modifier = Modifier.padding(top = 4.dp).align(Alignment.CenterHorizontally)) { Text("I'll add it later") }
                    }
                    WelcomeStep.HAVE -> PrimaryButton(if (askNotifs) "Continue" else "Start", Modifier.fillMaxWidth()) { next() }
                    else -> {
                        PrimaryButton("Allow notifications", Modifier.fillMaxWidth()) {
                            feel.select(); notifs.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                        }
                        TextButton(onClick = { feel.select(); finish() }, modifier = Modifier.padding(top = 4.dp).align(Alignment.CenterHorizontally)) {
                            Text("Not now")
                        }
                    }
                }
                if (step == WelcomeStep.INTRO) Text("Everything stays on your phone. No sign-up, no ads.",
                    style = MaterialTheme.typography.bodySmall, color = extra.muted,
                    modifier = Modifier.padding(top = 10.dp).align(Alignment.CenterHorizontally))
            }
        }
    }
}

/** A question, big, with one line under it. */
@Composable
private fun Question(title: String, sub: String) {
    Text(title, style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(top = 12.dp))
    Text(sub, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp, bottom = 20.dp))
}

/** A big tappable answer. Picking one moves on. */
@Composable
private fun Choice(title: String, sub: String?, selected: Boolean, onClick: () -> Unit) {
    // White card with a visible edge on the off-white background, so every answer reads as a button.
    BCard(Modifier.padding(bottom = 10.dp).border(1.dp, if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.5f) else MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(26.dp)),
        padding = 16.dp, color = if (selected) extra.tint else MaterialTheme.colorScheme.surfaceContainer, onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                if (sub != null) Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(Icons.AutoMirrored.Outlined.ArrowForward, null, Modifier.size(20.dp), tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
        }
    }
}

@Composable
private fun ColumnScope.Intro() {
    Spacer(Modifier.weight(0.6f))
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        CoinJar("welcome-demo", 0.45f, LidStyle.ORANGE, rememberCoinFaces(Repo.data.value.settings),
            Modifier.size(200.dp, 252.dp), coinsAcross = 6f, description = "A coin jar. Tilt your phone to move the coins.")
    }
    Spacer(Modifier.height(28.dp))
    Row(Modifier.align(Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
        Image(painterResource(R.drawable.bitz_logo), null, Modifier.size(44.dp))
        Spacer(Modifier.width(10.dp))
        Text("Bitz", style = MaterialTheme.typography.displayMedium)
    }
    Text("Fill your jar, bit by bit.", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary,
        textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
    Text("Record what you spend, plan your week, pay off loans and save. Takes a minute to set up.",
        style = MaterialTheme.typography.bodyMedium, color = extra.muted, textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().padding(top = 10.dp))
    Spacer(Modifier.weight(1f))
}

/** Before Android's permission prompt: what Bitz would send, so "Allow" is an informed choice. */
@Composable
private fun ColumnScope.RemindStep() {
    Text("Let Bitz remind you", style = MaterialTheme.typography.displaySmall)
    Text("A few useful nudges, never ads. Turn each one on or off in Settings.",
        style = MaterialTheme.typography.bodyMedium, color = extra.muted, modifier = Modifier.padding(top = 6.dp, bottom = 18.dp))
    Point(Icons.Outlined.Event, "Payments coming up", "A heads-up before a bill or installment is due, and if one is late.")
    Point(Icons.Outlined.WarningAmber, "Budget alerts", "When you're close to your spending money for the week.")
    Point(Icons.Outlined.Flag, "Savings and payday", "When it's time to save for a goal, or your pay comes in.")
    Point(Icons.Outlined.NotificationsNone, "Quiet at night", "Nothing between 9 pm and 8 am, and at most one of each a day.")
}

@Composable
private fun Point(icon: ImageVector, title: String, body: String) {
    Row(Modifier.padding(vertical = 8.dp), verticalAlignment = Alignment.Top) {
        IconBadge(icon, MaterialTheme.colorScheme.primary, 40.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(body, style = MaterialTheme.typography.bodySmall, color = extra.muted, modifier = Modifier.padding(top = 2.dp))
        }
    }
}

/** A month of income, or 1.5× what you have now, rounded up to a nice number (at least ₱1,000). */
private fun suggestFull(balance: Double, incomes: List<Income>): Double {
    val monthly = incomes.sumOf { it.amount * it.perWeek() } * 52 / 12
    val base = max(monthly, balance * 1.5)
    val step = if (base < 10_000) 500.0 else 1000.0
    return max(1000.0, ceil(base / step) * step)
}
