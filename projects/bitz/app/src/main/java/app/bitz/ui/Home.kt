package app.bitz.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.luminance
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.bitz.LocalUi
import app.bitz.R
import app.bitz.Route
import app.bitz.data.*
import kotlin.math.max
import androidx.compose.foundation.layout.aspectRatio
import java.time.LocalTime
import kotlinx.coroutines.launch

/** Standard scrolling page with Bitz margins (room at the bottom for the tab bar). */
@Composable
fun Page(state: androidx.compose.foundation.lazy.LazyListState = androidx.compose.foundation.lazy.rememberLazyListState(), content: LazyListScope.() -> Unit) {
    Box(Modifier.fillMaxSize()) {
        TopGlow()
        LazyColumn(
            Modifier.fillMaxSize(), state = state,
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 140.dp),
            content = content,
        )
    }
}

/**
 * A soft orange wash behind the top of every screen: two big curved shapes, blurred into a gradient
 * that melts into the page. Drawn with radial gradients (a real blur needs Android 12), so it costs
 * nothing on older phones.
 */
@Composable
private fun TopGlow() {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val a = if (dark) 0.35f else 1f
    androidx.compose.foundation.Canvas(Modifier.fillMaxWidth().height(420.dp)) {
        val w = size.width; val h = size.height
        // The deeper arc at the very top…
        drawRect(androidx.compose.ui.graphics.Brush.radialGradient(
            0f to Palette.Orange.copy(alpha = 0.30f * a), 1f to Color.Transparent,
            center = androidx.compose.ui.geometry.Offset(w * 0.5f, -h * 0.25f), radius = w * 0.95f))
        // …and a lighter one under it, a little to the side.
        drawRect(androidx.compose.ui.graphics.Brush.radialGradient(
            0f to Palette.OrangeBright.copy(alpha = 0.18f * a), 1f to Color.Transparent,
            center = androidx.compose.ui.geometry.Offset(w * 0.8f, h * 0.15f), radius = w * 0.8f))
    }
}

@Composable
fun HomeScreen(data: AppData, stagePage: Int = 0) {
    val ui = LocalUi.current
    val cur = data.settings.currency
    val feel = rememberFeel()
    var hidden by rememberSaveable { mutableStateOf(false) }
    val jar = data.jar
    val fill = if (jar.full > 0) (jar.balance / jar.full).toFloat() else 0f
    val list = androidx.compose.foundation.lazy.rememberLazyListState()
    Page(list) {
        item {
            Row(Modifier.fillMaxWidth().padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Image(painterResource(R.drawable.bitz_coin), null, Modifier.size(40.dp))
                Spacer(Modifier.weight(1f))
                RoundIcon(Icons.Outlined.AutoAwesome, "Ask Bitzy") { ui.go(Route.Bitzy) }
                Spacer(Modifier.width(8.dp))
                RoundIcon(Icons.Outlined.Settings, "Settings") { ui.go(Route.Settings) }
            }
        }
        item { UpdateBanner() }
        item {
            val h = LocalTime.now().hour
            val name = data.profile?.name?.takeIf { it.isNotBlank() }
            Text(
                (when { h < 12 -> "Good morning"; h < 18 -> "Good afternoon"; else -> "Good evening" }) + (name?.let { ", $it" } ?: ""),
                style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(top = 18.dp).rise(0),
            )
        }
        // Swipe the stage: jar, streak, this week. Under it the jar card (balance, how full, safe to spend).
        item { JarHero(data, hidden, { hidden = !hidden }, stagePage, Modifier.padding(top = 16.dp).rise(1)) }
        // Progress first: debts, then savings. Both are figures from the ledger, never estimates dressed as facts.
        item { DebtProgressCard(data, Modifier.padding(top = 10.dp).rise(2)) }
        item { SavingsProgressCard(data, Modifier.padding(top = 14.dp).rise(3)) }
        item { CheckOffCard(data, Modifier.padding(top = 24.dp).rise(3)) }
        item { GetStarted(data, Modifier.padding(top = 20.dp).rise(3)) }

        val recent = data.txns.sortedWith(compareByDescending<Txn> { it.epochDay }.thenByDescending { it.minute ?: -1 }).take(3)
        item { SectionHeader("Recent", if (data.txns.isNotEmpty()) "See all" else null) { ui.go(Route.Activity) } }
        if (recent.isEmpty()) item {
            DashedEmpty("Nothing logged yet. Spent something? Log it in two taps.", "Log a spend", Modifier.rise(4)) {
                ui.sheet(Sheet.AddTxn(TxnType.OUT))
            }
        } else item {
            ListCard(modifier = Modifier.rise(4)) {
                recent.forEachIndexed { i, t ->
                    if (i > 0) Hairline(56.dp)
                    ListRow(
                        t.note.ifBlank { t.category }, t.epochDay.ago().replaceFirstChar { it.uppercase() },
                        (if (t.type == TxnType.IN) "+" else "−") + money(t.amount, cur),
                        trailingColor = if (t.type == TxnType.IN) extra.positive else MaterialTheme.colorScheme.onSurface,
                        leading = { TxnIcon(t.type) },
                    ) { ui.sheet(Sheet.AddTxn(edit = t)) }
                }
            }
        }
    }
}

/**
 * The top of Home: a swipeable stage (the jar, then the streak calendar, then this week's plan) with
 * labels that follow your finger, and under it the jar card with Add funds hanging off its edge.
 * Swiping keeps Home short: the streak is one swipe away instead of a screen further down.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun JarHero(data: AppData, hidden: Boolean, onHide: () -> Unit, startPage: Int, modifier: Modifier = Modifier) {
    val ui = LocalUi.current
    val feel = rememberFeel()
    val jar = data.jar
    val fill = if (jar.full > 0) (jar.balance / jar.full).toFloat() else 0f
    val pages = listOf("Jar", "Streak", "This week")
    val pager = androidx.compose.foundation.pager.rememberPagerState(initialPage = startPage) { pages.size }
    val scope = rememberCoroutineScope()
    // Something on the streak page needs you today: the label gets a dot.
    val streakNeedsYou = remember(data) { Streaks.payPending(data) || Streaks.canCheckIn(data) }
    LaunchedEffect(pager) { snapshotFlow { pager.settledPage }.collect { if (it != 0) feel.select() } }

    Column(modifier.fillMaxWidth()) {
        StageTabs(pages, pager, dots = setOf(1).filter { streakNeedsYou }.toSet()) { i ->
            scope.launch { pager.animateScrollToPage(i, animationSpec = Motion.soft()) }
        }
        // The stage is as tall as the page you're on, and grows or shrinks smoothly as you swipe,
        // so the shorter pages (streak, this week) don't leave empty space.
        val density = androidx.compose.ui.platform.LocalDensity.current
        val jarH = with(density) { 330.dp.roundToPx() }
        val heights = remember { mutableStateMapOf<Int, Int>() }
        val pos = (pager.currentPage + pager.currentPageOffsetFraction).coerceIn(0f, pages.size - 1f)
        val lo = kotlin.math.floor(pos).toInt(); val hi = (lo + 1).coerceAtMost(pages.size - 1)
        val hPx = androidx.compose.ui.util.lerp((heights[lo] ?: jarH).toFloat(), (heights[hi] ?: jarH).toFloat(), pos - lo)
        androidx.compose.foundation.pager.HorizontalPager(
            pager, Modifier.fillMaxWidth().padding(top = 6.dp).height(with(density) { hPx.toDp() }),
            pageSpacing = 20.dp, beyondViewportPageCount = 2, verticalAlignment = Alignment.Top,
        ) { page ->
            // Fluid page change: the page leaving shrinks, fades and turns slightly away; the next one does the reverse.
            Box(
                Modifier.fillMaxWidth().wrapContentHeight(Alignment.Top, unbounded = true)
                    .onSizeChanged { heights[page] = it.height }
                    .padding(vertical = 8.dp)
                    .graphicsLayer {
                        val off = (pager.currentPage - page) + pager.currentPageOffsetFraction
                        val f = kotlin.math.abs(off).coerceIn(0f, 1f)
                        val sc = 1f - 0.12f * f
                        scaleX = sc; scaleY = sc
                        alpha = 1f - 0.55f * f
                        rotationY = (off * 14f).coerceIn(-14f, 14f)
                        cameraDistance = 14f * density.density
                    },
                contentAlignment = Alignment.TopCenter,
            ) {
                when (page) {
                    0 -> Box(Modifier.fillMaxWidth().height(314.dp)) {
                        CoinJar(
                            "main", fill, jar.lid, rememberCoinFaces(data.settings),
                            Modifier.fillMaxHeight().aspectRatio(0.72f).align(Alignment.Center), coinsAcross = 7f,
                            description = "${jar.name}: ${(fill * 100).toInt()}% full",
                        )
                        Box(Modifier.align(Alignment.BottomEnd)) { RoundIcon(Icons.Outlined.Palette, "Customize coins") { ui.go(Route.Coins) } }
                    }
                    1 -> StreakCalendar(data)
                    else -> AllocationCard(remember(data) { data.weeklyPlan() }, data.settings.currency) { ui.go(Route.Plan) }
                }
            }
        }
        // The jar card, with two lighter layers peeking out above it.
        Box(Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 4.dp)) {
            Box(Modifier.matchParentSize().padding(horizontal = 30.dp).offset(y = (-16).dp)
                .clip(RoundedCornerShape(30.dp)).background(Palette.Orange.copy(alpha = 0.14f)))
            Box(Modifier.matchParentSize().padding(horizontal = 15.dp).offset(y = (-8).dp)
                .clip(RoundedCornerShape(32.dp)).background(Palette.Orange.copy(alpha = 0.28f)))
            JarCard(data, fill, hidden, onHide)
        }
    }
}

/** Labels over the stage. The orange pill slides with the swipe, so you always see where you are. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun StageTabs(labels: List<String>, pager: androidx.compose.foundation.pager.PagerState, dots: Set<Int>, onPick: (Int) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 16.dp).height(38.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainer)) {
        val w = maxWidth / labels.size
        val pos = (pager.currentPage + pager.currentPageOffsetFraction).coerceIn(0f, labels.size - 1f)
        Box(Modifier.offset(x = w * pos).width(w).fillMaxHeight().padding(3.dp).clip(CircleShape).background(Palette.Gradient))
        Row(Modifier.fillMaxSize()) {
            labels.forEachIndexed { i, l ->
                val near = 1f - kotlin.math.abs(pos - i).coerceIn(0f, 1f)
                Row(Modifier.weight(1f).fillMaxHeight().clickableNoRipple { onPick(i) }
                    .semantics { contentDescription = "$l${if (i in dots) ", needs you today" else ""}" },
                    horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    Text(l, style = MaterialTheme.typography.labelLarge, maxLines = 1,
                        color = androidx.compose.ui.graphics.lerp(extra.muted, Color.White, near))
                    if (i in dots) Box(Modifier.padding(start = 5.dp).size(6.dp).clip(CircleShape)
                        .background(androidx.compose.ui.graphics.lerp(Palette.Orange, Color.White, near)))
                }
            }
        }
    }
}

/**
 * The jar's card: a soft orange tile with the jar's coin, the balance, the jar's name and how full it
 * is; underneath, Safe to spend in an outlined pill and − / + to take money out or add funds.
 */
@Composable
private fun JarCard(data: AppData, fill: Float, hidden: Boolean, onHide: () -> Unit) {
    val ui = LocalUi.current
    val feel = rememberFeel()
    val cur = data.settings.currency
    val jar = data.jar
    val s = remember(data) { data.safeToSpend() }
    val shape = RoundedCornerShape(36.dp)
    val warm = androidx.compose.ui.graphics.Brush.linearGradient(
        0f to Color(0xFFF7A447), 0.5f to Color(0xFFF58B2E), 1f to Color(0xFFF0691C))
    val soft = Color.White.copy(alpha = 0.82f)
    Column(Modifier.fillMaxWidth().lift(shape, 18.dp, glow = Palette.Orange).clip(shape).background(warm).padding(18.dp)) {
        CompositionLocalProvider(LocalContentColor provides Color.White, LocalOnHero provides true) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                // The jar's coin on a dark tile; tap to pick your coins.
                Box(
                    Modifier.size(78.dp).pressable(scaleTo = 0.92f) { ui.go(Route.Coins) }
                        .lift(RoundedCornerShape(22.dp), 8.dp).clip(RoundedCornerShape(22.dp)).background(Color(0xFF1C1C1E)),
                    contentAlignment = Alignment.Center,
                ) { Image(painterResource(R.drawable.bitz_coin), "Customize coins", Modifier.size(54.dp)) }
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    val big = if (jar.balance >= 1_000_000) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.headlineLarge
                    Box(Modifier.pressable(scaleTo = 0.97f, feedback = { it.flip() }, onClick = onHide)) {
                        if (hidden) Text("••••••", style = big, color = Color.White)
                        else MoneyText(jar.balance, cur, big.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold), Color.White, decimals = false)
                    }
                    Row(Modifier.pressable(scaleTo = 0.97f) { ui.sheet(Sheet.EditJar) }, verticalAlignment = Alignment.CenterVertically) {
                        Text(jar.name, style = MaterialTheme.typography.titleMedium, color = soft, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false))
                        Icon(Icons.Outlined.Edit, "Edit jar", Modifier.padding(start = 5.dp).size(14.dp), tint = soft)
                    }
                    Text("${(fill * 100).toInt().coerceAtLeast(0)}% of ${money(jar.full, cur, false)}", style = MaterialTheme.typography.titleMedium,
                        color = soft, maxLines = 1, modifier = Modifier.pressable(scaleTo = 0.97f) { ui.sheet(Sheet.EditJar) })
                }
            }
            Spacer(Modifier.height(16.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                // Safe to spend, outlined. Tap for the breakdown.
                Column(
                    Modifier.weight(1f).height(58.dp).clip(CircleShape).border(2.dp, Color.White.copy(alpha = 0.38f), CircleShape)
                        .pressable(scaleTo = 0.96f) { ui.sheet(Sheet.SafeToSpend) }.padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.Center,
                ) {
                    when {
                        jar.balance <= 0 && data.txns.isEmpty() -> Text("Empty. Tap + to add coins", style = MaterialTheme.typography.labelLarge, maxLines = 2)
                        s.short > 0 -> {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Outlined.WarningAmber, "Warning", Modifier.size(16.dp), tint = Color.White)
                                Text(" ${money(s.short, cur, false)} short", style = MaterialTheme.typography.titleSmall, maxLines = 1)
                            }
                            Text("for what's due by ${s.until.pretty()}", style = MaterialTheme.typography.labelSmall, color = soft, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        else -> {
                            Text(if (s.stale && data.txns.isNotEmpty()) "Safe to spend · may be high" else "Safe to spend · ${money(s.perDay, cur, false)}/day",
                                style = MaterialTheme.typography.labelSmall, color = soft, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(money(s.safe, cur, false), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                Spacer(Modifier.width(12.dp))
                // − takes money out, + adds funds: two halves of one control.
                JarStep(Icons.Outlined.Remove, "Take out", RoundedCornerShape(topStart = 29.dp, bottomStart = 29.dp, topEnd = 10.dp, bottomEnd = 10.dp)) {
                    ui.sheet(Sheet.AddTxn(TxnType.OUT))
                }
                Spacer(Modifier.width(4.dp))
                JarStep(Icons.Outlined.Add, "Add funds", RoundedCornerShape(topStart = 10.dp, bottomStart = 10.dp, topEnd = 29.dp, bottomEnd = 29.dp)) {
                    feel.tap(); ui.sheet(Sheet.AddTxn(TxnType.IN))
                }
            }
        }
    }
}

@Composable
private fun JarStep(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, shape: androidx.compose.ui.graphics.Shape, onClick: () -> Unit) {
    Box(
        Modifier.size(width = 60.dp, height = 58.dp).pressable(scaleTo = 0.9f, onClick = onClick).clip(shape).background(Color.White.copy(alpha = 0.28f))
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { Icon(icon, null, Modifier.size(26.dp), tint = Color.White) }
}

/** Save / pay / spend-per-day for this week, from the weekly plan. */
@Composable
fun WeekCard(plan: WeeklyPlan, cur: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    BCard(modifier, onClick = onClick, padding = 18.dp) {
        if (plan.health == Health.NO_INCOME) {
            Text("Tell Bitz what you earn", style = MaterialTheme.typography.titleSmall)
            Text("Then it works out what to save and pay each week.", style = MaterialTheme.typography.bodySmall, color = extra.muted)
            return@BCard
        }
        Row {
            WeekStat("Save", plan.toSave, cur, Modifier.weight(1f))
            WeekStat("Pay", plan.toPay, cur, Modifier.weight(1f))
            WeekStat("Spend / day", plan.perDay, cur, Modifier.weight(1f), accent = true)
        }
        Spacer(Modifier.height(12.dp))
        val inc = max(plan.income, 1.0)
        Row(Modifier.fillMaxWidth().height(8.dp).clip(CircleShape).background(extra.panel)) {
            val save = (plan.toSave / inc).toFloat().coerceIn(0f, 1f)
            val pay = (plan.toPay / inc).toFloat().coerceIn(0f, 1f - save)
            if (save > 0f) Box(Modifier.weight(save).fillMaxHeight().background(MaterialTheme.colorScheme.primary))
            if (pay > 0f) Box(Modifier.weight(pay).fillMaxHeight().background(Palette.Red))
            val rest = 1f - save - pay
            if (rest > 0f) Spacer(Modifier.weight(rest))
        }
        Text("${plan.health.title} · of about ${money(plan.income, cur, false)} coming in",
            style = MaterialTheme.typography.bodySmall, color = if (plan.health == Health.OVER) extra.negative else extra.muted,
            modifier = Modifier.padding(top = 8.dp))
    }
}

@Composable
private fun WeekStat(label: String, value: Double, cur: String, modifier: Modifier, accent: Boolean = false) {
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = extra.muted)
        MoneyText(value, cur, MaterialTheme.typography.titleLarge, if (accent) MaterialTheme.colorScheme.primary else Color.Unspecified, decimals = false)
    }
}

/** White pill on the gradient hero; [solid] = white fill, otherwise a translucent white. */
@Composable
fun HeroPill(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector? = null, solid: Boolean = false, onClick: () -> Unit) {
    Row(
        Modifier.pressable(scaleTo = 0.94f, onClick = onClick).clip(CircleShape)
            .background(if (solid) Color.White else Color.White.copy(alpha = 0.2f))
            .padding(start = if (icon != null) 12.dp else 16.dp, end = 16.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val c = if (solid) Palette.Orange else Color.White
        if (icon != null) { Icon(icon, null, tint = c, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)) }
        Text(label, style = MaterialTheme.typography.labelLarge, color = c)
    }
}

@Composable
fun TxnIcon(type: TxnType) {
    Box(Modifier.size(42.dp).clip(CircleShape).background(extra.panel), contentAlignment = Alignment.Center) {
        Icon(if (type == TxnType.IN) Icons.Outlined.SouthWest else Icons.Outlined.ArrowOutward, null,
            tint = if (type == TxnType.IN) extra.positive else MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(18.dp))
    }
}

@Composable
fun SoftButton(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Row(
        modifier.height(54.dp).pressable(scaleTo = 0.95f, onClick = onClick).clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(label, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
fun DueRow(d: DueItem, cur: String, onPay: () -> Unit) {
    val late = d.epochDay < today()
    Row(Modifier.fillMaxWidth().pressable(scaleTo = 0.98f, onClick = onPay).padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Monogram(d.title)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(d.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                if (d.label.isNotBlank()) { Spacer(Modifier.width(6.dp)); LabelChip(d.label) }
            }
            Text(d.subtitle, style = MaterialTheme.typography.bodySmall, color = extra.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(12.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text(money(d.amount, cur), style = MaterialTheme.typography.titleSmall)
            Text(if (late) "Late" else d.epochDay.relative().replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.bodySmall,
                color = if (late) extra.negative else extra.muted)
        }
    }
}

@Composable
fun BudgetLine(st: BudgetStatus, cur: String, onClick: (() -> Unit)? = null) {
    val p = st.used.toFloat()
    val color = when { p >= 1f -> extra.negative; p >= 0.8f -> extra.warn; else -> MaterialTheme.colorScheme.primary }
    val per = when (st.budget.period) { BudgetPeriod.DAY -> "today"; BudgetPeriod.WEEK -> "this week"; BudgetPeriod.MONTH -> "this month" }
    Column(if (onClick != null) Modifier.pressable(scaleTo = 0.98f, onClick = onClick) else Modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(st.budget.category, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            Text("${money(st.spent, cur, false)} / ${money(st.limit, cur, false)}", style = MaterialTheme.typography.bodySmall,
                color = if (p >= 0.8f) color else extra.muted)
        }
        Spacer(Modifier.height(6.dp))
        Bar(p, color)
        Text(
            when {
                p >= 1f -> "Over by ${money(-st.left, cur, false)} $per"
                st.daysLeft > 1 -> "${money(st.left, cur, false)} left $per · ${money(st.perDayLeft, cur, false)}/day" +
                    (if (st.carried > 0.5) " · ${money(st.carried, cur, false)} rolled over" else "")
                else -> "${money(st.left, cur, false)} left $per" + (if (st.carried > 0.5) " · ${money(st.carried, cur, false)} rolled over" else "")
            },
            style = MaterialTheme.typography.bodySmall, color = if (p >= 1f) extra.negative else extra.muted, modifier = Modifier.padding(top = 4.dp),
        )
    }
}
