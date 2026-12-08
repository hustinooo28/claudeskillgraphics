package app.bitz.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Savings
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
import app.bitz.R
import app.bitz.data.*
import kotlin.math.ceil
import kotlin.math.max

/**
 * First run, three steps:
 * 1. what Bitz is (with a live jar to play with),
 * 2. who you are and where your money comes from,
 * 3. how much you have now and how big your jar is.
 */
@Composable
fun Welcome() {
    var step by rememberSaveable { mutableIntStateOf(0) }
    var kind by remember { mutableStateOf(ProfileKind.STUDENT) }
    var name by remember { mutableStateOf("") }
    val incomes = remember { mutableStateListOf(Income(label = ProfileKind.STUDENT.incomeLabel, amount = 0.0, freq = defaultFreq(ProfileKind.STUDENT))) }
    var have by remember { mutableStateOf("") }
    var full by remember { mutableStateOf("") }
    var lid by remember { mutableStateOf(LidStyle.ORANGE) }
    val feel = rememberFeel()
    val cur = "₱"

    BackHandler(enabled = step > 0) { feel.close(); step-- }

    fun finish() {
        val bal = have.toAmount()
        val f = full.toAmount().takeIf { it > 0 } ?: suggestFull(bal, incomes)
        Repo.update { d ->
            d.copy(
                schema = 2,
                profile = Profile(kind, name.trim(), incomes.filter { it.amount > 0 && it.label.isNotBlank() }),
                jar = Jar(balance = bal, full = f, lid = lid),
                settings = d.settings.copy(onboarded = true),
            )
        }
    }

    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
            // Progress + back
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp).height(44.dp), verticalAlignment = Alignment.CenterVertically) {
                AnimatedVisibility(step > 0, enter = fadeIn(), exit = fadeOut()) {
                    RoundIcon(Icons.AutoMirrored.Outlined.ArrowBack, "Back", ink = false) { feel.close(); step-- }
                }
                Spacer(Modifier.weight(1f))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    repeat(3) { i ->
                        val w by animateDpAsState(if (i == step) 22.dp else 8.dp, spring(dampingRatio = 0.7f, stiffness = 400f), label = "dot")
                        Box(Modifier.size(w, 8.dp).clip(CircleShape)
                            .background(if (i <= step) MaterialTheme.colorScheme.primary else extra.hairline))
                    }
                }
                Spacer(Modifier.weight(1f))
                Spacer(Modifier.width(44.dp))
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
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 24.dp)) {
                    when (s) {
                        0 -> Intro()
                        1 -> {
                            Text("About you", style = MaterialTheme.typography.displaySmall)
                            Text("Bitz uses this to suggest how much to save and pay each week. Only you see it.",
                                style = MaterialTheme.typography.bodyMedium, color = extra.muted, modifier = Modifier.padding(top = 6.dp, bottom = 14.dp))
                            ProfileEditor(kind, { k ->
                                kind = k
                                // Swap the untouched starter income to match.
                                if (incomes.size == 1 && incomes[0].amount == 0.0) incomes[0] = Income(label = k.incomeLabel, amount = 0.0, freq = defaultFreq(k))
                            }, name, { name = it.take(24) }, incomes, cur)
                        }
                        else -> {
                            Text("Your jar", style = MaterialTheme.typography.displaySmall)
                            Text("Put in what you actually have right now: cash, e-wallet, bank, all together. Then pick how much makes the jar full.",
                                style = MaterialTheme.typography.bodyMedium, color = extra.muted, modifier = Modifier.padding(top = 6.dp, bottom = 14.dp))
                            val bal = have.toAmount()
                            val suggested = suggestFull(bal, incomes)
                            val f = full.toAmount().takeIf { it > 0 } ?: suggested
                            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                CoinJar("welcome-jar", (bal / f).toFloat(), lid, rememberCoinFaces(Repo.data.value.settings),
                                    Modifier.size(170.dp, 214.dp), coinsAcross = 6f, description = "Your jar preview")
                            }
                            Spacer(Modifier.height(14.dp))
                            Field(have, { have = it }, "How much do you have now?", number = true, prefix = cur)
                            Spacer(Modifier.height(10.dp))
                            Field(full, { full = it }, "Full at", number = true, prefix = cur,
                                supporting = if (full.isBlank()) "Leave empty for ${money(suggested, cur, false)}" else "${(bal / f * 100).toInt()}% full")
                            FieldLabel("Quick picks")
                            ChoiceRow(listOf(suggested, 5000.0, 10000.0, 20000.0, 50000.0).distinct(), full.toAmount().takeIf { it > 0 },
                                { money(it, cur, false) }) { full = it.plain() }
                            FieldLabel("Lid")
                            ChoiceRow(LidStyle.values().toList(), lid, { it.label }) { lid = it }
                        }
                    }
                }
            }
            Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 16.dp)) {
                when (step) {
                    0 -> PrimaryButton("Let's set it up", Modifier.fillMaxWidth()) { feel.select(); step = 1 }
                    1 -> PrimaryButton("Next", Modifier.fillMaxWidth()) { feel.select(); step = 2 }
                    else -> PrimaryButton("Start filling", Modifier.fillMaxWidth()) { feel.success(); finish() }
                }
                Text(
                    if (step == 1) "You can skip income and add it later in the Plan tab." else "Everything stays on your phone. No sign-up, no ads.",
                    style = MaterialTheme.typography.bodySmall, color = extra.muted,
                    modifier = Modifier.padding(top = 10.dp).align(Alignment.CenterHorizontally),
                )
            }
        }
    }
}

@Composable
private fun ColumnScope.Intro() {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Image(painterResource(R.drawable.bitz_coin), null, Modifier.size(52.dp))
        Spacer(Modifier.width(12.dp))
        Text("Bitz", style = MaterialTheme.typography.displayMedium)
    }
    Text("Fill your jar, bit by bit.", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 8.dp))
    Box(Modifier.fillMaxWidth().padding(vertical = 18.dp), contentAlignment = Alignment.Center) {
        CoinJar("welcome-demo", 0.45f, LidStyle.ORANGE, rememberCoinFaces(Repo.data.value.settings),
            Modifier.size(180.dp, 226.dp), coinsAcross = 6f, description = "A coin jar. Tilt your phone to move the coins.")
    }
    Text("Tilt your phone. Tap the jar.", style = MaterialTheme.typography.bodySmall, color = extra.muted,
        modifier = Modifier.align(Alignment.CenterHorizontally).padding(bottom = 14.dp))
    Point(Icons.Outlined.Savings, "One jar for the money you have", "Add funds and take some out. Coins drop in and fly out as you do.")
    Point(Icons.Outlined.CalendarMonth, "A plan for every week", "Bitz splits your goals, loans and bills into what to set aside each week.")
    Point(Icons.Outlined.Lock, "Private by design", "No account, no bank login. Bitzy, your assistant, works right on your phone.")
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
    val monthly = incomes.sumOf { it.amount * it.freq.perWeek } * 52 / 12
    val base = max(monthly, balance * 1.5)
    val step = if (base < 10_000) 500.0 else 1000.0
    return max(1000.0, ceil(base / step) * step)
}
