package app.bitz

import app.bitz.data.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

/**
 * Home's debt and savings progress. Every figure comes from the domain (debtSummary, goalSummary,
 * the repayment ledger), so these tests pin the numbers the cards show.
 */
class DashboardTest {
    private val mon = LocalDate.of(2026, 12, 7).toEpochDay()   // a Monday
    private val fri = mon + 4

    private fun loan(id: String, principal: Double, months: Int, first: Long, rate: RateType = RateType.NONE, pct: Double = 0.0, paid: List<Int> = emptyList()) =
        Debt(id = id, name = id, principal = principal, termMonths = months, firstDueEpochDay = first, rateType = rate, ratePct = pct, paid = paid)
    private fun planReq(cents: Long, id: String = newId()) = RepayRequest(id, RepaymentKind.PLAN, cents, weekStart = mon)
    private fun goal(id: String, target: Double, saved: Double, deadline: Long? = null, kind: GoalKind = GoalKind.SAVINGS, archived: Boolean = false) =
        Goal(id = id, name = id, target = target, saved = saved, deadlineEpochDay = deadline, kind = kind, archived = archived, createdEpochDay = mon - 30)
    private val income = Profile(incomes = listOf(Income(label = "Pay", amount = 7000.0, freq = Freq.WEEKLY)))

    @After fun reset() { Repo.writer = null }

    // ---------- debt progress ----------

    @Test fun noLoansIsAnEmptyState() {
        val s = AppData(schema = 3).debtSummary()
        assertEquals(0, s.openLoans)
        assertEquals(0f, s.principalProgress, 0f)
        assertEquals(0L, s.principalCents)
    }

    @Test fun progressIsPrincipalRepaidOverPrincipalOfActiveLoans() {
        val d = AppData(schema = 3, debts = listOf(
            loan("a", 3000.0, 3, fri + 10, paid = listOf(0)),           // 1,000 of 3,000 principal
            loan("b", 1000.0, 2, fri + 10),                             // nothing yet
            loan("done", 500.0, 1, fri - 40, paid = listOf(0)),         // cleared: not active
        ))
        val s = d.debtSummary()
        assertEquals(2, s.openLoans)
        assertEquals(400000L, s.principalCents)
        assertEquals(100000L, s.principalRepaidCents)
        assertEquals(300000L, s.outstandingPrincipalCents)
        assertEquals(0.25f, s.principalProgress, 1e-6f)
        assertEquals("principal = repaid + outstanding", s.principalCents, s.principalRepaidCents + s.outstandingPrincipalCents)
    }

    @Test fun interestIsCoveredBeforePrincipalSoProgressIsNeverOverstated() {
        // 3,000 over 3 months at 2% flat: each installment 1,000 principal + 60 interest.
        val d = AppData(schema = 3, jar = Jar(balance = 5000.0), payPlan = PayPlan(500.0, payDay = 5, since = mon - 28),
            debts = listOf(loan("a", 3000.0, 3, fri + 10, RateType.FLAT_MONTHLY, 2.0)))
        val paid = (d.applyRepayment(planReq(50000), fri) as RepayResult.Done).data
        val s = paid.debtSummary()
        assertEquals("500 paid, 60 of it interest", 44000L, s.principalRepaidCents)
        assertEquals(256000L, s.outstandingPrincipalCents)
    }

    @Test fun aReversedPaymentNoLongerCounts() {
        val d = AppData(schema = 3, jar = Jar(balance = 5000.0), payPlan = PayPlan(500.0, payDay = 5, since = mon - 28),
            debts = listOf(loan("a", 3000.0, 3, fri + 10)))
        val r = d.applyRepayment(planReq(50000), fri) as RepayResult.Done
        assertEquals(50000L, r.data.debtSummary().principalRepaidCents)
        val back = (r.data.applyReversal(r.repayment.id, fri) as RepayResult.Done).data
        assertEquals(0L, back.debtSummary().principalRepaidCents)
        assertEquals(0f, back.debtSummary().principalProgress, 0f)
    }

    @Test fun progressNeverPassesOneHundredPercent() {
        val d = AppData(schema = 3, debts = listOf(loan("a", 3000.0, 3, fri + 10, paid = listOf(0, 1))))
        // Confirmed by the lender beyond the schedule can't push it over: two of three is two thirds.
        assertTrue(d.debtSummary().principalProgress <= 1f)
        assertEquals(2f / 3f, d.debtSummary().principalProgress, 1e-6f)
    }

    @Test fun cardsRefreshAfterARecordedPayment() {
        Repo.writer = {}
        Repo.setForPreview(AppData(schema = 3, jar = Jar(balance = 5000.0), payPlan = PayPlan(500.0, payDay = today().date().dayOfWeek.value),
            debts = listOf(loan("a", 3000.0, 3, today() + 10))))
        assertEquals(0L, Repo.data.value.debtSummary().principalRepaidCents)
        val wk = Repo.data.value.planWeek()!!
        assertTrue(Repo.repay(RepayRequest(newId(), RepaymentKind.PLAN, wk.leftCents, weekStart = wk.weekStart)) is RepayResult.Done)
        assertEquals(50000L, Repo.data.value.debtSummary().principalRepaidCents)
    }

    // ---------- savings progress ----------

    @Test fun noGoalsIsAnEmptyState() {
        val s = AppData(schema = 3).goalSummary(fri)
        assertTrue(s.ordered.isEmpty())
        assertEquals(0f, s.progress, 0f)
        assertNull(s.next); assertNull(s.nearest)
    }

    @Test fun archivedGoalsAndSetAsidesAreLeftOut() {
        val d = AppData(schema = 3, goals = listOf(
            goal("phone", 10000.0, 2500.0),
            goal("old", 5000.0, 5000.0, archived = true),
            goal("tuition", 8000.0, 4000.0, kind = GoalKind.SET_ASIDE),
        ))
        val s = d.goalSummary(fri)
        assertEquals(listOf("phone"), s.ordered.map { it.id })
        assertEquals(250000L, s.savedCents)
        assertEquals(1000000L, s.targetCents)
        assertEquals(0.25f, s.progress, 1e-6f)
    }

    @Test fun savedPastTheTargetCountsOnceAndProgressStaysAtMostFull() {
        val d = AppData(schema = 3, goals = listOf(goal("a", 1000.0, 1500.0), goal("b", 1000.0, 0.0)))
        val s = d.goalSummary(fri)
        assertEquals(100000L, s.savedCents)
        assertEquals(0.5f, s.progress, 1e-6f)
        assertEquals(1, s.active); assertEquals(1, s.completed)
        assertTrue(d.copy(goals = listOf(goal("a", 1000.0, 9000.0))).goalSummary(fri).progress <= 1f)
    }

    @Test fun movingJarMoneyIntoAGoalIsCountedOnce() {
        Repo.writer = {}
        Repo.setForPreview(AppData(schema = 3, jar = Jar(balance = 1000.0), goals = listOf(goal("a", 5000.0, 0.0))))
        val before = Repo.data.value
        Repo.contribute("a", 300.0, fromJar = true)
        Repo.saveNow()
        val after = Repo.data.value
        assertEquals(30000L, after.goalSummary().savedCents)
        assertEquals(700.0, after.jar.balance, 0.001)
        // A transfer, not spending or income: neither the month's totals nor the jar + goals total change.
        assertEquals(before.spentThisMonth(), after.spentThisMonth(), 0.001)
        assertEquals(before.earnedThisMonth(), after.earnedThisMonth(), 0.001)
        assertEquals(before.jar.balance, after.jar.balance + after.goalSummary().saved, 0.001)
    }

    @Test fun goalsInProgressComeFirstBySoonestDeadline() {
        val d = AppData(schema = 3, goals = listOf(
            goal("done", 1000.0, 1000.0, deadline = fri + 5),
            goal("later", 1000.0, 100.0, deadline = fri + 200),
            goal("undated", 1000.0, 900.0),
            goal("soon", 1000.0, 100.0, deadline = fri + 30),
        ))
        assertEquals(listOf("soon", "later", "undated", "done"), d.goalSummary(fri).ordered.map { it.id })
    }

    @Test fun nextContributionIsThisWeeksAmountOnTheGoalsPayDay() {
        val g = goal("phone", 10000.0, 0.0, deadline = mon + 7 * 10).copy(payDay = 5)
        val d = AppData(schema = 3, profile = income, goals = listOf(g))
        val line = d.weeklyPlan(mon).lines.single { it.refId == "phone" }
        val s = d.goalSummary(mon)
        assertEquals("phone", s.next!!.goal.id)
        assertEquals(line.weekly, s.next!!.amount, 0.01)
        assertEquals("Friday this week", fri, s.next!!.day)
        // Once this week's amount is in, the next one is next week's pay day.
        val paid = d.copy(goals = listOf(g.copy(saved = line.weekly, history = listOf(Deposit(mon, line.weekly)))))
        assertEquals(fri + 7, paid.goalSummary(mon).next!!.day)
    }

    @Test fun nearestCompletionIsAnEstimateFromTheWeeklyAmount() {
        val d = AppData(schema = 3, profile = income, goals = listOf(
            goal("big", 20000.0, 0.0, deadline = mon + 7 * 40),
            goal("small", 1000.0, 0.0, deadline = mon + 7 * 4),
        ))
        val (g, day) = d.goalSummary(mon).nearest!!
        assertEquals("small", g.id)
        assertTrue(day <= mon + 7 * 4)
    }
}
