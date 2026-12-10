package app.bitz.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

private class Piece(val angle: Float, val speed: Float, val spin: Float, val color: Color, val w: Float, val h: Float, val round: Boolean, val delay: Float)

private val confettiColors = listOf(
    Color(0xFFFF6A13), Color(0xFFFFA53A), Color(0xFFFFD166), Color(0xFFE2B634), Color(0xFFFFFFFF), Color(0xFFD9474B), Color(0xFF3D7BC8),
)

/**
 * A burst of confetti from the top of the screen that falls and fades, then calls [onDone]. Drawn
 * only: it never takes a tap. Shown once when today's streak goal is done.
 */
@Composable
fun Confetti(frozenAt: Float? = null, onDone: () -> Unit) {
    val pieces = remember {
        val r = Random(if (frozenAt != null) 7 else System.nanoTime().toInt())
        List(110) {
            Piece(
                angle = (PI / 2 + (r.nextFloat() - 0.5f) * PI * 0.9f).toFloat(), // mostly downward, fanned out
                speed = 0.55f + r.nextFloat() * 0.75f,
                spin = (r.nextFloat() - 0.5f) * 1440f,
                color = confettiColors[r.nextInt(confettiColors.size)],
                w = 7f + r.nextFloat() * 7f, h = 10f + r.nextFloat() * 10f,
                round = r.nextInt(4) == 0,
                delay = r.nextFloat() * 0.18f,
            )
        }
    }
    val t = remember { Animatable(0f) }
    LaunchedEffect(Unit) { if (frozenAt == null) { t.animateTo(1f, tween(2600, easing = LinearEasing)); onDone() } }
    Canvas(Modifier.fillMaxSize()) {
        val origin = Offset(size.width / 2f, -size.height * 0.04f)
        val reach = size.height * 0.75f
        val gravity = size.height * 1.1f
        val dp = density
        val time = frozenAt ?: t.value
        pieces.forEach { p ->
            val k = ((time - p.delay) / (1f - p.delay)).coerceIn(0f, 1f)
            if (k <= 0f) return@forEach
            // Thrown out fast, slowed by air, pulled down; a little side-to-side flutter.
            val drag = 1f - (1f - k) * (1f - k) * (1f - k)
            val x = origin.x + cos(p.angle) * p.speed * reach * drag * 1.1f + sin(k * 12f + p.spin) * 10f * dp
            val y = origin.y + sin(p.angle) * p.speed * reach * drag * 0.6f + gravity * k * k * 0.5f
            val alpha = if (k > 0.75f) (1f - k) / 0.25f else 1f
            val c = p.color.copy(alpha = alpha.coerceIn(0f, 1f))
            if (p.round) drawCircle(c, p.w * dp * 0.45f, Offset(x, y))
            else rotate(p.spin * k, Offset(x, y)) {
                val sx = p.w * dp * 0.6f * (0.35f + 0.65f * kotlin.math.abs(cos(k * 9f + p.spin)))
                drawRect(c, Offset(x - sx / 2, y - p.h * dp * 0.3f), Size(sx, p.h * dp * 0.6f))
            }
        }
    }
}
