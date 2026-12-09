package app.bitz.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.bitz.R
import app.bitz.data.Repo
import app.bitz.jar.CoinFace
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.sin
import kotlin.random.Random

/**
 * The loading screen: a coin toss. Heads (the Bitz coin) or tails (the peso side), completely random,
 * with a little message for the day. Tap anywhere to skip.
 */
@Composable
fun LaunchFlip(onDone: () -> Unit) {
    val isHeads = remember { Random.nextBoolean() }
    // Whole half-turns; an even count lands heads up.
    val halfTurns = remember { val base = 8 + Random.nextInt(3) * 2; if (isHeads) base else base + 1 }
    val live = Motion.entrance
    val spin = remember { Animatable(if (live) 0f else halfTurns * 180f) }
    val toss = remember { Animatable(0f) }
    val msg = remember { Animatable(if (live) 0f else 1f) }
    val out = remember { Animatable(1f) }
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    var finished by remember { mutableStateOf(false) }
    val s = Repo.data.value.settings

    fun finish() {
        if (finished) return
        finished = true
        scope.launch {
            out.animateTo(0f, tween(260, easing = FastOutLinearInEasing))
            onDone()
        }
    }

    LaunchedEffect(Unit) {
        if (!live) { delay(900); finish(); return@LaunchedEffect }
        if (s.sounds || s.haptics) Feel.play(view, Feel.Kind.FLIP)
        launch {
            // Up and back down in one arc.
            toss.animateTo(1f, tween(1250, easing = LinearEasing))
        }
        spin.animateTo(halfTurns * 180f, tween(1250, easing = CubicBezierEasing(0.2f, 0.6f, 0.35f, 1f)))
        // Landing: a tiny settle wobble.
        Feel.play(view, Feel.Kind.COIN)
        msg.animateTo(1f, spring(dampingRatio = 0.75f, stiffness = 300f))
        delay(1250)
        finish()
    }

    val coinSize = 132.dp
    val heads = remember { CoinFace.Design("bitz") }
    val tails = remember { CoinFace.Design("gold", "₱") }
    val bg = MaterialTheme.colorScheme.background
    val text = if (isHeads) "Treat yourself a bitzy today" else "A bitz for this day"

    Box(
        Modifier.fillMaxSize().graphicsLayer { alpha = out.value }.background(bg)
            .clickableNoRipple { finish() }
            .semantics { contentDescription = "Loading. Coin toss." },
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            // Arc: height follows a parabola over the toss.
            val t = toss.value
            val lift = 4f * t * (1f - t)
            // A real disc: heads is the Bitz coin, tails the peso. Rim and thickness show as it turns.
            Coin3D(
                heads, Modifier.size(coinSize).graphicsLayer {
                    translationY = -lift * 220.dp.toPx()
                    scaleX = 1f - 0.08f * lift; scaleY = 1f - 0.08f * lift
                },
                flipDeg = spin.value, axisDeg = 0f, back = tails, thickness = 0.22f,
                lightDeg = -30f + 40f * lift,
            )
            // Shadow on the "table": shrinks and fades while the coin is up.
            Canvas(Modifier.size(coinSize, 18.dp)) {
                val w = size.width * (0.7f - 0.35f * lift)
                drawOval(Color.Black.copy(alpha = 0.12f * (1f - 0.7f * lift)), Offset((size.width - w) / 2, 4f), Size(w, size.height - 8f))
            }
            Spacer(Modifier.height(26.dp))
            Column(
                Modifier.height(84.dp).graphicsLayer { alpha = msg.value; translationY = (1f - msg.value) * 18.dp.toPx() }
                    .semantics { liveRegion = LiveRegionMode.Polite },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(if (isHeads) "HEADS" else "TAILS", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                Text(text, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 32.dp, vertical = 6.dp))
            }
        }
    }
}
