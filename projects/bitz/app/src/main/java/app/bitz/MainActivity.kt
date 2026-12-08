package app.bitz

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
import androidx.fragment.app.FragmentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.EventNote
import androidx.compose.material.icons.filled.Home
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

/** Flips to true when the launch splash starts leaving; on-screen entrance animations wait for it. */
object Launch { var ready by mutableStateOf(false) }

class MainActivity : FragmentActivity() {
    private val askNotif = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        if (savedInstanceState != null) Launch.ready = true
        splash.setOnExitAnimationListener { p -> playSplashExit(p) }
        // Safety net: if the system skips the splash, still run the entrance.
        window.decorView.postDelayed({ Launch.ready = true }, 1200)
        enableEdgeToEdge()
        preferHighestRefreshRate()
        Repo.init(this); Feel.init(this)
        if (savedInstanceState == null) AppLock.onLaunch()
        DeepLink.pending = intent?.getStringExtra("bitz_open")
        if (savedInstanceState == null) intent?.let { receiveShare(it) }
        // Never show balances in the recent-apps preview.
        if (Build.VERSION.SDK_INT >= 33) setRecentsScreenshotEnabled(false)
        if (Build.VERSION.SDK_INT >= 33) askNotif.launch(Manifest.permission.POST_NOTIFICATIONS)
        setContent {
            val data by Repo.data.collectAsStateWithLifecycle()
            val s = data.settings
            // Below Android 13 the only way to hide the preview is FLAG_SECURE (which also blocks screenshots).
            LaunchedEffect(s.blockScreenshots, s.appLock) {
                val secure = s.blockScreenshots || (Build.VERSION.SDK_INT < 33 && s.appLock)
                if (secure) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            }
            LaunchedEffect(s.autoUpdate) { if (s.autoUpdate) app.bitz.update.Updater.check(applicationContext, manual = false) }
            BitzTheme(s.theme) {
                if (AppLock.locked && s.appLock) LockScreen() else AppShell(data)
            }
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        intent.getStringExtra("bitz_open")?.let { DeepLink.pending = it }
        receiveShare(intent)
    }

    /** The coin pops with a little wiggle, then shrinks away while the splash fades into the app. Flat, 2D. */
    private fun playSplashExit(p: SplashScreenViewProvider) {
        val icon = p.iconView
        val pop = android.animation.ObjectAnimator.ofPropertyValuesHolder(
            icon,
            android.animation.PropertyValuesHolder.ofFloat(android.view.View.SCALE_X, 1f, 1.14f, 1f),
            android.animation.PropertyValuesHolder.ofFloat(android.view.View.SCALE_Y, 1f, 1.14f, 1f),
            android.animation.PropertyValuesHolder.ofFloat(android.view.View.ROTATION, 0f, -8f, 6f, 0f),
        ).apply { duration = 300; interpolator = android.view.animation.OvershootInterpolator(2f) }
        val away = android.animation.ObjectAnimator.ofPropertyValuesHolder(
            icon,
            android.animation.PropertyValuesHolder.ofFloat(android.view.View.SCALE_X, 1f, 0.2f),
            android.animation.PropertyValuesHolder.ofFloat(android.view.View.SCALE_Y, 1f, 0.2f),
            android.animation.PropertyValuesHolder.ofFloat(android.view.View.ALPHA, 1f, 0f),
        ).apply { duration = 240; interpolator = android.view.animation.AccelerateInterpolator() }
        val fade = android.animation.ObjectAnimator.ofFloat(p.view, android.view.View.ALPHA, 1f, 0f).apply {
            duration = 260; interpolator = android.view.animation.DecelerateInterpolator()
        }
        android.animation.AnimatorSet().apply {
            play(pop).before(away)
            play(fade).with(away)
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationStart(a: android.animation.Animator) { icon.postDelayed({ Launch.ready = true }, 300) }
                override fun onAnimationEnd(a: android.animation.Animator) { p.remove(); Launch.ready = true }
            })
            start()
        }
    }

    /** "Share to Bitz" from GCash, Shopee, TikTok, Messages… → parsed into the Inbox to confirm. */
    private fun receiveShare(i: android.content.Intent) {
        if (i.action != android.content.Intent.ACTION_SEND) return
        val text = i.getStringExtra(android.content.Intent.EXTRA_TEXT) ?: return
        val msg = when (app.bitz.link.ShareIn.handle(text)) {
            app.bitz.link.ShareIn.Result.ADDED -> { DeepLink.pending = "inbox"; "Added to your Inbox. Check it and confirm." }
            app.bitz.link.ShareIn.Result.SENSITIVE -> "That looks like a code or login message, so Bitz ignored it."
            app.bitz.link.ShareIn.Result.NOTHING_FOUND -> "No amount or due date found in that message."
        }
        android.widget.Toast.makeText(this, msg, android.widget.Toast.LENGTH_LONG).show()
        i.action = null
    }

    override fun onStart() { super.onStart(); AppLock.onForeground() }
    override fun onStop() { super.onStop(); AppLock.onBackground() }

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
    data object Activity : Route
    data object Debts : Route
    data object Goals : Route
    data object Wallets : Route
    data object Budgets : Route
    data object Planner : Route
    data object Inbox : Route
    data object Orders : Route
    data object Settings : Route
    data class DebtDetail(val id: String) : Route
}

private data class Tab(val route: Route, val label: String, val on: ImageVector, val off: ImageVector, val short: String = label)

private val tabs = listOf(
    Tab(Route.Home, "Home", Icons.Filled.Home, Icons.Outlined.Home),
    Tab(Route.Debts, "Pay plans", Icons.Filled.EventNote, Icons.Outlined.EventNote, "Plans"),
    Tab(Route.Goals, "Goals", Icons.Filled.Savings, Icons.Outlined.Savings),
    Tab(Route.Wallets, "Wallets", Icons.Filled.AccountBalanceWallet, Icons.Outlined.AccountBalanceWallet, "Wallet"),
)

class Ui(
    val go: (Route) -> Unit,
    val back: () -> Unit,
    val sheet: (Sheet) -> Unit,
    val toast: (String) -> Unit,
)

val LocalUi = staticCompositionLocalOf<Ui> { error("Ui not provided") }

private data class Nav(val route: Route, val depth: Int, val tabIndex: Int)

@Composable
fun AppShell(data: AppData, startWithMenu: Boolean = false) {
    if (!data.settings.onboarded) { Welcome(); return }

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

    // Widget shortcuts (handled only once unlocked, because AppShell is behind the lock).
    LaunchedEffect(DeepLink.pending) {
        when (DeepLink.pending) {
            "add" -> ui.sheet(Sheet.AddTxn())
            "goals" -> ui.go(Route.Goals)
            "pay" -> ui.go(Route.Debts)
            "home" -> ui.go(Route.Home)
            "inbox" -> ui.go(Route.Inbox)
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
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding()) {
                    when (val r = n.route) {
                        Route.Home -> HomeScreen(data)
                        Route.Activity -> ActivityScreen(data)
                        Route.Debts -> DebtsScreen(data)
                        Route.Goals -> GoalsScreen(data)
                        Route.Wallets -> WalletsScreen(data)
                        Route.Budgets -> BudgetsScreen(data)
                        Route.Planner -> PlannerScreen(data)
                        Route.Inbox -> InboxScreen(data)
                        Route.Orders -> OrdersScreen(data)
                        Route.Settings -> SettingsScreen(data)
                        is Route.DebtDetail -> DebtDetailScreen(data, r.id)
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
                BottomBar(current, menuOpen, onTab = { ui.go(it) }, onFab = {
                    if (menuOpen) feel.close() else feel.menu()
                    menuOpen = !menuOpen
                }) { s -> menuOpen = false; sheet = s }
            }

            SnackbarHost(snack, Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(12.dp)) { d ->
                Snackbar(d, shape = RoundedCornerShape(20.dp), containerColor = extra.ink, contentColor = extra.onInk)
            }
        }
        sheet?.let { s -> SheetHost(s, data) { sheet = null } }
    }
}

private val BAR_H = 62.dp
private val BAR_GAP = 12.dp

/**
 * Floating dark pill with the tabs (the active one expands to show its label) and a separate
 * gradient + button beside it. The quick-add panel morphs out of that button.
 */
@Composable
private fun BottomBar(current: Route, menuOpen: Boolean, onTab: (Route) -> Unit, onFab: () -> Unit, onPick: (Sheet) -> Unit) {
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
                    .background(androidx.compose.ui.graphics.lerp(Palette.Orange, panel, ((v - 0.1f) / 0.4f).coerceIn(0f, 1f))),
            ) {
                val a = ((v - 0.45f) / 0.55f).coerceIn(0f, 1f)
                if (a > 0f) QuickAddGrid(Modifier.graphicsLayer { alpha = a; translationY = (1 - a) * 24.dp.toPx() }, onPick)
            }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier.weight(1f).height(BAR_H).clip(CircleShape).background(pill).border(1.dp, pillEdge, CircleShape).padding(6.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                tabs.forEach { t -> TabItem(t, current == t.route, dark) { onTab(t.route) } }
            }
            Spacer(Modifier.width(10.dp))
            Box(
                Modifier.size(BAR_H).pressable(scaleTo = 0.88f, feedback = {}, onClick = onFab)
                    .clip(CircleShape).then(if (menuOpen) Modifier.background(closeBg) else Modifier.background(Palette.Gradient)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Outlined.Add, "Quick add", tint = Color.White,
                    modifier = Modifier.size(28.dp).graphicsLayer { rotationZ = 135f * p.value })
            }
        }
    }
}

@Composable
private fun TabItem(t: Tab, selected: Boolean, dark: Boolean, onClick: () -> Unit) {
    val activeBg = if (dark) Color.White.copy(alpha = 0.16f) else extra.tint
    val activeFg = if (dark) Color.White else MaterialTheme.colorScheme.primary
    val bg by animateColorAsState(if (selected) activeBg else Color.Transparent, tween(220), label = "tabBg")
    val c by animateColorAsState(if (selected) activeFg else Color(0xFF8E8E8E), tween(220), label = "tabC")
    Row(
        Modifier.fillMaxHeight().pressable(scaleTo = 0.9f, feedback = { it.select() }, onClick = onClick)
            .clip(CircleShape).background(bg).animateContentSize(Motion.soft()).padding(horizontal = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(if (selected) t.on else t.off, t.label, tint = c, modifier = Modifier.size(22.dp))
        AnimatedVisibility(
            selected,
            enter = fadeIn(tween(200, 60)) + expandHorizontally(Motion.soft()),
            exit = fadeOut(tween(120)) + shrinkHorizontally(Motion.soft()),
        ) {
            Text(t.short, style = MaterialTheme.typography.labelLarge, color = c, maxLines = 1, modifier = Modifier.padding(start = 7.dp))
        }
    }
}

@Composable
private fun QuickAddGrid(modifier: Modifier, onPick: (Sheet) -> Unit) {
    data class Q(val label: String, val icon: ImageVector, val sheet: Sheet)
    val items = listOf(
        Q("Expense", Icons.Outlined.ArrowOutward, Sheet.AddTxn(TxnType.OUT)),
        Q("Income", Icons.Outlined.SouthWest, Sheet.AddTxn(TxnType.IN)),
        Q("Move", Icons.Outlined.SwapHoriz, Sheet.Transfer),
        Q("Bill", Icons.Outlined.ReceiptLong, Sheet.EditBill()),
        Q("Loan", Icons.Outlined.AccountBalance, Sheet.EditDebt(kind = DebtKind.LOAN)),
        Q("Pay later", Icons.Outlined.CreditCard, Sheet.EditDebt(kind = DebtKind.BNPL, source = "shopee", name = "SPayLater")),
        Q("Order", Icons.Outlined.LocalShipping, Sheet.EditOrder()),
        Q("Goal", Icons.Outlined.Savings, Sheet.EditGoal()),
    )
    Column(modifier.fillMaxSize().padding(18.dp)) {
        Text("Quick add", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(start = 4.dp, bottom = 14.dp))
        items.chunked(4).forEach { row ->
            Row(Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
                row.forEach { q -> ActionTile(q.label, q.icon, Modifier.weight(1f)) { onPick(q.sheet) } }
            }
        }
    }
}
