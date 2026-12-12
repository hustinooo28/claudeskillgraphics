package app.bitz

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import app.bitz.data.*
import app.bitz.ui.*
import com.github.takahirom.roborazzi.captureRoboImage
import androidx.compose.foundation.verticalScroll
import org.junit.Test
import androidx.glance.appwidget.compose
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
    private val sample = AppData(
        schema = 3,
        profile = Profile(ProfileKind.EMPLOYEE, "Mika", listOf(
            Income(label = "Salary", amount = 18000.0, freq = Freq.SEMI_MONTHLY),
            Income(label = "Online selling", amount = 1500.0, freq = Freq.VARIES),
        )),
        jar = Jar(name = "My jar", balance = 12650.0, full = 20000.0, lid = LidStyle.ORANGE),
        txns = listOf(
            Txn(epochDay = t, amount = 245.0, type = TxnType.OUT, category = "Food", note = "Lunch"),
            Txn(epochDay = t, amount = 14000.0, type = TxnType.IN, category = "Salary", note = "Payday"),
            Txn(epochDay = t - 1, amount = 1299.0, type = TxnType.OUT, category = "Shopping", note = "Earbuds"),
            Txn(epochDay = t - 2, amount = 150.0, type = TxnType.OUT, category = "Transport", note = "Jeep + MRT"),
            Txn(epochDay = t - 3, amount = 599.0, type = TxnType.OUT, category = "Load & data", note = "Data promo"),
            Txn(epochDay = t - 9, amount = 2100.0, type = TxnType.OUT, category = "Food", note = "Groceries"),
            Txn(epochDay = t - 16, amount = 1800.0, type = TxnType.OUT, category = "Food", note = "Groceries"),
            Txn(id = "pay1", epochDay = t - 7, amount = 1200.0, type = TxnType.OUT, category = "Loan payment",
                note = "Weekly loan payment · Phone on installment", ref = "repay:r1"),
        ),
        // Last week's plan payment, credited to the phone's first installment (part of it).
        repayments = listOf(Repayment("r1", RepaymentKind.PLAN, t - 7, null, 0L, 120000, weekStartOf(t - 7),
            listOf(Allocation("phone", 0, 120000, 108790)), "pay1")),
        payPlan = PayPlan(1200.0, payDay = t.date().dayOfWeek.value, since = t - 28),
        budgets = listOf(Budget(category = "Food", monthlyLimit = 1500.0, period = BudgetPeriod.WEEK, rollover = true),
            Budget(category = "Shopping", monthlyLimit = 1500.0), Budget(category = "Transport", monthlyLimit = 150.0, period = BudgetPeriod.DAY)),
        debts = listOf(
            Debt(id = "phone", name = "Phone on installment", kind = DebtKind.BNPL, label = "Gadget", principal = 3800.0,
                rateType = RateType.FLAT_MONTHLY, ratePct = 2.95, termMonths = 3, firstDueEpochDay = t + 4, paid = listOf()),
            Debt(name = "Salary loan", kind = DebtKind.LOAN, label = "Needs", principal = 15000.0, rateType = RateType.FLAT_MONTHLY,
                ratePct = 1.59, termMonths = 12, firstDueEpochDay = addMonths(t + 9, -3), paid = listOf(0, 1, 2)),
            Debt(name = "Borrowed from Ate", kind = DebtKind.PERSONAL, label = "Family", principal = 5000.0, termMonths = 5,
                firstDueEpochDay = t + 20, paid = listOf()),
        ),
        bills = listOf(Bill(name = "Electricity", amount = 2350.0, dueEpochDay = t + 9, label = "Needs"),
            Bill(name = "Internet", amount = 1699.0, dueEpochDay = t + 11, label = "Needs")),
        goals = listOf(
            Goal(name = "Emergency fund", target = 50000.0, saved = 18500.0, deadlineEpochDay = addMonths(t, 8), createdEpochDay = t - 120,
                label = "Emergency", lid = LidStyle.METAL, payDay = t.date().dayOfWeek.value,
                history = listOf(Deposit(t - 14, 2000.0), Deposit(t - 7, 1500.0), Deposit(t, 1000.0))),
            Goal(name = "Beach trip", target = 15000.0, saved = 11200.0, deadlineEpochDay = addMonths(t, 3), createdEpochDay = t - 60,
                label = "Travel", history = listOf(Deposit(t - 7, 800.0))),
        ),
        cart = listOf(
            CartItem(id = "c1", name = "Milk tea", emoji = "🧋", price = 120.0, epochDay = t),
            CartItem(id = "c2", name = "Sneakers", emoji = "👟", price = 1899.0, epochDay = t),
            CartItem(id = "c3", name = "Sunscreen", emoji = "🧴", price = 349.0, epochDay = t),
            CartItem(id = "c4", name = "Notebook", emoji = "📚", price = 85.5, epochDay = t),
            CartItem(id = "c5", name = "Plushie", emoji = "🧸", epochDay = t),
            CartItem(id = "old", name = "Cap", emoji = "🧢", price = 450.0, epochDay = weekStartOf(t) - 3),
        ),
        settings = Settings(onboarded = true, tutorialSeen = true, tipsSeen = true, bestStreak = 9, checkIns = (1L..4L).map { t - it }, unlocked = listOf("star", "heart"), designsOn = listOf("star", "heart"),
            points = mapOf("setup" to 50, "m:3" to 20, "m:7" to 50, "d:$t" to 10, "s:$t" to 5) + (1..40).associate { "d:${t - it}" to 10 }, rank = 3, rankSeen = 3),
    )

    private val ui = Ui(go = {}, back = {}, sheet = {}, toast = {})

    init { Motion.entrance = false }

    @Composable
    private fun bigText(content: @Composable () -> Unit) {
        val d = androidx.compose.ui.platform.LocalDensity.current
        CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(d.density, 1.5f), content = content)
    }

    private fun shot(name: String, dark: Boolean = false, content: @Composable () -> Unit) =
        captureRoboImage("../screenshots/$name.png") {
            BitzTheme(if (dark) 2 else 1) {
                androidx.compose.material3.Surface(color = androidx.compose.material3.MaterialTheme.colorScheme.background) {
                    CompositionLocalProvider(LocalUi provides ui) {
                        androidx.compose.foundation.layout.Box { TopGlow(); content() }
                    }
                }
            }
        }

    @Test fun home() = shot("01-home") { AppShell(sample) }
    /** Phone text size at 150%: money rows, the nav labels and the cards must still fit without clipping. */
    @Config(qualifiers = "w393dp-h2900dp-xxhdpi")
    @Test fun homeLargeText() = shot("01h-home-large-text") { bigText { HomeScreen(sample) } }
    @Test fun shellLargeText() = shot("01i-nav-large-text") { bigText { AppShell(sample) } }
    @Test fun loansLargeText() = shot("03d-loans-large-text") { bigText { DebtsScreen(sample) } }
    /** Day one: an empty jar, no streak to lose (so no dot), and the first setup step. */
    @Test fun homeNewUser() = shot("01j-home-new-user") {
        AppShell(AppData(schema = 3, profile = Profile(ProfileKind.STUDENT, "Jo", emptyList()), settings = Settings(onboarded = true, tutorialSeen = true, tipsSeen = true)))
    }
    /** The whole Home, top to bottom, on a very tall screen. */
    @Config(qualifiers = "w393dp-h2900dp-xxhdpi")
    @Test fun homeFull() = shot("01c-home-full") { HomeScreen(sample) }
    /** The streak, opened from the flame: the flame, today's check-in and every month as day cards. */
    @Config(qualifiers = "w393dp-h2200dp-xxhdpi")
    @Test fun streakArchive() = shot("01d-streak-archive") { StreakScreen(sample, calendarOpen = true) }
    /** As it opens: the flame, the week and the medal; the calendar waits for a tap on the week. */
    @Test fun streakClosed() = shot("01l-streak-closed") { StreakScreen(sample) }
    /** Today's goal just done: the confetti, caught mid-fall over the streak screen. */
    @Test fun confetti() = shot("01f-streak-confetti") {
        androidx.compose.foundation.layout.Box { StreakScreen(sample); app.bitz.ui.Confetti(frozenAt = 0.32f) {} }
    }
    @Test fun streakArchiveDark() = shot("01e-streak-archive-dark", dark = true) { StreakScreen(sample, calendarOpen = true) }
    @Config(qualifiers = "w393dp-h1500dp-xxhdpi")
    @Test fun planOwnAmount() = shot("05b-plan-choose-amount") { PayPlanScreen(sample, chooseOwn = true) }
    @Test fun flames() = shot("01k-streak-flames") {
        androidx.compose.foundation.layout.Row(androidx.compose.ui.Modifier.padding(16.dp)) {
            listOf(0, 1, 3, 7, 14, 30, 60, 100).forEach { StreakFlame(it, androidx.compose.ui.Modifier.size(44.dp)) }
        }
    }
    @Test fun homeCart() = shot("01f-home-cart") { HomeScreen(sample, stagePage = 1) }
    @Test fun homeCartEmpty() = shot("01g-home-cart-empty") { HomeScreen(sample.copy(cart = emptyList()), stagePage = 1) }
    @Test fun addToCart() = shot("40-add-to-cart-receipt") { app.bitz.data.Repo.setForPreview(sample); col { AddToCartForm(sample) } }
    @Test fun addToCartReview() = shot("40b-add-to-cart-confirm") { app.bitz.data.Repo.setForPreview(sample); col { AddToCartForm(sample, "Burger", "120", startReview = true) } }
    @Config(qualifiers = "w393dp-h1300dp-xxhdpi")
    @Test fun daySheet() = shot("41-calendar-day") { col { DayForm(Sheet.Day(t), sample) } }
    @Test fun cartItemSheet() = shot("42-cart-item") { col { CartItemForm(Sheet.CartItem("c2"), sample) } }
    @Test fun quickAdd() = shot("01b-quick-add") { AppShell(sample, startWithMenu = true) }
    @Test fun homeDark() = shot("02-home-dark", dark = true) { AppShell(sample) }
    @Test fun homeCartDark() = shot("02b-home-cart-dark", dark = true) { HomeScreen(sample, stagePage = 1) }
    @Test fun debtsDark() = shot("02c-loans-dark", dark = true) { DebtsScreen(sample) }
    @Test fun takeOutDark() = shot("02d-expense-dark", dark = true) { app.bitz.data.Repo.setForPreview(sample); col { TxnForm(Sheet.AddTxn(TxnType.OUT, amount = 250.0), sample) } }
    /** Recording an expense, one question at a time: how much, what for, then check and save. */
    @Test fun recordAmount() = shot("02e-record-1-amount") { app.bitz.data.Repo.setForPreview(sample); col { TxnForm(Sheet.AddTxn(TxnType.OUT, amount = 5666.0), sample) } }
    @Test fun recordWhatFor() = shot("02f-record-2-what-for") { app.bitz.data.Repo.setForPreview(sample); col { TxnForm(Sheet.AddTxn(TxnType.OUT, amount = 250.0), sample, startStep = 1) } }
    @Test fun recordReview() = shot("02g-record-3-review") { app.bitz.data.Repo.setForPreview(sample); col { TxnForm(Sheet.AddTxn(TxnType.OUT, amount = 250.0, note = "Lunch"), sample, startStep = 2) } }
    @Config(qualifiers = "w320dp-h640dp-xhdpi")
    @Test fun recordSmall() = shot("02h-record-small-phone") { app.bitz.data.Repo.setForPreview(sample); col { TxnForm(Sheet.AddTxn(TxnType.OUT, amount = 1234567.0), sample) } }
    @Test fun plan() = shot("03-this-week") { PlanScreen(sample) }
    @Test fun planEmpty() = shot("03b-this-week-no-income") { PlanScreen(sample.copy(profile = null)) }
    /** A student on ₱400 a school day: the sum shows ₱400 × 5 days = ₱2,000, so the figure is never a mystery. */
    @Test fun planStudent() = shot("03c-this-week-student") {
        PlanScreen(AppData(schema = 3, profile = Profile(ProfileKind.STUDENT, "Jo", listOf(Income(label = "Allowance", amount = 400.0, freq = Freq.SCHOOL_DAYS))),
            settings = Settings(onboarded = true)))
    }
    @Test fun debts() = shot("03c-loans-bills") { DebtsScreen(sample) }
    @Test fun debtDetail() = shot("04-schedule") { DebtDetailScreen(sample, sample.debts[1].id) }
    @Test fun payPlan() = shot("05-payment-plan") { PayPlanScreen(sample) }
    @Test fun goals() = shot("06-goals") { GoalsScreen(sample) }
    @Test fun coins() = shot("07-coins") { CoinsScreen(sample) }
    @Test fun bitzy() {
        BitzyChat.lines.clear()
        listOf("hi", "how much can I spend today?", "save 500 to beach trip").forEachIndexed { i, q ->
            if (i > 0) BitzyChat.lines += ChatLine(BitzyChat.id(), true, q)
            val r = app.bitz.assistant.Bitzy.reply(q, sample)
            BitzyChat.lines += ChatLine(BitzyChat.id(), false, r.text, r.action, r.chips)
        }
        shot("08-bitzy") { BitzyScreen(sample) }
    }
    @Test fun bitzyMoods() = shot("32-bitzy-moods") {
        androidx.compose.foundation.layout.Column(androidx.compose.ui.Modifier.padding(16.dp)) {
            app.bitz.assistant.Bitzy.Mood.values().toList().chunked(3).forEach { row ->
                androidx.compose.foundation.layout.Row {
                    row.forEach { m ->
                        androidx.compose.foundation.layout.Column(horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
                            modifier = androidx.compose.ui.Modifier.padding(8.dp)) {
                            BitzyCharacter(m, 96.dp)
                            androidx.compose.material3.Text(m.name.lowercase(), style = androidx.compose.material3.MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        }
    }

    @Test fun settings() = shot("09-settings", dark = true) { SettingsScreen(sample) }
    @Test fun unlock() = shot("15-coin-unlocked") {
        Launch.ready = true
        AppShell(sample.copy(settings = sample.settings.copy(freshUnlocks = listOf("moon"))))
    }
    /** Every design, face-on to edge-on, like a sprite sheet. */
    @Test fun coinSheet() = shot("16-coin-designs") {
        androidx.compose.foundation.layout.Column(androidx.compose.ui.Modifier.padding(12.dp)) {
            app.bitz.jar.CoinArt.designs.forEach { d ->
                androidx.compose.foundation.layout.Row {
                    listOf(0f, 35f, 62f, 84f, 90f, 125f, 180f).forEach { a ->
                        Coin3D(app.bitz.jar.CoinFace.Design(d.id), androidx.compose.ui.Modifier.padding(3.dp).size(42.dp),
                            flipDeg = a, axisDeg = 90f)
                    }
                }
            }
        }
    }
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

    @Test fun widgetBalance() = widgetShot("11-widget-jar", app.bitz.widget.BalanceWidget(), 300, 210)
    @Test fun widgetBalanceSmall() = widgetShot("12-widget-small", app.bitz.widget.BalanceWidget(), 150, 150)
    @Test fun widgetGoal() = widgetShot("13-widget-goal", app.bitz.widget.GoalWidget(), 150, 150)
    @Test fun widgetQuick() = widgetShot("14b-widget-quick", app.bitz.widget.QuickWidget(), 340, 70)
    @Test fun widgetQuickTall() = widgetShot("14c-widget-quick-tall", app.bitz.widget.QuickWidget(), 340, 180)
    @Test fun widgetGoalWide() = widgetShot("14-widget-goal-wide", app.bitz.widget.GoalWidget(), 300, 150)

    @Test fun welcome() = shot("00-welcome") { Welcome() }
    @Test fun welcomeName() = shot("00d-welcome-name") { Welcome(startStep = app.bitz.ui.WelcomeStep.NAME) }
    @Test fun welcomeKind() = shot("00e-welcome-kind") { Welcome(startStep = app.bitz.ui.WelcomeStep.KIND) }
    @Test fun welcomeOften() = shot("00f-welcome-often") { Welcome(startStep = app.bitz.ui.WelcomeStep.OFTEN) }
    @Test fun welcomeAmount() = shot("00g-welcome-amount") { Welcome(startStep = app.bitz.ui.WelcomeStep.AMOUNT) }
    @Test fun welcomeHave() = shot("00h-welcome-have") { Welcome(startStep = app.bitz.ui.WelcomeStep.HAVE) }
    @Test fun tour() = shot("00a-tour") { Tutorial {} }
    /** Before Android's permission prompt: what Bitz would send. */
    @Test fun welcomeReminders() = shot("00b-welcome-reminders") { Welcome(startStep = app.bitz.ui.WelcomeStep.REMIND) }
    /** The first-time walkthrough of Home, on its first tip. */
    @Test fun homeTips() = shot("00c-home-tips") {
        androidx.compose.foundation.layout.Box { AppShell(sample); CoachMarks(homeTips) {} }
    }
    @Test fun nextUp() = shot("01j-home-next-up") { col { GetStarted(sample.copy(settings = sample.settings.copy(guideHidden = false), goals = emptyList())) } }
    /** A small phone (320 × 640): nothing important cut off. */
    /** Home at the poster phone's screen size (below its status bar), so the app lays itself out for it. */
    @Config(qualifiers = "w393dp-h803dp-xxhdpi")
    @Test fun posterHome() = shot("50-poster-home") { AppShell(sample.copy(profile = sample.profile?.copy(name = "Justine"))) }
    @Config(qualifiers = "w320dp-h640dp-xhdpi")
    @Test fun homeSmall() = shot("01h-home-small") { AppShell(sample) }
    /** A brand-new user: an empty jar and the first steps. */
    @Test fun homeNew() = shot("01i-home-new") {
        AppShell(AppData(schema = 3, settings = Settings(onboarded = true, tutorialSeen = true, tipsSeen = true)))
    }

    private fun wizard(name: String, step: Int) = shot(name) {
        androidx.compose.foundation.layout.Column(androidx.compose.ui.Modifier.padding(horizontal = 20.dp, vertical = 24.dp)) {
            CompositionLocalProvider(LocalClose provides {}) {
                LoanWizard(Sheet.EditDebt(name = if (step > 1) "SPayLater" else "", kind = DebtKind.BNPL), sample, startStep = step,
                    startEach = if (step > 2) "1250" else "", startCount = if (step > 2) "6" else "")
            }
        }
    }
    @Test fun loanType() = wizard("17a-add-loan-what", 0)
    @Test fun loanName() = wizard("17b-add-loan-name", 1)
    @Test fun loanHow() = wizard("17c-add-loan-how", 2)
    @Test fun loanAmount() = wizard("17d-add-loan-amount", 3)
    @Test fun loanDue() = wizard("17e-add-loan-due", 4)
    @Test fun loanCheck() = wizard("17f-add-loan-check", 5)
    @Test fun loanDone() = wizard("17g-add-loan-done", 6)
    private fun goalWizard(name: String, step: Int) = shot(name) {
        androidx.compose.foundation.layout.Column(androidx.compose.ui.Modifier.padding(horizontal = 20.dp, vertical = 24.dp)) {
            CompositionLocalProvider(LocalClose provides {}) {
                GoalWizard(Sheet.EditGoal(template = if (step > 0) goalTemplates.last() else null), sample, startStep = step)
            }
        }
    }
    @Test fun goalWhat() = goalWizard("18a-new-goal-what", 0)
    @Test fun goalHowFast() = goalWizard("18b-new-goal-how-fast", 2)
    @Test fun dashboard() = shot("22-home-dashboard") {
        androidx.compose.foundation.layout.Column(androidx.compose.ui.Modifier.padding(20.dp),
            verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(16.dp)) {
            DebtProgressCard(sample); SavingsProgressCard(sample); AnalyticsCard(sample) {}
        }
    }
    @Test fun dashboardEmpty() = shot("22b-home-progress-empty") {
        androidx.compose.foundation.layout.Column(androidx.compose.ui.Modifier.padding(20.dp),
            verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(16.dp)) {
            DebtProgressCard(AppData()); SavingsProgressCard(AppData()); DashedEmpty("Nothing logged yet. Spent something? Log it in two taps.", "Log a spend") {}
        }
    }
    @Test fun checkOffs() = shot("23-home-check-offs") {
        androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.padding(20.dp)) {
            CheckOffCard(sample, preview = mapOf(sample.checkOffs().last().key to 1.0))
        }
    }
    @Test fun bitzyPay() = shot("24-bitzy-what-to-pay") {
        androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.padding(20.dp)) {
            val r = app.bitz.assistant.Bitzy.reply("is there something i should pay?", sample)
            androidx.compose.material3.Text(r.text + "\n\n[" + r.action?.label + "]  " + r.chips.joinToString(" · "))
        }
    }
    @Test fun putToWork() = shot("25-add-funds-put-to-work") {
        app.bitz.data.Repo.setForPreview(sample)
        androidx.compose.foundation.layout.Column(androidx.compose.ui.Modifier.padding(20.dp)) { PutToWork(5000.0) }
    }
    @Test fun homeEmptyCheckOffs() = shot("26-home-nothing-yet") {
        androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.padding(20.dp)) { CheckOffCard(AppData()) }
    }
    private val padala = Goal(name = "Padala", target = 3000.0, saved = 1200.0, deadlineEpochDay = t + 12, kind = GoalKind.SET_ASIDE, repeat = Repeat.MONTHLY)
    @Composable private fun col(content: @Composable () -> Unit) = androidx.compose.foundation.layout.Column(
        androidx.compose.ui.Modifier.padding(20.dp).verticalScroll(androidx.compose.foundation.rememberScrollState())) { content() }
    @Test fun addFunds() = shot("28b-add-funds") { app.bitz.data.Repo.setForPreview(sample); col { TxnForm(Sheet.AddTxn(TxnType.IN), sample) } }
    @Test fun allowanceDays() = shot("34-allowance-days") {
        col {
            val list = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateListOf(Income(label = "Allowance", amount = 80.0, freq = Freq.DAILY, days = listOf(1, 2, 3, 5))) }
            IncomeEditor(list, "₱", ProfileKind.STUDENT)
        }
    }
    @Test fun moneyJourney() = shot("33-streak-one-coin-to-cash") {
        col {
            MoneyJourney(sample.copy(settings = sample.settings.copy(bestStreak = 35)))
        }
    }
    @Test fun safeToSpend() = shot("27-safe-to-spend") { col { SafeToSpendSheet(sample) } }
    /** The + menu's calculator, mid-sum: the expression above, the answer below, "Record" ready. */
    @Test fun calculator() = shot("27b-calculator") { col { CalculatorSheet(sample, keys = "1250×3") } }
    @Test fun quickCapture() = shot("28-quick-capture") {
        val d = sample.copy(txns = sample.txns + listOf(
            Txn(epochDay = t - 1, amount = 26.0, type = TxnType.OUT, category = "Transport", note = "Jeep"),
            Txn(epochDay = t - 2, amount = 26.0, type = TxnType.OUT, category = "Transport", note = "Jeep"),
            Txn(epochDay = t - 1, amount = 45.0, type = TxnType.OUT, category = "Food", note = "Kape"),
            Txn(epochDay = t - 4, amount = 45.0, type = TxnType.OUT, category = "Food", note = "Kape")))
        app.bitz.data.Repo.setForPreview(d)
        col { TxnForm(Sheet.AddTxn(TxnType.OUT), d) }
    }
    @Test fun setAside() = shot("29-goals-set-aside") { GoalsScreen(sample.copy(goals = sample.goals + padala)) }
    @Test fun paydaySplit() = shot("30-payday-split") {
        app.bitz.data.Repo.setForPreview(sample.copy(goals = sample.goals + padala))
        col { PutToWork(14000.0) }
    }
    @Test fun bitzyQuestions() = shot("31-bitzy-everyday-questions") {
        col {
            val d = sample.copy(goals = sample.goals + padala)
            listOf("my salary is delayed", "can i send padala this month?", "what if i pay 1500 extra on my phone?", "will i have enough before the 15th?").forEach { q ->
                val r = app.bitz.assistant.Bitzy.reply(q, d)
                androidx.compose.material3.Text("Q: $q", style = androidx.compose.material3.MaterialTheme.typography.titleSmall)
                androidx.compose.material3.Text(r.text + "\n", style = androidx.compose.material3.MaterialTheme.typography.bodySmall)
            }
        }
    }
    @Config(qualifiers = "w393dp-h1900dp-xxhdpi")
    @Test fun analysis() = shot("19-analytics") { AnalysisScreen(sample) }
    @Test fun analysisDark() = shot("19c-analytics-dark", dark = true) { AnalysisScreen(sample) }
    /** A student on a school-day allowance: the chart looks a week ahead instead of stopping tomorrow. */
    @Config(qualifiers = "w393dp-h1300dp-xxhdpi")
    @Test fun analysisStudent() = shot("19c-analytics-student") {
        val t = today()
        AnalysisScreen(AppData(schema = 3, profile = Profile(ProfileKind.STUDENT, "Jo", listOf(Income(label = "Allowance", amount = 400.0, freq = Freq.SCHOOL_DAYS))),
            jar = Jar(balance = 1102.0), settings = Settings(onboarded = true),
            txns = (0L..9L).flatMap { listOf(Txn(epochDay = t - it, amount = 20.0, type = TxnType.OUT, category = "Transport"),
                Txn(epochDay = t - it, amount = 60.0 + it * 5, type = TxnType.OUT, category = "Food")) }))
    }
    @Test fun analysisEmpty() = shot("19b-analytics-empty") { AnalysisScreen(AppData(schema = 3, settings = Settings(onboarded = true))) }
    private val withJars = sample.copy(otherJars = listOf(
        OtherJar(id = "council", name = "Council funds", shape = JarShape.BOTTLE, lid = LidStyle.METAL, full = 8000.0, opening = 3000.0,
            entries = listOf(JarEntry(epochDay = t, amount = 1250.0, type = TxnType.IN, note = "Dues, Grade 11"),
                JarEntry(epochDay = t - 2, amount = 480.0, type = TxnType.OUT, note = "Tarpaulin"))),
        OtherJar(id = "class", name = "Class fund", shape = JarShape.FLASK, full = 2000.0, opening = 900.0),
    ))
    @Test fun otherJar() = shot("45-other-jar") { HomeScreen(withJars, stagePage = 2) }
    @Test fun otherJarDark() = shot("45b-other-jar-dark", dark = true) { HomeScreen(withJars, stagePage = 3) }
    @Test fun newJar() = shot("45c-new-jar") { HomeScreen(withJars, stagePage = 4) }
    @Test fun manageJar() = shot("45d-other-jar-records") { app.bitz.data.Repo.setForPreview(withJars); col { ManageJarForm(Sheet.ManageJar("council"), withJars) } }
    @Test fun jarMoney() = shot("45e-other-jar-add") { app.bitz.data.Repo.setForPreview(withJars); col { JarMoneyForm(Sheet.JarMoney("council", TxnType.IN), withJars) } }
    @Test fun ranks() = shot("46-ranks") { col { app.bitz.ui.RanksSheet(sample) } }
    @Test fun medals() = shot("46b-medals", dark = true) {
        androidx.compose.foundation.layout.Column(androidx.compose.ui.Modifier.padding(12.dp)) {
            (0..9).chunked(5).forEach { row ->
                androidx.compose.foundation.layout.Row { row.forEach { app.bitz.ui.MedalArt(it, androidx.compose.ui.Modifier.size(74.dp)) } }
            }
            androidx.compose.foundation.layout.Row { (0..4).forEach { app.bitz.ui.MedalArt(it * 2 + 1, androidx.compose.ui.Modifier.size(74.dp), locked = true) } }
        }
    }
    @Test fun newRank() = shot("46c-new-rank") {
        val d = sample.copy(settings = sample.settings.copy(rankSeen = 2))
        androidx.compose.foundation.layout.Box { StreakScreen(d); app.bitz.ui.RankCelebration(d) }
    }
    @Test fun jarShapes() = shapes("44-jar-shapes", false)
    @Test fun jarShapesDark() = shapes("44b-jar-shapes-dark", true)
    private fun shapes(name: String, dark: Boolean) = shot(name, dark) {
        androidx.compose.foundation.layout.Column(androidx.compose.ui.Modifier.padding(8.dp)) {
            app.bitz.data.JarShape.values().toList().withIndex().chunked(4).forEach { row ->
                androidx.compose.foundation.layout.Row {
                    row.forEach { (i, s) -> val l = LidStyle.values()[i % LidStyle.values().size]
                        app.bitz.ui.CoinJar("shape-$i-$dark", 0.55f, l, app.bitz.ui.rememberCoinFaces(sample.settings),
                            androidx.compose.ui.Modifier.size(88.dp, 120.dp).padding(3.dp), coinsAcross = 5f, shape = s)
                    }
                }
            }
        }
    }
    @Test fun madeBy() = shot("09c-made-by") {
        androidx.compose.foundation.layout.Column(androidx.compose.ui.Modifier.padding(20.dp)) {
            app.bitz.ui.CreatorCard {}
            androidx.compose.foundation.layout.Spacer(androidx.compose.ui.Modifier.padding(12.dp))
            app.bitz.ui.SupportSheet()
        }
    }
    @Test fun aiSettings() = shot("09b-settings-ai") { androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.padding(20.dp)) { AiSettings(sample) } }
    @Test fun budgets() = shot("20-budgets") { BudgetsScreen(sample) }
    @Test fun activity() = shot("21-activity") { ActivityScreen(sample) }
    @Test fun loansEmpty() = shot("03d-loans-empty") { DebtsScreen(sample.copy(debts = emptyList(), bills = emptyList())) }
}
