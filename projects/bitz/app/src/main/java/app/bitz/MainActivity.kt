package app.bitz

import app.bitz.data.upToCentavo
import android.Manifest
import android.app.Application
import android.os.Build
import android.os.Bundle
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.splashscreen.SplashScreenViewProvider
import android.view.Display
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Savings
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.animateContentSize
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.lerp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.bitz.data.AppData
import app.bitz.data.DebtKind
import app.bitz.data.Repo
import app.bitz.data.TxnType
import app.bitz.data.weeklyPlan
import app.bitz.reminders.Reminders
import app.bitz.ui.*
import kotlinx.coroutines.launch

class BitzApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Repo.init(this)
        Feel.init(this)
        Reminders.schedule(this)
    }
}

/** Where a widget tap asked to go ("add", "goals", "pay", "home"). */
object DeepLink { var pending by mutableStateOf<String?>(null) }

/** Flips to true as the splash leaves; on-screen entrance animations wait for it. */
object Launch { var ready by mutableStateOf(false) }

class MainActivity : ComponentActivity() {

    /** Each time Bitz comes to the front: on a day without allowance, that keeps the streak. */
    override fun onResume() {
        super.onResume()
        Repo.openedToday()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        if (savedInstanceState != null) Launch.ready = true
        splash.setOnExitAnimationListener { p -> playSplashExit(p) }
        // The app opens straight to Home: as the splash fades, Home settles in and the tab bar slides up.
        // Safety net: never leave the entrance waiting (if the splash exit never runs).
        window.decorView.postDelayed({ Launch.ready = true }, 1200)
        enableEdgeToEdge()
        preferHighestRefreshRate()
        Repo.init(this); Feel.init(this)
        DeepLink.pending = intent?.getStringExtra("bitz_open")
        // Never show balances in the recent-apps preview.
        if (Build.VERSION.SDK_INT >= 33) setRecentsScreenshotEnabled(false)
        // Notifications are asked for at the end of setup, after Bitz says what it would send (Welcome),
        // and can be turned on later from Settings. Never a bare system prompt at launch.
        setContent {
            val data by Repo.data.collectAsStateWithLifecycle()
            val s = data.settings
            LaunchedEffect(s.blockScreenshots) {
                if (s.blockScreenshots) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            }
            LaunchedEffect(s.autoUpdate) { if (BuildConfig.SELF_UPDATE && s.autoUpdate) app.bitz.update.Updater.check(applicationContext, manual = false) }
            BitzTheme(s.theme) {
                AppShell(data)
            }
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        intent.getStringExtra("bitz_open")?.let { DeepLink.pending = it }
    }

    /** The system splash fades and Home is already underneath, settling in as it goes. */
    private fun playSplashExit(p: SplashScreenViewProvider) {
        Launch.ready = true
        p.view.animate().alpha(0f).setDuration(220).withEndAction { p.remove() }.start()
    }

    /** Ask for the fastest display mode (90/120/144 Hz) at the current resolution. */
    @Suppress("DEPRECATION")
    private fun preferHighestRefreshRate() {
        val display: Display = (if (Build.VERSION.SDK_INT >= 30) display else windowManager.defaultDisplay) ?: return
        val cur = display.mode
        val best = display.supportedModes
            .filter { it.physicalWidth == cur.physicalWidth && it.physicalHeight == cur.physicalHeight }
            .maxByOrNull { it.refreshRate } ?: return
        window.attributes = window.attributes.also {
            it.preferredDisplayModeId = best.modeId
            it.preferredRefreshRate = best.refreshRate
        }
    }
}

sealed interface Route {
    data object Home : Route
    data object Plan : Route
    data object Activity : Route
    data object Debts : Route
    data object Goals : Route
    data object Budgets : Route
    data object Planner : Route
    data object Settings : Route
    data object Coins : Route
    data object Streak : Route
    data object Bitzy : Route
    data object Analysis : Route
    data class DebtDetail(val id: String) : Route
}

private data class Tab(val route: Route, val label: String, val on: ImageVector, val off: ImageVector, val short: String = label)

private val tabs = listOf(
    Tab(Route.Home, "Home", Icons.Outlined.Savings, Icons.Outlined.Savings),
    Tab(Route.Analysis, "Analytics", Icons.Outlined.Insights, Icons.Outlined.Insights),
    Tab(Route.Goals, "Goals", Icons.Outlined.Flag, Icons.Outlined.Flag),
    Tab(Route.Debts, "Loans", Icons.Outlined.ReceiptLong, Icons.Outlined.ReceiptLong),
)

class Ui(
    val go: (Route) -> Unit,
    val back: () -> Unit,
    val sheet: (Sheet) -> Unit,
    val toast: (String) -> Unit,
    /** A message with an Undo button; [undo] runs only if it's tapped. */
    val toastUndo: (String, () -> Unit) -> Unit = { m, _ -> toast(m) },
)

val LocalUi = staticCompositionLocalOf<Ui> { error("Ui not provided") }

private data class Nav(val route: Route, val depth: Int, val tabIndex: Int)

@Composable
fun AppShell(data: AppData, startWithMenu: Boolean = false) {
    // First the setup questions (Get started → your name → …), then a quick look around, then Home.
    if (!data.settings.onboarded) { Welcome(); return }
    if (!data.settings.tutorialSeen) { Tutorial { Repo.settings { it.copy(tutorialSeen = true) } }; return }

    val stack = remember { mutableStateListOf<Route>(Route.Home) }
    var sheet by remember { mutableStateOf<Sheet?>(null) }
    var menuOpen by remember { mutableStateOf(startWithMenu) }
    val snack = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val feel = rememberFeel()
    val ui = remember {
        Ui(
            go = { r -> if (tabs.any { it.route == r }) { stack.clear(); stack.add(r) } else stack.add(r) },
            back = { if (stack.size > 1) stack.removeAt(stack.lastIndex) },
            sheet = { feel.pop(); sheet = it },
            toast = { m -> scope.launch { snack.currentSnackbarData?.dismiss(); snack.showSnackbar(m) } },
            toastUndo = { m, undo ->
                scope.launch {
                    snack.currentSnackbarData?.dismiss()
                    if (snack.showSnackbar(m, actionLabel = "Undo", duration = SnackbarDuration.Long) == SnackbarResult.ActionPerformed) undo()
                }
            },
        )
    }
    val current = stack.last()
    val isTab = tabs.any { it.route == current }
    BackHandler(enabled = menuOpen || stack.size > 1 || current != Route.Home) {
        when {
            menuOpen -> { feel.close(); menuOpen = false }
            stack.size > 1 -> stack.removeAt(stack.lastIndex)
            else -> { stack.clear(); stack.add(Route.Home) }
        }
    }
    val nav = Nav(current, stack.size, tabs.indexOfFirst { it.route == stack.first() })

    // Widget shortcuts.
    LaunchedEffect(DeepLink.pending) {
        when (DeepLink.pending) {
            "add" -> ui.sheet(Sheet.AddTxn(TxnType.IN))
            "out" -> ui.sheet(Sheet.AddTxn(TxnType.OUT))
            "bitzy" -> ui.go(Route.Bitzy)
            "coins" -> ui.go(Route.Coins)
            "streak" -> ui.go(Route.Streak)
            "safe" -> ui.sheet(Sheet.SafeToSpend)
            "goals" -> ui.go(Route.Goals)
            "pay" -> ui.go(Route.Debts)
            "home" -> ui.go(Route.Home)
            "plan" -> ui.go(Route.Plan)
            null -> {}
            else -> DeepLink.pending?.takeIf { it.startsWith("save:") }?.removePrefix("save:")?.let { id ->
                val w = data.weeklyPlan().lines.find { it.refId == id }?.weekly
                ui.sheet(Sheet.Contribute(id, amount = w?.takeIf { it > 0 }?.upToCentavo()))
            }
        }
        DeepLink.pending = null
    }

    // App-open entrance: after the splash leaves, the screen settles in and the tab bar slides up.
    val intro = remember { Animatable(if (Motion.entrance && !Launch.ready) 0f else 1f) }
    val barIn = remember { Animatable(if (Motion.entrance && !Launch.ready) 0f else 1f) }
    LaunchedEffect(Unit) {
        if (intro.value < 1f) {
            snapshotFlow { Launch.ready }.first { it }
            launch { intro.animateTo(1f, spring(dampingRatio = 0.86f, stiffness = 220f)) }
            delay(160)
            barIn.animateTo(1f, spring(dampingRatio = 0.72f, stiffness = 260f))
        }
    }

    CompositionLocalProvider(LocalUi provides ui) {
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
            AnimatedContent(
                nav,
                transitionSpec = {
                    val push = targetState.depth > initialState.depth
                    val pop = targetState.depth < initialState.depth
                    val spec = spring<IntOffset>(dampingRatio = 0.92f, stiffness = 380f)
                    when {
                        push -> (slideInHorizontally(spec) { it } togetherWith
                            (slideOutHorizontally(spec) { -it / 4 } + fadeOut(targetAlpha = 0.6f)))
                            .apply { targetContentZIndex = 1f }
                        pop -> ((slideInHorizontally(spec) { -it / 4 } + fadeIn(initialAlpha = 0.6f)) togetherWith
                            slideOutHorizontally(spec) { it }).apply { targetContentZIndex = -1f }
                        else -> {
                            val dir = if (targetState.tabIndex >= initialState.tabIndex) 1 else -1
                            (fadeIn(tween(220, 40)) + slideInHorizontally(spec) { dir * it / 10 }) togetherWith
                                (fadeOut(tween(140)) + slideOutHorizontally(spec) { -dir * it / 10 })
                        }
                    }
                },
                contentKey = { it.route },
                label = "nav",
                modifier = Modifier.fillMaxSize().graphicsLayer {
                    val v = intro.value
                    alpha = v.coerceIn(0f, 1f); scaleX = 0.94f + 0.06f * v; scaleY = 0.94f + 0.06f * v
                },
            ) { n ->
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                  // The orange glow runs up under the status bar, so the top of the screen is one piece.
                  TopGlow()
                  Box(Modifier.fillMaxSize().statusBarsPadding()) {
                    when (val r = n.route) {
                        Route.Home -> HomeScreen(data)
                        Route.Plan -> PlanScreen(data)
                        Route.Coins -> CoinsScreen(data)
                        Route.Streak -> StreakScreen(data)
                        Route.Bitzy -> BitzyScreen(data)
                        Route.Activity -> ActivityScreen(data)
                        Route.Debts -> DebtsScreen(data)
                        Route.Goals -> GoalsScreen(data)
                        Route.Budgets -> BudgetsScreen(data)
                        Route.Analysis -> AnalysisScreen(data)
                        Route.Planner -> PayPlanScreen(data)
                        Route.Settings -> SettingsScreen(data)
                        is Route.DebtDetail -> DebtDetailScreen(data, r.id)
                    }
                  }
                }
            }

            // Scrim for the quick-add menu
            AnimatedVisibility(menuOpen, enter = fadeIn(tween(200)), exit = fadeOut(tween(200))) {
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)).clickableNoRipple { feel.close(); menuOpen = false })
            }

            AnimatedVisibility(
                isTab, modifier = Modifier.align(Alignment.BottomCenter).graphicsLayer {
                    translationY = (1f - barIn.value) * 140.dp.toPx(); alpha = barIn.value.coerceIn(0f, 1f)
                },
                enter = slideInVertically(Motion.soft()) { it } + fadeIn(),
                exit = slideOutVertically(Motion.soft()) { it } + fadeOut(),
            ) {
                // Tap: the quick-add menu. Hold: straight to logging a spend.
                BottomBar(data, current, menuOpen, onTab = { ui.go(it) }, onFab = {
                    if (menuOpen) feel.close() else feel.menu()
                    menuOpen = !menuOpen
                }, onFabHold = {
                    menuOpen = false; sheet = Sheet.AddTxn(TxnType.OUT)
                }, onRoute = { r -> menuOpen = false; ui.go(r) }) { s -> menuOpen = false; sheet = s }
            }

            SnackbarHost(snack, Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(12.dp)) { d ->
                Snackbar(d, shape = RoundedCornerShape(20.dp), containerColor = extra.ink, contentColor = extra.onInk,
                    actionColor = extra.onInk)
            }
        }
        sheet?.let { s -> SheetHost(s, data) { sheet = null } }
        // First time on Home: a short walkthrough of the money card, Add, the tabs and Bitzy. Once.
        if (Launch.ready && current == Route.Home && sheet == null && !menuOpen && !data.settings.tipsSeen) {
            var settled by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) { delay(900); settled = true }
            if (settled) CoachMarks(homeTips) { Repo.settings { it.copy(tipsSeen = true) } }
        }
        // Today's streak goal just got done (it happens by itself): confetti, once, over whatever screen you're on.
        val keptToday = app.bitz.data.Streaks.doneToday(data)
        var wasKept by remember { mutableStateOf<Boolean?>(null) }
        var confetti by remember { mutableIntStateOf(0) }
        LaunchedEffect(keptToday) {
            if (wasKept == false && keptToday && data.settings.onboarded) {
                confetti++; feel.success()
                ui.toast("Today counts! ${app.bitz.data.Streaks.current(data)}-day streak 🔥")
            }
            wasKept = keptToday
        }
        if (confetti > 0) key(confetti) { Confetti { confetti = 0 } }
        // Cosmetic rewards stay out of the money screens: celebrated only on the Coins screen.
        if (Launch.ready && current == Route.Coins && data.settings.freshUnlocks.isNotEmpty()) UnlockCelebration(data)
        // A new medal is celebrated on the streak screen, where your rank lives.
        if (Launch.ready && current == Route.Streak) RankCelebration(data)
    }
}

private val BAR_H = 62.dp
private val BAR_GAP = 12.dp

/**
 * Floating dark pill with the tabs (the active one expands to show its label) and a separate
 * gradient + button beside it. The quick-add panel morphs out of that button.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun BottomBar(data: AppData, current: Route, menuOpen: Boolean, onTab: (Route) -> Unit, onFab: () -> Unit, onFabHold: () -> Unit, onRoute: (Route) -> Unit, onPick: (Sheet) -> Unit) {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    // Light mode: white pill with a hairline. Dark mode: charcoal pill.
    val pill = if (dark) Color(0xFF262626) else Color.White
    val pillEdge = if (dark) Color(0xFF333333) else Color(0xFFE6E6E6)
    val closeBg = if (dark) Color(0xFF262626) else Color(0xFF151515)
    val panel = MaterialTheme.colorScheme.surfaceContainer
    val p = remember { Animatable(if (menuOpen) 1f else 0f) }
    LaunchedEffect(menuOpen) { p.animateTo(if (menuOpen) 1f else 0f, spring(dampingRatio = 0.8f, stiffness = 420f)) }

    val bg = MaterialTheme.colorScheme.background
    BoxWithConstraints(
        // Flat fade so scrolling content tucks away under the floating bar (no blur, no glass).
        Modifier.fillMaxWidth()
            .background(androidx.compose.ui.graphics.Brush.verticalGradient(0f to bg.copy(alpha = 0f), 0.4f to bg))
            .padding(top = 28.dp).navigationBarsPadding().padding(start = 20.dp, end = 20.dp, bottom = BAR_GAP),
        contentAlignment = Alignment.BottomEnd,
    ) {
        val fullW = maxWidth
        // Quick-add panel: starts as the + button, grows up and to the left into a card above the bar.
        if (p.value > 0.01f) {
            val v = p.value
            Box(
                Modifier.offset(y = lerp(0.dp, -(BAR_H + BAR_GAP), v)).size(lerp(BAR_H, fullW, v), lerp(BAR_H, 300.dp, v))
                    .clip(RoundedCornerShape(lerp(BAR_H / 2, 30.dp, v)))
                    .background(androidx.compose.ui.graphics.lerp(MaterialTheme.colorScheme.primary, panel, ((v - 0.1f) / 0.4f).coerceIn(0f, 1f))),
            ) {
                val a = ((v - 0.45f) / 0.55f).coerceIn(0f, 1f)
                if (a > 0f) QuickAddGrid(data, Modifier.graphicsLayer { alpha = a; translationY = (1 - a) * 24.dp.toPx() }, onRoute, onPick)
            }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier.weight(1f).height(BAR_H).coachTarget("tabs").clip(CircleShape).background(pill).border(1.dp, pillEdge, CircleShape).padding(6.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                // Icons only; the open tab grows into a pill with its name. Closed tabs share what's left.
                tabs.forEach { t ->
                    val on = current == t.route
                    TabItem(t, on, dark, if (on) Modifier else Modifier.weight(1f)) { onTab(t.route) }
                }
            }
            Spacer(Modifier.width(10.dp))
            val fabSrc = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
            val fabDown by fabSrc.collectIsPressedAsState()
            val fabScale by androidx.compose.animation.core.animateFloatAsState(if (fabDown) 0.88f else 1f, Motion.bouncy(), label = "fab")
            Box(
                Modifier.size(BAR_H).coachTarget("add").graphicsLayer { scaleX = fabScale; scaleY = fabScale }
                    .combinedClickable(
                        interactionSource = fabSrc, indication = null,
                        onClickLabel = if (menuOpen) "Close" else "Add", onLongClickLabel = "Log a spend",
                        onLongClick = onFabHold, onClick = onFab,
                    )
                    .clip(CircleShape).then(if (menuOpen) Modifier.background(closeBg) else Modifier.background(Palette.Gradient)),
                contentAlignment = Alignment.Center,
            ) {
                // A plus with its name under it: opens everything you can add. Open, it turns into a close ×.
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Outlined.Add, if (menuOpen) "Close" else "Add. Hold to record an expense.", tint = Color.White,
                        modifier = Modifier.size(26.dp).graphicsLayer { rotationZ = 45f * p.value })
                    Text(if (menuOpen) "Close" else "Add", style = MaterialTheme.typography.labelSmall, color = Color.White, maxLines = 1)
                }
            }
        }
    }
}

/** A tab: just its icon, until it's open; then it stretches into an orange pill that says its name. */
@Composable
private fun TabItem(t: Tab, selected: Boolean, dark: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val activeBg = if (dark) Palette.NightBright.copy(alpha = 0.22f) else extra.tint
    val activeFg = if (dark) Color.White else MaterialTheme.colorScheme.primary
    val idle = if (dark) Color(0xFFA0A0A0) else Color(0xFF7A7A7A)
    val bg by animateColorAsState(if (selected) activeBg else Color.Transparent, tween(220), label = "tabBg")
    val c by animateColorAsState(if (selected) activeFg else idle, tween(220), label = "tabC")
    Box(
        modifier.fillMaxHeight().clip(CircleShape).pressable(scaleTo = 0.9f, feedback = { it.select() }, onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = t.label + if (selected) ", open" else "" },
        contentAlignment = Alignment.Center,
    ) {
        Row(
            Modifier.clip(CircleShape).background(bg).animateContentSize(spring(dampingRatio = 0.8f, stiffness = 500f))
                .padding(horizontal = if (selected) 14.dp else 10.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(if (selected) t.on else t.off, null, tint = c, modifier = Modifier.size(22.dp))
            AnimatedVisibility(selected, enter = fadeIn(tween(160, 60)) + expandHorizontally(spring(dampingRatio = 0.8f, stiffness = 500f)),
                exit = fadeOut(tween(90)) + shrinkHorizontally(spring(dampingRatio = 0.9f, stiffness = 600f))) {
                Text(t.short, style = MaterialTheme.typography.labelLarge, color = c, maxLines = 1, softWrap = false,
                    modifier = Modifier.padding(start = 6.dp))
            }
        }
    }
}

@Composable
private fun QuickAddGrid(data: AppData, modifier: Modifier, onRoute: (Route) -> Unit, onPick: (Sheet) -> Unit) {
    data class Q(val label: String, val icon: ImageVector, val go: () -> Unit)
    // "Save" goes straight to the goal that needs it most this week.
    val saveTo = remember(data) {
        data.weeklyPlan().lines.firstOrNull { it.kind == app.bitz.data.PlanLine.Kind.GOAL }?.refId ?: data.goals.firstOrNull { it.saved < it.target }?.id
    }
    // The two things people do every day get big buttons; the rest sit quietly underneath.
    val more = listOf(
        Q("Save", Icons.Outlined.Savings) { onPick(saveTo?.let { Sheet.Contribute(it) } ?: Sheet.EditGoal()) },
        Q("To cart", Icons.Outlined.ShoppingBasket) { onPick(Sheet.AddToCart) },
        Q("Loan", Icons.Outlined.CreditCard) { onPick(Sheet.EditDebt()) },
        Q("Bill", Icons.Outlined.ReceiptLong) { onPick(Sheet.EditBill()) },
        Q("Calculator", Icons.Outlined.Calculate) { onPick(Sheet.Calculator) },
    )
    Column(modifier.fillMaxSize().padding(18.dp)) {
        Text("What happened?", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(start = 4.dp, bottom = 12.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            BigAdd("Expense", "I spent something", Icons.Outlined.ArrowOutward, true, Modifier.weight(1f)) { onPick(Sheet.AddTxn(TxnType.OUT)) }
            BigAdd("Add money", "I got money", Icons.Outlined.SouthWest, false, Modifier.weight(1f)) { onPick(Sheet.AddTxn(TxnType.IN)) }
        }
        Text("More", style = MaterialTheme.typography.labelMedium, color = extra.muted, modifier = Modifier.padding(start = 4.dp, top = 16.dp, bottom = 8.dp))
        Row(Modifier.fillMaxWidth()) {
            more.forEach { q -> SmallAdd(q.label, q.icon, Modifier.weight(1f), q.go) }
        }
    }
}

/** One of the two everyday actions: a big card that says what it does. */
@Composable
private fun BigAdd(title: String, sub: String, icon: ImageVector, warm: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(24.dp)
    Column(
        modifier.height(112.dp).pressable(scaleTo = 0.95f, onClick = onClick).clip(shape)
            .then(if (warm) Modifier.background(Palette.Gradient) else Modifier.background(MaterialTheme.colorScheme.background))
            .padding(14.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        val fg = if (warm) Color.White else MaterialTheme.colorScheme.onSurface
        Box(Modifier.size(36.dp).clip(CircleShape).background(if (warm) Color.White.copy(alpha = 0.2f) else extra.tint), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = if (warm) Color.White else MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
        }
        Column {
            Text(title, style = MaterialTheme.typography.titleMedium, color = fg, maxLines = 1)
            Text(sub, style = MaterialTheme.typography.bodySmall, color = fg.copy(alpha = 0.8f), maxLines = 1)
        }
    }
}

@Composable
private fun SmallAdd(label: String, icon: ImageVector, modifier: Modifier, onClick: () -> Unit) {
    Column(modifier.pressable(scaleTo = 0.9f, onClick = onClick), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(48.dp).clip(CircleShape).background(MaterialTheme.colorScheme.background), contentAlignment = Alignment.Center) {
            Icon(icon, null, modifier = Modifier.size(22.dp))
        }
        // Five to a row: with very large text the labels grow a little less, so "Calculator" still fits.
        val d = androidx.compose.ui.platform.LocalDensity.current
        CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(d.density, minOf(d.fontScale, 1.1f))) {
            Text(label, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 6.dp), maxLines = 1, softWrap = false)
        }
    }
}
