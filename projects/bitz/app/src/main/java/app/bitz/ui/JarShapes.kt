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
    /** A clear glass piggy bank: a round body on short flared feet, rolled ears, a snout and a tail; coins go in through the slot on top. */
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
    // Glass piggy bank in clear glass: snout to the left, short flared feet, a coin slot on top and no lid.
    JarShape.PIGGY -> BottleSpec(0.24f, 0.045f, 0.255f, 0.2f, 0.12f, 0.3f, 0.42f, 0.36f, Color(0xFFE4EEF3), Color(0xFF7E95A3), base = 0f, piggy = true)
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
    val bodyB = if (spec.piggy) h * 0.905f else floor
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
    if (g.spec.piggy) return // a piggy bank has a coin slot, not a lid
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

/** The body's top edge at [x]: flat across the middle, following the rounded shoulders at the sides. */
private fun BottleGeom.topAt(x: Float): Float {
    val cl = bodyL + rTop; val cr = bodyR - rTop
    val dx = when { x < cl -> cl - x; x > cr -> x - cr; else -> 0f }
    return bodyT + rTop - kotlin.math.sqrt(max(0f, rTop * rTop - min(dx, rTop) * min(dx, rTop)))
}

private fun glassFill(g: BottleGeom, dark: Boolean, top: Float, bottom: Float) = Brush.verticalGradient(
    if (dark) listOf(g.spec.tint.copy(alpha = 0.1f), g.spec.tint.copy(alpha = 0.22f)) else listOf(Color.White.copy(alpha = 0.7f), g.spec.tint),
    startY = top, endY = bottom,
)

/** Behind the piggy's body: four short feet that flare at the floor, and the far ear. */
private fun DrawScope.drawPiggyBack(g: BottleGeom, dark: Boolean) {
    val edge = if (dark) g.spec.tint.copy(alpha = 0.45f) else g.spec.edge.copy(alpha = 0.6f)
    val legTop = g.bodyB - g.h * 0.06f
    val fill = glassFill(g, dark, legTop, g.floor)
    val legW = g.w * 0.13f
    // Far legs first (a little higher and fainter), then the near ones.
    listOf(0.36f to true, 0.8f to true, 0.27f to false, 0.71f to false).forEach { (fx, back) ->
        val cx = g.w * fx
        val bottom = if (back) g.floor - g.h * 0.012f else g.floor
        val top = legW * 0.5f; val waist = legW * 0.34f; val foot = legW * 0.72f
        val leg = Path().apply {
            moveTo(cx - top, legTop)
            cubicTo(cx - waist, legTop + (bottom - legTop) * 0.5f, cx - waist, bottom - g.h * 0.008f, cx - foot, bottom)
            lineTo(cx + foot, bottom)
            cubicTo(cx + waist, bottom - g.h * 0.008f, cx + waist, legTop + (bottom - legTop) * 0.5f, cx + top, legTop)
            close()
        }
        val a = if (back) 0.6f else 1f
        drawPath(leg, fill, alpha = a)
        drawPath(leg, edge, alpha = a, style = Stroke(g.glass * 0.45f))
        // The thick glass rim at the bottom of each foot.
        drawLine(Color.White.copy(alpha = (if (dark) 0.2f else 0.75f) * a), Offset(cx - foot * 0.8f, bottom - g.glass * 0.6f), Offset(cx + foot * 0.8f, bottom - g.glass * 0.6f),
            strokeWidth = g.glass * 0.6f, cap = StrokeCap.Round)
    }
    drawPiggyEar(g, dark, edge, g.bodyL + (g.bodyR - g.bodyL) * 0.36f, 0.55f)
}

/** A small pointed glass ear, its tip leaning towards the snout, with a fold of thicker glass inside. */
private fun DrawScope.drawPiggyEar(g: BottleGeom, dark: Boolean, edge: Color, cx: Float, alpha: Float) {
    val base = g.topAt(cx) + g.glass * 1.5f
    val ew = g.w * 0.06f; val eh = g.h * 0.07f
    val tip = Offset(cx - ew * 0.55f, base - eh)
    val ear = Path().apply {
        moveTo(cx - ew, base)
        quadraticTo(cx - ew * 0.95f, base - eh * 0.6f, tip.x, tip.y)
        quadraticTo(cx + ew * 0.55f, base - eh * 0.75f, cx + ew, base + g.glass * 0.3f)
        close()
    }
    drawPath(ear, Brush.verticalGradient(listOf(Color.White.copy(alpha = if (dark) 0.18f else 0.8f), g.spec.tint.copy(alpha = if (dark) 0.2f else 0.7f)), startY = tip.y, endY = base),
        alpha = alpha)
    drawPath(ear, edge, alpha = alpha, style = Stroke(g.glass * 0.5f))
    val fold = Path().apply {
        moveTo(cx - ew * 0.5f, base - g.glass)
        quadraticTo(cx - ew * 0.45f, base - eh * 0.5f, tip.x + ew * 0.12f, tip.y + eh * 0.22f)
    }
    drawPath(fold, Color.White.copy(alpha = (if (dark) 0.3f else 0.9f) * alpha), style = Stroke(g.glass * 0.6f, cap = StrokeCap.Round))
}

/** In front of the coins: the near ear, the snout (a short glass cylinder), a curly tail, the coin slot and the glass shine. */
private fun DrawScope.drawPiggyFront(g: BottleGeom, dark: Boolean, edge: Color, tiltX: Float) {
    val bodyH = g.bodyB - g.bodyT
    val bodyW = g.bodyR - g.bodyL
    drawPiggyEar(g, dark, edge, g.bodyL + bodyW * 0.24f, 1f)
    // Snout on the left: a short cylinder ending in an oval face.
    val sh = bodyH * 0.34f; val sy = g.bodyT + bodyH * 0.36f
    val faceW = sh * 0.42f; val faceX = g.bodyL - g.w * 0.075f
    val tube = Path().apply {
        moveTo(faceX + faceW / 2f, sy)
        lineTo(g.bodyL + g.glass * 2.5f, sy + sh * 0.04f)
        lineTo(g.bodyL + g.glass * 2.5f, sy + sh * 0.96f)
        lineTo(faceX + faceW / 2f, sy + sh)
        close()
    }
    drawPath(tube, glassFill(g, dark, sy, sy + sh))
    drawLine(edge, Offset(faceX + faceW / 2f, sy), Offset(g.bodyL + g.glass * 2f, sy + sh * 0.05f), strokeWidth = g.glass * 0.5f)
    drawLine(edge, Offset(faceX + faceW / 2f, sy + sh), Offset(g.bodyL + g.glass * 2f, sy + sh * 0.95f), strokeWidth = g.glass * 0.5f)
    drawOval(Brush.horizontalGradient(listOf(Color.White.copy(alpha = if (dark) 0.2f else 0.85f), g.spec.tint.copy(alpha = if (dark) 0.3f else 1f)), startX = faceX, endX = faceX + faceW),
        topLeft = Offset(faceX, sy), size = Size(faceW, sh))
    drawOval(edge, topLeft = Offset(faceX, sy), size = Size(faceW, sh), style = Stroke(g.glass * 0.6f))
    drawOval(Color.White.copy(alpha = if (dark) 0.25f else 0.8f), topLeft = Offset(faceX + faceW * 0.22f, sy + sh * 0.12f), size = Size(faceW * 0.3f, sh * 0.32f))
    // Curly tail on the right.
    val ty = g.bodyT + bodyH * 0.4f; val x0 = g.bodyR - g.glass
    val tail = Path().apply {
        moveTo(x0, ty)
        cubicTo(x0 + g.w * 0.05f, ty - g.h * 0.03f, x0 + g.w * 0.075f, ty + g.h * 0.02f, x0 + g.w * 0.045f, ty + g.h * 0.035f)
        cubicTo(x0 + g.w * 0.02f, ty + g.h * 0.045f, x0 + g.w * 0.01f, ty + g.h * 0.01f, x0 + g.w * 0.04f, ty + g.h * 0.005f)
    }
    drawPath(tail, edge, style = Stroke(g.glass * 1.1f, cap = StrokeCap.Round))
    drawPath(tail, Color.White.copy(alpha = if (dark) 0.25f else 0.7f), style = Stroke(g.glass * 0.4f, cap = StrokeCap.Round))
    // Coin slot on top: a dark slit in a raised glass rim.
    val slotY = g.bodyT - g.glass * 0.1f
    drawRoundRect(edge.copy(alpha = 0.35f), topLeft = Offset(g.neckL - g.glass * 0.4f, slotY - g.glass * 0.35f),
        size = Size(g.neckW + g.glass * 0.8f, g.glass * 1.5f), cornerRadius = CornerRadius(g.glass))
    drawRoundRect((if (dark) Color.Black else Color(0xFF3E4A52)).copy(alpha = 0.4f), topLeft = Offset(g.neckL + g.glass * 0.5f, slotY + g.glass * 0.05f),
        size = Size(g.neckW - g.glass, g.glass * 0.6f), cornerRadius = CornerRadius(g.glass * 0.3f))
    // Shine: a long arc over the back, a bright spot on the far side, and a rim of light along the belly.
    val shift = -tiltX * g.w * 0.02f
    val inset = g.glass * 1.8f
    val hi = Color.White.copy(alpha = if (dark) 0.32f else 0.9f)
    drawArc(hi, startAngle = 200f, sweepAngle = 55f, useCenter = false,
        topLeft = Offset(g.bodyL + inset + shift, g.bodyT + inset), size = Size((g.rTop - inset) * 2f, (g.rTop - inset) * 2f),
        style = Stroke(g.glass * 0.8f, cap = StrokeCap.Round))
    drawArc(hi.copy(alpha = hi.alpha * 0.6f), startAngle = 290f, sweepAngle = 40f, useCenter = false,
        topLeft = Offset(g.bodyR - g.rTop * 2f + inset + shift, g.bodyT + inset), size = Size((g.rTop - inset) * 2f, (g.rTop - inset) * 2f),
        style = Stroke(g.glass * 0.6f, cap = StrokeCap.Round))
    drawOval(Brush.radialGradient(listOf(hi, Color.Transparent), center = Offset(g.bodyR - bodyW * 0.22f + shift, g.bodyT + bodyH * 0.3f), radius = g.w * 0.07f),
        topLeft = Offset(g.bodyR - bodyW * 0.22f - g.w * 0.07f + shift, g.bodyT + bodyH * 0.3f - g.w * 0.07f), size = Size(g.w * 0.14f, g.w * 0.14f))
    drawArc(Color.White.copy(alpha = if (dark) 0.15f else 0.55f), startAngle = 60f, sweepAngle = 60f, useCenter = false,
        topLeft = Offset(g.bodyL + bodyW * 0.2f + shift, g.bodyB - bodyH * 0.55f), size = Size(bodyW * 0.6f, bodyH * 0.5f),
        style = Stroke(g.glass * 0.6f, cap = StrokeCap.Round))
}
