package app.bitz.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp

/**
 * A one-time walkthrough of Home: the screen dims and one thing at a time is lit up with a line on
 * what it's for. Tap anywhere for the next one; Skip ends it. Things mark themselves with
 * [coachTarget]; a tip whose target isn't on screen is left out.
 */
object Coach {
    val targets = mutableStateMapOf<String, Rect>()
}

fun Modifier.coachTarget(key: String): Modifier = onGloballyPositioned { Coach.targets[key] = it.boundsInRoot() }

data class Tip(val key: String, val title: String, val body: String)

val homeTips = listOf(
    Tip("money", "Your money at a glance", "What's in your jar. Tap the card to see what you can still spend after what's due. Tap Expense each time you buy something."),
    Tip("streak", "Your streak", "It keeps itself once you do today's goal (Bitz sets it). Loan payments don't affect it. The flame grows the longer you go. Tap it to see every day and its receipt."),
    Tip("add", "Add anything", "Tap Add to record an expense or money in, or to add a goal, a loan or a bill."),
    Tip("tabs", "Find your way", "Analytics shows where your money went. Goals has your savings. Loans has your debts and bills."),
    Tip("bitzy", "Ask Bitzy", "Ask in your own words, like \"how much can I spend today?\" It all stays on your phone."),
)

@Composable
fun CoachMarks(tips: List<Tip>, onDone: () -> Unit) {
    val shown = tips.filter { Coach.targets[it.key]?.let { r -> r.width > 0 && r.height > 0 } == true }
    if (shown.isEmpty()) { LaunchedEffect(Unit) { onDone() }; return }
    var i by remember { mutableIntStateOf(0) }
    val feel = rememberFeel()
    val tip = shown[i.coerceAtMost(shown.lastIndex)]
    val r = Coach.targets[tip.key] ?: return
    val d = LocalDensity.current
    val pad = with(d) { 8.dp.toPx() }
    BoxWithConstraints(
        Modifier.fillMaxSize().clickableNoRipple {
            feel.select()
            if (i < shown.lastIndex) i++ else onDone()
        },
    ) {
        val hPx = with(d) { maxHeight.toPx() }
        // The dimmed screen with a hole where the thing being explained is.
        Canvas(Modifier.fillMaxSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) {
            drawRect(Color.Black.copy(alpha = 0.72f))
            drawRoundRect(
                Color.Black, topLeft = Offset(r.left - pad, r.top - pad), size = Size(r.width + 2 * pad, r.height + 2 * pad),
                cornerRadius = CornerRadius(28.dp.toPx()), blendMode = BlendMode.Clear,
            )
        }
        // The note goes on whichever side of the target has more room.
        val below = r.center.y < hPx / 2
        val gap = with(d) { 20.dp.toPx() }
        AnimatedContent(tip, transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(120)) }, label = "tip") { t ->
            Box(Modifier.fillMaxSize()) {
                Column(
                    Modifier.padding(horizontal = 24.dp).fillMaxWidth()
                        .then(
                            if (below) Modifier.offset { IntOffset(0, (r.bottom + pad + gap).toInt()) }
                            else Modifier.align(Alignment.BottomStart).offset { IntOffset(0, -(hPx - r.top + pad + gap).toInt()) }
                        )
                        .clip(RoundedCornerShape(24.dp)).background(MaterialTheme.colorScheme.surface).padding(18.dp)
                        .semantics { liveRegion = LiveRegionMode.Polite },
                ) {
                    Text("${shown.indexOf(t) + 1} of ${shown.size}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    Text(t.title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 4.dp))
                    Text(t.body, style = MaterialTheme.typography.bodyMedium, color = extra.muted, modifier = Modifier.padding(top = 4.dp))
                    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(if (shown.indexOf(t) < shown.lastIndex) "Tap anywhere to continue" else "Tap anywhere to start",
                            style = MaterialTheme.typography.bodySmall, color = extra.muted, modifier = Modifier.weight(1f))
                        if (shown.indexOf(t) < shown.lastIndex) TextButton(onClick = onDone) { Text("Skip") }
                    }
                }
            }
        }
    }
}
