package app.bitz

import app.bitz.data.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

/**
 * Everyday entries: a spend, money in, an edit, a delete, a bill payment and a goal move each change
 * the jar by exactly the amount, once; a repeat changes nothing; a refused or unsaved change leaves
 * everything as it was; and what was saved is what comes back after a restart.
 */
class EntriesTest {
    private val now = today()
    private val start = AppData(schema = 3, jar = Jar(balance = 1000.0))
    private val saved = mutableListOf<AppData>()

    @Before fun setUp() { saved.clear(); Repo.writer = { saved += it }; Repo.setForPreview(start) }
    @After fun tearDown() { Repo.writer = null }

    private fun spend(amount: Double, id: String = newId(), day: Long = now) =
        Txn(id = id, epochDay = day, amount = amount, type = TxnType.OUT, category = "Food")
    private fun income(amount: Double, id: String = newId()) =
        Txn(id = id, epochDay = now, amount = amount, type = TxnType.IN, category = "Allowance")
    private val d get() = Repo.data.value

    @Test fun aSpendLowersTheJarOnceAndIsSavedBeforeItShows() {
        assertNull(Repo.addTxn(spend(120.0, "a")))
        assertEquals(88000L, d.jar.balance.cents())
        assertEquals(1, d.txns.size)
        assertSame(saved.last(), d)
    }

    @Test fun theSameEntryTwiceIsRecordedOnce() {
        Repo.addTxn(spend(120.0, "a"))
        Repo.addTxn(spend(120.0, "a"))
        assertEquals(1, d.txns.size)
        assertEquals(88000L, d.jar.balance.cents())
    }

    @Test fun moneyInRaisesTheJar() {
        Repo.addTxn(income(500.0))
        assertEquals(150000L, d.jar.balance.cents())
    }

    @Test fun centsAddUpExactly() {
        repeat(10) { Repo.addTxn(spend(0.1)) }
        assertEquals(99900L, d.jar.balance.cents())
        Repo.addTxn(spend(33.33)); Repo.addTxn(spend(33.33)); Repo.addTxn(spend(33.34))
        assertEquals(89900L, d.jar.balance.cents())
    }

    @Test fun badAmountsAndFutureDatesAreRefusedWithNoChange() {
        assertNotNull(Repo.addTxn(spend(0.0)))
        assertNotNull(Repo.addTxn(spend(-5.0)))
        assertNotNull(Repo.addTxn(spend(Double.NaN)))
        assertNotNull(Repo.addTxn(spend(Double.POSITIVE_INFINITY)))
        assertNotNull(Repo.addTxn(spend(200_000_000.0)))
        assertNotNull(Repo.addTxn(spend(10.0, day = now + 1)))
        assertEquals(start.jar.balance.cents(), d.jar.balance.cents())
        assertTrue(d.txns.isEmpty())
        assertTrue("nothing written", saved.isEmpty())
    }

    @Test fun aFailedWriteChangesNothingAndSaysSo() {
        Repo.writer = { throw java.io.IOException("disk full") }
        assertNotNull(Repo.addTxn(spend(120.0)))
        assertEquals(100000L, d.jar.balance.cents())
        assertTrue(d.txns.isEmpty())
    }

    @Test fun editingSwapsTheAmountInOneStepAndKeepsItsPlace() {
        Repo.addTxn(spend(100.0, "a")); Repo.addTxn(spend(50.0, "b"))
        val before = d.txns.map { it.id }
        assertNull(Repo.editTxn("a", spend(130.0, "a")))
        assertEquals(before, d.txns.map { it.id })
        assertEquals(13000L, d.txns.first { it.id == "a" }.amount.cents())
        assertEquals(100000L - 13000 - 5000, d.jar.balance.cents())
    }

    @Test fun aRefusedEditLeavesTheOldEntry() {
        Repo.addTxn(spend(100.0, "a"))
        assertNotNull(Repo.editTxn("a", spend(0.0, "a")))
        assertEquals(10000L, d.txns.single().amount.cents())
        assertEquals(90000L, d.jar.balance.cents())
    }

    @Test fun editingASpendIntoIncomeMovesTheJarBothWays() {
        Repo.addTxn(spend(100.0, "a"))
        Repo.editTxn("a", income(100.0).copy(id = "a"))
        assertEquals(110000L, d.jar.balance.cents())
    }

    @Test fun deletingPutsTheMoneyBackOnce() {
        Repo.addTxn(spend(100.0, "a"))
        assertNull(Repo.deleteTxn("a"))
        assertNull(Repo.deleteTxn("a"))
        assertEquals(100000L, d.jar.balance.cents())
        assertTrue(d.txns.isEmpty())
    }

    @Test fun loanPaymentRecordsCantBeDeleted() {
        val pay = Txn(id = "p1", epochDay = now, amount = 100.0, type = TxnType.OUT, category = "Loans", ref = "repay:r1")
        Repo.setForPreview(start.copy(txns = listOf(pay)))
        assertNotNull(Repo.deleteTxn("p1"))
        assertNotNull(Repo.editTxn("p1", spend(5.0, "p1")))
        assertEquals(1, d.txns.size)
    }

    @Test fun payingABillTwiceFromANotificationPaysOnce() {
        val bill = Bill(id = "net", name = "Internet", amount = 1299.0, dueEpochDay = now + 2)
        Repo.setForPreview(start.copy(bills = listOf(bill)))
        assertNull(Repo.payBill("net", fromJar = true, due = now + 2))
        assertNull(Repo.payBill("net", fromJar = true, due = now + 2))
        assertEquals(1, d.txns.size)
        assertEquals(100000L - 129900, d.jar.balance.cents())
        assertEquals("moved to next month", addMonths(now + 2, 1), d.bills.single().dueEpochDay)
        assertEquals("bill:net", d.txns.single().ref)
    }

    @Test fun payingABillWithoutTheJarOnlyMovesTheDate() {
        val bill = Bill(id = "net", name = "Internet", amount = 1299.0, dueEpochDay = now)
        Repo.setForPreview(start.copy(bills = listOf(bill)))
        Repo.payBill("net", fromJar = false)
        assertTrue(d.txns.isEmpty())
        assertEquals(100000L, d.jar.balance.cents())
        assertTrue(d.bills.single().dueEpochDay > now)
    }

    @Test fun savingToAGoalMovesMoneyOutOfTheJarExactly() {
        Repo.setForPreview(start.copy(goals = listOf(Goal(id = "g", name = "Phone", target = 5000.0))))
        assertNull(Repo.contribute("g", 250.25, fromJar = true))
        assertEquals(25025L, d.goals.single().saved.cents())
        assertEquals(100000L - 25025, d.jar.balance.cents())
        assertEquals(1, d.goals.single().history.size)
    }

    @Test fun aGoalCantTakeMoreThanTheJarHasOrGiveBackMoreThanItHolds() {
        Repo.setForPreview(start.copy(goals = listOf(Goal(id = "g", name = "Phone", target = 5000.0, saved = 100.0))))
        assertNotNull(Repo.contribute("g", 2000.0, fromJar = true))
        assertEquals(100000L, d.jar.balance.cents())
        assertNull(Repo.contribute("g", -500.0, fromJar = true))       // only the 100 that's there comes back
        assertEquals(0L, d.goals.single().saved.cents())
        assertEquals(110000L, d.jar.balance.cents())
        assertNotNull(Repo.contribute("g", -10.0, fromJar = true))     // nothing left to take out
    }

    @Test fun whatWasSavedIsWhatComesBackAfterARestart() {
        Repo.addTxn(spend(120.0, "a"))
        Repo.addTxn(income(500.0, "b"))
        val written = saved.last()
        Repo.setForPreview(AppData())                         // app closed
        Repo.setForPreview(written)                           // reopened from storage
        assertEquals(138000L, d.jar.balance.cents())
        assertEquals(setOf("a", "b"), d.txns.map { it.id }.toSet())
    }
}
