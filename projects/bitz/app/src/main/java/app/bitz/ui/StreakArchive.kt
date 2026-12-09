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
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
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

/** A flame's colours: the rim, the inside (top to bottom) and the drop in its heart. */
private class FlamePaint(val rim: Color, val top: Color, val bottom: Color, val core: Color)

private fun flamePaint(level: Int): FlamePaint = when (level) {
    0 -> FlamePaint(Color(0xFFD9D4D0), Color(0xFFB9B1AB), Color(0xFFCFC8C2), Color(0xFFF1EEEC))
    1, 2 -> FlamePaint(Color(0xFFFFC233), Color(0xFFFF6A2B), Color(0xFFFF9A2E), Color(0xFFFFF8EE))
    3 -> FlamePaint(Color(0xFFFFC233), Color(0xFFF2482A), Color(0xFFFF8A1F), Color(0xFFFFF8EE))
    4 -> FlamePaint(Color(0xFFFFB21E), Color(0xFFE0301E), Color(0xFFFF7A1A), Color(0xFFFFF3D6))
    5 -> FlamePaint(Color(0xFFFFC233), Color(0xFF2F7BFF), Color(0xFF66C2FF), Color(0xFFFFFFFF))
    6 -> FlamePaint(Color(0xFFFF8BC2), Color(0xFF8A2BE2), Color(0xFFD14DFF), Color(0xFFFFFFFF))
    else -> FlamePaint(Color(0xFFFFE066), Color(0xFFFF9900), Color(0xFFFFC21A), Color(0xFFFFFFFF))
}

/**
 * A round-bottomed flame with its tip curling to one side and a smaller lick on the other
 * shoulder. [r] is the radius of the round bottom, centred at ([cx], [cy]); [sway] bends the tips.
 */
private fun chunkyFlame(cx: Float, cy: Float, r: Float, height: Float, sway: Float): Path = Path().apply {
    val tipX = cx + r * (0.18f + 0.22f * sway); val tipY = cy - height
    val lickX = cx - r * (0.78f + 0.08f * sway); val lickY = cy - height * 0.62f
    moveTo(tipX, tipY)
    // Right side down to the round bottom.
    cubicTo(tipX + r * 0.55f, tipY + height * 0.3f, cx + r * 1.02f, cy - r * 0.95f, cx + r, cy)
    arcTo(androidx.compose.ui.geometry.Rect(cx - r, cy - r, cx + r, cy + r), 0f, 180f, false)
    // Left side up to the small lick, a dip, then the main tip.
    cubicTo(cx - r * 1.02f, cy - r * 0.55f, lickX - r * 0.12f, lickY + height * 0.2f, lickX, lickY)
    cubicTo(lickX + r * 0.25f, lickY + height * 0.12f, cx - r * 0.35f, cy - height * 0.5f, cx - r * 0.2f, cy - height * 0.55f)
    cubicTo(cx - r * 0.15f, tipY + height * 0.3f, tipX - r * 0.35f, tipY + height * 0.12f, tipX, tipY)
    close()
}

/** The drop of light in the flame's heart. */
private fun drop(cx: Float, cy: Float, r: Float): Path = Path().apply {
    moveTo(cx, cy - r * 1.7f)
    cubicTo(cx + r * 0.5f, cy - r * 1.1f, cx + r, cy - r * 0.6f, cx + r, cy)
    arcTo(androidx.compose.ui.geometry.Rect(cx - r, cy - r, cx + r, cy + r), 0f, 180f, false)
    cubicTo(cx - r, cy - r * 0.6f, cx - r * 0.5f, cy - r * 1.1f, cx, cy - r * 1.7f)
    close()
}

/**
 * The streak's flame: chunky and friendly, with a soft shadow, and always moving a little. It grows
 * with the streak ([Flames]): an ember at 0 days, bigger each stage, sparks from the bonfire on,
 * then blue, purple and gold. Faded when today isn't kept yet.
 */
@Composable
fun StreakFlame(days: Int, modifier: Modifier = Modifier, lit: Boolean = true) {
    val level = Flames.stage(days).level
    val anim = rememberInfiniteTransition(label = "flame")
    val t by anim.animateFloat(0f, 1f, infiniteRepeatable(tween(if (level == 0) 2800 else 1400, easing = LinearEasing), RepeatMode.Restart), label = "flameT")
    val c = flamePaint(level)
    Canvas(modifier.semantics { contentDescription = "${Flames.stage(days).name}, $days-day streak" }) {
        val w = size.width; val h = size.height
        val a = (2 * PI * t).toFloat()
        val alpha = if (lit || level == 0) 1f else 0.82f
        val grow = when (level) { 0 -> 0.62f; 1 -> 0.72f; 2 -> 0.8f; 3 -> 0.88f; 4 -> 0.94f; else -> 1f }
        val r = w * 0.34f * grow
        // Squash and stretch: the flame breathes.
        val breathe = 1f + (if (level == 0) 0.015f else 0.045f) * sin(a)
        val fh = h * 0.78f * grow * breathe
        val cy = h * 0.86f - r * 0.35f
        val cx = w / 2
        val sway = 0.5f * sin(a) + 0.2f * sin(a * 3)
        // Soft shadow under it.
        drawOval(c.rim.copy(alpha = 0.32f * alpha), Offset(cx - r * 1.05f, h * 0.86f), androidx.compose.ui.geometry.Size(r * 2.1f, h * 0.1f))
        if (level >= 4) drawCircle(Brush.radialGradient(listOf(c.rim.copy(alpha = 0.35f * alpha), Color.Transparent), Offset(cx, cy - fh * 0.35f), r * 2f),
            r * 2f, Offset(cx, cy - fh * 0.35f))
        // Rim, inside, heart.
        drawPath(chunkyFlame(cx, cy, r, fh, sway), c.rim.copy(alpha = alpha))
        val ir = r * 0.74f
        drawPath(chunkyFlame(cx, cy + r * 0.06f, ir, fh * 0.74f, sway * 0.8f + 0.1f * sin(a * 2)),
            Brush.verticalGradient(listOf(c.top.copy(alpha = alpha), c.bottom.copy(alpha = alpha)), cy - fh * 0.75f, cy + ir))
        if (level > 0) drawPath(drop(cx + r * 0.02f * sway, cy + r * 0.1f, r * 0.3f * (1f + 0.05f * sin(a * 2))), c.core.copy(alpha = alpha))
        if (level >= 4) sparks(level, t, w, cy - r * 0.2f, fh, c.rim, alpha)
    }
}

private fun DrawScope.sparks(level: Int, t: Float, w: Float, bottom: Float, fh: Float, c: Color, dim: Float) {
    val n = level - 1
    for (i in 0 until n) {
        val p = (t + i.toFloat() / n) % 1f
        val x = w / 2 + sin((p * 3 + i) * 2.1f) * w * 0.34f
        val y = bottom - fh * (0.55f + p * 0.55f)
        drawCircle(c.copy(alpha = (1f - p) * dim), w * 0.03f * (1.2f - p), Offset(x, y))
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
        item { Row(Modifier.padding(top = 8.dp)) { RoundIcon(androidx.compose.material.icons.Icons.AutoMirrored.Outlined.ArrowBack, "Back", onClick = ui.back) } }
        item {
            // The flame, the number, this week, one line: the streak at a glance.
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                StreakFlame(cur, Modifier.size(170.dp), lit = Streaks.doneToday(data, now) || cur == 0)
                Text("$cur", fontSize = 88.sp, fontWeight = FontWeight.Black, lineHeight = 90.sp,
                    style = androidx.compose.ui.text.TextStyle(brush = Brush.verticalGradient(listOf(Color(0xFFFFA53A), Palette.Orange))))
                Text("day streak", fontSize = 26.sp, fontWeight = FontWeight.ExtraBold, color = Palette.Orange)
                Spacer(Modifier.height(26.dp))
                WeekRow(remember(data) { data.streakWeek(now) })
                Spacer(Modifier.height(20.dp))
                Text(streakLine(cur, Streaks.doneToday(data, now), stage, next, data.streakWeek(now).count { it.kept }),
                    style = MaterialTheme.typography.bodyLarge, color = extra.muted, textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 12.dp))
                Text("Best: $best day${if (best == 1) "" else "s"} · ${stage.name}", style = MaterialTheme.typography.labelMedium,
                    color = extra.muted, modifier = Modifier.padding(top = 8.dp))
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

/** What the streak screen says under the week: one encouraging line, the key words in orange. */
private fun streakLine(cur: Int, done: Boolean, stage: FlameStage, next: FlameStage?, keptThisWeek: Int): androidx.compose.ui.text.AnnotatedString =
    androidx.compose.ui.text.buildAnnotatedString {
        val hi = androidx.compose.ui.text.SpanStyle(color = Palette.Orange, fontWeight = FontWeight.Bold)
        fun bold(s: String) { pushStyle(hi); append(s); pop() }
        when {
            cur == 0 -> { append("Finish today's to-dos to "); bold("light your flame"); append(".") }
            !done -> { append("Finish today's to-dos to keep your "); bold("$cur-day streak"); append(" going.") }
            keptThisWeek >= 7 -> { append("A "); bold("perfect week"); append("! Every day kept.") }
            next != null -> { append("Today counts. "); bold("${next.days - cur} more day${if (next.days - cur == 1) "" else "s"}"); append(" to a ${next.name.lowercase()}.") }
            else -> { append("You've reached the "); bold(stage.name.lowercase()); append(". Keep it burning.") }
        }
    }

/** This week, Monday to Sunday: kept days next to each other join into one orange pill with ticks. */
@Composable
private fun WeekRow(week: List<WeekDot>) {
    val dot = 40.dp; val gap = 8.dp
    val runs = keptRuns(week)
    val idle = MaterialTheme.colorScheme.surfaceContainerHighest
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
            week.forEach { w ->
                Text(LocalDate.ofEpochDay(w.day).dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault()).take(2),
                    style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
                    color = if (w.today) Palette.Orange else extra.muted, modifier = Modifier.width(dot))
            }
        }
        Spacer(Modifier.height(8.dp))
        Box {
            // Empty days, today's ring and rest days.
            Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                week.forEach { w ->
                    Box(Modifier.size(dot).clip(CircleShape).background(idle)
                        .then(if (w.today && !w.kept) Modifier.border(3.dp, Palette.Orange, CircleShape) else Modifier)
                        .then(if (w.excused) Modifier.border(2.dp, extra.warn, CircleShape) else Modifier))
                }
            }
            // Kept days: one pill per run, with a gold edge.
            runs.forEach { run ->
                val n = run.last - run.first + 1
                Row(
                    Modifier.offset(x = (dot + gap) * run.first - 4.dp, y = (-4).dp)
                        .width(dot * n + gap * (n - 1) + 8.dp).height(dot + 8.dp)
                        .clip(CircleShape).background(Color(0xFFFFC233)).padding(4.dp)
                        .clip(CircleShape).background(Brush.verticalGradient(listOf(Palette.Orange, Palette.OrangeBright))),
                    horizontalArrangement = Arrangement.spacedBy(gap),
                ) {
                    repeat(n) {
                        Box(Modifier.size(dot), contentAlignment = Alignment.Center) {
                            androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Outlined.Check, "Kept",
                                tint = Color.White, modifier = Modifier.size(22.dp))
                        }
                    }
                }
            }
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
