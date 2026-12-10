package app.bitz.ui

import android.os.Build
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.bitz.Launch
import app.bitz.data.LidStyle
import app.bitz.data.Repo
import app.bitz.data.Settings
import app.bitz.jar.Bounds
import app.bitz.jar.CoinArt
import app.bitz.jar.CoinFace
import app.bitz.jar.CoinSim
import app.bitz.jar.CoinStore
import app.bitz.jar.Tilt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlin.math.atan2
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Simulations outlive the screen, so coins are where you left them when you come back. */
object JarSims {
    private val sims = HashMap<String, CoinSim>()
    fun get(key: String): CoinSim = sims.getOrPut(key) { CoinSim(seed = key.hashCode()) }
    fun forget(key: String) { sims.remove(key) }
    fun clear() = sims.clear()
}

/** The coin faces in the mix: the classic coin (unless switched off), earned designs and photo coins that are on. */
@Composable
fun rememberCoinFaces(s: Settings): List<CoinFace> {
    val ctx = LocalContext.current
    val symbol = s.currency.trim().take(1).ifBlank { "₱" }
    return remember(s.defaultCoin, s.coinSlots, s.designsOn, symbol) {
        val photos = s.coinSlots.filter { it.on && it.file != null }
            .mapNotNull { slot -> CoinStore.load(ctx, slot.file!!)?.let { CoinFace.Photo(slot.file, it) } }
        val earned = s.designsOn.filter { it in s.unlocked }.map { CoinFace.Design(it, symbol) }
        val mix = earned + photos
        (if (s.defaultCoin || mix.isEmpty()) listOf<CoinFace>(CoinFace.Design("gold", symbol)) else emptyList()) + mix
    }
}

/** Number of coins for a fill level: at least one coin as soon as there's any money. */
fun coinsFor(fill: Float, capacity: Int): Int = when {
    fill <= 0f || capacity <= 0 -> 0
    else -> max(1, (min(fill, 1f) * capacity).roundToInt())
}

/**
 * A glass mason jar full of coins that fall, stack and slide with the phone's tilt.
 *
 * @param key identifies the simulation (kept across screens).
 * @param fill amount / full. 1 = full jar. Null = coins are only added with [JarSims.get]`(key).drop()`.
 * @param coinsAcross about how many coins fit side by side (bigger number = smaller coins).
 */
@Composable
fun CoinJar(
    key: String,
    fill: Float?,
    lid: LidStyle,
    faces: List<CoinFace>,
    modifier: Modifier = Modifier,
    coinsAcross: Float = 7f,
    description: String = "Coin jar",
    shape: app.bitz.data.JarShape = app.bitz.data.JarShape.JAR,
    onTap: (() -> Unit)? = null,
) {
    val sim = remember(key) { JarSims.get(key) }
    val ctx = LocalContext.current
    val view = LocalView.current
    val haptic = LocalHapticFeedback.current
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val live = Motion.entrance
    var frame by remember { mutableIntStateOf(0) }
    val bitmapPaint = remember { android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG or android.graphics.Paint.ANTI_ALIAS_FLAG) }
    val order = remember(sim) { IntArray(sim.maxCoins) }

    BoxWithConstraints(modifier) {
        val w = constraints.maxWidth.toFloat(); val h = constraints.maxHeight.toFloat()
        val geom = remember(w, h) { JarGeom(w, h) }
        val bottle = remember(w, h, shape) { bottleSpec(shape)?.let { BottleGeom(w, h, it) } }
        val interior = bottle?.interior ?: geom.interior
        val coinR = interior.width / (2f * coinsAcross)
        remember(interior, coinR) { sim.setBounds(interior, coinR); true }
        val cap = sim.capacity()
        val target = fill?.let { coinsFor(it, cap) }

        // Reduced motion (and previews): coins are simply there, settled, from the first frame.
        if (!live && target != null) remember(sim, target, cap) { sim.prefill(target); true }
        LaunchedEffect(sim, target, cap) {
            if (target == null) { sim.initialized = true; return@LaunchedEffect }
            when {
                !live -> {}
                !sim.initialized -> {
                    snapshotFlow { Launch.ready }.first { it }
                    sim.initialized = true
                    sim.target(target)
                }
                else -> sim.target(target)
            }
            frame++
        }

        // Sensors only while this screen is in front.
        val owner = LocalLifecycleOwner.current
        DisposableEffect(owner, live) {
            var held = false
            val obs = LifecycleEventObserver { _, e ->
                when (e) {
                    Lifecycle.Event.ON_RESUME -> if (!held) { Tilt.acquire(ctx); held = true }
                    Lifecycle.Event.ON_PAUSE -> if (held) { Tilt.release(); held = false }
                    else -> {}
                }
            }
            if (live) owner.lifecycle.addObserver(obs)
            onDispose { owner.lifecycle.removeObserver(obs); if (held) Tilt.release() }
        }

        if (live) LaunchedEffect(sim) {
            var last = 0L
            var shakes = Tilt.shakes
            var lastBuzz = 0L; var lastClink = 0L
            while (true) {
                if (sim.sleeping) {
                    sim.gx = Tilt.sx; sim.gy = Tilt.sy
                    if (Tilt.shakes != shakes) { shakes = Tilt.shakes; sim.kick(Tilt.shakePower) }
                    if (!sim.shouldWake() && sim.sleeping) { delay(80); last = 0L; continue }
                    sim.wake()
                }
                withFrameNanos { t ->
                    val dt = if (last == 0L) 1f / 120f else (t - last) / 1e9f
                    last = t
                    sim.gx = Tilt.sx; sim.gy = Tilt.sy
                    if (Tilt.shakes != shakes) { shakes = Tilt.shakes; sim.kick(Tilt.shakePower) }
                    sim.step(dt)
                    frame++
                    val s = Repo.data.value.settings
                    if (s.jarFeedback) {
                        val now = SystemClock.uptimeMillis()
                        if (s.haptics && sim.landings > 0 && now - lastBuzz > 40) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); lastBuzz = now
                        } else if (s.haptics && sim.impact > 0.4f && now - lastBuzz > 60) {
                            view.performHapticFeedback(
                                if (Build.VERSION.SDK_INT >= 34) HapticFeedbackConstants.SEGMENT_FREQUENT_TICK else HapticFeedbackConstants.CLOCK_TICK
                            ); lastBuzz = now
                        }
                        if (s.sounds && sim.impact > 0.6f && now - lastClink > 85) {
                            Feel.clink((sim.impact / 2.5f).coerceIn(0.15f, 1f))
                            lastClink = now
                        }
                    }
                }
            }
        }

        val rPx = (coinR * 1.08f).roundToInt()
        val sprites = remember(faces, rPx) { faces.map { CoinArt.sprites(it, rPx) } }

        Canvas(
            Modifier.fillMaxSize()
                .semantics { contentDescription = description }
                .pointerInput(sim) {
                    detectTapGestures {
                        if (live) sim.kick(0.4f)
                        Feel.play(view, Feel.Kind.TAP)
                        onTap?.invoke()
                    }
                },
        ) {
            @Suppress("UNUSED_EXPRESSION") frame
            val tiltX = (sim.gx / CoinSim.G).coerceIn(-1f, 1f)
            if (bottle != null) drawBottleBack(bottle, dark) else drawJarBack(geom, dark)
            // Coins as 3D discs, back to front (higher coins first, so lower ones overlap them like a real pile).
            val nc = drawContext.canvas.nativeCanvas
            if (sprites.isNotEmpty()) {
                val lightDeg = Math.toDegrees(-atan2(sim.gx.toDouble(), sim.gy.toDouble())).toFloat()
                val n = sim.count
                for (i in 0 until n) order[i] = i
                // Insertion sort by y: the order barely changes between frames, so this is ~linear.
                for (k in 1 until n) { val v = order[k]; var j = k - 1; while (j >= 0 && sim.y[order[j]] > sim.y[v]) { order[j + 1] = order[j]; j-- }; order[j + 1] = v }
                val gl = kotlin.math.max(0.5f, kotlin.math.hypot(sim.gx, sim.gy))
                for (k in 0 until n) {
                    val i = order[k]
                    val sp = sprites[sim.face[i] % sprites.size]
                    bitmapPaint.alpha = (255 * sim.life[i].coerceIn(0f, 1f)).toInt()
                    val a = sim.axis[i]
                    // Rim shows on the side facing the floor.
                    val rimSign = if ((-kotlin.math.sin(a) * sim.gx + kotlin.math.cos(a) * sim.gy) / gl >= 0f) 1f else -1f
                    CoinArt.draw3D(nc, sp, sim.x[i], sim.y[i], sim.r[i], Math.toDegrees(a.toDouble()).toFloat(), sim.squash(i),
                        Math.toDegrees(sim.ang[i].toDouble()).toFloat(), lightDeg, bitmapPaint, rimSign, sim.thickness)
                }
            }
            if (bottle != null) { drawBottleFront(bottle, dark, tiltX); drawBottleCap(bottle, lid, sim.lid) }
            else { drawJarFront(geom, dark, tiltX); drawLid(geom, lid, sim.lid) }
        }
    }
}

/** Jar proportions for a w × h box (room is left at the top for the lid to lift and coins to fall in). */
class JarGeom(val w: Float, val h: Float) {
    val lidW = w * 0.68f
    val lidH = h * 0.072f
    val lidL = (w - lidW) / 2f
    val lidT = h * 0.085f
    val neckW = w * 0.6f
    val neckL = (w - neckW) / 2f
    val neckT = lidT + lidH * 0.75f
    val bodyT = lidT + lidH + h * 0.028f
    val bodyL = w * 0.045f
    val bodyR = w - bodyL
    val bodyB = h * 0.965f
    val rTop = w * 0.18f
    val rBot = w * 0.11f
    val glass = max(3f, w * 0.022f)
    val base = h * 0.026f

    val outline: Path = Path().apply {
        val body = Path().apply {
            addRoundRect(RoundRect(bodyL, bodyT, bodyR, bodyB, CornerRadius(rTop), CornerRadius(rTop), CornerRadius(rBot), CornerRadius(rBot)))
        }
        val neck = Path().apply { addRoundRect(RoundRect(neckL, neckT, neckL + neckW, bodyT + rTop * 0.5f, CornerRadius(glass))) }
        op(body, neck, PathOperation.Union)
    }

    val interior = Bounds(
        left = bodyL + glass, top = bodyT + glass * 0.6f, right = bodyR - glass, bottom = bodyB - glass - base,
        rTop = rTop - glass, rBottom = rBot - glass,
        neckLeft = neckL + glass, neckRight = neckL + neckW - glass,
        spawnY = lidT - w * 0.05f,
    )

    val innerPath: Path = Path().apply {
        val b = interior
        addRoundRect(RoundRect(b.left, b.top, b.right, b.bottom, CornerRadius(b.rTop), CornerRadius(b.rTop), CornerRadius(b.rBottom), CornerRadius(b.rBottom)))
    }
}

internal fun DrawScope.drawJarBack(g: JarGeom, dark: Boolean) {
    // Soft shadow on the "table".
    drawOval(
        Brush.radialGradient(listOf(Color.Black.copy(alpha = if (dark) 0.35f else 0.13f), Color.Transparent),
            center = Offset(g.w / 2f, g.bodyB), radius = g.w * 0.46f),
        topLeft = Offset(g.w * 0.06f, g.bodyB - g.h * 0.02f), size = Size(g.w * 0.88f, g.h * 0.045f),
    )
    drawPath(
        g.outline,
        Brush.verticalGradient(
            if (dark) listOf(Color.White.copy(alpha = 0.05f), Color.White.copy(alpha = 0.09f))
            else listOf(Color.White.copy(alpha = 0.6f), Color(0xFFE8F0F2).copy(alpha = 0.85f)),
            startY = g.bodyT, endY = g.bodyB,
        ),
    )
    // Far side of the glass.
    drawPath(g.innerPath, (if (dark) Color.White else Color(0xFF9FB0B6)).copy(alpha = if (dark) 0.12f else 0.28f), style = Stroke(1.2f * density))
    // Thick glass base.
    val b = g.interior
    drawRoundRect(
        (if (dark) Color.White else Color(0xFFB7C7CC)).copy(alpha = if (dark) 0.08f else 0.3f),
        topLeft = Offset(b.left + b.rBottom * 0.4f, b.bottom), size = Size(b.width - b.rBottom * 0.8f, g.base),
        cornerRadius = CornerRadius(g.base / 2f),
    )
}

internal fun DrawScope.drawJarFront(g: JarGeom, dark: Boolean, tiltX: Float) {
    val edge = if (dark) Color(0xFFC9D4D8).copy(alpha = 0.5f) else Color(0xFF7F8E94).copy(alpha = 0.6f)
    drawPath(g.outline, edge, style = Stroke(g.glass * 0.55f))
    drawPath(g.innerPath, Color.White.copy(alpha = if (dark) 0.18f else 0.75f), style = Stroke(1.2f * density))
    // Neck threads.
    for (k in 0..1) {
        val y = g.neckT + g.lidH * (0.55f + 0.32f * k)
        drawLine(edge.copy(alpha = 0.35f), Offset(g.neckL + g.glass, y), Offset(g.neckL + g.neckW - g.glass, y), strokeWidth = g.glass * 0.45f)
    }
    // Highlights drift a little against the tilt, like a reflection would.
    val shift = -tiltX * g.w * 0.02f
    val bodyH = g.bodyB - g.bodyT
    val streak = Brush.verticalGradient(
        listOf(Color.White.copy(alpha = 0f), Color.White.copy(alpha = if (dark) 0.28f else 0.75f), Color.White.copy(alpha = if (dark) 0.18f else 0.5f), Color.White.copy(alpha = 0f)),
        startY = g.bodyT + g.rTop * 0.6f, endY = g.bodyT + bodyH * 0.85f,
    )
    drawRoundRect(streak, topLeft = Offset(g.bodyL + g.w * 0.065f + shift, g.bodyT + g.rTop * 0.6f),
        size = Size(g.w * 0.045f, bodyH * 0.7f), cornerRadius = CornerRadius(g.w * 0.03f))
    drawRoundRect(streak, alpha = 0.6f, topLeft = Offset(g.bodyL + g.w * 0.13f + shift, g.bodyT + g.rTop * 0.9f),
        size = Size(g.w * 0.012f, bodyH * 0.5f), cornerRadius = CornerRadius(g.w * 0.01f))
    drawRoundRect(streak, alpha = 0.7f, topLeft = Offset(g.bodyR - g.w * 0.085f + shift * 0.6f, g.bodyT + g.rTop * 1.1f),
        size = Size(g.w * 0.022f, bodyH * 0.36f), cornerRadius = CornerRadius(g.w * 0.02f))
    // Shoulder glint.
    val inset = g.glass * 1.6f
    drawArc(Color.White.copy(alpha = if (dark) 0.3f else 0.8f), startAngle = 195f, sweepAngle = 55f, useCenter = false,
        topLeft = Offset(g.bodyL + inset + shift, g.bodyT + inset), size = Size((g.rTop - inset) * 2f, (g.rTop - inset) * 2f),
        style = Stroke(g.glass * 0.6f, cap = androidx.compose.ui.graphics.StrokeCap.Round))
    // Glint along the thick bottom.
    val b = g.interior
    drawRoundRect(Color.White.copy(alpha = if (dark) 0.22f else 0.7f),
        topLeft = Offset(b.left + b.rBottom * 0.8f, b.bottom + g.base * 0.25f), size = Size(b.width * 0.42f, g.glass * 0.45f),
        cornerRadius = CornerRadius(g.glass))
}

internal class LidColors(val top: List<Color>, val band: List<Color>, val ridge: Color, val grain: Boolean)

internal fun lidColors(s: LidStyle) = when (s) {
    LidStyle.ORANGE -> LidColors(listOf(Color(0xFFF57A1F), Color(0xFFE85002), Color(0xFFC10801)),
        listOf(Color(0xFFCB4A02), Color(0xFFA83A01), Color(0xFF8A2600)), Color.White.copy(alpha = 0.14f), false)
    LidStyle.WOOD -> LidColors(listOf(Color(0xFFDDAB70), Color(0xFFC68C51), Color(0xFFA7703B)),
        listOf(Color(0xFFB98049), Color(0xFF9C6638), Color(0xFF7C4F29)), Color(0xFF6B4222).copy(alpha = 0.22f), true)
    LidStyle.METAL -> LidColors(listOf(Color(0xFFF1E6C6), Color(0xFFCFBD8E), Color(0xFFA69360)),
        listOf(Color(0xFFC3B283), Color(0xFFA2905F), Color(0xFF837245)), Color(0xFF5E5130).copy(alpha = 0.3f), false)
}

internal fun DrawScope.drawLid(g: JarGeom, style: LidStyle, open: Float) {
    val c = lidColors(style)
    val lift = open * g.lidH * 1.5f
    withTransform({
        translate(0f, -lift)
        rotate(-open * 12f, pivot = Offset(g.lidL + g.lidW, g.lidT + g.lidH))
    }) {
        val bandT = g.lidT + g.lidH * 0.42f
        val bandH = g.lidH * 0.58f
        drawRoundRect(Brush.horizontalGradient(c.band, startX = g.lidL, endX = g.lidL + g.lidW),
            topLeft = Offset(g.lidL, bandT), size = Size(g.lidW, bandH), cornerRadius = CornerRadius(g.lidH * 0.16f))
        // Grip ridges.
        val n = 26
        for (k in 1 until n) {
            val x = g.lidL + g.lidW * k / n
            drawLine(c.ridge, Offset(x, bandT + bandH * 0.18f), Offset(x, bandT + bandH * 0.85f), strokeWidth = max(1f, g.lidW * 0.006f))
        }
        drawRoundRect(Brush.horizontalGradient(c.top, startX = g.lidL, endX = g.lidL + g.lidW),
            topLeft = Offset(g.lidL + g.lidW * 0.012f, g.lidT), size = Size(g.lidW * 0.976f, g.lidH * 0.5f),
            cornerRadius = CornerRadius(g.lidH * 0.22f))
        if (c.grain) for (k in 0..2) {
            val y = g.lidT + g.lidH * (0.14f + k * 0.11f)
            drawLine(c.ridge, Offset(g.lidL + g.lidW * (0.1f + 0.07f * k), y), Offset(g.lidL + g.lidW * (0.75f - 0.05f * k), y), strokeWidth = max(1f, g.lidH * 0.025f))
        }
        drawRoundRect(Color.White.copy(alpha = 0.32f), topLeft = Offset(g.lidL + g.lidW * 0.07f, g.lidT + g.lidH * 0.07f),
            size = Size(g.lidW * 0.48f, g.lidH * 0.08f), cornerRadius = CornerRadius(g.lidH * 0.05f))
    }
}
