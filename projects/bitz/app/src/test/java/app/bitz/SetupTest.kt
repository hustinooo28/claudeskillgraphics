package app.bitz

import app.bitz.data.*
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class SetupTest {
    private val fresh = AppData(schema = 3, profile = Profile(name = "Justine"))
    private val expense = Txn(epochDay = 20_000, amount = 50.0, type = TxnType.OUT, category = "Food")
    private val income = Income(label = "Allowance", amount = 120.0, freq = Freq.DAILY)
    private val goal = Goal(name = "Shoes", target = 2000.0)
    private val loan = Debt(name = "SPayLater", principal = 600.0, firstDueEpochDay = 20_030)

    private fun AppData.open() = !settings.guideHidden && Setup.steps(this).any { !it.second }
    private fun AppData.doneCount() = Setup.steps(this).count { it.second }

    private val allDone = Setup.apply(fresh.copy(txns = listOf(expense), profile = fresh.profile!!.copy(incomes = listOf(income)),
        goals = listOf(goal), debts = listOf(loan), payPlan = PayPlan(weekly = 150.0)))

    @Test fun allSixDoneClosesTheChecklistForGood() {
        assertEquals(6, Setup.steps(allDone).size)
        assertTrue(allDone.settings.guideHidden)
        // Deleting everything that finished the steps doesn't bring it back.
        val emptied = Setup.apply(allDone.copy(txns = emptyList(), goals = emptyList(), debts = emptyList(), payPlan = null,
            profile = allDone.profile!!.copy(incomes = emptyList())))
        assertTrue(emptied.settings.guideHidden)
        assertFalse(emptied.open())
    }

    @Test fun aDoneStepStaysDoneAfterItsThingIsDeleted() {
        val withGoal = Setup.apply(fresh.copy(goals = listOf(goal), txns = listOf(expense)))
        assertEquals(3, withGoal.doneCount())   // jar, expense, goal
        val deleted = Setup.apply(withGoal.copy(goals = emptyList(), txns = emptyList()))
        assertEquals(3, deleted.doneCount())
        assertTrue(deleted.open())   // income and loans still to do
    }

    @Test fun deletingTheLoanBeforeAPlanDoesNotReopenTheLoanStep() {
        val added = Setup.apply(fresh.copy(debts = listOf(loan)))
        assertEquals(6, Setup.steps(added).size)   // a loan adds "make a plan"
        val removed = Setup.apply(added.copy(debts = emptyList()))
        val steps = Setup.steps(removed).toMap()
        assertEquals(true, steps[Setup.LOANS])
        assertNull(steps[Setup.PLAN])   // no loan, no plan step
    }

    @Test fun sayingNoLoansThenFinishingTheRestClosesIt() {
        var d = Setup.apply(fresh.copy(settings = fresh.settings.copy(noLoans = true)))
        d = Setup.apply(d.copy(txns = listOf(expense), goals = listOf(goal), profile = d.profile!!.copy(incomes = listOf(income))))
        assertTrue(d.settings.guideHidden)
        // Adding a loan later doesn't reopen it for the plan step.
        assertFalse(Setup.apply(d.copy(debts = listOf(loan))).open())
    }

    @Test fun nothingIsRememberedBeforeSetupAndOldFilesLoad() {
        assertEquals(AppData(), Setup.apply(AppData()))
        val old = Json { ignoreUnknownKeys = true }.decodeFromString(Settings.serializer(), """{"guideHidden":false}""")
        assertEquals(emptyList<String>(), old.guideDone)
    }
}
