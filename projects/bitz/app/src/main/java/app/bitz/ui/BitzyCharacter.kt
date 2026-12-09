package app.bitz.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import app.bitz.assistant.Bitzy.Mood
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

private val Ink = Color(0xFF3A2010)
private val Blush = Color(0xFFFF8A80)
private val CoinLight = Color(0xFFFFC46B)
private val CoinMid = Color(0xFFFF8A1F)
private val CoinDark = Color(0xFFE5560B)

/**
 * Bitzy, the coin. Bobs while idle, blinks, glances around, looks up while thinking, bounces when
 * happy, jumps and sparkles to celebrate, frets when money is tight, tilts its head when it didn't
 * understand. Tap it and it hops. With reduced motion it holds still and only the face changes.
 */
@Composable
fun BitzyCharacter(mood: Mood, size: Dp, modifier: Modifier = Modifier, still: Boolean = false, onTap: (() -> Unit)? = null) {
    val scope = rememberCoroutineScope()
    val live = Motion.entrance && !still
    val t = rememberInfiniteTransition(label = "bitzy")
    val phase by t.animateFloat(0f, 1f, infiniteRepeatable(tween(2400, easing = LinearEasing)), label = "phase")
    val fast by t.animateFloat(0f, 1f, infiniteRepeatable(tween(900, easing = LinearEasing)), label = "fast")

    val blink = remember { Animatable(1f) }
    val hop = remember { Animatable(0f) }
    val spin = remember { Animatable(0f) }
    val look = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
    var tapped by remember { mutableStateOf(false) }
    val shown = if (tapped) Mood.HAPPY else mood

    if (live) {
        LaunchedEffect(Unit) {
            while (true) {
                delay(Random.nextLong(1800, 4600))
                blink.animateTo(0.08f, tween(70)); blink.animateTo(1f, tween(110))
                if (Random.nextInt(4) == 0) { delay(160); blink.animateTo(0.08f, tween(60)); blink.animateTo(1f, tween(100)) }
            }
        }
        // Where the eyes go: up while thinking, down at the input while listening, wandering when idle.
        LaunchedEffect(mood) {
            when (mood) {
                Mood.THINKING -> look.animateTo(Offset(0.55f, -0.7f), tween(300))
                Mood.LISTENING -> look.animateTo(Offset(0f, 0.75f), tween(250))
                Mood.WORRIED -> look.animateTo(Offset(-0.3f, 0.35f), tween(300))
                else -> {
                    look.animateTo(Offset.Zero, tween(250))
                    while (mood == Mood.IDLE) {
                        delay(Random.nextLong(2500, 5500))
                        look.animateTo(Offset(Random.nextFloat() * 1.4f - 0.7f, Random.nextFloat() * 0.8f - 0.4f), tween(220))
                        delay(Random.nextLong(600, 1400))
                        look.animateTo(Offset.Zero, tween(260))
                    }
                }
            }
        }
        // Reactions when the mood changes.
        LaunchedEffect(mood) {
            when (mood) {
                Mood.HAPPY -> repeat(2) { hop.animateTo(1f, tween(160, easing = FastOutSlowInEasing)); hop.animateTo(0f, spring(0.45f, 600f)) }
                Mood.CELEBRATE -> {
                    launch { spin.snapTo(0f); spin.animateTo(360f, tween(700, easing = FastOutSlowInEasing)); spin.snapTo(0f) }
                    hop.animateTo(1.8f, tween(260, easing = FastOutSlowInEasing)); hop.animateTo(0f, spring(0.4f, 500f))
                }
                Mood.CONFUSED -> { spin.animateTo(-14f, tween(260)) }
                else -> if (spin.value != 0f) spin.animateTo(0f, tween(250))
            }
        }
    }

    val desc = when (shown) {
        Mood.THINKING -> "Bitzy is thinking"; Mood.HAPPY -> "Bitzy is happy"; Mood.CELEBRATE -> "Bitzy is celebrating"
        Mood.WORRIED -> "Bitzy looks worried"; Mood.CONFUSED -> "Bitzy is puzzled"; Mood.LISTENING -> "Bitzy is listening"
        Mood.IDLE -> "Bitzy"
    }
    val tap = onTap?.let {
        Modifier.clickable(remember { MutableInteractionSource() }, indication = null) {
            it()
            if (live) scope.launch {
                tapped = true
                hop.animateTo(1.2f, tween(150)); hop.animateTo(0f, spring(0.4f, 700f))
                delay(700); tapped = false
            }
        }
    } ?: Modifier

    Canvas(modifier.size(size).then(tap).semantics { contentDescription = desc }) {
        val s = this.size.minDimension
        // Still (an avatar in a list): fills its circle, no shadow, no motion.
        val r = s * (if (still) 0.48f else 0.36f)
        val p = if (live) phase else 0f
        val bounceAmp = when (shown) { Mood.HAPPY, Mood.CELEBRATE -> 0.06f; Mood.WORRIED -> 0.015f; else -> 0.03f }
        val bob = sin(p * 2 * PI).toFloat() * s * bounceAmp - hop.value * s * 0.12f
        // Worried: a small nervous sway. Thinking: a slow head tilt.
        val sway = when (shown) {
            Mood.WORRIED -> sin(fast * 2 * PI).toFloat() * 3f
            Mood.THINKING -> 6f + sin(p * 2 * PI).toFloat() * 2f
            else -> 0f
        } * (if (live) 1f else 0f)
        val squash = 1f + (if (live) sin(p * 4 * PI).toFloat() * 0.015f else 0f)
        val c = Offset(s / 2, s * 0.5f + bob)

        // Shadow: smaller when Bitzy is up in the air.
        val lift = ((-bob) / (s * 0.2f)).coerceIn(0f, 1f)
        if (!still) drawOval(Color.Black.copy(alpha = 0.12f * (1 - lift * 0.6f)),
            topLeft = Offset(s / 2 - r * (0.75f - lift * 0.25f), s * 0.9f), size = Size(r * (1.5f - lift * 0.5f), s * 0.06f))

        withTransform({
            rotate(spin.value + sway, c)
            scale(1f / squash, squash, c)
        }) {
            // The coin body with a rim.
            drawCircle(Brush.linearGradient(listOf(CoinLight, CoinMid, CoinDark), Offset(c.x - r, c.y - r), Offset(c.x + r, c.y + r)), r, c)
            drawCircle(Color.White.copy(alpha = 0.35f), r * 0.86f, c, style = Stroke(r * 0.06f))
            drawArc(Color.White.copy(alpha = 0.5f), 200f, 60f, false, Offset(c.x - r * 0.72f, c.y - r * 0.72f), Size(r * 1.44f, r * 1.44f),
                style = Stroke(r * 0.07f, cap = StrokeCap.Round))
            face(shown, c, r, blink.value, look.value)
        }

        if (shown == Mood.CELEBRATE && live) sparkles(c, r, fast)
        if (shown == Mood.THINKING && live) thinkingDots(c, r, p)
    }
}

private fun DrawScope.face(mood: Mood, c: Offset, r: Float, blink: Float, look: Offset) {
    val eyeY = c.y - r * 0.08f
    val dx = r * 0.32f
    val stroke = Stroke(r * 0.09f, cap = StrokeCap.Round)
    val happyEyes = mood == Mood.HAPPY || mood == Mood.CELEBRATE

    // Eyes.
    for (side in listOf(-1f, 1f)) {
        val e = Offset(c.x + side * dx, eyeY)
        if (happyEyes) {
            // ^ ^
            val path = Path().apply {
                moveTo(e.x - r * 0.12f, e.y + r * 0.05f); lineTo(e.x, e.y - r * 0.08f); lineTo(e.x + r * 0.12f, e.y + r * 0.05f)
            }
            drawPath(path, Ink, style = stroke)
        } else {
            val h = r * 0.26f * blink
            val w = r * 0.17f
            val o = Offset(look.x * r * 0.05f, look.y * r * 0.05f)
            drawOval(Ink, topLeft = Offset(e.x - w / 2 + o.x, e.y - h / 2 + o.y), size = Size(w, h))
            if (blink > 0.5f) drawCircle(Color.White, w * 0.22f, Offset(e.x - w * 0.15f + o.x, e.y - h * 0.22f + o.y))
        }
    }

    // Brows: worried slants in, puzzled raises one.
    when (mood) {
        Mood.WORRIED -> for (side in listOf(-1f, 1f)) {
            val x = c.x + side * dx
            // Inner ends raised: worried, not cross.
            drawLine(Ink, Offset(x - side * r * 0.12f, eyeY - r * 0.36f), Offset(x + side * r * 0.12f, eyeY - r * 0.27f), r * 0.06f, StrokeCap.Round)
        }
        Mood.CONFUSED -> drawLine(Ink, Offset(c.x + dx - r * 0.12f, eyeY - r * 0.38f), Offset(c.x + dx + r * 0.12f, eyeY - r * 0.3f), r * 0.06f, StrokeCap.Round)
        else -> {}
    }

    // Cheeks.
    if (happyEyes || mood == Mood.IDLE)
        for (side in listOf(-1f, 1f)) drawCircle(Blush.copy(alpha = if (happyEyes) 0.55f else 0.3f), r * 0.1f, Offset(c.x + side * r * 0.52f, c.y + r * 0.14f))

    // Mouth.
    val my = c.y + r * 0.26f
    when (mood) {
        Mood.HAPPY, Mood.CELEBRATE -> {
            val path = Path().apply {
                moveTo(c.x - r * 0.22f, my - r * 0.04f)
                quadraticBezierTo(c.x, my + r * 0.34f, c.x + r * 0.22f, my - r * 0.04f)
                close()
            }
            drawPath(path, Ink)
            drawCircle(Blush, r * 0.07f, Offset(c.x, my + r * 0.1f))
        }
        Mood.WORRIED -> drawPath(Path().apply {
            moveTo(c.x - r * 0.16f, my + r * 0.06f); quadraticBezierTo(c.x, my - r * 0.08f, c.x + r * 0.16f, my + r * 0.06f)
        }, Ink, style = stroke)
        Mood.THINKING -> drawCircle(Ink, r * 0.07f, Offset(c.x + r * 0.1f, my + r * 0.02f))
        Mood.CONFUSED -> drawPath(Path().apply {
            moveTo(c.x - r * 0.16f, my + r * 0.04f); cubicTo(c.x - r * 0.05f, my - r * 0.06f, c.x + r * 0.05f, my + r * 0.12f, c.x + r * 0.16f, my)
        }, Ink, style = stroke)
        Mood.LISTENING -> drawOval(Ink, topLeft = Offset(c.x - r * 0.08f, my - r * 0.02f), size = Size(r * 0.16f, r * 0.12f))
        Mood.IDLE -> drawPath(Path().apply {
            moveTo(c.x - r * 0.16f, my); quadraticBezierTo(c.x, my + r * 0.16f, c.x + r * 0.16f, my)
        }, Ink, style = stroke)
    }
}

private fun DrawScope.sparkles(c: Offset, r: Float, f: Float) {
    for (i in 0 until 6) {
        val a = (f + i / 6f) * 2 * PI
        val d = r * (1.15f + 0.12f * sin(a * 3).toFloat())
        val p = Offset(c.x + cos(a).toFloat() * d, c.y + sin(a).toFloat() * d)
        val k = r * (0.07f + 0.04f * ((i % 3) / 2f))
        rotate(45f, p) { drawRect(if (i % 2 == 0) CoinLight else Color.White, Offset(p.x - k / 2, p.y - k / 2), Size(k, k)) }
    }
}

private fun DrawScope.thinkingDots(c: Offset, r: Float, p: Float) {
    for (i in 0 until 3) {
        val k = ((p * 3 + i / 3f) % 1f)
        val base = Offset(c.x + r * (0.8f + i * 0.22f), c.y - r * (0.85f + i * 0.25f))
        drawCircle(Color(0xFFB0A090).copy(alpha = 0.35f + 0.65f * sin(k * PI).toFloat()), r * (0.06f + i * 0.025f), base)
    }
}
