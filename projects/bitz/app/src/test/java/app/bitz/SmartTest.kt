package app.bitz

import app.bitz.assistant.Bitzy
import app.bitz.data.*
import org.junit.Assert.*
import org.junit.Test

/** The goal advisor and Bitzy's check-up: suggestions that account for loans, bills and the week so far. */
class SmartTest {
    private val now = today()
    private val worker = Profile(ProfileKind.EMPLOYEE, "Mika", listOf(Income(label = "Salary", amount = 20000.0, freq = Freq.MONTHLY)))
    private val pricey = Debt(name = "SPayLater", kind = DebtKind.BNPL, principal = 6000.0, rateType = RateType.FLAT_MONTHLY, ratePct = 3.5,
        termMonths = 6, firstDueEpochDay = now + 10)
    private val base = AppData(schema = 2, profile = worker, jar = Jar(balance = 8000.0, full = 20000.0), settings = Settings(onboarded = true))

    @Test fun loansLeaveLessForAGoal() {
        val free = base.goalAdvice(20000.0, 0.0, null).free
        val withLoan = base.copy(debts = listOf(pricey)).goalAdvice(20000.0, 0.0, null)
        assertTrue("loan payments come out first: $free vs ${withLoan.free}", withLoan.free < free)
        assertTrue(withLoan.loans > 0)
        // Every pace fits in what's free.
        assertTrue(withLoan.paces.isNotEmpty())
        assertTrue(withLoan.paces.all { it.weekly <= withLoan.free + 0.01 })
        // Slower paces finish later.
        assertTrue(withLoan.paces.zipWithNext().all { (a, b) -> a.weekly < b.weekly && a.doneDay >= b.doneDay })
    }

    @Test fun expensiveLoanMakesBitzyPickTheEasyPaceButNotForAnEmergencyFund() {
        val d = base.copy(debts = listOf(pricey))
        val trip = d.goalAdvice(20000.0, 0.0, null, "Beach trip")
        assertEquals("Easy", trip.paces.first { it.pick }.name)
        assertTrue(trip.text, trip.text.contains("SPayLater"))
        val ef = d.goalAdvice(20000.0, 0.0, null, "Emergency fund")
        assertEquals("Steady", ef.paces.first { it.pick }.name)
    }

    @Test fun aDateThatNeedsTooMuchIsFlagged() {
        val d = base.copy(debts = listOf(pricey))
        val a = d.goalAdvice(50000.0, 0.0, now + 14)
        assertEquals(GoalFit.TOO_MUCH, a.fit)
        val easy = d.goalAdvice(1000.0, 0.0, addMonths(now, 6))
        assertEquals(GoalFit.FITS, easy.fit)
    }

    @Test fun loanMoneyMovesToTheGoalOnceLoansAreDone() {
        val a = base.copy(debts = listOf(pricey)).goalAdvice(60000.0, 0.0, null, "Laptop")
        val pick = a.paces.first { it.pick }
        assertNotNull(a.afterLoans)
        assertTrue(a.afterLoans!! < pick.doneDay)
    }

    @Test fun noIncomeAsksForIt() {
        val a = base.copy(profile = null).goalAdvice(5000.0, 0.0, null)
        assertEquals(GoalFit.NO_INCOME, a.fit)
        assertTrue(a.paces.isNotEmpty())
    }

    @Test fun checkUpPutsLatePaymentsFirst() {
        val late = Debt(name = "GGives", principal = 3000.0, termMonths = 3, firstDueEpochDay = now - 3)
        val ins = base.copy(debts = listOf(late)).insights(now)
        assertEquals(Tone.URGENT, ins.first().tone)
        assertTrue(ins.first().title.contains("GGives"))
        assertTrue(ins.any { it.action == Do.RepaymentPlan })
    }

    @Test fun checkUpSuggestsAnEmergencyFundAndThenStops() {
        val first = base.insights(now)
        assertTrue(first.any { it.id == "emergency" })
        val withFund = base.copy(goals = listOf(Goal(name = "Emergency fund", target = 20000.0, saved = 2000.0))).insights(now)
        assertTrue(withFund.none { it.id == "emergency" })
    }

    @Test fun checkUpWarnsWhenSpendingIsFasterThanSafe() {
        val heavy = (0..13).map { Txn(epochDay = now - it, amount = 900.0, type = TxnType.OUT, category = "Shopping") }
        val spent = base.copy(jar = Jar(balance = 1000.0), txns = heavy)
        assertTrue(spent.insights(now).map { it.id }.toString(), spent.insights(now).any { it.id == "pace" || it.id == "short" })
    }

    @Test fun bitzyAnswersHowMuchToSaveAroundLoans() {
        val r = Bitzy.reply("how much should i save?", base.copy(debts = listOf(pricey)), now)
        assertTrue(r.text, r.text.contains("loans"))
        assertTrue(r.text, r.text.contains("a week"))
    }
}
