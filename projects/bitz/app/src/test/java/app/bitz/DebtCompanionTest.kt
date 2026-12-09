package app.bitz

import app.bitz.data.*
import org.junit.Assert.*
import org.junit.Test

/** The Loans tab summary, "pay extra" previews and on-device stats. */
class DebtCompanionTest {
    private val now = today()
    private val phone = Debt(name = "Phone", principal = 3000.0, termMonths = 3, firstDueEpochDay = now + 5, paid = listOf(0))
    private val bnpl = Debt(name = "SPayLater", kind = DebtKind.BNPL, principal = 1200.0, rateType = RateType.FLAT_MONTHLY, ratePct = 3.0,
        termMonths = 2, firstDueEpochDay = now + 2)

    @Test fun summaryAddsUpRemainingRepaidNextAndEndDate() {
        val s = AppData(debts = listOf(phone, bnpl)).debtSummary()
        assertEquals(phone.remaining() + bnpl.remaining(), s.remaining, 0.01)
        assertEquals(1000.0, s.repaid, 0.01)
        assertEquals("SPayLater", s.next!!.title)
        assertEquals(phone.schedule().last().dueEpochDay, s.debtFreeDay)
        assertEquals(2, s.openLoans)
    }

    @Test fun clearedLoansAreLeftOut() {
        val s = AppData(debts = listOf(phone.copy(paid = listOf(0, 1, 2)))).debtSummary()
        assertEquals(0.0, s.remaining, 0.01); assertNull(s.next); assertNull(s.debtFreeDay)
    }

    @Test fun extraCoversInstallmentsFromTheEnd() {
        val p = phone.extraPaymentPreview(1000.0)
        assertEquals(1, p.installmentsSooner)
        assertEquals(phone.schedule()[1].dueEpochDay, p.newDoneDay)
        assertEquals("no interest: nothing saved, and it's certain", 0.0, p.interestSaved!!, 0.01)
        assertEquals(0, phone.extraPaymentPreview(500.0).installmentsSooner)
        assertNull("clears it", phone.extraPaymentPreview(5000.0).newDoneDay)
    }

    @Test fun interestSavingIsNeverInventedForALoanWithInterest() {
        assertNull(bnpl.extraPaymentPreview(2000.0).interestSaved)
    }

    @Test fun metricsCountTheUsersOwnRecords() {
        val d = AppData(
            txns = listOf(Txn(epochDay = now, amount = 50.0, type = TxnType.OUT, category = "Food"),
                Txn(epochDay = now, amount = 549.0, type = TxnType.OUT, category = "Bills", ref = "bill:x"),
                Txn(epochDay = now - 40, amount = 50.0, type = TxnType.OUT, category = "Food")),
            settings = Settings(checkIns = listOf(now - 1)),
            stats = LocalStats(captureSecs = listOf(4, 6, 5)),
        )
        val m = d.metrics(now)
        assertEquals(2, m.daysRecorded)
        assertEquals(1, m.paymentsThisMonth)
        assertEquals(5, m.captureSecs)
    }
}
