package app.bitz.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.bitz.LocalUi
import app.bitz.Route
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import app.bitz.jar.CoinFace
import app.bitz.data.*
import app.bitz.jar.CoinArt
import kotlin.math.cos
import kotlin.math.sin

/** Colours for a medal tier: highlight, face, edge, inner plate, numeral. */
private class MedalPaint(val light: Color, val face: Color, val edge: Color, val inner: Color, val text: Color, val glow: Color)

private fun paintFor(tier: Ranks.Tier, locked: Boolean): MedalPaint = when {
    locked -> MedalPaint(Color(0xFFD9D6DE), Color(0xFFB9B5C0), Color(0xFF8E8A96), Color(0xFFA19DAA), Color(0xFFE9E7EE), Color.Transparent)
    tier == Ranks.Tier.COPPER -> MedalPaint(Color(0xFFFF9C7A), Color(0xFFE2603F), Color(0xFF9E3322), Color(0xFFC04630), Color(0xFFFFD9CB), Color(0x55FF6B4A))
    tier == Ranks.Tier.VIOLET -> MedalPaint(Color(0xFFDCD6FF), Color(0xFFA897F5), Color(0xFF6150C4), Color(0xFF7C69E2), Color(0xFFF1EEFF), Color(0x669D8DF1))
    else -> MedalPaint(Color(0xFFFFE58A), Color(0xFFF8B52A), Color(0xFFBD720A), Color(0xFFE88F14), Color(0xFFFFF1C2), Color(0x88FFC233))
}

/** How dressed-up a medal is: wing size (0 = none), a small crest, a crown. Grows within each tier. */
private fun ornaments(i: Int): Triple<Int, Boolean, Boolean> = when (i) {
    0 -> Triple(0, false, false)
    1 -> Triple(1, false, false)
    2 -> Triple(1, true, false)
    3 -> Triple(1, false, false)
    4 -> Triple(1, true, false)
    5 -> Triple(2, true, false)
    6 -> Triple(1, false, false)
    7 -> Triple(1, true, false)
    8 -> Triple(2, true, false)
    else -> Triple(3, false, true)
}

/** A rank medal: a hexagon plate with the numeral, wings and a crest as the ranks climb. */
@Composable
fun MedalArt(index: Int, modifier: Modifier = Modifier, locked: Boolean = false) {
    val m = Ranks.medals[index.coerceIn(0, Ranks.medals.lastIndex)]
    val p = paintFor(m.tier, locked)
    val (wings, crest, crown) = ornaments(index)
    BoxWithConstraints(modifier.semantics { contentDescription = "${m.name} medal" + if (locked) ", locked" else "" }, contentAlignment = Alignment.Center) {
        val side = minOf(maxWidth, maxHeight)
        Canvas(Modifier.fillMaxSize()) { drawMedal(p, wings, crest, crown) }
        val px = with(LocalDensity.current) { (side.toPx() * if (m.numeral.length > 2) 0.15f else 0.19f).toSp() }
        Text(m.numeral, color = p.text, textAlign = TextAlign.Center, modifier = Modifier.offset(y = side * 0.02f),
            style = TextStyle(fontSize = px, fontWeight = FontWeight.Black, shadow = Shadow(p.edge, Offset(0f, 2f), 2f)))
    }
}

private fun hexagon(c: Offset, r: Float): Path = Path().apply {
    for (k in 0..5) {
        val a = Math.toRadians(-90.0 + 60.0 * k)
        val x = c.x + r * cos(a).toFloat(); val y = c.y + r * sin(a).toFloat()
        if (k == 0) moveTo(x, y) else lineTo(x, y)
    }
    close()
}

private fun DrawScope.drawMedal(p: MedalPaint, wings: Int, crest: Boolean, crown: Boolean) {
    val s = size.minDimension
    val c = Offset(size.width / 2f, size.height / 2f + s * 0.04f)
    val r = s * 0.3f
    if (p.glow.alpha > 0f) drawCircle(Brush.radialGradient(listOf(p.glow, Color.Transparent), c, s * 0.5f), s * 0.5f, c)
    // Wings: layered feathers on both sides, bigger as the rank climbs.
    if (wings > 0) for (side in listOf(-1f, 1f)) {
        val n = wings + 1
        for (k in 0 until n) {
            val len = s * (0.2f + 0.045f * wings) * (1f - k * 0.16f)
            val th = s * (0.085f + 0.01f * wings)
            val cx = c.x + side * (r * 0.78f + len * 0.42f)
            val cy = c.y - s * 0.06f + k * th * 0.9f
            rotate(side * (-28f + k * 18f), Offset(cx, cy)) {
                drawOval(p.edge, Offset(cx - len / 2f, cy - th / 2f + s * 0.012f), Size(len, th))
                drawOval(Brush.verticalGradient(listOf(p.light, p.face), cy - th / 2f, cy + th / 2f), Offset(cx - len / 2f, cy - th / 2f), Size(len, th))
            }
        }
    }
    // Crest: three short points behind the top; a crown on the top medal.
    if (crest || crown) {
        val top = c.y - r
        val w = if (crown) s * 0.36f else s * 0.24f
        val h = if (crown) s * 0.2f else s * 0.12f
        val path = Path().apply {
            moveTo(c.x - w / 2f, top + h * 0.6f)
            lineTo(c.x - w / 2f, top - h * 0.55f); lineTo(c.x - w / 4f, top - h * 0.05f)
            lineTo(c.x, top - h); lineTo(c.x + w / 4f, top - h * 0.05f)
            lineTo(c.x + w / 2f, top - h * 0.55f); lineTo(c.x + w / 2f, top + h * 0.6f); close()
        }
        drawPath(path, p.edge)
        drawPath(path, Brush.verticalGradient(listOf(p.light, p.face), top - h, top + h * 0.6f))
        if (crown) listOf(-0.5f, 0f, 0.5f).forEach { fx ->
            val y = if (fx == 0f) top - h else top - h * 0.55f
            drawCircle(p.light, s * 0.025f, Offset(c.x + fx * w, y))
        }
    }
    // Plate: edge, bevelled face, inner plate.
    drawPath(hexagon(c + Offset(0f, s * 0.025f), r), p.edge)
    drawPath(hexagon(c, r), Brush.verticalGradient(listOf(p.light, p.face), c.y - r, c.y + r))
    drawPath(hexagon(c, r * 0.74f), p.edge.copy(alpha = 0.55f))
    drawPath(hexagon(c + Offset(0f, s * 0.008f), r * 0.68f), Brush.verticalGradient(listOf(p.inner, p.face), c.y - r * 0.7f, c.y + r * 0.7f))
    drawPath(hexagon(c, r * 0.96f), Color.White.copy(alpha = 0.25f), style = Stroke(s * 0.012f))
}

/** What a medal unlocks, in words ("Star coin, Milk bottle"). */
fun rewardText(i: Int): String {
    val r = Ranks.rewards[i]
    val parts = r.coins.map { CoinArt.design(it).name } + r.shapes.map { shapeName(it) }
    return if (i == 0) "Glass jar and the classic coin" else parts.joinToString(", ")
}

fun shapeName(s: JarShape): String = when (s) {
    JarShape.JAR -> "Glass jar"
    JarShape.BOTTLE -> "Soda bottle"
    JarShape.MILK -> "Milk bottle"
    JarShape.FLASK -> "Flask"
    JarShape.TALL -> "Tall bottle"
    JarShape.SQUARE -> "Square bottle"
}

/** Your medal, points and how far to the next one. On the streak screen. */
@Composable
fun RankCard(data: AppData, modifier: Modifier = Modifier) {
    val ui = LocalUi.current
    val rank = Ranks.rank(data)
    val medal = Ranks.medals[rank]
    val pts = Ranks.points(data)
    val next = Ranks.next(data)
    val prog = Ranks.progress(data)
    BCard(modifier, onClick = { ui.sheet(Sheet.RankList) }, padding = 18.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            MedalArt(rank, Modifier.size(84.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(medal.name, style = MaterialTheme.typography.titleLarge)
                Text("%,d points".format(pts), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
            }
        }
        if (next != null) {
            Spacer(Modifier.height(12.dp))
            val from = medal.points; val span = (next.points - from).coerceAtLeast(1)
            Bar(((pts - from).toFloat() / span).coerceIn(0f, 1f), height = 6.dp)
            val left = next.points - pts
            Text(
                if (left > 0) "%,d more points for ${next.name}".format(left) else "Points done for ${next.name}",
                style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp),
            )
            next.condition?.let { cond ->
                val ok = next.met(prog)
                Text((if (ok) "✓ " else "Also: ") + cond, style = MaterialTheme.typography.bodySmall,
                    color = if (ok) extra.positive else extra.muted)
            }
            Text("Unlocks: " + rewardText(rank + 1), style = MaterialTheme.typography.bodySmall, color = extra.muted)
        } else Text("Top rank. Every coin and jar is yours.", style = MaterialTheme.typography.bodySmall, color = extra.muted,
            modifier = Modifier.padding(top = 8.dp))
        Text("See all ranks", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 10.dp))
    }
}

/** All ten medals, what each needs and unlocks, and how points are earned. */
@Composable
fun RanksSheet(data: AppData) {
    val rank = Ranks.rank(data)
    val prog = Ranks.progress(data)
    FormTitle("Ranks", "Good money habits earn points. Each medal unlocks something for your jar.")
    Text("%,d points".format(prog.points), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
    Spacer(Modifier.height(8.dp))
    Ranks.medals.forEachIndexed { i, m ->
        val got = i <= rank
        Row(
            Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(18.dp))
                .background(if (i == rank) extra.tint else Color.Transparent).padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MedalArt(i, Modifier.size(58.dp), locked = !got)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(m.name, style = MaterialTheme.typography.titleSmall)
                Text(listOfNotNull(if (m.points == 0) "Where everyone starts" else "%,d points".format(m.points), m.condition).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall, color = extra.muted)
                Text(rewardText(i), style = MaterialTheme.typography.labelMedium, color = if (got) MaterialTheme.colorScheme.primary else extra.muted)
            }
            if (got) Icon(Icons.Outlined.Check, "Reached", tint = extra.positive, modifier = Modifier.size(20.dp))
            else Icon(Icons.Outlined.Lock, "Locked", tint = extra.muted, modifier = Modifier.size(18.dp))
        }
    }
    Spacer(Modifier.height(14.dp))
    Text("How to earn points", style = MaterialTheme.typography.titleMedium)
    Spacer(Modifier.height(6.dp))
    Ranks.howToEarn.forEach { (what, pts) ->
        Row(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
            Text(what, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            Text("+$pts", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }
    }
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
        Text("Streak milestones (3, 7, 14… 100 days)", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Text("+20 to +700", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
    }
    Text("Each thing counts once, and points stay even if you delete a record later. Points are just for fun: they never change your money. Medals you reach are yours to keep.",
        style = MaterialTheme.typography.bodySmall, color = extra.muted, modifier = Modifier.padding(top = 8.dp))
}

/** "New rank!" with the medal popping in. Shown once per new medal, on the streak screen. */
@Composable
fun RankCelebration(data: AppData) {
    val rank = Ranks.rank(data)
    if (data.settings.rankSeen !in 0 until rank) return
    val shown = data.settings.rankSeen + 1
    val feel = rememberFeel()
    val pop = remember(shown) { Animatable(if (Motion.entrance) 0f else 1f) }
    LaunchedEffect(shown) { feel.success(); pop.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = 240f)) }
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f * pop.value.coerceIn(0f, 1f))).clickableNoRipple {},
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier.padding(28.dp).graphicsLayer { scaleX = 0.8f + 0.2f * pop.value; scaleY = 0.8f + 0.2f * pop.value; alpha = pop.value.coerceIn(0f, 1f) }
                .clip(RoundedCornerShape(32.dp)).background(MaterialTheme.colorScheme.background).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("NEW RANK", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            MedalArt(shown, Modifier.padding(vertical = 14.dp).size(170.dp).graphicsLayer { rotationZ = (1f - pop.value) * -20f })
            Text(Ranks.medals[shown].name, style = MaterialTheme.typography.headlineMedium)
            Text("Unlocked: " + rewardText(shown), style = MaterialTheme.typography.bodyMedium, color = extra.muted,
                textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp))
            Spacer(Modifier.height(20.dp))
            PrimaryButton(if (shown < rank) "Next" else "Nice!", Modifier.fillMaxWidth()) {
                feel.coin()
                Repo.update { d -> d.copy(settings = d.settings.copy(rankSeen = shown)) }
            }
        }
    }
}

/** The line on today's points: earned, resting, or what today's streak goal still needs. */
fun todayPointsText(data: AppData, now: Long = today()): String {
    val got = (data.settings.points["d:$now"] ?: 0) + (data.settings.points["s:$now"] ?: 0)
    // Today's points come with today's streak goal, so say what that goal is: updating the jar, or
    // (when Bitz or you set a daily saving goal) saving that much to a savings goal.
    val target = Streaks.saveTarget(data, now)
    val cur = data.settings.currency
    return when {
        got > 0 -> "Today counts · +$got points"
        Streaks.restDay(data, now) -> "No allowance today · your streak rests"
        Streaks.openDay(data, now) -> "Open Bitz today for +${Ranks.DAY} points"
        target != null -> {
            val saved = Streaks.savedCentsOn(data, now).coerceAtLeast(0) / 100.0
            if (saved > 0) "Save ${money(target - saved, cur, false)} more to a goal for +${Ranks.DAY} points"
            else "Save ${money(target, cur, false)} to a goal today for +${Ranks.DAY} points"
        }
        else -> "Update your jar today for +${Ranks.DAY} points"
    }
}

/** "Today counts · +15 points" under the week: the streak and the points are the same thing. */
@Composable
fun TodayPoints(data: AppData, now: Long = today()) {
    val ui = LocalUi.current
    val got = (data.settings.points["d:$now"] ?: 0) + (data.settings.points["s:$now"] ?: 0)
    val text = todayPointsText(data, now)
    // Tap to see or change the daily goal behind the points.
    Text(text, style = MaterialTheme.typography.labelLarge,
        color = if (got > 0) Color.White else MaterialTheme.colorScheme.primary,
        modifier = Modifier.pressable(scaleTo = 0.96f) { ui.sheet(Sheet.StreakGoal) }.clip(CircleShape)
            .background(if (got > 0) MaterialTheme.colorScheme.primary else extra.tint)
            .padding(horizontal = 14.dp, vertical = 8.dp))
}

/** Every reward in the order the medals unlock them: earned ones in colour, the rest locked with their medal. */
@Composable
fun RewardsStrip(data: AppData, modifier: Modifier = Modifier) {
    val ui = LocalUi.current
    val feel = rememberFeel()
    val rank = Ranks.rank(data)
    val symbol = data.settings.currency.trim().take(1).ifBlank { "₱" }
    Column(modifier) {
        Text("Rewards", style = MaterialTheme.typography.titleMedium)
        Text("Every medal unlocks a coin or a jar.", style = MaterialTheme.typography.bodySmall, color = extra.muted)
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Ranks.rewards.forEachIndexed { i, r ->
                val items = r.coins.map { it to null } + r.shapes.map { null to it }
                items.forEach { (coin, shape) ->
                    val open = if (shape != null) Ranks.shapeUnlocked(data, shape) else i <= rank || coin in data.settings.unlocked
                    val name = coin?.let { CoinArt.design(it).name } ?: shapeName(shape!!)
                    Column(
                        Modifier.width(76.dp).clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceContainer)
                            .pressable(scaleTo = 0.94f) {
                                if (!open) { feel.error(); ui.toast("Reach ${Ranks.medals[i].name} to unlock the ${name.lowercase()}.") }
                                else if (shape != null) { feel.select(); ui.sheet(Sheet.EditJar) }
                                else { feel.select(); ui.go(Route.Coins) }
                            }
                            .padding(vertical = 10.dp)
                            .semantics(mergeDescendants = true) { contentDescription = name + if (open) "" else ", locked: reach ${Ranks.medals[i].name}" },
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(Modifier.size(48.dp).graphicsLayer { alpha = if (open) 1f else 0.3f }, contentAlignment = Alignment.Center) {
                            if (coin != null) Coin3D(CoinFace.Design(coin, symbol), Modifier.size(42.dp), flipDeg = 26f, axisDeg = -14f)
                            else ShapeIcon(shape!!, data.jar.lid, Modifier.size(36.dp, 48.dp))
                        }
                        Text(name.removeSuffix(" coin"), style = MaterialTheme.typography.labelSmall, maxLines = 1, modifier = Modifier.padding(top = 4.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (!open) Icon(Icons.Outlined.Lock, null, tint = extra.muted, modifier = Modifier.size(11.dp))
                            Text(Ranks.medals[i].numeral, style = MaterialTheme.typography.labelSmall, color = if (open) MaterialTheme.colorScheme.primary else extra.muted,
                                modifier = Modifier.padding(start = 2.dp))
                        }
                    }
                }
            }
        }
    }
}
