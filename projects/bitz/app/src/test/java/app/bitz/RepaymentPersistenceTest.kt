package app.bitz

import app.bitz.data.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

/**
 * Repayments through [Repo]: saved before they show, nothing changes when the save fails, a repeat
 * is recorded once, history survives a save and load, and old data upgrades without losing anything.
 */
class RepaymentPersistenceTest {
    private val now = today()
    private val payDay = now.date().dayOfWeek.value
    private val loan = Debt(id = "a", name = "SPayLater", principal = 3000.0, termMonths = 3, firstDueEpochDay = now + 30)
    private val start = AppData(schema = 3, jar = Jar(balance = 2000.0), debts = listOf(loan),
        payPlan = PayPlan(500.0, payDay = payDay, since = now - 28))
    private val saved = mutableListOf<AppData>()

    @Before fun setUp() {
        saved.clear()
        Repo.writer = { saved += it }
        Repo.setForPreview(start)
    }
    @After fun tearDown() { Repo.writer = null }

    private fun planReq(id: String = newId(), cents: Long = 50000) = RepayRequest(id, RepaymentKind.PLAN, cents, weekStart = weekStartOf(now))

    @Test fun aRepaymentIsSavedBeforeItShows() {
        val r = Repo.repay(planReq()) as RepayResult.Done
        assertEquals(1, saved.size)
        val written = saved.single()
        assertEquals(1, written.repayments.size)
        assertEquals(1500.0, written.jar.balance, 0.0)
        assertSame("what's shown is what was saved", written, Repo.data.value)
        assertSame(Repo.data.value, r.data)
    }

    @Test fun aFailedSaveChangesNothing() {
        Repo.writer = { throw java.io.IOException("disk full") }
        val r = Repo.repay(planReq())
        assertEquals(RepayError.SAVE_FAILED, (r as RepayResult.Rejected).error)
        val d = Repo.data.value
        assertEquals(2000.0, d.jar.balance, 0.0)
        assertTrue(d.repayments.isEmpty())
        assertTrue(d.txns.isEmpty())
        assertEquals(0.0, d.debts.single().schedule()[0].credited, 0.0)
    }

    @Test fun aRejectedPaymentIsNotWritten() {
        val r = Repo.repay(planReq(cents = 999999))
        assertTrue(r is RepayResult.Rejected)
        assertTrue(saved.isEmpty())
    }

    @Test fun aDoubleTapIsRecordedOnce() {
        val req = planReq(id = "tap")
        Repo.repay(req)
        val second = Repo.repay(req) as RepayResult.Done
        assertTrue(second.duplicate)
        assertEquals(1, Repo.data.value.repayments.size)
        assertEquals(1, Repo.data.value.txns.size)
        assertEquals(1500.0, Repo.data.value.jar.balance, 0.0)
        assertEquals("the repeat isn't written again", 1, saved.size)
    }

    @Test fun reversalThroughRepoIsSavedAndKeepsTheOriginal() {
        val r = Repo.repay(planReq(id = "r1")) as RepayResult.Done
        Repo.writer = { throw java.io.IOException("nope") }
        assertTrue(Repo.reverseRepayment("r1") is RepayResult.Rejected)
        assertFalse("failed reversal changed nothing", Repo.data.value.repayments.single().reversed)
        Repo.writer = { saved += it }
        assertTrue(Repo.reverseRepayment("r1") is RepayResult.Done)
        val d = saved.last()
        assertEquals(2000.0, d.jar.balance, 0.0)
        assertTrue(d.txns.any { it.id == r.repayment.txnId })
        assertEquals(2, d.txns.size)
    }

    @Test fun ledgerEntriesCantBeDeleted() {
        Repo.repay(planReq())
        val t = Repo.data.value.txns.single()
        assertFalse(Repo.canDelete(t))
        Repo.deleteTxn(t.id)
        assertEquals(1, Repo.data.value.txns.size)
        assertEquals(1500.0, Repo.data.value.jar.balance, 0.0)
    }

    @Test fun theChecklistAndSafeToSpendRefreshAfterAPayment() {
        val before = Repo.data.value
        assertEquals(1, before.checkOffs(now).count { it.kind == CheckOff.Kind.PLAN })
        val c = before.checkOffs(now).single { it.kind == CheckOff.Kind.PLAN }
        assertTrue(Repo.checkOff(c) is CheckResult.Done)
        val after = Repo.data.value
        assertNotSame(before, after)
        assertTrue(after.checkOffs(now).none { it.kind == CheckOff.Kind.PLAN })
        assertEquals(before.safeToSpend(now).safe, after.safeToSpend(now).safe, 0.0)
        assertTrue("streak day recorded", Streaks.doneToday(after, now))
    }

    @Test fun severalCheckOffsAreAllOrNothing() {
        val goal = Goal(id = "g", name = "Phone", target = 5000.0, payDay = payDay)
        Repo.setForPreview(start.copy(goals = listOf(goal)))
        val items = Repo.data.value.checkOffs(now)
        val plan = items.single { it.kind == CheckOff.Kind.PLAN }
        val g = items.single { it.kind == CheckOff.Kind.GOAL }
        // The goal takes most of the jar, so the plan payment can't be made after it: nothing is moved.
        val r = Repo.checkOffAll(listOf(g to 1800.0, plan to plan.amount))
        assertTrue(r is CheckResult.Failed)
        assertEquals(2000.0, Repo.data.value.jar.balance, 0.0)
        assertEquals(0.0, Repo.data.value.goals.single().saved, 0.0)
        assertTrue(Repo.data.value.repayments.isEmpty())
    }

    // ---------- storage and upgrade ----------

    @Test fun historySurvivesSaveAndLoad() {
        Repo.repay(planReq(id = "r1"))
        val text = Repo.json.encodeToString(AppData.serializer(), Repo.data.value)
        assertFalse("coverage is worked out, never stored", text.contains("credited"))
        val back = Repo.json.decodeFromString(AppData.serializer(), text).withLedger()
        assertEquals(Repo.data.value.repayments, back.repayments)
        assertEquals(Repo.data.value.debts.single().schedule(), back.debts.single().schedule())
        assertEquals(500.0, back.debts.single().schedule()[0].credited, 0.0)
    }

    @Test fun oldDataUpgradesWithoutLosingAnything() {
        // A 1.7 file: no ledger, no pay day, streak days counted from payments.
        val old = """{"schema":2,"jar":{"balance":1200.0},"debts":[{"id":"a","name":"Loan","principal":900.0,"termMonths":3,"firstDueEpochDay":${now + 10},"paid":[0]}],
            |"txns":[{"id":"t1","epochDay":${now - 2},"amount":300.0,"type":"OUT","category":"Loan payment","ref":"loan:a:0"}],
            |"goals":[{"id":"g","name":"Bike","target":500.0,"saved":50.0,"history":[{"epochDay":${now - 1},"amount":50.0}]}],
            |"payPlan":{"weekly":200.0},"settings":{"checkIns":[${now - 5}]}}""".trimMargin()
        val d = Repo.migrate(Repo.json.decodeFromString(AppData.serializer(), old))
        assertEquals(3, d.schema)
        assertEquals(1200.0, d.jar.balance, 0.0)
        assertEquals(1, d.txns.size)
        assertTrue("lender-confirmed stays", d.debts.single().schedule()[0].confirmed)
        assertEquals(listOf(now - 5, now - 2, now - 1), d.settings.checkIns)
        assertEquals(DEFAULT_PAY_DAY, d.payPlan!!.payDay)
        assertNotNull(d.payPlan!!.since)
        assertTrue(d.repayments.isEmpty())
        assertEquals("upgrading twice changes nothing", d, Repo.migrate(d))
    }
}
