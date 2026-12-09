package app.bitz

import app.bitz.data.*
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

/** Home's "Did you do these?" check-offs move money between the jar, goals and loans. */
class CheckOffTest {
    private val now = today()
    private val salary = Profile(ProfileKind.EMPLOYEE, "", listOf(Income(label = "Salary", amount = 20000.0, freq = Freq.MONTHLY)))
    private val goal = Goal(name = "Phone", target = 10000.0, deadlineEpochDay = now + 70)
    private val loan = Debt(name = "SPayLater", kind = DebtKind.BNPL, principal = 3000.0, termMonths = 3, firstDueEpochDay = now + 3)
    private val bill = Bill(name = "Netflix", amount = 549.0, dueEpochDay = now + 2)

    @Before fun start() {
        Repo.setForPreview(AppData(profile = salary, jar = Jar(balance = 5000.0), goals = listOf(goal), debts = listOf(loan), bills = listOf(bill)))
    }

    @Test fun asksAboutPaymentsDueThisWeekAndThisWeeksGoalAmount() {
        val c = Repo.data.value.checkOffs(now)
        assertEquals(listOf(CheckOff.Kind.BILL, CheckOff.Kind.LOAN, CheckOff.Kind.GOAL), c.map { it.kind })   // soonest first
        assertEquals(1000.0, c[1].amount, 0.01)
        assertTrue(c[2].amount in 900.0..1000.0)   // ₱10,000 over the 10–11 weeks left
    }

    @Test fun checkingAGoalAddsToItAndTakesItFromTheJar() {
        val g = Repo.data.value.checkOffs(now).first { it.kind == CheckOff.Kind.GOAL }
        val undo = Repo.checkOff(g)!!
        val d = Repo.data.value
        assertEquals(g.amount, d.goals.single().saved, 0.01)
        assertEquals(5000.0 - g.amount, d.jar.balance, 0.01)
        assertTrue(d.checkOffs(now).none { it.kind == CheckOff.Kind.GOAL })   // done for the week
        Repo.undoCheckOff(undo)
        assertEquals(0.0, Repo.data.value.goals.single().saved, 0.01)
        assertEquals(5000.0, Repo.data.value.jar.balance, 0.01)
    }

    @Test fun checkingALoanMarksItPaidAndLogsThePayment() {
        val l = Repo.data.value.checkOffs(now).first { it.kind == CheckOff.Kind.LOAN }
        val undo = Repo.checkOff(l)!!
        val d = Repo.data.value
        assertTrue(d.debts.single().schedule()[0].paid)
        assertEquals(4000.0, d.jar.balance, 0.01)
        assertEquals("Loan payment", d.txns.single().category)
        Repo.undoCheckOff(undo)
        assertFalse(Repo.data.value.debts.single().schedule()[0].paid)
        assertTrue(Repo.data.value.txns.isEmpty())
        assertEquals(5000.0, Repo.data.value.jar.balance, 0.01)
    }

    @Test fun checkingABillMovesItToNextMonth() {
        val b = Repo.data.value.checkOffs(now).first { it.kind == CheckOff.Kind.BILL }
        Repo.checkOff(b)
        assertEquals(4451.0, Repo.data.value.jar.balance, 0.01)
        assertTrue(Repo.data.value.checkOffs(now).none { it.kind == CheckOff.Kind.BILL })
    }

    @Test fun partSavedAlreadyAsksOnlyForTheRest() {
        val full = Repo.data.value.checkOffs(now).first { it.kind == CheckOff.Kind.GOAL }.amount
        Repo.contribute(goal.id, 400.0, fromJar = true)
        val g = Repo.data.value.checkOffs(now).first { it.kind == CheckOff.Kind.GOAL }
        assertTrue(g.question.contains("the rest"))
        assertEquals(full - 400.0, g.amount, 0.01)
    }

    @Test fun neverEmptyWhenThereIsSomethingToPayOrSave() {
        // No income, a goal with no date, a loan due in 3 weeks: 1.3.1 showed nothing for this.
        val d = AppData(jar = Jar(balance = 3000.0), goals = listOf(Goal(name = "Bike", target = 6000.0)),
            debts = listOf(Debt(name = "GGives", principal = 2000.0, termMonths = 2, firstDueEpochDay = now + 21)))
        val c = d.checkOffs(now)
        assertEquals(listOf("GGives", "Bike"), c.map { it.name })
        assertTrue(c[0].question.startsWith("Paid GGives already"))
        assertEquals(500.0, c[1].amount, 0.01)   // ₱6,000 over 12 weeks
    }
}
