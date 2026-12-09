package app.bitz.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.bitz.LocalUi
import app.bitz.Route
import app.bitz.data.*
import app.bitz.jar.CoinArt
import app.bitz.jar.CoinFace

/** Streak, best, progress to the next coin, and a check-in for no-spend days. */
@Composable
fun StreakCard(data: AppData, modifier: Modifier = Modifier) {
    val feel = rememberFeel()
    val ui = LocalUi.current
    val cur = Streaks.current(data)
    val today = Streaks.doneToday(data)
    val next = Streaks.next(data)
    val symbol = data.settings.currency.trim().take(1).ifBlank { "₱" }
    HeroCard(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.LocalFireDepartment, null, tint = Color.White, modifier = Modifier.size(26.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("$cur-day streak", style = MaterialTheme.typography.headlineSmall, color = Color.White)
                }
                Text("Best: ${data.settings.bestStreak} day${if (data.settings.bestStreak == 1) "" else "s"}",
                    style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.85f), modifier = Modifier.padding(top = 2.dp))
            }
            if (next != null) SpinningCoin(CoinFace.Design(next.id, symbol), Modifier.size(64.dp))
        }
        if (next != null) {
            Spacer(Modifier.height(14.dp))
            val base = maxOf(cur, data.settings.bestStreak)
            Bar((base.toFloat() / next.days).coerceIn(0f, 1f), Color.White, height = 6.dp)
            Text("${next.days - base} more day${if (next.days - base == 1) "" else "s"} for the ${CoinArt.design(next.id).name.lowercase()}",
                style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.9f), modifier = Modifier.padding(top = 6.dp))
        } else Text("You've earned every coin. Keep the streak for bragging rights.", style = MaterialTheme.typography.bodySmall,
            color = Color.White.copy(alpha = 0.9f), modifier = Modifier.padding(top = 10.dp))
        Spacer(Modifier.height(14.dp))
        if (today) Text("Today counts ✓", style = MaterialTheme.typography.labelLarge, color = Color.White,
            modifier = Modifier.clip(CircleShape).background(Color.White.copy(alpha = 0.2f)).padding(horizontal = 12.dp, vertical = 7.dp))
        else if (Streaks.restDay(data)) Text("No allowance today: your streak rests", style = MaterialTheme.typography.labelLarge, color = Color.White)
        else if (Streaks.canCheckIn(data)) HeroPill("All done today? Keep it", solid = true) { if (Repo.checkIn()) { feel.coin(); ui.toast("All done. Streak kept!") } }
        else HeroPill("Do today's \"Did you do these?\"", solid = true) { ui.go(Route.Home) }
    }
}

/** Small streak pill for Home. */
@Composable
fun StreakPill(data: AppData, modifier: Modifier = Modifier) {
    val ui = LocalUi.current
    val cur = Streaks.current(data)
    val today = Streaks.doneToday(data)
    Row(
        modifier.clip(CircleShape).background(extra.tint).pressable(scaleTo = 0.95f) { ui.go(Route.Coins) }
            .padding(start = 10.dp, end = 14.dp, top = 7.dp, bottom = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.LocalFireDepartment, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(4.dp))
        Text(
            when {
                cur == 0 -> "Start a streak today"
                today -> "$cur-day streak"
                else -> "$cur-day streak · keep it today"
            },
            style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
        )
    }
}

/** "New coin unlocked!" with the coin spinning in. Shown once per unlock. */
@Composable
fun UnlockCelebration(data: AppData) {
    val id = data.settings.freshUnlocks.firstOrNull() ?: return
    val feel = rememberFeel()
    val reward = Streaks.rewards.firstOrNull { it.id == id }
    val symbol = data.settings.currency.trim().take(1).ifBlank { "₱" }
    val pop = remember(id) { Animatable(if (Motion.entrance) 0f else 1f) }
    LaunchedEffect(id) { feel.success(); pop.animateTo(1f, spring(dampingRatio = 0.6f, stiffness = 260f)) }
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f * pop.value.coerceIn(0f, 1f))).clickableNoRipple {},
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier.padding(28.dp).graphicsLayer { scaleX = 0.8f + 0.2f * pop.value; scaleY = 0.8f + 0.2f * pop.value; alpha = pop.value.coerceIn(0f, 1f) }
                .clip(RoundedCornerShape(32.dp)).background(MaterialTheme.colorScheme.background).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("NEW COIN UNLOCKED", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            SpinningCoin(CoinFace.Design(id, symbol), Modifier.padding(vertical = 18.dp).size(150.dp), periodMs = 2200)
            Text(CoinArt.design(id).name, style = MaterialTheme.typography.headlineMedium)
            Text((reward?.blurb ?: "") + ". It's in your jar now: watch for it.", style = MaterialTheme.typography.bodyMedium,
                color = extra.muted, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp))
            Spacer(Modifier.height(20.dp))
            PrimaryButton(if (data.settings.freshUnlocks.size > 1) "Next" else "Nice!", Modifier.fillMaxWidth()) {
                feel.coin()
                JarSims.get("main").kick(0.5f)
                Repo.update { d -> d.copy(settings = d.settings.copy(freshUnlocks = d.settings.freshUnlocks.drop(1))) }
            }
        }
    }
}

/** The streak drawn as money: one coin, a few coins, a stack, then peso bills, then a bundle of cash. */
@Composable
fun MoneyStageArt(stage: MoneyStage?, modifier: Modifier = Modifier, symbol: String = "₱", faded: Boolean = false) {
    val gold = Color(0xFFF5B533); val goldDark = Color(0xFFD9861A); val rim = Color(0xFFFFE08A)
    androidx.compose.foundation.layout.BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val art = maxWidth
        androidx.compose.foundation.Canvas(Modifier.fillMaxSize().graphicsLayer { alpha = if (faded) 0.28f else 1f }) {
            val w = size.width; val h = size.height
            fun coin(cx: Float, cy: Float, r: Float) {
                drawOval(goldDark, androidx.compose.ui.geometry.Offset(cx - r, cy - r * 0.55f + r * 0.18f), androidx.compose.ui.geometry.Size(r * 2, r * 1.1f))
                drawOval(gold, androidx.compose.ui.geometry.Offset(cx - r, cy - r * 0.55f), androidx.compose.ui.geometry.Size(r * 2, r * 1.1f))
                drawOval(rim, androidx.compose.ui.geometry.Offset(cx - r * 0.7f, cy - r * 0.38f), androidx.compose.ui.geometry.Size(r * 1.4f, r * 0.77f),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(r * 0.12f))
            }
            fun bill(x: Float, y: Float, bw: Float, bh: Float, c: Color, rot: Float = 0f) {
                rotate(rot, androidx.compose.ui.geometry.Offset(x + bw / 2, y + bh / 2)) {
                    drawRoundRect(c, androidx.compose.ui.geometry.Offset(x, y), androidx.compose.ui.geometry.Size(bw, bh),
                        androidx.compose.ui.geometry.CornerRadius(bh * 0.12f))
                    drawRoundRect(Color.White.copy(alpha = 0.55f), androidx.compose.ui.geometry.Offset(x + bh * 0.1f, y + bh * 0.1f),
                        androidx.compose.ui.geometry.Size(bw - bh * 0.2f, bh * 0.8f), androidx.compose.ui.geometry.CornerRadius(bh * 0.08f),
                        style = androidx.compose.ui.graphics.drawscope.Stroke(bh * 0.05f))
                    drawCircle(Color.White.copy(alpha = 0.6f), bh * 0.24f, androidx.compose.ui.geometry.Offset(x + bw * 0.72f, y + bh / 2))
                }
            }
            when (stage?.kind) {
                null -> drawCircle(Color.Gray.copy(alpha = 0.25f), w * 0.3f, center, style = androidx.compose.ui.graphics.drawscope.Stroke(w * 0.05f))
                MoneyStage.Kind.COIN -> coin(w / 2, h / 2, w * 0.3f)
                MoneyStage.Kind.COINS -> { coin(w * 0.34f, h * 0.6f, w * 0.22f); coin(w * 0.66f, h * 0.62f, w * 0.22f); coin(w * 0.5f, h * 0.38f, w * 0.22f) }
                MoneyStage.Kind.STACK -> for (i in 0 until 5) coin(w / 2, h * 0.75f - i * h * 0.11f, w * 0.3f)
                MoneyStage.Kind.BILL -> bill(w * 0.06f, h * 0.27f, w * 0.88f, h * 0.46f, Color(stage.color), -8f)
                MoneyStage.Kind.BUNDLE -> {
                    bill(w * 0.06f, h * 0.36f, w * 0.88f, h * 0.42f, Color(0xFFE2B634), 8f)
                    bill(w * 0.06f, h * 0.3f, w * 0.88f, h * 0.42f, Color(0xFF8C62C9), -4f)
                    bill(w * 0.06f, h * 0.24f, w * 0.88f, h * 0.42f, Color(stage.color), -12f)
                    drawRect(Color(0xFFF4E9D2), androidx.compose.ui.geometry.Offset(w * 0.42f, h * 0.2f), androidx.compose.ui.geometry.Size(w * 0.14f, h * 0.62f))
                }
            }
        }
        if (stage?.kind == MoneyStage.Kind.BILL && art >= 28.dp)
            Text("$symbol${stage.bill}", color = Color.White, maxLines = 1, softWrap = false,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = androidx.compose.ui.unit.TextUnit(art.value * (if (stage.bill >= 100) 0.17f else 0.2f), androidx.compose.ui.unit.TextUnitType.Sp),
                    fontWeight = androidx.compose.ui.text.font.FontWeight.Bold),
                modifier = Modifier.graphicsLayer { rotationZ = -8f; alpha = if (faded) 0.4f else 1f; translationX = -art.toPx() * 0.13f })
    }
}

/**
 * The streak on Home, under the jar's card: this month as a calendar of dots. A coin on each day you
 * kept it, a ring on today (tap it on a day with nothing spent), faint dots for the days ahead.
 * The money it has grown into sits in the corner. Tap the card for the whole journey and your coins.
 */
@Composable
fun StreakCalendar(data: AppData, modifier: Modifier = Modifier, brush: androidx.compose.ui.graphics.Brush? = null, radius: androidx.compose.ui.unit.Dp = 24.dp) {
    val ui = LocalUi.current
    val feel = rememberFeel()
    val now = today()
    val active = remember(data) { Streaks.activeDays(data) }
    val cur = Streaks.current(data, now)
    val done = now in active
    val rest = Streaks.restDay(data, now)
    val open = Streaks.canCheckIn(data, now)
    val todo = remember(data) { data.checkOffs(now).count { it.isForToday(now) } }
    // This week's loan payment: the pay day holds the streak until it's recorded.
    val week = remember(data) { data.planWeek(now) }
    val pending = week != null && week.isDue(now) && !week.jarShort
    val paused = Streaks.paused(data, now)
    val payCol = data.payPlan?.payDay?.takeIf { week != null }
    val amt = { v: Double -> money(v, data.settings.currency, false) }
    val stage = Streaks.stage(cur)
    val next = Streaks.nextStage(cur)
    val symbol = data.settings.currency.trim().take(1).ifBlank { "₱" }
    val warnColor = extra.warn
    // Days a weekly loan payment was recorded: the deepest orange.
    val payDays = remember(data) { data.activeRepayments().filter { it.kind == RepaymentKind.PLAN }.map { it.epochDay }.toSet() }
    BCard(
        modifier.then(if (pending || paused) Modifier.border(2.dp, warnColor, RoundedCornerShape(radius)) else Modifier),
        onClick = { ui.go(Route.Coins) }, brush = brush, radius = radius, padding = 18.dp,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(if (cur == 0) "No streak yet" else "$cur-day streak", style = MaterialTheme.typography.titleMedium, maxLines = 1)
                Text("${active.size} day${if (active.size == 1) "" else "s"} kept · best ${maxOf(data.settings.bestStreak, cur)}",
                    style = MaterialTheme.typography.labelSmall, color = extra.muted)
            }
            MoneyStageArt(stage ?: Streaks.stages.first(), Modifier.size(32.dp), symbol, faded = stage == null)
        }
        Spacer(Modifier.height(10.dp))
        val cartDays = remember(data.cart) { data.cart.map { it.epochDay }.toSet() }
        ContributionGrid(data, now, active, payDays, payCol, pending, paused, rest, warnColor, cartDays) { day ->
            feel.select(); ui.sheet(Sheet.Day(day))
        }
        Text(
            when {
                rest -> "No allowance today. Streak rests."
                paused -> "Paused: not enough for this week's loan payment yet"
                pending -> "Pay ${amt(week!!.left)} to your loans to keep it"
                !done && open -> "All done today? Tap today's square."
                cartDays.isNotEmpty() -> "Tap a day to see what you spent, saved and bought"
                !done -> "$todo to do today to keep it"
                next != null -> "${next.days - cur} day${if (next.days - cur == 1) "" else "s"} to " +
                    (if (next.kind == MoneyStage.Kind.BILL) "a $symbol${next.bill} bill" else next.name.lowercase())
                else -> "You made it to a cash bundle!"
            },
            style = MaterialTheme.typography.bodySmall,
            color = if (pending || paused) warnColor else if (!done && !rest) MaterialTheme.colorScheme.primary else extra.muted,
            maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp),
        )
    }
}

/**
 * GitHub-style grid: one column per week (oldest on the left, this week on the right), one row per
 * weekday, as many weeks as fit. Kept days are orange, kept loan pay days a deeper orange, paused or
 * grace days an orange outline, rest days (no allowance) a faint dash. Today has a ring; tap it once
 * everything is done.
 */
@Composable
private fun ContributionGrid(
    data: AppData, now: Long, active: Set<Long>, payDays: Set<Long>, payCol: Int?,
    pending: Boolean, paused: Boolean, rest: Boolean, warnColor: Color, cartDays: Set<Long>, onDay: (Long) -> Unit,
) {
    val cell = 13.dp; val gap = 3.dp; val labelW = 14.dp
    val orange = MaterialTheme.colorScheme.primary
    val empty = extra.panel
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val weeks = (((maxWidth - labelW) + gap) / (cell + gap)).toInt().coerceIn(4, 53)
        val thisMonday = now - (java.time.LocalDate.ofEpochDay(now).dayOfWeek.value - 1)
        val firstMonday = thisMonday - 7L * (weeks - 1)
        Column {
            // Month names over the week a month starts in.
            Row(Modifier.padding(start = labelW).height(14.dp)) {
                var last = -1
                for (w in 0 until weeks) {
                    val m = java.time.LocalDate.ofEpochDay(firstMonday + 7L * w).plusDays(6).monthValue
                    Box(Modifier.width(cell + gap)) {
                        if (m != last && w < weeks - 1) Text(
                            java.time.Month.of(m).getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.getDefault()),
                            style = MaterialTheme.typography.labelSmall, color = extra.muted, maxLines = 1, softWrap = false,
                            modifier = Modifier.wrapContentWidth(unbounded = true, align = Alignment.Start),
                        )
                    }
                    last = m
                }
            }
            for (r in 0 until 7) Row(Modifier.padding(top = if (r == 0) 2.dp else gap), verticalAlignment = Alignment.CenterVertically) {
                // M, W, F like GitHub; the loan pay day's row wears a small coin instead.
                Box(Modifier.width(labelW), contentAlignment = Alignment.CenterStart) {
                    if (payCol == r + 1) DayCoin(Modifier.size(9.dp).semantics { contentDescription = "Loan pay day" })
                    else if (r % 2 == 0 && r < 6) Text("MTWTFSS"[r].toString(), style = MaterialTheme.typography.labelSmall, color = extra.muted)
                }
                for (w in 0 until weeks) {
                    val day = firstMonday + 7L * w + r
                    val shape = RoundedCornerShape(3.dp)
                    // Every day up to today opens that day; a day with something in the cart has a dot.
                    val m = Modifier.padding(end = gap).size(cell).pressable(scaleTo = 0.8f, feedback = {}) { onDay(day) }.clip(shape)
                        .then(if (day in cartDays) Modifier.cartDot(if (day in active) extra.onInk else orange) else Modifier)
                    when {
                        day > now -> Spacer(Modifier.padding(end = gap).size(cell))
                        day == now -> Box(
                            Modifier.padding(end = gap).size(cell).pressable(scaleTo = 0.8f) { onDay(day) }
                                .then(if (day in cartDays) Modifier.cartDot(if (day in active) extra.onInk else orange) else Modifier)
                                .clip(shape).background(if (day in active) orange else empty)
                                .border(2.dp, if (rest) extra.hairline else if (pending || paused) warnColor else orange, shape)
                                .semantics { contentDescription = if (rest) "Today: no allowance, streak rests" else if (pending) "Today: loan payment first" else "Today: tap once everything is done" },
                        )
                        day in active -> Box(m.background(if (day in payDays) Palette.Burnt else orange))
                        !Streaks.counts(data, day) -> Box(m.background(empty.copy(alpha = 0.45f)))
                        Streaks.excused(data, day) -> Box(m.border(1.5.dp, warnColor, shape).semantics { contentDescription = "Paused" })
                        else -> Box(m.background(empty))
                    }
                }
            }
            // Legend, like GitHub's "Less … More".
            Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                Text("Missed", style = MaterialTheme.typography.labelSmall, color = extra.muted)
                listOf(empty, orange, Palette.Burnt).forEach { c ->
                    Box(Modifier.padding(start = 3.dp).size(9.dp).clip(RoundedCornerShape(2.dp)).background(c))
                }
                Text(" Kept · paid", style = MaterialTheme.typography.labelSmall, color = extra.muted)
            }
        }
    }
}

/** A small dot in a calendar square: something went in the cart that day. */
private fun Modifier.cartDot(color: Color) = drawWithContent {
    drawContent()
    drawCircle(color, size.minDimension * 0.17f, center)
}

/** A little gold coin: one day kept. */
@Composable
private fun DayCoin(modifier: Modifier) = androidx.compose.foundation.Canvas(modifier) {
    val r = size.minDimension / 2
    drawCircle(Color(0xFFD9861A), r, center.copy(y = center.y + r * 0.12f))
    drawCircle(Color(0xFFF5B533), r * 0.94f, center)
    drawCircle(Color(0xFFFFE08A), r * 0.6f, center, style = androidx.compose.ui.graphics.drawscope.Stroke(r * 0.16f))
}

/** Every stage from one coin to cash, the ones reached in colour. For the Coins screen. */
@Composable
fun MoneyJourney(data: AppData, modifier: Modifier = Modifier) {
    val cur = Streaks.current(data)
    val best = maxOf(cur, data.settings.bestStreak)
    val symbol = data.settings.currency.trim().take(1).ifBlank { "₱" }
    BCard(modifier, padding = 0.dp) {
        Row(Modifier.horizontalScroll(androidx.compose.foundation.rememberScrollState()).padding(horizontal = 14.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Streaks.stages.forEach { st ->
                val reached = st.days <= best
                val now = Streaks.stage(cur) == st
                Column(
                    Modifier.width(64.dp).clip(RoundedCornerShape(18.dp)).background(if (now) extra.tint else Color.Transparent)
                        .then(if (now) Modifier.border(1.5.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(18.dp)) else Modifier)
                        .padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    MoneyStageArt(st, Modifier.size(48.dp), symbol, faded = !reached)
                    Text(if (st.kind == MoneyStage.Kind.BILL) "$symbol${st.bill}" else st.name.removePrefix("A ").replaceFirstChar { it.uppercase() },
                        style = MaterialTheme.typography.labelSmall, maxLines = 1, color = if (reached) MaterialTheme.colorScheme.onSurface else extra.muted)
                    Text("${st.days} day${if (st.days == 1) "" else "s"}", style = MaterialTheme.typography.labelSmall,
                        color = if (reached) MaterialTheme.colorScheme.primary else extra.muted)
                }
            }
        }
    }
}
