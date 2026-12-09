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
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.pointerInput

/** Standard scrolling page with Bitz margins (room at the bottom for the tab bar). */
@Composable
fun Page(state: androidx.compose.foundation.lazy.LazyListState = androidx.compose.foundation.lazy.rememberLazyListState(), content: LazyListScope.() -> Unit) {
    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.fillMaxSize(), state = state,
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 140.dp),
            content = content,
        )
    }
}

/**
 * A soft orange wash behind the top of every screen, status bar included (drawn once, under all screens): two big curved shapes, blurred into a gradient
 * that melts into the page. Drawn with radial gradients (a real blur needs Android 12), so it costs
 * nothing on older phones.
 */
@Composable
fun TopGlow() {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val a = if (dark) 0.35f else 1f
    val glowA = MaterialTheme.colorScheme.primary; val glowB = if (dark) Palette.NightBright else Palette.OrangeBright
    androidx.compose.foundation.Canvas(Modifier.fillMaxWidth().height(420.dp)) {
        val w = size.width; val h = size.height
        // The deeper arc at the very top…
        drawRect(androidx.compose.ui.graphics.Brush.radialGradient(
            0f to glowA.copy(alpha = 0.30f * a), 1f to Color.Transparent,
            center = androidx.compose.ui.geometry.Offset(w * 0.5f, -h * 0.25f), radius = w * 0.95f))
        // …and a lighter one under it, a little to the side.
        drawRect(androidx.compose.ui.graphics.Brush.radialGradient(
            0f to glowB.copy(alpha = 0.18f * a), 1f to Color.Transparent,
            center = androidx.compose.ui.geometry.Offset(w * 0.8f, h * 0.15f), radius = w * 0.8f))
    }
}

@Composable
fun HomeScreen(data: AppData, stagePage: Int = 0, stackCard: Int = 0) {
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
                Image(painterResource(R.drawable.bitz_logo), null, Modifier.size(40.dp))
                Spacer(Modifier.weight(1f))
                Box(Modifier.coachTarget("bitzy")) { AskBitzyButton { ui.go(Route.Bitzy) } }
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
        // The coin jar and this week's cart (swipe between them) stay on top: they're what Bitz is.
        item { JarHero(data, stagePage, Modifier.padding(top = 8.dp).rise(1)) }
        // Right under them the money, in plain words: what's in the jar and what can still be spent, then
        // this week, what's owed and what's saved. Every figure comes from the records (see homeOverview).
        item { JarCard(data, hidden, { hidden = !hidden }, Modifier.padding(top = 14.dp).rise(1).coachTarget("money")) }
        item { WeekMoneyCard(data, Modifier.padding(top = 12.dp).rise(2)) }
        item { GetStarted(data, Modifier.padding(top = 12.dp).rise(2)) }
        item { DebtProgressCard(data, Modifier.padding(top = 12.dp).rise(2)) }
        item { SavingsProgressCard(data, Modifier.padding(top = 12.dp).rise(3)) }
        item { CheckOffCard(data, Modifier.padding(top = 24.dp).rise(3)) }
        // The streak and where the week's money goes, in one swipeable stack.
        item { HomeStack(data, stackCard, Modifier.padding(top = 24.dp).rise(3)) }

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

/** The top of Home: a swipeable stage, the coin jar and then this week's cart, with dots that follow your finger. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun JarHero(data: AppData, startPage: Int, modifier: Modifier = Modifier) {
    val ui = LocalUi.current
    val feel = rememberFeel()
    val jar = data.jar
    val fill = if (jar.full > 0) (jar.balance / jar.full).toFloat() else 0f
    val inCart = remember(data.cart) { data.cartWeek().size }
    val pages = listOf("Jar", if (inCart > 0) "Cart · $inCart" else "Cart")
    val pager = androidx.compose.foundation.pager.rememberPagerState(initialPage = startPage) { pages.size }
    val scope = rememberCoroutineScope()
    LaunchedEffect(pager) { snapshotFlow { pager.settledPage }.collect { if (it != 0) feel.select() } }
    // Something was just put in the cart: show the cart, so you see it drop in.
    var seenAdds by remember { mutableIntStateOf(CartUi.added) }
    LaunchedEffect(CartUi.added) {
        if (CartUi.added != seenAdds) { seenAdds = CartUi.added; pager.animateScrollToPage(1, animationSpec = Motion.soft()) }
    }

    Column(modifier.fillMaxWidth()) {
        val density = androidx.compose.ui.platform.LocalDensity.current
        androidx.compose.foundation.pager.HorizontalPager(
            // 340 dp on most phones; a bit less on short screens so the money card still peeks in.
            pager, Modifier.fillMaxWidth().padding(top = 6.dp)
                .height(minOf(340.dp, androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp.dp * 0.42f)),
            pageSpacing = 20.dp, beyondViewportPageCount = 1, verticalAlignment = Alignment.Top,
        ) { page ->
            // Fluid page change: the page leaving shrinks, fades and turns slightly away; the next one does the reverse.
            Box(
                Modifier.fillMaxSize().padding(vertical = 8.dp)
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
                    0 -> Box(Modifier.fillMaxSize()) {
                        CoinJar(
                            "main", fill, jar.lid, rememberCoinFaces(data.settings),
                            Modifier.fillMaxHeight().aspectRatio(0.72f).align(Alignment.Center), coinsAcross = 7f,
                            description = "${jar.name}: ${(fill * 100).toInt()}% full",
                        )
                        Box(Modifier.align(Alignment.BottomEnd)) { RoundIcon(Icons.Outlined.Palette, "Customize coins") { ui.go(Route.Coins) } }
                    }
                    else -> CartStage(data, active = pager.settledPage == 1)
                }
            }
        }
        // Where you are on the stage: dots that stretch and shrink with the swipe. Tap one to go there.
        PagerDots(pages, pager) { i -> scope.launch { pager.animateScrollToPage(i, animationSpec = Motion.soft()) } }
    }
}

/** The streak and where the week's money goes: flick between them. */
@Composable
private fun HomeStack(data: AppData, startCard: Int, modifier: Modifier = Modifier) {
    val ui = LocalUi.current
    // Something on the streak card needs you today: its label gets a dot.
    val streakNeedsYou = remember(data) { Streaks.payPending(data) || Streaks.canCheckIn(data) }
    Column(modifier.fillMaxWidth()) {
        CardStack(
            listOf("Streak", "Where it goes"), startCard, dots = if (streakNeedsYou) setOf(0) else emptySet(),
        ) { card ->
            when (card) {
                0 -> OnWarm { StreakCalendar(data, brush = WarmBrush, radius = 36.dp) }
                else -> OnWarm {
                    AllocationCard(remember(data) { data.weeklyPlan() }, data.settings.currency, brush = WarmBrush, radius = 36.dp) { ui.go(Route.Plan) }
                }
            }
        }
    }
}

/**
 * A stack of cards: the top one is shown, the next two peek out above it. Flick the top card left or
 * right (or tap a label) and it slides away while the next one comes up from behind.
 */
@Composable
private fun CardStack(labels: List<String>, start: Int, dots: Set<Int>, modifier: Modifier = Modifier, card: @Composable (Int) -> Unit) {
    val feel = rememberFeel()
    val scope = rememberCoroutineScope()
    var top by rememberSaveable { mutableIntStateOf(start.coerceIn(0, labels.size - 1)) }
    val drag = remember { Animatable(0f) }
    val rise = remember { Animatable(1f) }
    var width by remember { mutableIntStateOf(1) }
    fun show(next: Int, dir: Int) {
        if (next == top) return
        scope.launch {
            feel.select()
            if (Motion.entrance) drag.animateTo(dir * width * 1.15f, tween(170))
            top = next
            drag.snapTo(0f)
            if (Motion.entrance) { rise.snapTo(0f); rise.animateTo(1f, Motion.bouncy()) }
        }
    }
    Column(modifier.fillMaxWidth()) {
        // Which card is on top; tap a label to bring that card up.
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            labels.forEachIndexed { i, l ->
                val on = i == top
                Row(
                    Modifier.clip(CircleShape).background(if (on) extra.tint else Color.Transparent)
                        .pressable(scaleTo = 0.94f, feedback = {}) { show(i, if (i > top) -1 else 1) }
                        .semantics { contentDescription = l + (if (on) ", showing" else "") + (if (i in dots) ", needs you today" else "") }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(l, style = MaterialTheme.typography.labelLarge, color = if (on) MaterialTheme.colorScheme.primary else extra.muted, maxLines = 1)
                    if (i in dots) Box(Modifier.padding(start = 5.dp).size(6.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary))
                }
            }
            Spacer(Modifier.weight(1f))
            // Dots: where you are in the stack.
            labels.indices.forEach { i ->
                val wDot by androidx.compose.animation.core.animateDpAsState(if (i == top) 16.dp else 6.dp, Motion.soft(), label = "dot")
                Box(Modifier.padding(start = 4.dp).height(6.dp).width(wDot).clip(CircleShape)
                    .background(if (i == top) MaterialTheme.colorScheme.primary else extra.hairline))
            }
        }
        Box(Modifier.fillMaxWidth().padding(top = 26.dp, bottom = 4.dp).onSizeChanged { width = it.width }) {
            // The cards underneath, peeking out.
            Box(Modifier.matchParentSize().padding(horizontal = 30.dp).offset(y = (-18).dp)
                .clip(RoundedCornerShape(30.dp)).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)))
            Box(Modifier.matchParentSize().padding(horizontal = 15.dp).offset(y = (-9).dp)
                .graphicsLayer { val k = (kotlin.math.abs(drag.value) / width).coerceIn(0f, 1f); translationY = 9.dp.toPx() * k; scaleX = 1f + 0.04f * k }
                .clip(RoundedCornerShape(32.dp)).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)))
            Box(
                Modifier.fillMaxWidth()
                    .graphicsLayer {
                        translationX = drag.value
                        rotationZ = drag.value / width * 7f
                        val r = rise.value
                        val sc = 0.92f + 0.08f * r
                        scaleX = sc; scaleY = sc
                        translationY = -14.dp.toPx() * (1f - r)
                        alpha = 0.4f + 0.6f * r
                    }
                    .pointerInput(labels.size) {
                        detectHorizontalDragGestures(
                            onDragEnd = {
                                val d = drag.value
                                if (kotlin.math.abs(d) > width * 0.22f) {
                                    // Left brings the next card, right the one before.
                                    val dir = if (d < 0) -1 else 1
                                    show(((top - dir) % labels.size + labels.size) % labels.size, dir)
                                } else scope.launch { drag.animateTo(0f, Motion.bouncy()) }
                            },
                            onDragCancel = { scope.launch { drag.animateTo(0f, Motion.bouncy()) } },
                        ) { change, dx -> change.consume(); scope.launch { drag.snapTo(drag.value + dx) } }
                    }
                    .animateContentSize(Motion.soft()),
            ) { card(top) }
        }
    }
}

/** The warm orange of the jar's card, shared by every card in the stack. Dimmed in dark mode so it doesn't glare. */
val WarmBrush: androidx.compose.ui.graphics.Brush
    @Composable get() = if (MaterialTheme.colorScheme.background.luminance() < 0.5f)
        androidx.compose.ui.graphics.Brush.linearGradient(0f to Color(0xFFB8631F), 0.5f to Color(0xFFA9501A), 1f to Color(0xFF953E10))
    else androidx.compose.ui.graphics.Brush.linearGradient(0f to Color(0xFFF7A447), 0.5f to Color(0xFFF58B2E), 1f to Color(0xFFF0691C))

/**
 * Re-themes its content for an orange card: white text and accents, translucent white panels and a
 * pale yellow for warnings, so the same card composables read well on orange without a second copy.
 */
@Composable
fun OnWarm(content: @Composable () -> Unit) {
    val white = Color.White
    val warn = Color(0xFFFFE6A0)
    val base = MaterialTheme.colorScheme
    val scheme = base.copy(
        primary = white, onPrimary = Palette.Burnt, onSurface = white, onSurfaceVariant = white.copy(alpha = 0.8f),
        surfaceContainer = white.copy(alpha = 0.16f), outline = white.copy(alpha = 0.4f),
    )
    val e = extra.copy(
        positive = warn, negative = warn, warn = warn, muted = white.copy(alpha = 0.78f), hairline = white.copy(alpha = 0.3f),
        tint = white.copy(alpha = 0.2f), panel = white.copy(alpha = 0.2f), ink = white, onInk = Palette.Burnt,
    )
    CompositionLocalProvider(LocalExtra provides e) {
        MaterialTheme(colorScheme = scheme, typography = MaterialTheme.typography, shapes = MaterialTheme.shapes) {
            CompositionLocalProvider(LocalContentColor provides white, LocalOnHero provides true, content = content)
        }
    }
}

/** Morphing dots: the one you're on is a long orange pill; it flows into the next as you swipe. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun PagerDots(labels: List<String>, pager: androidx.compose.foundation.pager.PagerState, onPick: (Int) -> Unit) {
    val pos = (pager.currentPage + pager.currentPageOffsetFraction).coerceIn(0f, labels.size - 1f)
    Row(Modifier.fillMaxWidth().padding(top = 2.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        labels.forEachIndexed { i, l ->
            val near = 1f - kotlin.math.abs(pos - i).coerceIn(0f, 1f)
            Box(
                Modifier.clickableNoRipple { onPick(i) }.padding(horizontal = 3.dp, vertical = 8.dp)
                    .semantics { contentDescription = l + if (near > 0.5f) ", showing" else "" }
                    .height(7.dp).width(7.dp + 17.dp * near).clip(CircleShape)
                    .background(androidx.compose.ui.graphics.lerp(extra.muted.copy(alpha = 0.35f), MaterialTheme.colorScheme.primary, near)),
            )
        }
    }
}

/**
 * The money card at the top of Home: what's in the jar and what can still be spent, in plain words,
 * with the two things people do most (record an expense, add money) right on it.
 */
@Composable
private fun JarCard(data: AppData, hidden: Boolean, onHide: () -> Unit, modifier: Modifier = Modifier) {
    val ui = LocalUi.current
    val feel = rememberFeel()
    val cur = data.settings.currency
    val jar = data.jar
    val fill = if (jar.full > 0) (jar.balance / jar.full).toFloat() else 0f
    val s = remember(data) { data.safeToSpend() }
    val shape = RoundedCornerShape(36.dp)
    val warm = WarmBrush
    val soft = Color.White.copy(alpha = 0.82f)
    Column(modifier.fillMaxWidth().lift(shape, 18.dp, glow = MaterialTheme.colorScheme.primary).clip(shape).background(warm).padding(18.dp)) {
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
                    Text("Money in your jar", style = MaterialTheme.typography.labelLarge, color = soft, maxLines = 1)
                    val big = if (jar.balance >= 1_000_000) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.headlineLarge
                    Box(Modifier.pressable(scaleTo = 0.97f, feedback = { it.flip() }, onClick = onHide)) {
                        if (hidden) Text("••••••", style = big, color = Color.White)
                        else MoneyText(jar.balance, cur, big.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold), Color.White, decimals = false)
                    }
                    Row(Modifier.pressable(scaleTo = 0.97f) { ui.sheet(Sheet.EditJar) }, verticalAlignment = Alignment.CenterVertically) {
                        Text("${jar.name} · ${(fill * 100).toInt().coerceAtLeast(0)}% full", style = MaterialTheme.typography.bodyMedium, color = soft,
                            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                        Icon(Icons.Outlined.Edit, "Edit jar", Modifier.padding(start = 5.dp).size(14.dp), tint = soft)
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                // What can still be spent, outlined. Tap for how it's worked out.
                Column(
                    Modifier.weight(1f).height(56.dp).clip(CircleShape).border(2.dp, Color.White.copy(alpha = 0.38f), CircleShape)
                        .pressable(scaleTo = 0.96f) { ui.sheet(Sheet.SafeToSpend) }.padding(start = 20.dp, end = 14.dp),
                    verticalArrangement = Arrangement.Center,
                ) {
                    when {
                        jar.balance <= 0 && data.txns.isEmpty() -> Text("Empty. Add the money you have now", style = MaterialTheme.typography.labelLarge, maxLines = 2)
                        s.short > 0 -> {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Outlined.WarningAmber, "Warning", Modifier.size(16.dp), tint = Color.White)
                                Text(" ${money(s.short, cur, false)} short", style = MaterialTheme.typography.titleSmall, maxLines = 1)
                            }
                            Text("for what's due by ${s.until.pretty()}", style = MaterialTheme.typography.labelSmall, color = soft, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        else -> Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("You can still spend", style = MaterialTheme.typography.titleSmall, color = soft, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (s.stale && data.txns.isNotEmpty()) Text("May be less: record today's spending", style = MaterialTheme.typography.labelSmall,
                                    color = soft, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Text(money(s.safe, cur, false), style = MaterialTheme.typography.titleLarge, maxLines = 1, modifier = Modifier.padding(start = 8.dp))
                            Icon(Icons.Outlined.ChevronRight, null, Modifier.padding(start = 2.dp).size(20.dp), tint = soft)
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            // − records an expense, + adds money: two halves of one control, each with room for its name.
            Row(Modifier.fillMaxWidth()) {
                JarStep(Icons.Outlined.Remove, "Expense", RoundedCornerShape(topStart = 26.dp, bottomStart = 26.dp, topEnd = 10.dp, bottomEnd = 10.dp)) {
                    ui.sheet(Sheet.AddTxn(TxnType.OUT))
                }
                Spacer(Modifier.width(6.dp))
                JarStep(Icons.Outlined.Add, "Add money", RoundedCornerShape(topStart = 10.dp, bottomStart = 10.dp, topEnd = 26.dp, bottomEnd = 26.dp)) {
                    feel.tap(); ui.sheet(Sheet.AddTxn(TxnType.IN))
                }
            }
        }
    }
}

@Composable
private fun RowScope.JarStep(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, shape: androidx.compose.ui.graphics.Shape, onClick: () -> Unit) {
    Row(
        Modifier.weight(1f).height(52.dp).pressable(scaleTo = 0.94f, onClick = onClick).clip(shape).background(Color.White.copy(alpha = 0.28f))
            .semantics(mergeDescendants = true) { contentDescription = label }.padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, Modifier.size(20.dp), tint = Color.White)
        Text(label, style = MaterialTheme.typography.labelLarge, color = Color.White, maxLines = 1, modifier = Modifier.padding(start = 8.dp))
    }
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
        val c = if (solid) MaterialTheme.colorScheme.primary else Color.White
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
