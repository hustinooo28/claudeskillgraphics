package app.bitz

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import app.bitz.data.*
import app.bitz.ui.*
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Test
import androidx.glance.appwidget.compose
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Renders key screens with sample data into screenshots/ (run: ./gradlew testDebugUnitTest). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w393dp-h852dp-xxhdpi", application = android.app.Application::class)
class ScreenshotTest {
    private val t = today()
    private val gcash = Account(name = "GCash", kind = AccountKind.EWALLET, source = "gcash", balance = 8420.50)
    private val gotyme = Account(name = "GoTyme", kind = AccountKind.BANK, source = "gotyme", balance = 15200.0)
    private val sample = AppData(
        accounts = listOf(
            Account(name = "Cash", kind = AccountKind.CASH, balance = 1850.0), gcash, gotyme,
            Account(name = "SPayLater", kind = AccountKind.CREDIT, source = "shopee", balance = 6200.0, creditLimit = 10000.0),
        ),
        txns = listOf(
            Txn(epochDay = t, amount = 245.0, type = TxnType.OUT, category = "Food", accountId = gcash.id, note = "Jollibee lunch"),
            Txn(epochDay = t, amount = 18500.0, type = TxnType.IN, category = "Salary", accountId = gotyme.id, note = "Payroll"),
            Txn(epochDay = t - 1, amount = 1299.0, type = TxnType.OUT, category = "Shopping", accountId = gcash.id, note = "Shopee – earbuds"),
            Txn(epochDay = t - 2, amount = 150.0, type = TxnType.OUT, category = "Transport", note = "Grab"),
            Txn(epochDay = t - 3, amount = 599.0, type = TxnType.OUT, category = "Load & data", accountId = gcash.id, note = "Globe GoSURF"),
        ),
        budgets = listOf(Budget(category = "Food", monthlyLimit = 6000.0), Budget(category = "Shopping", monthlyLimit = 1500.0),
            Budget(category = "Transport", monthlyLimit = 2500.0)),
        debts = listOf(
            Debt(name = "SPayLater – iPhone case & bag", kind = DebtKind.BNPL, source = "shopee", principal = 3800.0,
                rateType = RateType.FLAT_MONTHLY, ratePct = 2.95, termMonths = 3, firstDueEpochDay = t + 4, paid = listOf()),
            Debt(name = "GLoan", kind = DebtKind.LOAN, source = "gcash", principal = 15000.0, rateType = RateType.FLAT_MONTHLY,
                ratePct = 1.59, termMonths = 12, firstDueEpochDay = addMonths(t + 9, -3), paid = listOf(0, 1, 2)),
            Debt(name = "Borrowed from Ate", kind = DebtKind.PERSONAL, principal = 5000.0, termMonths = 5,
                firstDueEpochDay = t + 20, paid = listOf()),
        ),
        bills = listOf(Bill(name = "Meralco", amount = 2350.0, dueEpochDay = t + 2), Bill(name = "PLDT Fiber", amount = 1699.0, dueEpochDay = t + 11)),
        goals = listOf(
            Goal(name = "Emergency fund", target = 50000.0, saved = 18500.0, deadlineEpochDay = addMonths(t, 8), createdEpochDay = t - 120,
                history = listOf(Deposit(t - 14, 2000.0), Deposit(t - 7, 1500.0), Deposit(t, 1000.0))),
            Goal(name = "Boracay trip", target = 15000.0, saved = 11200.0, deadlineEpochDay = addMonths(t, 3), createdEpochDay = t - 60,
                history = listOf(Deposit(t - 7, 800.0))),
        ),
        orders = listOf(Order(item = "Air fryer 4L", source = "shopee", amount = 1890.0, pay = OrderPay.COD, status = OrderStatus.SHIPPED, etaEpochDay = t + 1)),
        inbox = listOf(Capture(source = "shopee", text = "Your SPayLater bill of ₱1,378.23 is due on Dec 15. Pay now to avoid late fees.",
            postedAt = System.currentTimeMillis(), amount = 1378.23, kind = CaptureKind.DUE, dueEpochDay = t + 7)),
        settings = Settings(onboarded = true, captureSources = listOf("shopee", "gcash"),
            consents = mapOf("shopee" to System.currentTimeMillis() - 86_400_000, "gcash" to System.currentTimeMillis())),
    )

    private val ui = Ui(go = {}, back = {}, sheet = {}, toast = {})

    init { Motion.entrance = false }

    private fun shot(name: String, dark: Boolean = false, content: @Composable () -> Unit) =
        captureRoboImage("../screenshots/$name.png") {
            BitzTheme(if (dark) 2 else 1) {
                androidx.compose.material3.Surface(color = androidx.compose.material3.MaterialTheme.colorScheme.background) {
                    CompositionLocalProvider(LocalUi provides ui) { content() }
                }
            }
        }

    @Test fun home() = shot("01-home") { AppShell(sample) }
    @Test fun quickAdd() = shot("01b-quick-add") { AppShell(sample, startWithMenu = true) }
    @Test fun homeDark() = shot("02-home-dark", dark = true) { AppShell(sample) }
    @Test fun payPlans() = shot("03-pay-plans") { DebtsScreen(sample) }
    @Test fun debtDetail() = shot("04-schedule") { DebtDetailScreen(sample, sample.debts[1].id) }
    @Test fun planner() = shot("05-payoff-plan") { PlannerScreen(sample) }
    @Test fun goals() = shot("06-goals") { GoalsScreen(sample) }
    @Test fun wallets() = shot("07-wallets") { WalletsScreen(sample) }
    @Test fun walletOpen() = shot("07b-wallet-card-open") { WalletsScreen(sample, openId = gcash.id) }
    @Test fun inbox() = shot("08-inbox") { InboxScreen(sample) }
    @Test fun settings() = shot("09-settings", dark = true) { SettingsScreen(sample) }
    @OptIn(androidx.glance.ExperimentalGlanceApi::class)
    private fun widgetShot(name: String, widget: androidx.glance.appwidget.GlanceAppWidget, w: Int, h: Int) {
        val ctx = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        Repo.setForPreview(sample)
        val rv = kotlinx.coroutines.runBlocking { widget.compose(ctx, size = androidx.compose.ui.unit.DpSize(w.dp, h.dp)) }
        val frame = android.widget.FrameLayout(ctx).apply { setBackgroundColor(0xFFE9E4DC.toInt()); setPadding(40, 40, 40, 40) }
        val v = rv.apply(ctx, frame)
        val density = ctx.resources.displayMetrics.density
        frame.addView(v, android.widget.FrameLayout.LayoutParams((w * density).toInt(), (h * density).toInt()))
        val spec = { px: Int -> android.view.View.MeasureSpec.makeMeasureSpec(px, android.view.View.MeasureSpec.EXACTLY) }
        frame.measure(spec(((w * density) + 80).toInt()), spec(((h * density) + 80).toInt()))
        frame.layout(0, 0, frame.measuredWidth, frame.measuredHeight)
        val bmp = android.graphics.Bitmap.createBitmap(frame.measuredWidth, frame.measuredHeight, android.graphics.Bitmap.Config.ARGB_8888)
        frame.draw(android.graphics.Canvas(bmp))
        java.io.File("../screenshots/$name.png").outputStream().use { bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun widgetBalance() = widgetShot("11-widget-safe-to-spend", app.bitz.widget.BalanceWidget(), 300, 210)
    @Test fun widgetBalanceSmall() = widgetShot("12-widget-small", app.bitz.widget.BalanceWidget(), 150, 150)
    @Test fun widgetGoal() = widgetShot("13-widget-goal", app.bitz.widget.GoalWidget(), 150, 150)
    @Test fun widgetGoalWide() = widgetShot("14-widget-goal-wide", app.bitz.widget.GoalWidget(), 300, 150)

    @Test fun welcome() = shot("00-welcome") { Welcome() }
}
