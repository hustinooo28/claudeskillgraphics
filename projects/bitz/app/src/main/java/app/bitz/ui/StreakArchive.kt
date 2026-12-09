package app.bitz.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.bitz.LocalUi
import app.bitz.Route
import app.bitz.data.*
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.PI
import kotlin.math.sin

// ---------- the flame ----------

/** Colours of each flame stage: outer, middle, core. */
private fun flameColors(level: Int): Triple<Color, Color, Color> = when (level) {
    0 -> Triple(Color(0xFF9A8F88), Color(0xFFBDB2AA), Color(0xFFE0D6CF))
    1, 2 -> Triple(Color(0xFFFF7A1A), Color(0xFFFFA53A), Color(0xFFFFE08A))
    3 -> Triple(Color(0xFFF2541B), Color(0xFFFF8A1F), Color(0xFFFFD45C))
    4 -> Triple(Color(0xFFE23A12), Color(0xFFFF7A1A), Color(0xFFFFE08A))
    5 -> Triple(Color(0xFFFF6A1A), Color(0xFF4FA8FF), Color(0xFFE6F4FF))
    6 -> Triple(Color(0xFF9C3CE0), Color(0xFFFF5FA2), Color(0xFFFFF1F7))
    else -> Triple(Color(0xFFF2A30F), Color(0xFFFFD23A), Color(0xFFFFFBE6))
}

/** A teardrop flame standing on [bottom]; [sway] bends its tip. */
private fun flamePath(cx: Float, bottom: Float, w: Float, h: Float, sway: Float): Path = Path().apply {
    val tip = Offset(cx + sway * w * 0.32f, bottom - h)
    moveTo(cx, bottom)
    cubicTo(cx - w * 0.62f, bottom - h * 0.02f, cx - w * 0.5f + sway * w * 0.08f, bottom - h * 0.6f, tip.x, tip.y)
    cubicTo(cx + w * 0.42f + sway * w * 0.18f, bottom - h * 0.56f, cx + w * 0.62f, bottom - h * 0.02f, cx, bottom)
    close()
}

/**
 * The streak's flame, drawn and flickering. It grows with the streak ([Flames]): bigger, more
 * layers, then new colours, sparks from the bonfire on. Dimmed when today isn't kept yet.
 */
@Composable
fun StreakFlame(days: Int, modifier: Modifier = Modifier, lit: Boolean = true) {
    val level = Flames.stage(days).level
    val anim = rememberInfiniteTransition(label = "flame")
    val t by anim.animateFloat(0f, 1f, infiniteRepeatable(tween(if (level == 0) 2600 else 1100, easing = LinearEasing), RepeatMode.Restart), label = "flameT")
    val (outer, middle, core) = flameColors(level)
    Canvas(modifier.semantics { contentDescription = "${Flames.stage(days).name}, $days-day streak" }) {
        val w = size.width; val h = size.height
        val a = (2 * PI * t).toFloat()
        val dim = if (lit || level == 0) 1f else 0.55f
        val scale = when (level) { 0 -> 0.42f; 1 -> 0.62f; 2 -> 0.76f; 3 -> 0.86f; else -> 0.96f }
        val bottom = h * 0.94f
        val fh = h * 0.9f * scale
        val fw = w * 0.74f * (0.75f + 0.25f * scale)
        val flick = 1f + 0.05f * sin(a * 2) + 0.03f * sin(a * 5)
        // A warm glow behind a lit flame.
        if (level > 0) drawCircle(
            Brush.radialGradient(listOf(middle.copy(alpha = 0.35f * dim), Color.Transparent), Offset(w / 2, bottom - fh * 0.42f), fw * 0.95f),
            fw * 0.95f, Offset(w / 2, bottom - fh * 0.42f),
        )
        if (level == 0) {
            // An ember: a few warm coals, breathing.
            val glow = 0.55f + 0.25f * sin(a)
            drawCircle(Color(0xFFFF7A1A).copy(alpha = 0.18f * glow), w * 0.26f, Offset(w / 2, bottom - h * 0.1f))
            drawCircle(outer, w * 0.13f, Offset(w * 0.42f, bottom - h * 0.07f))
            drawCircle(middle, w * 0.11f, Offset(w * 0.6f, bottom - h * 0.08f))
            drawCircle(Color(0xFFFF8A3A).copy(alpha = glow), w * 0.05f, Offset(w * 0.5f, bottom - h * 0.1f))
            drawPath(flamePath(w / 2, bottom - h * 0.12f, fw * 0.5f, fh * 0.8f * flick, sin(a) * 0.3f), outer.copy(alpha = 0.55f))
            return@Canvas
        }
        // Side tongues from the bonfire on.
        if (level >= 4) {
            drawPath(flamePath(w / 2 - fw * 0.28f, bottom, fw * 0.5f, fh * 0.55f * (1f + 0.08f * sin(a * 3 + 1)), -0.6f + 0.2f * sin(a * 2)), outer.copy(alpha = dim))
            drawPath(flamePath(w / 2 + fw * 0.28f, bottom, fw * 0.5f, fh * 0.6f * (1f + 0.08f * sin(a * 3 + 2)), 0.6f + 0.2f * sin(a * 2 + 1)), outer.copy(alpha = dim))
        }
        drawPath(flamePath(w / 2, bottom, fw, fh * flick, sin(a) * 0.5f), Brush.verticalGradient(listOf(outer.copy(alpha = dim), middle.copy(alpha = dim)), bottom - fh, bottom))
        if (level >= 2) drawPath(flamePath(w / 2, bottom, fw * 0.66f, fh * 0.7f * (1f + 0.06f * sin(a * 3 + 0.7f)), sin(a + 0.8f) * 0.45f), middle.copy(alpha = dim))
        drawPath(flamePath(w / 2, bottom, fw * 0.36f, fh * (if (level >= 3) 0.44f else 0.36f) * (1f + 0.08f * sin(a * 4)), sin(a + 1.6f) * 0.3f), core.copy(alpha = dim))
        // Sparks rising from the bonfire on; more as it grows.
        if (level >= 4) sparks(level, t, w, bottom, fh, core, dim)
    }
}

private fun DrawScope.sparks(level: Int, t: Float, w: Float, bottom: Float, fh: Float, c: Color, dim: Float) {
    val n = level - 1
    for (i in 0 until n) {
        val p = (t + i.toFloat() / n) % 1f
        val x = w / 2 + sin((p * 3 + i) * 2.1f) * w * 0.28f
        val y = bottom - fh * (0.55f + p * 0.6f)
        drawCircle(c.copy(alpha = (1f - p) * dim), w * 0.025f * (1.2f - p), Offset(x, y))
    }
}

// ---------- on Home ----------

/**
 * The streak in Home's top-left corner: the flame and the count. A dot when the streak needs
 * something today. Tap it to open the archive.
 */
@Composable
fun StreakBadge(data: AppData, modifier: Modifier = Modifier) {
    val ui = LocalUi.current
    val cur = Streaks.current(data)
    val done = Streaks.doneToday(data)
    val needsYou = remember(data) { Streaks.payPending(data) || Streaks.canCheckIn(data) }
    Box(modifier) {
        Row(
            Modifier.height(44.dp).pressable(scaleTo = 0.9f) { ui.go(Route.Streak) }.lift(CircleShape, 6.dp).clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainer).padding(start = 6.dp, end = 14.dp)
                .semantics(mergeDescendants = true) { contentDescription = "$cur-day streak. Open your streak." },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StreakFlame(cur, Modifier.size(34.dp), lit = done || cur == 0)
            Text("$cur", fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(start = 2.dp))
        }
        if (needsYou) Box(Modifier.align(Alignment.TopEnd).size(12.dp).clip(CircleShape).background(MaterialTheme.colorScheme.background).padding(2.dp)
            .clip(CircleShape).background(extra.warn))
    }
}

// ---------- the archive ----------

/**
 * The streak, opened: the flame big, how far to the next one, today's check-in, then every month
 * as a calendar of little cards (like a stories archive). Each day shows what it holds: the first
 * thing in the cart that day, or what was spent. Tap a day for its receipt and that week's.
 */
@Composable
fun StreakScreen(data: AppData) {
    val ui = LocalUi.current
    val close: () -> Unit = {}
    val feel = rememberFeel()
    val now = today()
    val cur = Streaks.current(data, now)
    val best = maxOf(data.settings.bestStreak, cur)
    val stage = Flames.stage(cur)
    val next = Flames.next(cur)
    val start = remember(data) { data.archiveStart(now) }
    val days = remember(data) { data.streakArchive(start, now) }
    // Newest month first.
    val months = remember(start, now) {
        val first = LocalDate.ofEpochDay(start).withDayOfMonth(1)
        generateSequence(LocalDate.ofEpochDay(now).withDayOfMonth(1)) { it.minusMonths(1) }.takeWhile { !it.isBefore(first) }.toList()
    }
    Page {
        item { ScreenTitle("Your streak", onBack = ui.back) }
        item {
            OnWarm {
                BCard(brush = WarmBrush, radius = 32.dp, padding = 20.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(96.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.9f)), contentAlignment = Alignment.Center) {
                            StreakFlame(cur, Modifier.size(76.dp), lit = Streaks.doneToday(data, now) || cur == 0)
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(if (cur == 0) "No streak yet" else "$cur-day streak", fontSize = 26.sp, fontWeight = FontWeight.ExtraBold, color = Color.White)
                            Text("${stage.name} · best $best", style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.88f))
                        }
                    }
                    if (next != null) {
                        Spacer(Modifier.height(14.dp))
                        val from = stage.days
                        Bar(((cur - from).toFloat() / (next.days - from)).coerceIn(0f, 1f), Color.White, height = 6.dp)
                        Text("${next.days - cur} more day${if (next.days - cur == 1) "" else "s"} to a ${next.name.lowercase()}",
                            style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.92f), modifier = Modifier.padding(top = 6.dp))
                    } else Text("The biggest flame there is. Keep it burning.", style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.92f), modifier = Modifier.padding(top = 12.dp))
                }
            }
        }
        item {
            Column(Modifier.padding(top = 16.dp)) { TodayStreakAction(data, feel, ui, close) }
        }
        item {
            Row(Modifier.fillMaxWidth().padding(top = 18.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Flames.stages.drop(1).forEach { f ->
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        StreakFlame(f.days, Modifier.size(30.dp), lit = best >= f.days)
                        Text("${f.days}", style = MaterialTheme.typography.labelSmall, color = if (best >= f.days) MaterialTheme.colorScheme.onSurface else extra.muted)
                    }
                }
            }
        }
        months.forEach { m ->
            item(key = m.toString()) { MonthArchive(m, days, now, data.settings.currency) { d -> feel.select(); ui.sheet(Sheet.Day(d)) } }
        }
        item {
            Text("Tap a day to see its receipt: what you spent, saved and paid, and that week's cart.",
                style = MaterialTheme.typography.bodySmall, color = extra.muted, textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 18.dp))
            GhostButton("Coins you've earned", Modifier.fillMaxWidth().padding(top = 14.dp)) { ui.go(Route.Coins) }
        }
    }
}

/** One month as a grid of little day cards, Monday first. */
@Composable
private fun MonthArchive(month: LocalDate, days: Map<Long, ArchiveDay>, now: Long, cur: String, onDay: (Long) -> Unit) {
    val first = month.toEpochDay()
    val len = month.lengthOfMonth()
    val kept = (0 until len).count { days[first + it]?.kept == true }
    Column(Modifier.padding(top = 26.dp)) {
        Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), verticalAlignment = Alignment.Bottom) {
            Text(month.month.getDisplayName(TextStyle.FULL, Locale.getDefault()) + " " + month.year,
                style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            Text("$kept day${if (kept == 1) "" else "s"} kept", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }
        Row(Modifier.fillMaxWidth().padding(bottom = 6.dp)) {
            "MTWTFSS".forEach { c -> Text(c.toString(), style = MaterialTheme.typography.labelSmall, color = extra.muted,
                textAlign = TextAlign.Center, modifier = Modifier.weight(1f)) }
        }
        val lead = month.dayOfWeek.value - 1
        val cells = lead + len
        for (r in 0 until (cells + 6) / 7) {
            Row(Modifier.fillMaxWidth().padding(bottom = 5.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                for (c in 0 until 7) {
                    val i = r * 7 + c - lead
                    val m = Modifier.weight(1f).aspectRatio(0.74f)
                    if (i < 0 || i >= len) Spacer(m)
                    else DayCard(first + i, days[first + i], now, cur, m) { onDay(first + i) }
                }
            }
        }
    }
}

/** A day in the archive: a little card with the date, and the day's cart picture or what it spent. */
@Composable
private fun DayCard(day: Long, info: ArchiveDay?, now: Long, cur: String, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(10.dp)
    val dom = LocalDate.ofEpochDay(day).dayOfMonth
    if (day > now) {
        Box(modifier.clip(shape).background(extra.panel.copy(alpha = 0.35f)).padding(5.dp)) {
            Text("$dom", style = MaterialTheme.typography.labelSmall, color = extra.muted.copy(alpha = 0.6f))
        }
        return
    }
    val kept = info?.kept == true
    val fg = if (kept) Color.White else MaterialTheme.colorScheme.onSurface
    Box(
        modifier.pressable(scaleTo = 0.9f, feedback = {}) { onClick() }.clip(shape)
            .then(if (kept) Modifier.background(Palette.Gradient) else Modifier.background(if (info?.empty != false) extra.panel.copy(alpha = 0.6f) else extra.panel))
            .then(when {
                day == now -> Modifier.border(2.dp, MaterialTheme.colorScheme.primary, shape)
                info?.excused == true -> Modifier.border(1.5.dp, extra.warn, shape)
                else -> Modifier
            })
            .semantics(mergeDescendants = true) {
                contentDescription = day.pretty() + (if (kept) ", streak kept" else "") +
                    (info?.takeIf { it.entries > 0 }?.let { ", spent ${it.spentCents / 100}" } ?: "")
            },
    ) {
        Text("$dom", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = if (info?.empty != false && !kept) extra.muted else fg,
            modifier = Modifier.padding(start = 5.dp, top = 3.dp))
        Box(Modifier.fillMaxSize().padding(top = 12.dp, bottom = 3.dp), contentAlignment = Alignment.Center) {
            when {
                info?.cartItem != null -> CartSticker(info.cartItem, 30.dp)
                (info?.spentCents ?: 0) > 0 -> Text(shortPesos(info!!.spentCents, cur), fontSize = 10.sp, fontWeight = FontWeight.Bold, color = fg, maxLines = 1)
                kept -> StreakFlame(3, Modifier.size(18.dp))
            }
        }
        if (info != null && info.cartCount > 1) Text("+${info.cartCount - 1}", fontSize = 8.sp, fontWeight = FontWeight.Bold, color = fg,
            modifier = Modifier.align(Alignment.BottomEnd).padding(end = 4.dp, bottom = 2.dp))
    }
}

/** ₱250, ₱1.2k, ₱15k: short enough for a day square. */
fun shortPesos(cents: Long, cur: String = "₱"): String {
    val p = cents / 100
    return when {
        p >= 100_000 -> "$cur${p / 1000}k"
        p >= 1_000 -> cur + "%.1f".format(Locale.US, p / 1000.0).removeSuffix(".0") + "k"
        else -> "$cur$p"
    }
}
