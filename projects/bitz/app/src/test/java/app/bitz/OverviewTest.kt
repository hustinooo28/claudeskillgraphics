package app.bitz

import app.bitz.data.*
import org.junit.Assert.*
import org.junit.Test

/**
 * The money facts at the top of Home and what notifications say. Every Home figure has to be the
 * same number the screen behind it shows (one source), worked out from what was recorded.
 */
class OverviewTest {
    private val now = today()
    private val weekly = Profile(incomes = listOf(Income(label = "Pay", amount = 7000.0, freq = Freq.WEEKLY)))
    private fun spend(amount: Double, day: Long = now, ref: String? = null, category: String = "Food") =
        Txn(epochDay = day, amount = amount, type = TxnType.OUT, category = category, ref = ref)

    @Test fun everyFigureIsTheSameAsTheScreenBehindIt() {
        val d = AppData(schema = 3, profile = weekly, jar = Jar(balance = 3000.0),
            debts = listOf(Debt(id = "l", name = "SPayLater", principal = 3000.0, termMonths = 3, firstDueEpochDay = now + 5, paid = listOf(0))),
            goals = listOf(Goal(id = "g", name = "Phone", target = 10000.0, saved = 2500.0)),
            txns = listOf(spend(150.0))).withLedger()
        val o = d.homeOverview(now)
        assertEquals(d.jar.balance, o.jar, 0.0)
        assertEquals(d.safeToSpend(now).safe, o.canSpend.safe, 0.0)
        assertEquals(d.weeklyPlan(now).free.coerceAtLeast(0.0), o.weekBudget!!, 0.0)
        assertEquals(d.spentThisWeek(now), o.weekSpent, 0.0)
        assertEquals(d.debtSummary().remaining, o.debtLeft, 0.0)
        assertEquals(d.debtSummary().progress, o.debtPaid, 0f)
        assertEquals(d.goalSummary(now).saved, o.saved, 0.0)
        assertEquals(0.25f, o.savingsProgress, 1e-6f)
    }

    @Test fun noIncomeMeansNoMadeUpBudget() {
        val o = AppData(schema = 3, jar = Jar(balance = 500.0)).homeOverview(now)
        assertNull(o.weekBudget)
        assertNull(o.weekLeft)
    }

    @Test fun weekLeftIsBudgetMinusEverydaySpendingOnly() {
        val d = AppData(schema = 3, profile = weekly, jar = Jar(balance = 5000.0),
            txns = listOf(spend(200.0), spend(99.99), spend(1299.0, ref = "bill:x", category = "Bills"), spend(500.0, category = "Savings")))
        val o = d.homeOverview(now)
        assertEquals("bill payments and savings aren't spending", 29999L, o.weekSpent.cents())
        assertEquals(o.weekBudget!!.cents() - 29999L, o.weekLeft!!.cents())
    }

    @Test fun overspendingShowsAsNegativeNotZero() {
        val d = AppData(schema = 3, profile = weekly, jar = Jar(balance = 50000.0), txns = listOf(spend(20000.0)))
        assertTrue(d.homeOverview(now).weekLeft!! < 0)
    }

    @Test fun debtProgressMovesOnlyWithRecordedPayments() {
        val loan = Debt(id = "l", name = "GGives", principal = 3000.0, termMonths = 3, firstDueEpochDay = now + 3)
        val before = AppData(schema = 3, jar = Jar(balance = 5000.0), debts = listOf(loan)).withLedger()
        assertEquals(0f, before.homeOverview(now).debtPaid, 0f)
        val req = RepayRequest(newId(), RepaymentKind.INSTALLMENT, 100000L, debtId = "l", index = 0)
        val after = (before.applyRepayment(req, now) as RepayResult.Done).data
        val o = after.homeOverview(now)
        assertEquals(200000L, o.debtLeft.cents())
        assertEquals(1f / 3f, o.debtPaid, 1e-4f)
        assertEquals("the jar paid it", 400000L, o.jar.cents())
    }

    @Test fun theNextPaymentIsTheLateOneFirst() {
        val d = AppData(schema = 3, bills = listOf(
            Bill(id = "a", name = "Internet", amount = 1299.0, dueEpochDay = now + 2),
            Bill(id = "b", name = "Water", amount = 300.0, dueEpochDay = now - 3),
        ))
        val o = d.homeOverview(now)
        assertEquals("Water", o.nextDue!!.title)
        assertEquals(1, o.lateCount)
    }

    @Test fun withARepaymentPlanThisWeeksPaymentIsTheNextOne() {
        val d = AppData(schema = 3, jar = Jar(balance = 5000.0), payPlan = PayPlan(500.0, payDay = java.time.LocalDate.ofEpochDay(now).dayOfWeek.value, since = now - 28),
            debts = listOf(Debt(id = "l", name = "Phone", principal = 3000.0, termMonths = 3, firstDueEpochDay = now + 10))).withLedger()
        val n = d.homeOverview(now).nextDue!!
        assertEquals(PLAN_ID, n.refId)
        assertEquals(50000L, n.amount.cents())
        assertEquals(now, n.epochDay)
    }

    // ---------- notifications ----------

    @Test fun lateIsCalledLateNeverComingUp() {
        val d = AppData(schema = 3, jar = Jar(balance = 1000.0), bills = listOf(Bill(id = "b", name = "Water", amount = 300.0, dueEpochDay = now - 3)))
        val n = d.dueNotice(3, now)!!
        assertTrue(n.title, n.title.contains("late"))
        assertFalse(n.title.contains("coming up"))
        assertTrue(n.lines.single().contains("late since"))
    }

    @Test fun mixedLateAndSoonSaysBoth() {
        val d = AppData(schema = 3, jar = Jar(balance = 5000.0), bills = listOf(
            Bill(id = "a", name = "Internet", amount = 1299.0, dueEpochDay = now + 2),
            Bill(id = "b", name = "Water", amount = 300.0, dueEpochDay = now - 3),
        ))
        assertEquals("1 payment late, 1 coming up", d.dueNotice(3, now)!!.title)
    }

    @Test fun thePaidButtonSaysWhatItLeavesAndIsHiddenWhenTheJarCantCoverIt() {
        val bill = Bill(id = "a", name = "Internet", amount = 1299.0, dueEpochDay = now + 1)
        val ok = AppData(schema = 3, jar = Jar(balance = 2000.0), bills = listOf(bill)).dueNotice(3, now)!!
        assertEquals("a", ok.payable!!.refId)
        assertTrue(ok.buttonNote!!, ok.buttonNote!!.contains("leaving ₱701"))
        val short = AppData(schema = 3, jar = Jar(balance = 500.0), bills = listOf(bill)).dueNotice(3, now)!!
        assertNull(short.payable)
        assertNull(short.buttonNote)
    }

    @Test fun nothingDueMeansNoNotice() {
        val d = AppData(schema = 3, bills = listOf(Bill(name = "Rent", amount = 5000.0, dueEpochDay = now + 20)))
        assertNull(d.dueNotice(3, now))
    }

    @Test fun quietAtNight() {
        assertTrue(inQuietHours(21)); assertTrue(inQuietHours(23)); assertTrue(inQuietHours(0)); assertTrue(inQuietHours(7))
        assertFalse(inQuietHours(8)); assertFalse(inQuietHours(12)); assertFalse(inQuietHours(20))
    }

    @Test fun savingsNudgeOnlyWithAPlannedAmountToday() {
        assertNull(AppData(schema = 3, jar = Jar(balance = 1000.0)).savingsNotice(now))
        val d = AppData(schema = 3, profile = weekly, jar = Jar(balance = 3000.0),
            goals = listOf(Goal(id = "g", name = "Phone", target = 10000.0, createdEpochDay = now - 30)))
        val next = d.goalSummary(now).next
        val n = d.savingsNotice(now)
        if (next?.day == now) assertTrue(n!!.lines.single().contains("Phone")) else assertNull(n)
    }
}
