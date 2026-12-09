package app.bitz.ui

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Build
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.bitz.LocalUi
import app.bitz.cart.CartPhotos
import app.bitz.cart.CartSim
import app.bitz.data.*
import app.bitz.jar.Tilt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** Things the cart screens tell Home: bumped after an item is added, so Home shows the cart. */
object CartUi {
    var added by mutableIntStateOf(0)
    /** Pictures nobody uses are cleared once per launch, when the cart is first shown. */
    internal var tidied = false
}

/** The sticker outline: a warm cream, like the paper the receipt is printed on. */
val StickerEdge = Color(0xFFFFF6EA)
private val TagPaper = Color(0xFFFFF1DF)
private val Ink = Color(0xFF3B2416)

/**
 * The cart on Home's stage: a wire basket seen from above with this week's buys in it as stickers,
 * each with its price tag on a string. Lean the phone and they slide; shake it and they jump; tap
 * one and it hops; hold one to see it. Monday the basket starts empty again.
 */
@Composable
fun CartStage(data: AppData, active: Boolean, modifier: Modifier = Modifier) {
    val ui = LocalUi.current
    val ctx = LocalContext.current
    val cur = data.settings.currency
    val items = remember(data.cart) { data.cartWeek() }
    val total = remember(data) { data.cartTotalCents(items) }
    val ws = weekStartOf(today())

    if (!CartUi.tidied) LaunchedEffect(Unit) {
        CartUi.tidied = true
        val used = data.cart.mapNotNull { it.photo }.toSet()
        withContext(Dispatchers.IO) { runCatching { CartPhotos.keepOnly(ctx, used) } }
    }

    Column(modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(if (items.isEmpty()) "This week's cart" else "${items.size} thing${if (items.size == 1) "" else "s"} this week",
                    style = MaterialTheme.typography.titleMedium, maxLines = 1)
                Text("${ws.pretty()} – ${(ws + 6).pretty()} · empties Monday", style = MaterialTheme.typography.labelSmall, color = extra.muted, maxLines = 1)
            }
            if (total > 0) Text(money(total.pesos(), cur, false), style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
        }
        Box(Modifier.fillMaxWidth().height(262.dp).padding(top = 8.dp)) {
            CartBasket(data, items, active, Modifier.fillMaxSize()) { ui.sheet(Sheet.CartItem(it.id)) }
            if (items.isEmpty()) Column(
                Modifier.align(Alignment.Center).padding(horizontal = 56.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("🛒", style = MaterialTheme.typography.displaySmall)
                Text("Snap what you buy this week. It lands in here.", style = MaterialTheme.typography.bodyMedium,
                    color = extra.muted, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 4.dp))
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            val last = remember(data.cart) { data.lastArchivedWeek() }
            Text(
                when {
                    items.isNotEmpty() -> "Tap to toss · hold one to see it"
                    last != null -> "Last week's cart →"
                    else -> "Tap + to add a buy"
                },
                style = MaterialTheme.typography.labelMedium, color = if (items.isEmpty() && last != null) MaterialTheme.colorScheme.primary else extra.muted,
                modifier = Modifier.weight(1f).padding(start = 4.dp)
                    .then(if (items.isEmpty() && last != null) Modifier.pressable { ui.sheet(Sheet.Day(last + 6)) } else Modifier),
            )
            Box(
                Modifier.requiredSize(46.dp).pressable(scaleTo = 0.9f) { ui.sheet(Sheet.AddToCart) }
                    .lift(CircleShape, 10.dp, glow = Palette.Orange).clip(CircleShape).background(Palette.Gradient)
                    .semantics { contentDescription = "Add to cart" },
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Outlined.Add, null, tint = Color.White, modifier = Modifier.size(26.dp)) }
        }
    }
}

/** How big an item is in a basket [w]×[h] px holding [n] things: big when few, smaller as it fills. */
private fun itemRadius(w: Float, h: Float, n: Int): Float =
    min(min(w, h) * 0.27f, sqrt(w * h * 0.5f / (max(1, n) * Math.PI.toFloat())))

@Composable
private fun CartBasket(data: AppData, items: List<CartItem>, active: Boolean, modifier: Modifier, onHold: (CartItem) -> Unit) {
    val ctx = LocalContext.current
    val view = LocalView.current
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val live = Motion.entrance
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val sim = remember { CartSim() }
    var frame by remember { mutableIntStateOf(0) }
    val synced = remember { booleanArrayOf(false) }
    val paint = remember { Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG) }
    val tagText = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create("cursive", Typeface.BOLD); color = Ink.toArgb(); textAlign = Paint.Align.CENTER
        }
    }
    // Pictures load off the main thread; an emoji stands in until then (or for good, if a photo is gone).
    val photos = remember { mutableStateMapOf<String, Bitmap>() }
    LaunchedEffect(items) {
        for (it in items) {
            val p = it.photo ?: continue
            if (p in photos) continue
            withContext(Dispatchers.IO) { CartPhotos.load(ctx, p) }?.let { b -> photos[p] = b }
        }
    }

    BoxWithConstraints(modifier) {
        val w = constraints.maxWidth.toFloat(); val h = constraints.maxHeight.toFloat()
        val geom = remember(w, h) { BasketGeom(w, h, with(density) { 1.dp.toPx() }) }
        val rad = itemRadius(geom.floorW, geom.floorH, items.size)
        remember(geom) { sim.setBounds(geom.floorL, geom.floorT, geom.floorR, geom.floorB); true }
        // Keep the sim's items in step with the cart. The first time (and with reduced motion) they're
        // simply there, settled; after that new ones drop in and removed ones fade.
        remember(items, rad, geom) {
            if (!live || !synced[0]) { sim.sync(items.map { it.id to rad }, animate = false); sim.settle(); synced[0] = true }
            else sim.sync(items.map { it.id to rad }, animate = true)
            true
        }

        val owner = LocalLifecycleOwner.current
        DisposableEffect(owner, live, active) {
            var held = false
            val obs = LifecycleEventObserver { _, e ->
                when (e) {
                    Lifecycle.Event.ON_RESUME -> if (!held) { Tilt.acquire(ctx); held = true }
                    Lifecycle.Event.ON_PAUSE -> if (held) { Tilt.release(); held = false }
                    else -> {}
                }
            }
            if (live && active) owner.lifecycle.addObserver(obs)
            onDispose { owner.lifecycle.removeObserver(obs); if (held) Tilt.release() }
        }
        if (live && active) LaunchedEffect(sim) {
            var last = 0L
            var shakes = Tilt.shakes
            var lastBuzz = 0L; var lastClink = 0L
            while (true) {
                if (sim.sleeping) {
                    if (Tilt.live) { sim.gx = Tilt.sx; sim.gy = Tilt.sy }
                    if (Tilt.shakes != shakes) { shakes = Tilt.shakes; sim.kick(Tilt.shakePower) }
                    if (!sim.shouldWake() && sim.sleeping) { delay(80); last = 0L; continue }
                    sim.wake()
                }
                withFrameNanos { t ->
                    val dt = if (last == 0L) 1f / 120f else (t - last) / 1e9f
                    last = t
                    if (Tilt.live) { sim.gx = Tilt.sx; sim.gy = Tilt.sy }
                    if (Tilt.shakes != shakes) { shakes = Tilt.shakes; sim.kick(Tilt.shakePower) }
                    sim.step(dt)
                    frame++
                    val s = Repo.data.value.settings
                    if (s.jarFeedback) {
                        val now = SystemClock.uptimeMillis()
                        if (s.haptics && sim.landings > 0 && now - lastBuzz > 40) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); lastBuzz = now
                        } else if (s.haptics && sim.impact > 0.35f && now - lastBuzz > 70) {
                            view.performHapticFeedback(
                                if (Build.VERSION.SDK_INT >= 34) HapticFeedbackConstants.SEGMENT_FREQUENT_TICK else HapticFeedbackConstants.CLOCK_TICK
                            ); lastBuzz = now
                        }
                        if (s.sounds && sim.impact > 0.5f && now - lastClink > 110) {
                            Feel.clink((sim.impact / 3f).coerceIn(0.12f, 0.7f)); lastClink = now
                        }
                    }
                }
            }
        }

        val byId = remember(items) { items.associateBy { it.id } }
        val edgePx = with(density) { 4.dp.toPx() }.toInt()
        val sizePx = (rad * 2.05f).toInt().coerceAtLeast(8)
        val shadow = if (dark) 0x66000000 else 0x33B23A00
        val tagH = with(density) { 17.dp.toPx() }
        val bg = MaterialTheme.colorScheme.background
        tagText.textSize = with(density) { 12.dp.toPx() }

        Canvas(
            Modifier.fillMaxSize()
                .semantics { contentDescription = if (items.isEmpty()) "Empty cart" else "Cart: " + items.joinToString { it.name } }
                .pointerInput(sim, items) {
                    detectTapGestures(
                        onTap = { o ->
                            sim.poke(o.x, o.y)
                            Feel.play(view, Feel.Kind.TAP)
                            if (!live) frame++
                        },
                        onLongPress = { o ->
                            for (i in sim.count - 1 downTo 0) {
                                val id = sim.ids[i] ?: continue
                                if (kotlin.math.hypot(o.x - sim.x[i], o.y - sim.y[i]) <= sim.r[i]) {
                                    byId[id]?.let { Feel.play(view, Feel.Kind.SELECT); onHold(it) }; break
                                }
                            }
                        },
                    )
                },
        ) {
            @Suppress("UNUSED_EXPRESSION") frame
            drawBasket(geom, dark, bg)
            val nc = drawContext.canvas.nativeCanvas
            // Items, oldest first: the sticker, turned with the item, bigger while it's still in the air.
            for (i in 0 until sim.count) {
                val it = byId[sim.ids[i]] ?: continue
                val bmp = sticker(it, photos, sizePx, edgePx, shadow)
                val lift = 1f + sim.z[i] * 2.6f
                paint.alpha = (255 * sim.life[i].coerceIn(0f, 1f)).toInt()
                nc.save()
                nc.translate(sim.x[i], sim.y[i])
                nc.rotate(Math.toDegrees(sim.ang[i].toDouble()).toFloat())
                nc.scale(lift, lift)
                nc.drawBitmap(bmp, -bmp.width / 2f, -bmp.height / 2f, paint)
                nc.restore()
                // Its price tag, hanging from its corner (items added later land on top of it).
                val label = data.priceCents(it)?.let { c -> money(c.pesos(), data.settings.currency, c % 100 != 0L) } ?: it.name.take(10)
                drawTag(sim, i, label, tagText, tagH, sim.life[i])
            }
        }
    }
}

/** The item's sticker bitmap: the cut-out photo, or the emoji, with its cream edge and shadow. */
private fun sticker(item: CartItem, photos: Map<String, Bitmap>, size: Int, edge: Int, shadow: Int): Bitmap {
    val photo = item.photo?.let { photos[it] }
    val src = photo ?: CartPhotos.emoji(item.emoji ?: suggestEmoji(item.name), 128)
    val key = if (photo != null) "p:${item.photo}" else "e:${item.emoji ?: suggestEmoji(item.name)}"
    return CartPhotos.outlined(key, src, size, edge, StickerEdge.toArgb(), shadow)
}

/** A sticker for a sheet or a list (not in the basket). */
@Composable
fun CartSticker(item: CartItem, size: Dp, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val density = LocalDensity.current
    val px = with(density) { size.roundToPx() }
    val edge = with(density) { (size.value / 18f).coerceIn(2f, 5f).dp.roundToPx() }
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val bmp = remember(item.photo, item.emoji, item.name, px) {
        val photo = item.photo?.let { runCatching { CartPhotos.load(ctx, it) }.getOrNull() }
        val map = if (photo != null) mapOf(item.photo to photo) else emptyMap()
        sticker(item, map, (px * 0.84f).toInt(), edge, if (dark) 0x66000000 else 0x33B23A00).asImageBitmap()
    }
    Image(bmp, item.name, modifier.size(size))
}

private fun DrawScope.drawTag(sim: CartSim, i: Int, label: String, text: Paint, tagH: Float, life: Float) {
    val r = sim.r[i]
    // The string starts at the item's top-right corner, which turns with the item.
    val a = sim.ang[i]
    val lx = r * 0.62f; val ly = -r * 0.62f
    val lift = 1f + sim.z[i] * 2.6f
    val ax = sim.x[i] + (lx * cos(a) - ly * sin(a)) * lift
    val ay = sim.y[i] + (lx * sin(a) + ly * cos(a)) * lift
    val t = sim.tag[i]
    val len = r * CartSim.STRING * 0.75f
    val hx = ax - sin(t) * len; val hy = ay + cos(t) * len
    val alpha = life.coerceIn(0f, 1f)
    // String: a slight curve, like real twine.
    val mid = Offset((ax + hx) / 2 + cos(t) * len * 0.12f, (ay + hy) / 2 + sin(t) * len * 0.12f)
    drawPath(Path().apply { moveTo(ax, ay); quadraticBezierTo(mid.x, mid.y, hx, hy) }, Ink.copy(alpha = 0.75f * alpha), style = Stroke(1.6f * density))
    drawCircle(Ink.copy(alpha = 0.8f * alpha), 2.2f * density, Offset(ax, ay))

    val tw = text.measureText(label) + tagH * 0.9f
    val nc = drawContext.canvas.nativeCanvas
    nc.save()
    nc.translate(hx, hy)
    nc.rotate(Math.toDegrees(t.toDouble()).toFloat())
    // The tag: a card with a pointed top, a hole for the string, and the price written by hand.
    val p = android.graphics.Path().apply {
        moveTo(0f, 0f)
        lineTo(tw / 2f, tagH * 0.32f)
        lineTo(tw / 2f, tagH * 1.32f)
        lineTo(-tw / 2f, tagH * 1.32f)
        lineTo(-tw / 2f, tagH * 0.32f)
        close()
    }
    val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    fill.color = android.graphics.Color.argb((40 * alpha).toInt(), 80, 30, 0)
    nc.save(); nc.translate(1.5f * density, 2.5f * density); nc.drawPath(p, fill); nc.restore()
    fill.color = TagPaper.copy(alpha = alpha).toArgb()
    nc.drawPath(p, fill)
    fill.style = Paint.Style.STROKE; fill.strokeWidth = 1.2f * density
    fill.color = Palette.Burnt.copy(alpha = 0.55f * alpha).toArgb()
    nc.drawPath(p, fill)
    fill.style = Paint.Style.FILL
    fill.color = Ink.copy(alpha = 0.85f * alpha).toArgb()
    nc.drawCircle(0f, tagH * 0.26f, 2.4f * density, fill)
    text.alpha = (255 * alpha).toInt()
    nc.drawText(label, 0f, tagH * 0.98f, text)
    nc.restore()
}

/** Where the basket sits in a w × h box: rim, the floor (smaller: the sides slope in), and handles. */
private class BasketGeom(val w: Float, val h: Float, val dp: Float) {
    val handle = w * 0.07f
    val rimL = handle + 4 * dp; val rimR = w - handle - 4 * dp
    val rimT = 6 * dp; val rimB = h - 10 * dp
    val inset = min(rimR - rimL, rimB - rimT) * 0.11f
    val floorL = rimL + inset; val floorR = rimR - inset
    val floorT = rimT + inset; val floorB = rimB - inset
    val floorW get() = floorR - floorL
    val floorH get() = floorB - floorT
    val corner = 26 * dp
}

/** A wire shopping basket from above, all in orange: rim, sloping sides with wires, the grid floor, handles. */
private fun DrawScope.drawBasket(g: BasketGeom, dark: Boolean, bg: Color) {
    val dp = g.dp
    val wire = Palette.Orange
    val deep = Palette.Burnt
    // Shadow on the "table".
    drawRoundRect(Color.Black.copy(alpha = if (dark) 0.35f else 0.10f), Offset(g.rimL + 6 * dp, g.rimT + 12 * dp),
        Size(g.rimR - g.rimL - 6 * dp, g.rimB - g.rimT), CornerRadius(g.corner))
    // Inside: warm, darker toward the floor.
    drawRoundRect(bg, Offset(g.rimL, g.rimT), Size(g.rimR - g.rimL, g.rimB - g.rimT), CornerRadius(g.corner))
    drawRoundRect(Brush.radialGradient(
        0f to wire.copy(alpha = if (dark) 0.16f else 0.10f), 1f to wire.copy(alpha = if (dark) 0.07f else 0.03f),
        center = Offset(g.w / 2, g.h / 2), radius = g.w * 0.6f),
        Offset(g.rimL, g.rimT), Size(g.rimR - g.rimL, g.rimB - g.rimT), CornerRadius(g.corner))
    drawRoundRect(wire.copy(alpha = if (dark) 0.14f else 0.08f), Offset(g.floorL, g.floorT), Size(g.floorW, g.floorH), CornerRadius(g.corner * 0.6f))
    // Sides: wires from the rim down to the floor.
    val sideWire = wire.copy(alpha = 0.5f)
    val n = 12
    for (k in 0..n) {
        val f = k / n.toFloat()
        val tx = g.rimL + g.corner * 0.6f + (g.rimR - g.rimL - g.corner * 1.2f) * f
        val bx = g.floorL + g.corner * 0.4f + (g.floorW - g.corner * 0.8f) * f
        drawLine(sideWire, Offset(tx, g.rimT), Offset(bx, g.floorT), 1.6f * dp)
        drawLine(sideWire, Offset(tx, g.rimB), Offset(bx, g.floorB), 1.6f * dp)
    }
    val m = 6
    for (k in 0..m) {
        val f = k / m.toFloat()
        val ty = g.rimT + g.corner * 0.6f + (g.rimB - g.rimT - g.corner * 1.2f) * f
        val by = g.floorT + g.corner * 0.4f + (g.floorH - g.corner * 0.8f) * f
        drawLine(sideWire, Offset(g.rimL, ty), Offset(g.floorL, by), 1.6f * dp)
        drawLine(sideWire, Offset(g.rimR, ty), Offset(g.floorR, by), 1.6f * dp)
    }
    // A band halfway down the sides.
    val bandIn = (g.floorL - g.rimL) * 0.5f
    drawRoundRect(wire.copy(alpha = 0.65f), Offset(g.rimL + bandIn, g.rimT + bandIn), Size(g.rimR - g.rimL - 2 * bandIn, g.rimB - g.rimT - 2 * bandIn),
        CornerRadius(g.corner * 0.8f), style = Stroke(2 * dp))
    // Floor grid.
    val cell = 26 * dp
    val floorWire = wire.copy(alpha = 0.42f)
    var x = g.floorL + cell
    while (x < g.floorR - 4 * dp) { drawLine(floorWire, Offset(x, g.floorT + 2 * dp), Offset(x, g.floorB - 2 * dp), 1.4f * dp); x += cell }
    var y = g.floorT + cell
    while (y < g.floorB - 4 * dp) { drawLine(floorWire, Offset(g.floorL + 2 * dp, y), Offset(g.floorR - 2 * dp, y), 1.4f * dp); y += cell }
    drawRoundRect(wire.copy(alpha = 0.8f), Offset(g.floorL, g.floorT), Size(g.floorW, g.floorH), CornerRadius(g.corner * 0.6f), style = Stroke(2.2f * dp))
    // Handles, folded down flat on both sides.
    val hh = (g.rimB - g.rimT) * 0.42f
    val hy = (g.rimT + g.rimB) / 2 - hh / 2
    for (left in listOf(true, false)) {
        val x0 = if (left) g.rimL - g.handle - 2 * dp else g.rimR - g.handle * 0.35f
        drawRoundRect(deep, Offset(x0, hy + 2 * dp), Size(g.handle * 1.35f, hh), CornerRadius(hh / 2), style = Stroke(6 * dp))
        drawRoundRect(wire, Offset(x0, hy), Size(g.handle * 1.35f, hh), CornerRadius(hh / 2), style = Stroke(5 * dp))
    }
    // The rim: a thick, rounded orange wire with a highlight.
    drawRoundRect(deep, Offset(g.rimL, g.rimT + 2 * dp), Size(g.rimR - g.rimL, g.rimB - g.rimT), CornerRadius(g.corner), style = Stroke(7 * dp))
    drawRoundRect(Brush.linearGradient(listOf(Palette.OrangeBright, wire, deep), Offset(g.rimL, g.rimT), Offset(g.rimR, g.rimB)),
        Offset(g.rimL, g.rimT), Size(g.rimR - g.rimL, g.rimB - g.rimT), CornerRadius(g.corner), style = Stroke(7 * dp))
    drawRoundRect(Color.White.copy(alpha = 0.45f), Offset(g.rimL - 1.5f * dp, g.rimT - 1.5f * dp), Size(g.rimR - g.rimL, g.rimB - g.rimT),
        CornerRadius(g.corner), style = Stroke(1.4f * dp))
}
