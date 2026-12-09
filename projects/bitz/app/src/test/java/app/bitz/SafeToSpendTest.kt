package app.bitz

import app.bitz.data.*
import org.junit.Assert.*
import org.junit.Test

/** Safe to spend: what's left in the jar after what's due before money comes in again. */
class SafeToSpendTest {
    private val now = today()
    private val weekly = Profile(ProfileKind.EMPLOYEE, "", listOf(Income(label = "Salary", amount = 5000.0, freq = Freq.WEEKLY)))
    /** Paid 3 days ago, weekly: next pay is in 4 days. */
    private val paid = Txn(epochDay = now - 3, amount = 5000.0, type = TxnType.IN, category = "Salary")
    private val base = AppData(profile = weekly, jar = Jar(balance = 3000.0), txns = listOf(paid), settings = Settings(onboarded = true))

    @Test fun knownPaydaySetsTheWindow() {
        val s = base.safeToSpend(now)
        assertEquals(now + 4, s.until)
        assertFalse(s.incomeEstimated)
        assertTrue(s.untilText, s.untilText.startsWith("until payday"))
        assertEquals(3000.0, s.safe, 0.01)
        assertEquals(750.0, s.perDay, 0.01)
    }

    @Test fun noIncomeMeansSevenDaysAndNoGuessedMoney() {
        val s = base.copy(profile = null).safeToSpend(now)
        assertTrue(s.noIncome)
        assertEquals(now + 7, s.until)
        assertEquals("for the next 7 days", s.untilText)
        assertEquals(3000.0, s.safe, 0.01)   // expected income is never added
    }

    @Test fun guessedPaydayIsLabelledAnEstimate() {
        val monthly = Profile(ProfileKind.EMPLOYEE, "", listOf(Income(label = "Salary", amount = 20000.0, freq = Freq.MONTHLY)))
        val s = base.copy(profile = monthly, txns = emptyList()).safeToSpend(now)
        assertTrue(s.incomeEstimated)
        assertTrue(s.untilText, s.untilText.startsWith("until about"))
    }

    @Test fun paidInstallmentsAreNotReserved() {
        val loan = Debt(name = "Phone", principal = 1000.0, termMonths = 1, firstDueEpochDay = now + 2)
        assertEquals(2000.0, base.copy(debts = listOf(loan)).safeToSpend(now).safe, 0.01)
        assertEquals(3000.0, base.copy(debts = listOf(loan.copy(paid = listOf(0)))).safeToSpend(now).safe, 0.01)
    }

    @Test fun overduePaymentsAreReservedAndMarkedLate() {
        val late = Bill(name = "Water", amount = 400.0, dueEpochDay = now - 2, repeat = Repeat.NONE)
        val s = base.copy(bills = listOf(late)).safeToSpend(now)
        assertEquals(2600.0, s.safe, 0.01)
        assertTrue(s.payments.single().late)
    }

    @Test fun dueOnTheLastDayCountsButTheDayAfterDoesNot() {
        val s = base.safeToSpend(now)
        val onDay = Bill(name = "Net", amount = 1000.0, dueEpochDay = s.until, repeat = Repeat.NONE)
        val after = Bill(name = "Load", amount = 300.0, dueEpochDay = s.until + 1, repeat = Repeat.NONE)
        assertEquals(2000.0, base.copy(bills = listOf(onDay, after)).safeToSpend(now).safe, 0.01)
    }

    @Test fun payingABillFromTheJarLeavesSafeToSpendTheSame() {
        val net = Bill(name = "Net", amount = 1000.0, dueEpochDay = now + 1, repeat = Repeat.MONTHLY)
        val d = base.copy(bills = listOf(net))
        val before = d.safeToSpend(now).safe
        val c = d.checkOffs(now).first { it.kind == CheckOff.Kind.BILL }
        val after = d.applyCheckOff(c, c.amount, now)!!.first
        assertEquals(2000.0, after.jar.balance, 0.01)
        assertEquals("not subtracted twice", before, after.safeToSpend(now).safe, 0.01)
    }

    @Test fun payingAnInstallmentLeavesSafeToSpendTheSame() {
        val loan = Debt(name = "Phone", principal = 1200.0, termMonths = 1, firstDueEpochDay = now + 1)
        val d = base.copy(debts = listOf(loan))
        val before = d.safeToSpend(now).safe
        val c = d.checkOffs(now).first { it.kind == CheckOff.Kind.LOAN }
        val after = d.applyCheckOff(c, c.amount, now)!!.first
        assertEquals(before, after.safeToSpend(now).safe, 0.01)
    }

    @Test fun goalAmountsAreAChoiceNotHeldBack() {
        val g = Goal(name = "Bike", target = 4000.0, deadlineEpochDay = now + 56, payDay = now.date().dayOfWeek.value)
        val d = base.copy(goals = listOf(g))
        val s = d.safeToSpend(now)
        assertEquals(0.0, s.reservedCommitments, 0.0)
        assertEquals(3000.0, s.safe, 0.01)
        // Saving it moves money out of the jar, so Safe to spend goes down by exactly that, once.
        val c = d.checkOffs(now).first { it.kind == CheckOff.Kind.GOAL }
        val after = d.applyCheckOff(c, c.amount, now)!!.first
        assertEquals(s.safe - c.amount, after.safeToSpend(now).safe, 0.01)
    }

    @Test fun moneyAlreadyInGoalsIsNeitherSpendableNorSubtractedAgain() {
        val done = Goal(name = "Fund", target = 5000.0, saved = 5000.0)
        val s = base.copy(goals = listOf(done)).safeToSpend(now)
        assertEquals(5000.0, s.inJars, 0.01)
        assertEquals(3000.0, s.safe, 0.01)
    }

    @Test fun spendingInAnEssentialBudgetDoesNotLowerItTwice() {
        val food = Budget(category = "Food", monthlyLimit = 200.0, period = BudgetPeriod.DAY)
        val d = base.copy(budgets = listOf(food))
        val before = d.safeToSpend(now)
        assertEquals(800.0, before.reservedEssentials, 0.01)   // 4 days × ₱200
        val lunch = Txn(epochDay = now, amount = 100.0, type = TxnType.OUT, category = "Food")
        val after = d.copy(jar = Jar(balance = 2900.0), txns = d.txns + lunch).safeToSpend(now)
        assertEquals(before.safe, after.safe, 0.01)
        assertEquals(100.0, after.spentToday, 0.01)
    }

    @Test fun nonEssentialBudgetsAreNotHeldBack() {
        val fun_ = Budget(category = "Shopping", monthlyLimit = 1000.0, period = BudgetPeriod.WEEK)
        assertEquals(0.0, base.copy(budgets = listOf(fun_)).safeToSpend(now).reservedEssentials, 0.01)
    }

    @Test fun negativeJarIsShortAndNeverANegativeDailyAmount() {
        val bill = Bill(name = "Rent", amount = 500.0, dueEpochDay = now + 1, repeat = Repeat.NONE)
        val s = base.copy(jar = Jar(balance = -200.0), bills = listOf(bill)).safeToSpend(now)
        assertEquals(700.0, s.short, 0.01)
        assertEquals(0.0, s.perDay, 0.01)
    }

    @Test fun repeatingBillIsReservedOncePerDueDate() {
        val weeklyBill = Bill(name = "Tutor", amount = 300.0, dueEpochDay = now, repeat = Repeat.WEEKLY)
        val s = base.copy(profile = null).safeToSpend(now)   // 7-day window: today and next week's both fall in it
        assertEquals(now + 7, s.until)
        assertEquals(2, base.copy(profile = null, bills = listOf(weeklyBill)).safeToSpend(now).payments.size)
    }

    @Test fun recordsOlderThanTwoDaysAreFlagged() {
        val old = Txn(epochDay = now - 4, amount = 50.0, type = TxnType.OUT, category = "Food")
        assertTrue(base.copy(txns = listOf(paid, old)).safeToSpend(now).stale)
        val fresh = Txn(epochDay = now, amount = 50.0, type = TxnType.OUT, category = "Food")
        assertFalse(base.copy(txns = listOf(paid, fresh)).safeToSpend(now).stale)
    }
}
