package app.bitz.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.bitz.LocalUi
import app.bitz.Route
import app.bitz.data.*
import app.bitz.jar.CoinArt
import app.bitz.jar.CoinFace

/** Streak, best, progress to the next coin, and a check-in for no-spend days. */
@Composable
fun StreakCard(data: AppData, modifier: Modifier = Modifier) {
    val feel = rememberFeel()
    val ui = LocalUi.current
    val cur = Streaks.current(data)
    val today = Streaks.doneToday(data)
    val next = Streaks.next(data)
    val symbol = data.settings.currency.trim().take(1).ifBlank { "₱" }
    HeroCard(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.LocalFireDepartment, null, tint = Color.White, modifier = Modifier.size(26.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("$cur-day streak", style = MaterialTheme.typography.headlineSmall, color = Color.White)
                }
                Text("Best: ${data.settings.bestStreak} day${if (data.settings.bestStreak == 1) "" else "s"}",
                    style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.85f), modifier = Modifier.padding(top = 2.dp))
            }
            if (next != null) SpinningCoin(CoinFace.Design(next.id, symbol), Modifier.size(64.dp))
        }
        if (next != null) {
            Spacer(Modifier.height(14.dp))
            val base = maxOf(cur, data.settings.bestStreak)
            Bar((base.toFloat() / next.days).coerceIn(0f, 1f), Color.White, height = 6.dp)
            Text("${next.days - base} more day${if (next.days - base == 1) "" else "s"} for the ${CoinArt.design(next.id).name.lowercase()}",
                style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.9f), modifier = Modifier.padding(top = 6.dp))
        } else Text("You've earned every coin. Keep the streak for bragging rights.", style = MaterialTheme.typography.bodySmall,
            color = Color.White.copy(alpha = 0.9f), modifier = Modifier.padding(top = 10.dp))
        Spacer(Modifier.height(14.dp))
        if (today) Text("Today counts ✓", style = MaterialTheme.typography.labelLarge, color = Color.White,
            modifier = Modifier.clip(CircleShape).background(Color.White.copy(alpha = 0.2f)).padding(horizontal = 12.dp, vertical = 7.dp))
        else HeroPill("Nothing spent today? Check in", solid = true) { Repo.checkIn(); feel.coin(); ui.toast("Checked in. Streak kept!") }
    }
}

/** Small streak pill for Home. */
@Composable
fun StreakPill(data: AppData, modifier: Modifier = Modifier) {
    val ui = LocalUi.current
    val cur = Streaks.current(data)
    val today = Streaks.doneToday(data)
    Row(
        modifier.clip(CircleShape).background(extra.tint).pressable(scaleTo = 0.95f) { ui.go(Route.Coins) }
            .padding(start = 10.dp, end = 14.dp, top = 7.dp, bottom = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.LocalFireDepartment, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(4.dp))
        Text(
            when {
                cur == 0 -> "Start a streak today"
                today -> "$cur-day streak"
                else -> "$cur-day streak · keep it today"
            },
            style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
        )
    }
}

/** "New coin unlocked!" with the coin spinning in. Shown once per unlock. */
@Composable
fun UnlockCelebration(data: AppData) {
    val id = data.settings.freshUnlocks.firstOrNull() ?: return
    val feel = rememberFeel()
    val reward = Streaks.rewards.firstOrNull { it.id == id }
    val symbol = data.settings.currency.trim().take(1).ifBlank { "₱" }
    val pop = remember(id) { Animatable(if (Motion.entrance) 0f else 1f) }
    LaunchedEffect(id) { feel.success(); pop.animateTo(1f, spring(dampingRatio = 0.6f, stiffness = 260f)) }
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f * pop.value.coerceIn(0f, 1f))).clickableNoRipple {},
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier.padding(28.dp).graphicsLayer { scaleX = 0.8f + 0.2f * pop.value; scaleY = 0.8f + 0.2f * pop.value; alpha = pop.value.coerceIn(0f, 1f) }
                .clip(RoundedCornerShape(32.dp)).background(MaterialTheme.colorScheme.background).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("NEW COIN UNLOCKED", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            SpinningCoin(CoinFace.Design(id, symbol), Modifier.padding(vertical = 18.dp).size(150.dp), periodMs = 2200)
            Text(CoinArt.design(id).name, style = MaterialTheme.typography.headlineMedium)
            Text((reward?.blurb ?: "") + ". It's in your jar now: watch for it.", style = MaterialTheme.typography.bodyMedium,
                color = extra.muted, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp))
            Spacer(Modifier.height(20.dp))
            PrimaryButton(if (data.settings.freshUnlocks.size > 1) "Next" else "Nice!", Modifier.fillMaxWidth()) {
                feel.coin()
                JarSims.get("main").kick(0.5f)
                Repo.update { d -> d.copy(settings = d.settings.copy(freshUnlocks = d.settings.freshUnlocks.drop(1))) }
            }
        }
    }
}
