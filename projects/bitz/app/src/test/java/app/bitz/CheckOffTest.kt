package app.bitz

import app.bitz.data.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

/** Home's "Did you do these?" check-offs run real operations: the ledger for loans, bills, goals. */
class CheckOffTest {
    private val now = today()
    /** Goals are asked about on their pay day: today's weekday, so they show today. */
    private val payDay = now.date().dayOfWeek.value
    private val salary = Profile(ProfileKind.EMPLOYEE, "", listOf(Income(label = "Salary", amount = 20000.0, freq = Freq.MONTHLY)))
    private val goal = Goal(name = "Phone", target = 10000.0, deadlineEpochDay = now + 70, payDay = payDay)
    private val loan = Debt(name = "SPayLater", kind = DebtKind.BNPL, principal = 3000.0, termMonths = 3, firstDueEpochDay = now + 3)
    private val bill = Bill(name = "Netflix", amount = 549.0, dueEpochDay = now + 2)

    @Before fun start() {
        Repo.writer = {}
        Repo.setForPreview(AppData(schema = 3, profile = salary, jar = Jar(balance = 5000.0), goals = listOf(goal), debts = listOf(loan), bills = listOf(bill)))
    }
    @After fun end() { Repo.writer = null }

    @Test fun asksAboutWhatsDueWithinThreeDaysAndTheGoalOnItsPayDay() {
        val c = Repo.data.value.checkOffs(now)
        assertEquals(listOf(CheckOff.Kind.BILL, CheckOff.Kind.LOAN, CheckOff.Kind.GOAL), c.map { it.kind })   // soonest first
        assertEquals(1000.0, c[1].amount, 0.01)
        assertTrue(c[2].amount in 900.0..1000.0)   // ₱10,000 over the 10–11 weeks left
    }

    @Test fun checkingAGoalAddsToItAndReversingKeepsTheHistory() {
        val g = Repo.data.value.checkOffs(now).first { it.kind == CheckOff.Kind.GOAL }
        val undo = (Repo.checkOff(g) as CheckResult.Done).undo
        val d = Repo.data.value
        assertEquals(g.amount, d.goals.single().saved, 0.01)
        assertEquals(5000.0 - g.amount, d.jar.balance, 0.01)
        assertTrue(d.checkOffs(now).none { it.kind == CheckOff.Kind.GOAL })   // done for the week
        assertTrue(Repo.reverseCheckOff(undo) is CheckResult.Done)
        val back = Repo.data.value
        assertEquals(0.0, back.goals.single().saved, 0.01)
        assertEquals(5000.0, back.jar.balance, 0.01)
        assertEquals("deposit and withdrawal both kept", 2, back.goals.single().history.size)
    }

    @Test fun checkingALoanRecordsItInTheLedgerAndReversingKeepsBothEntries() {
        val l = Repo.data.value.checkOffs(now).first { it.kind == CheckOff.Kind.LOAN }
        val undo = (Repo.checkOff(l) as CheckResult.Done).undo
        val d = Repo.data.value
        val first = d.debts.single().schedule()[0]
        assertTrue(first.paid)
        assertFalse("a contribution, not lender-confirmed", first.confirmed)
        assertEquals(4000.0, d.jar.balance, 0.01)
        assertEquals("Loan payment", d.txns.single().category)
        assertEquals(1, d.repayments.size)
        assertTrue(Repo.reverseCheckOff(undo) is CheckResult.Done)
        val back = Repo.data.value
        assertFalse(back.debts.single().schedule()[0].paid)
        assertEquals("original kept, reversal added", 2, back.txns.size)
        assertEquals(5000.0, back.jar.balance, 0.01)
        assertTrue(back.repayments.single().reversed)
    }

    @Test fun checkingABillMovesItToNextMonth() {
        val b = Repo.data.value.checkOffs(now).first { it.kind == CheckOff.Kind.BILL }
        Repo.checkOff(b)
        assertEquals(4451.0, Repo.data.value.jar.balance, 0.01)
        assertTrue(Repo.data.value.checkOffs(now).none { it.kind == CheckOff.Kind.BILL })
    }

    @Test fun notEnoughInTheJarIsRefusedAndNothingChanges() {
        Repo.setForPreview(Repo.data.value.copy(jar = Jar(balance = 300.0)))
        val l = Repo.data.value.checkOffs(now).first { it.kind == CheckOff.Kind.LOAN }
        assertFalse("can't be done today: doesn't hold the streak", l.blocking)
        val r = Repo.checkOff(l)
        assertTrue(r is CheckResult.Failed)
        assertEquals(300.0, Repo.data.value.jar.balance, 0.0)
        assertTrue(Repo.data.value.repayments.isEmpty())
    }

    @Test fun partSavedAlreadyAsksOnlyForTheRest() {
        val full = Repo.data.value.checkOffs(now).first { it.kind == CheckOff.Kind.GOAL }.amount
        Repo.contribute(goal.id, 400.0, fromJar = true)
        val g = Repo.data.value.checkOffs(now).first { it.kind == CheckOff.Kind.GOAL }
        assertTrue(g.question.contains("the rest"))
        assertEquals(full - 400.0, g.amount, 0.01)
    }

    @Test fun nothingFurtherOutThanThreeDays() {
        // A loan due in 3 weeks and a goal whose pay day hasn't come yet aren't asked about yet.
        val later = (payDay % 7) + 1
        val d = AppData(jar = Jar(balance = 3000.0), goals = listOf(Goal(name = "Bike", target = 6000.0, payDay = if (later == 1) 7 else later)),
            debts = listOf(Debt(name = "GGives", principal = 2000.0, termMonths = 2, firstDueEpochDay = now + 21)))
        val c = d.checkOffs(now)
        assertTrue(c.none { it.kind == CheckOff.Kind.LOAN })
        if (later != 1) assertTrue("goal waits for its pay day", c.none { it.kind == CheckOff.Kind.GOAL })
    }

    @Test fun lateItemsAlwaysShow() {
        val d = AppData(jar = Jar(balance = 3000.0), debts = listOf(Debt(name = "Home Credit", principal = 2000.0, termMonths = 2, firstDueEpochDay = now - 20)))
        val c = d.checkOffs(now).single()
        assertTrue(c.late)
        assertTrue(c.isForToday(now))
    }
}
