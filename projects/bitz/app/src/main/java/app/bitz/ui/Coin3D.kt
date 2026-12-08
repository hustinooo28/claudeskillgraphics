package app.bitz.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import app.bitz.jar.CoinArt
import app.bitz.jar.CoinFace
import app.bitz.jar.CoinSprites
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlin.math.sin

/**
 * One coin, drawn as a 3D disc (face, metal rim with thickness, shine).
 *
 * @param flipDeg rotation about [axisDeg]: 0 = facing you, 90 = edge-on, 180 = back.
 * @param axisDeg the axis it flips about: 0 = horizontal (a coin toss), 90 = vertical (a spin).
 * @param back the other side; null shows the same design.
 */
@Composable
fun Coin3D(
    face: CoinFace,
    modifier: Modifier = Modifier,
    flipDeg: Float = 0f,
    axisDeg: Float = 0f,
    spinDeg: Float = 0f,
    back: CoinFace? = null,
    lightDeg: Float = -30f,
    thickness: Float = 0.2f,
) {
    val paint = remember { android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG or android.graphics.Paint.FILTER_BITMAP_FLAG) }
    // Plain holder (not state): sprites are rebuilt only when the size or the faces change.
    val cache = remember(face.key, back?.key) { arrayOfNulls<Triple<Int, CoinSprites, CoinSprites?>>(1) }
    Canvas(modifier) {
        // Leave room for the rim band at any angle.
        val r = min(size.width, size.height) / 2f / (1f + thickness * 0.6f)
        val px = r.roundToInt().coerceAtLeast(4)
        val c = cache[0]?.takeIf { it.first == px } ?: Triple(px, CoinArt.sprites(face, px), back?.let { CoinArt.sprites(it, px) }).also { cache[0] = it }
        val a = Math.toRadians(flipDeg.toDouble())
        val squash = cos(a).toFloat()
        val rim = sign(sin(a) * cos(a)).toFloat().let { if (it == 0f) 1f else it }
        drawIntoCanvas {
            CoinArt.draw3D(it.nativeCanvas, c.second, size.width / 2f, size.height / 2f, r, axisDeg, squash, spinDeg - axisDeg, lightDeg, paint,
                rimSign = rim, thickness = thickness, back = c.third)
        }
    }
}

/** A coin turning slowly on its vertical axis, catching the light. */
@Composable
fun SpinningCoin(face: CoinFace, modifier: Modifier = Modifier, periodMs: Int = 2600) {
    val t = rememberInfiniteTransition(label = "spin")
    val deg by t.animateFloat(0f, 360f, infiniteRepeatable(tween(periodMs, easing = LinearEasing)), label = "deg")
    val shown = if (Motion.entrance) deg else 32f
    Coin3D(face, modifier, flipDeg = shown, axisDeg = 90f, lightDeg = -30f + 25f * sin(Math.toRadians(shown.toDouble())).toFloat())
}
