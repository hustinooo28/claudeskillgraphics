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
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.Icon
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
    // The dot means one thing you can act on: a streak that ends tonight unless you log, or a new medal to see.
    // A brand-new user has no streak to lose, so no dot.
    val needsYou = remember(data) { cur > 0 && !done && !Streaks.restDay(data) }
    Box(modifier) {
        Row(
            Modifier.height(44.dp).pressable(scaleTo = 0.9f) { ui.go(Route.Streak) }.lift(CircleShape, 6.dp).clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainer).padding(start = 10.dp, end = 14.dp)
                .semantics(mergeDescendants = true) { contentDescription = "$cur-day streak, ${Ranks.medals[Ranks.rank(data)].name}. Open your streak and rank." },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Same height and padding as the Ask Bitzy pill next to it. The flame is drawn low and narrow in
            // its box, so it is lifted onto the number's centre line and the number tucked in beside it,
            // leaving even gaps flame | number | medal.
            StreakFlame(cur, Modifier.offset(y = (-2.5).dp).size(26.dp), lit = done || cur == 0)
            Text("$cur", fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(start = 2.dp))
            // The medal's plate sits below the centre of its box (room for the crest), so lift it onto the same line.
            MedalArt(Ranks.rank(data), Modifier.padding(start = 6.dp).offset(y = (-2.75).dp).size(30.dp))
        }
        if (needsYou || data.settings.rankSeen in 0 until Ranks.rank(data)) Box(Modifier.align(Alignment.TopEnd).size(12.dp).clip(CircleShape).background(MaterialTheme.colorScheme.background).padding(2.dp)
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
fun StreakScreen(data: AppData, calendarOpen: Boolean = false) {
    val ui = LocalUi.current
    val feel = rememberFeel()
    val now = today()
    val cur = Streaks.current(data, now)
    var open by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(calendarOpen) }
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
            // The flame, the number, this week: the streak at a glance. No text to read.
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                StreakFlame(cur, Modifier.size(170.dp), lit = Streaks.doneToday(data, now) || cur == 0)
                Text("$cur", fontSize = 88.sp, fontWeight = FontWeight.Black, lineHeight = 90.sp,
                    style = androidx.compose.ui.text.TextStyle(brush = Brush.verticalGradient(listOf(Color(0xFFFFA53A), Palette.Orange))))
                Text("day streak", fontSize = 26.sp, fontWeight = FontWeight.ExtraBold, color = Palette.Orange)
                if (cur == 0) Text("Record an expense today to start it.", style = MaterialTheme.typography.bodyMedium,
                    color = extra.muted, modifier = Modifier.padding(top = 6.dp))
                Spacer(Modifier.height(26.dp))
                // The week is the way into the calendar: tap it to open every month, tap again to close.
                Column(Modifier.clip(RoundedCornerShape(24.dp)).pressable(scaleTo = 0.97f) { feel.select(); open = !open }
                    .semantics { contentDescription = if (open) "Hide the calendar" else "Show the calendar" }.padding(6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    WeekRow(remember(data) { data.streakWeek(now) })
                    Icon(if (open) androidx.compose.material.icons.Icons.Outlined.ExpandLess else androidx.compose.material.icons.Icons.Outlined.ExpandMore,
                        null, Modifier.padding(top = 2.dp).size(22.dp), tint = extra.muted)
                }
                Spacer(Modifier.height(8.dp))
                TodayPoints(data, now)
            }
        }
        // Streak, points, medal, rewards: one path. Each kept day earns points, points climb the medals,
        // and every medal unlocks a coin or a jar.
        item { RankCard(data, Modifier.padding(top = 22.dp)) }
        item { RewardsStrip(data, Modifier.padding(top = 14.dp)) }
        item { Spacer(Modifier.height(8.dp)) }
        // The month calendar stays out of the way until the week above is tapped.
        if (open) {
            months.forEach { m ->
                item(key = m.toString()) { MonthArchive(m, days, now, data.settings.currency) { d -> feel.select(); ui.sheet(Sheet.Day(d)) } }
            }
            item {
                Text("Tap a day to see its receipt: what you spent, saved and paid, and that week's cart.",
                    style = MaterialTheme.typography.bodySmall, color = extra.muted, textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(top = 18.dp))
            }
        }
        item {
            GhostButton("Your coins and jars", Modifier.fillMaxWidth().padding(top = 14.dp)) { ui.go(Route.Coins) }
        }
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
                    val m = Modifier.weight(1f).aspectRatio(0.86f)
                    if (i < 0 || i >= len) Spacer(m)
                    else DayCard(first + i, days[first + i], now, cur, m) { onDay(first + i) }
                }
            }
        }
    }
}

/**
 * A day in the archive: just the date, orange when the streak was kept. No preview: tap it to see
 * that day and its week's basket.
 */
@Composable
private fun DayCard(day: Long, info: ArchiveDay?, now: Long, cur: String, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(10.dp)
    val dom = LocalDate.ofEpochDay(day).dayOfMonth
    if (day > now) {
        Box(modifier.clip(shape).background(extra.panel.copy(alpha = 0.35f)), contentAlignment = Alignment.Center) {
            Text("$dom", style = MaterialTheme.typography.labelMedium, color = extra.muted.copy(alpha = 0.6f))
        }
        return
    }
    val kept = info?.kept == true
    Box(
        modifier.pressable(scaleTo = 0.9f, feedback = {}) { onClick() }.clip(shape)
            .then(if (kept) Modifier.background(Palette.Gradient) else Modifier.background(MaterialTheme.colorScheme.surfaceContainerHighest))
            .then(when {
                day == now -> Modifier.border(2.dp, MaterialTheme.colorScheme.primary, shape)
                info?.excused == true -> Modifier.border(1.5.dp, extra.warn, shape)
                else -> Modifier
            })
            .semantics(mergeDescendants = true) { contentDescription = day.pretty() + if (kept) ", streak kept" else "" },
        contentAlignment = Alignment.Center,
    ) {
        Text("$dom", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold,
            color = if (kept) Color.White else MaterialTheme.colorScheme.onSurface)
    }
}
