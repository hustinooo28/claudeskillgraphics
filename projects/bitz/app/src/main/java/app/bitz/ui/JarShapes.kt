package app.bitz.ui

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import app.bitz.data.JarShape
import app.bitz.data.LidStyle
import app.bitz.jar.Bounds
import kotlin.math.max
import kotlin.math.min

/**
 * The proportions of one bottle design, as fractions of the box: cap, neck and body.
 * [rTop] is the shoulder radius as a fraction of the body's width; [rBot] the base radius as a fraction of the box width.
 */
class BottleSpec(
    val capW: Float, val capH: Float, val capT: Float, val neckW: Float,
    val inset: Float, val bodyT: Float, val rTop: Float, val rBot: Float,
    val tint: Color, val edge: Color,
    /** Moulded rings round the body (a water bottle's grip). */
    val ridges: Int = 0,
    /** A thick glass base, like a liquor bottle. */
    val base: Float = 0.02f,
    /** A wide rolled lip at the mouth (milk bottle). */
    val lip: Boolean = false,
    /** A glass piggy bank: a round body on four legs, ears, a snout and a tail; coins go in through the slot on top. */
    val piggy: Boolean = false,
)

fun bottleSpec(s: JarShape): BottleSpec? = when (s) {
    JarShape.JAR -> null
    // Round-shouldered soda bottle, sea-green glass.
    JarShape.BOTTLE -> BottleSpec(0.34f, 0.08f, 0.065f, 0.28f, 0.07f, 0.25f, 0.42f, 0.10f, Color(0xFFCFEFE4), Color(0xFF6E9A8A))
    // Wide-mouthed milk bottle, frosted white glass.
    JarShape.MILK -> BottleSpec(0.5f, 0.07f, 0.075f, 0.44f, 0.11f, 0.26f, 0.46f, 0.16f, Color(0xFFF3F5FA), Color(0xFF9AA3B5), lip = true)
    // Round potion flask with a long, thin neck, lilac glass.
    JarShape.FLASK -> BottleSpec(0.22f, 0.09f, 0.05f, 0.17f, 0.04f, 0.3f, 0.5f, 0.44f, Color(0xFFEADFF8), Color(0xFF9283B0))
    // Tall, slim water bottle with grip rings, pale blue.
    JarShape.TALL -> BottleSpec(0.3f, 0.07f, 0.05f, 0.24f, 0.15f, 0.27f, 0.32f, 0.07f, Color(0xFFD7EBFB), Color(0xFF7D9DBA), ridges = 4)
    // Square bottle with flat shoulders and a thick base, warm amber tint.
    JarShape.SQUARE -> BottleSpec(0.4f, 0.085f, 0.07f, 0.3f, 0.06f, 0.22f, 0.11f, 0.05f, Color(0xFFF8EAD0), Color(0xFFAD8D5A), base = 0.05f)
    // Glass piggy bank, rose-pink glass, with a stopper over the coin slot.
    JarShape.PIGGY -> BottleSpec(0.24f, 0.045f, 0.245f, 0.2f, 0.1f, 0.3f, 0.4f, 0.34f, Color(0xFFFBDDE6), Color(0xFFC2849A), base = 0f, piggy = true)
}

/** A glass bottle with a neck and a screw cap, laid out for a w × h box; coins drop in through the neck. */
class BottleGeom(val w: Float, val h: Float, val spec: BottleSpec) {
    val capW = w * spec.capW
    val capH = h * spec.capH
    val capL = (w - capW) / 2f
    val capT = h * spec.capT
    val neckW = w * spec.neckW
    val neckL = (w - neckW) / 2f
    val neckT = capT + capH * 0.8f
    val bodyL = w * spec.inset
    val bodyR = w - bodyL
    val bodyT = h * spec.bodyT
    /** Where it stands: the base of a bottle, or the piggy's feet. */
    val floor = h * 0.965f
    val bodyB = if (spec.piggy) h * 0.83f else floor
    val rTop = min((bodyR - bodyL) * spec.rTop, (bodyR - bodyL) / 2f)
    val rBot = min(w * spec.rBot, min((bodyR - bodyL) / 2f, bodyB - bodyT - rTop))
    val glass = max(3f, w * 0.02f)
    val base = h * spec.base

    val outline: Path = Path().apply {
        val body = Path().apply { addRoundRect(RoundRect(bodyL, bodyT, bodyR, bodyB, CornerRadius(rTop), CornerRadius(rTop), CornerRadius(rBot), CornerRadius(rBot))) }
        val neck = Path().apply { addRoundRect(RoundRect(neckL, neckT, neckL + neckW, bodyT + max(rTop * 0.6f, glass * 3f), CornerRadius(glass))) }
        op(body, neck, PathOperation.Union)
    }
    val interior = Bounds(
        left = bodyL + glass, top = bodyT + glass * 0.6f, right = bodyR - glass, bottom = bodyB - glass - base,
        rTop = max(0f, rTop - glass), rBottom = max(0f, min(rBot - glass, (bodyB - glass - base) - (bodyT + glass * 0.6f) - (rTop - glass))),
        neckLeft = neckL + glass, neckRight = neckL + neckW - glass,
        spawnY = capT - w * 0.05f,
    )
    val innerPath: Path = Path().apply {
        val b = interior
        addRoundRect(RoundRect(b.left, b.top, b.right, b.bottom, CornerRadius(b.rTop), CornerRadius(b.rTop), CornerRadius(b.rBottom), CornerRadius(b.rBottom)))
    }
}

internal fun DrawScope.drawBottleBack(g: BottleGeom, dark: Boolean) {
    val tint = g.spec.tint
    drawOval(
        Brush.radialGradient(listOf(Color.Black.copy(alpha = if (dark) 0.35f else 0.13f), Color.Transparent), center = Offset(g.w / 2f, g.bodyB), radius = g.w * 0.46f),
        topLeft = Offset(g.w * 0.08f, g.floor - g.h * 0.02f), size = Size(g.w * 0.84f, g.h * 0.045f),
    )
    if (g.spec.piggy) drawPiggyBack(g, dark)
    drawPath(g.outline, Brush.verticalGradient(
        if (dark) listOf(tint.copy(alpha = 0.06f), tint.copy(alpha = 0.14f))
        else listOf(Color.White.copy(alpha = 0.55f), tint.copy(alpha = 0.85f)),
        startY = g.neckT, endY = g.bodyB,
    ))
    drawPath(g.innerPath, (if (dark) Color.White else g.spec.edge).copy(alpha = if (dark) 0.12f else 0.25f), style = Stroke(1.2f * density))
}

internal fun DrawScope.drawBottleFront(g: BottleGeom, dark: Boolean, tiltX: Float) {
    val s = g.spec
    val edge = if (dark) s.tint.copy(alpha = 0.5f) else s.edge.copy(alpha = 0.6f)
    drawPath(g.outline, edge, style = Stroke(g.glass * 0.55f))
    drawPath(g.innerPath, Color.White.copy(alpha = if (dark) 0.16f else 0.7f), style = Stroke(1.2f * density))
    if (s.piggy) { drawPiggyFront(g, dark, edge, tiltX); return }
    // Thick glass base.
    if (g.base > g.h * 0.03f) drawRoundRect(
        Brush.verticalGradient(listOf(Color.White.copy(alpha = if (dark) 0.1f else 0.5f), s.tint.copy(alpha = if (dark) 0.25f else 0.9f)), startY = g.bodyB - g.base - g.glass, endY = g.bodyB),
        topLeft = Offset(g.bodyL + g.glass, g.bodyB - g.base - g.glass), size = Size(g.bodyR - g.bodyL - g.glass * 2f, g.base),
        cornerRadius = CornerRadius(g.rBot * 0.5f),
    )
    // Grip rings.
    if (s.ridges > 0) {
        val top = g.bodyT + (g.bodyB - g.bodyT) * 0.34f; val gap = (g.bodyB - g.bodyT) * 0.11f
        for (k in 0 until s.ridges) {
            val y = top + gap * k
            drawLine(edge.copy(alpha = 0.35f), Offset(g.bodyL + g.glass, y), Offset(g.bodyR - g.glass, y), strokeWidth = g.glass * 0.7f)
            drawLine(Color.White.copy(alpha = if (dark) 0.15f else 0.6f), Offset(g.bodyL + g.glass, y + g.glass * 0.7f), Offset(g.bodyR - g.glass, y + g.glass * 0.7f), strokeWidth = g.glass * 0.5f)
        }
    }
    // Ring at the mouth: a wide rolled lip on a milk bottle, a thin one otherwise.
    val lipH = if (s.lip) g.glass * 2.4f else g.glass * 1.2f
    drawRoundRect(edge.copy(alpha = if (s.lip) 0.6f else 0.45f), topLeft = Offset(g.neckL - g.glass * (if (s.lip) 0.9f else 0.4f), g.neckT + g.capH * 0.25f),
        size = Size(g.neckW + g.glass * (if (s.lip) 1.8f else 0.8f), lipH), cornerRadius = CornerRadius(lipH / 2f))
    val shift = -tiltX * g.w * 0.02f
    val bodyH = g.bodyB - g.bodyT
    val streak = Brush.verticalGradient(
        listOf(Color.White.copy(alpha = 0f), Color.White.copy(alpha = if (dark) 0.28f else 0.75f), Color.White.copy(alpha = if (dark) 0.16f else 0.45f), Color.White.copy(alpha = 0f)),
        startY = g.bodyT + g.rTop * 0.5f, endY = g.bodyB - g.rBot,
    )
    val streakTop = g.bodyT + max(g.rTop * 0.55f, bodyH * 0.08f)
    val streakLen = (g.bodyB - g.rBot * 0.6f - streakTop) * 0.85f
    drawRoundRect(streak, topLeft = Offset(g.bodyL + max(g.w * 0.07f, g.rBot * 0.5f) + shift, streakTop), size = Size(g.w * 0.045f, streakLen), cornerRadius = CornerRadius(g.w * 0.03f))
    drawRoundRect(streak, alpha = 0.6f, topLeft = Offset(g.bodyR - max(g.w * 0.1f, g.rBot * 0.6f) + shift * 0.6f, streakTop + bodyH * 0.06f), size = Size(g.w * 0.02f, streakLen * 0.55f), cornerRadius = CornerRadius(g.w * 0.02f))
    // A glint down the neck and round the shoulder.
    drawRoundRect(Color.White.copy(alpha = if (dark) 0.25f else 0.7f), topLeft = Offset(g.neckL + g.glass * 1.4f + shift * 0.4f, g.neckT + g.capH * 0.6f),
        size = Size(g.glass * 0.8f, (g.bodyT - g.neckT) * 0.7f), cornerRadius = CornerRadius(g.glass))
    val inset = g.glass * 1.6f
    if (g.rTop > inset * 3f) drawArc(Color.White.copy(alpha = if (dark) 0.28f else 0.75f), startAngle = 200f, sweepAngle = 45f, useCenter = false,
        topLeft = Offset(g.bodyL + inset + shift, g.bodyT + inset), size = Size((g.rTop - inset) * 2f, (g.rTop - inset) * 2f),
        style = Stroke(g.glass * 0.6f, cap = StrokeCap.Round))
}

/** The screw cap, in the lid colours; it lifts and tips open when a coin drops in. */
internal fun DrawScope.drawBottleCap(g: BottleGeom, style: LidStyle, open: Float) {
    val c = lidColors(style)
    val lift = open * g.capH * 1.4f
    withTransform({ translate(0f, -lift); rotate(-open * 14f, pivot = Offset(g.capL + g.capW, g.capT + g.capH)) }) {
        drawRoundRect(Brush.horizontalGradient(c.band, startX = g.capL, endX = g.capL + g.capW), topLeft = Offset(g.capL, g.capT + g.capH * 0.22f),
            size = Size(g.capW, g.capH * 0.78f), cornerRadius = CornerRadius(g.capH * 0.18f))
        val n = max(6, (g.capW / (g.w * 0.03f)).toInt())
        for (k in 1 until n) {
            val x = g.capL + g.capW * k / n
            drawLine(c.ridge, Offset(x, g.capT + g.capH * 0.34f), Offset(x, g.capT + g.capH * 0.9f), strokeWidth = max(1f, g.w * 0.004f))
        }
        drawRoundRect(Brush.horizontalGradient(c.top, startX = g.capL, endX = g.capL + g.capW), topLeft = Offset(g.capL + g.capW * 0.02f, g.capT),
            size = Size(g.capW * 0.96f, g.capH * 0.36f), cornerRadius = CornerRadius(g.capH * 0.2f))
        drawRoundRect(Color.White.copy(alpha = 0.3f), topLeft = Offset(g.capL + g.capW * 0.12f, g.capT + g.capH * 0.06f),
            size = Size(g.capW * 0.4f, g.capH * 0.07f), cornerRadius = CornerRadius(g.capH * 0.04f))
    }
}

/** Behind the piggy's body: four stubby legs and two ears, in the same glass. */
private fun DrawScope.drawPiggyBack(g: BottleGeom, dark: Boolean) {
    val s = g.spec
    val fill = Brush.verticalGradient(
        if (dark) listOf(s.tint.copy(alpha = 0.1f), s.tint.copy(alpha = 0.2f)) else listOf(Color.White.copy(alpha = 0.6f), s.tint),
        startY = g.bodyB - g.h * 0.05f, endY = g.floor,
    )
    val edge = if (dark) s.tint.copy(alpha = 0.45f) else s.edge.copy(alpha = 0.55f)
    val legW = g.w * 0.11f
    val legTop = g.bodyB - g.h * 0.06f
    listOf(0.2f, 0.33f, 0.6f, 0.73f).forEachIndexed { i, fx ->
        val back = i == 1 || i == 3
        val x = g.w * fx - legW / 2f
        val bottom = if (back) g.floor - g.h * 0.012f else g.floor
        drawRoundRect(fill, alpha = if (back) 0.75f else 1f, topLeft = Offset(x, legTop), size = Size(legW, bottom - legTop), cornerRadius = CornerRadius(legW * 0.4f))
        drawRoundRect(edge, alpha = if (back) 0.6f else 1f, topLeft = Offset(x, legTop), size = Size(legW, bottom - legTop),
            cornerRadius = CornerRadius(legW * 0.4f), style = Stroke(g.glass * 0.45f))
    }
    // Ears: soft triangles leaning forward, near the head (right).
    listOf(0.58f to 0.8f, 0.71f to 1f).forEach { (fx, a) ->
        val cx = g.w * fx
        val ear = Path().apply {
            moveTo(cx - g.w * 0.07f, g.bodyT + g.h * 0.03f)
            quadraticTo(cx - g.w * 0.02f, g.bodyT - g.h * 0.08f, cx + g.w * 0.06f, g.bodyT - g.h * 0.075f)
            quadraticTo(cx + g.w * 0.05f, g.bodyT - g.h * 0.01f, cx + g.w * 0.06f, g.bodyT + g.h * 0.04f)
            close()
        }
        drawPath(ear, fill, alpha = a)
        drawPath(ear, edge, alpha = a, style = Stroke(g.glass * 0.45f))
    }
}

/** In front of the coins: the snout, an eye, a curly tail, and the glass shine. */
private fun DrawScope.drawPiggyFront(g: BottleGeom, dark: Boolean, edge: Color, tiltX: Float) {
    val s = g.spec
    val bodyH = g.bodyB - g.bodyT
    // Snout: a round disc on the right, with two nostrils.
    val sw = g.w * 0.13f; val sh = bodyH * 0.3f
    val sx = g.bodyR - sw * 0.55f; val sy = g.bodyT + bodyH * 0.42f
    drawOval(Brush.verticalGradient(listOf(Color.White.copy(alpha = if (dark) 0.15f else 0.75f), s.tint.copy(alpha = if (dark) 0.35f else 0.95f)), startY = sy, endY = sy + sh),
        topLeft = Offset(sx, sy), size = Size(sw, sh))
    drawOval(edge, topLeft = Offset(sx, sy), size = Size(sw, sh), style = Stroke(g.glass * 0.55f))
    val nostril = Size(sw * 0.2f, sh * 0.3f)
    drawOval(edge.copy(alpha = 0.8f), topLeft = Offset(sx + sw * 0.25f, sy + sh * 0.35f), size = nostril)
    drawOval(edge.copy(alpha = 0.8f), topLeft = Offset(sx + sw * 0.58f, sy + sh * 0.35f), size = nostril)
    // Eye, with a catch-light.
    val ex = g.bodyR - g.w * 0.17f; val ey = g.bodyT + bodyH * 0.28f; val er = g.w * 0.022f
    drawCircle(if (dark) Color.White.copy(alpha = 0.75f) else Color(0xFF5A3442), er, Offset(ex, ey))
    drawCircle(Color.White.copy(alpha = 0.9f), er * 0.35f, Offset(ex + er * 0.3f, ey - er * 0.3f))
    // Curly tail on the left.
    val ty = g.bodyT + bodyH * 0.38f
    val tail = Path().apply {
        moveTo(g.bodyL + g.glass, ty)
        cubicTo(g.bodyL - g.w * 0.05f, ty - g.h * 0.02f, g.bodyL - g.w * 0.08f, ty + g.h * 0.03f, g.bodyL - g.w * 0.045f, ty + g.h * 0.04f)
        cubicTo(g.bodyL - g.w * 0.015f, ty + g.h * 0.05f, g.bodyL - g.w * 0.02f, ty + g.h * 0.005f, g.bodyL - g.w * 0.05f, ty + g.h * 0.015f)
    }
    drawPath(tail, edge, style = Stroke(g.glass * 0.9f, cap = StrokeCap.Round))
    // Coin slot rim on top.
    drawRoundRect(edge.copy(alpha = 0.55f), topLeft = Offset(g.neckL - g.glass * 0.6f, g.bodyT - g.glass * 0.2f),
        size = Size(g.neckW + g.glass * 1.2f, g.glass * 1.3f), cornerRadius = CornerRadius(g.glass))
    // Shine: an arc across the back and a soft glint on the belly.
    val shift = -tiltX * g.w * 0.02f
    val inset = g.glass * 1.8f
    drawArc(Color.White.copy(alpha = if (dark) 0.3f else 0.8f), startAngle = 195f, sweepAngle = 60f, useCenter = false,
        topLeft = Offset(g.bodyL + inset + shift, g.bodyT + inset), size = Size((g.rTop - inset) * 2f, (g.rTop - inset) * 2f),
        style = Stroke(g.glass * 0.7f, cap = StrokeCap.Round))
    drawRoundRect(Color.White.copy(alpha = if (dark) 0.15f else 0.45f), topLeft = Offset(g.w * 0.36f + shift, g.bodyB - bodyH * 0.16f),
        size = Size(g.w * 0.22f, g.glass * 0.8f), cornerRadius = CornerRadius(g.glass))
}
