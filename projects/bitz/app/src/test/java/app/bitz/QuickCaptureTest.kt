package app.bitz

import app.bitz.assistant.Bitzy
import app.bitz.data.*
import org.junit.Assert.*
import org.junit.Test

/** Recording a spend in a few taps: templates, "Same as last", categories by use, recap and Bitzy's everyday words. */
class QuickCaptureTest {
    private val now = today()
    private fun out(day: Long, amt: Double, cat: String, note: String = "", minute: Int? = null) =
        Txn(epochDay = day, amount = amt, type = TxnType.OUT, category = cat, note = note, minute = minute)

    @Test fun repeatedSpendsBecomeTemplatesMostFrequentFirst() {
        val d = AppData(txns = listOf(
            out(now, 13.0, "Transport", "Jeep"), out(now - 1, 13.0, "Transport", "jeep"), out(now - 2, 13.0, "Transport", "Jeep"),
            out(now - 1, 60.0, "Food", "Lunch"), out(now - 3, 60.0, "Food", "Lunch"),
            out(now - 2, 500.0, "Shopping", "Shoes"),
        ))
        val t = d.templates(now)
        assertEquals(listOf("Transport", "Food"), t.map { it.category })
        assertEquals(13.0, t.first().amount, 0.01)
    }

    @Test fun paymentsAndOldEntriesAreNotTemplates() {
        val pay = out(now, 549.0, "Bills", "Netflix").copy(ref = "bill:x")
        val d = AppData(txns = listOf(pay, pay.copy(id = newId()), out(now - 90, 20.0, "Food"), out(now - 91, 20.0, "Food")))
        assertTrue(d.templates(now).isEmpty())
    }

    @Test fun sameAsLastIsTheNewestManualSpend() {
        val d = AppData(txns = listOf(out(now, 99.0, "Bills").copy(ref = "bill:1"), out(now, 45.0, "Food", "Kape", 600), out(now, 13.0, "Transport", minute = 480)))
        assertEquals(45.0, d.lastSpend()!!.amount, 0.01)
    }

    @Test fun mostUsedCategoriesComeFirst() {
        val d = AppData(txns = listOf(out(now, 20.0, "Load & data"), out(now - 1, 20.0, "Load & data"), out(now, 13.0, "Transport")))
        val order = d.categoriesByUse(Categories.expense, now)
        assertEquals("Load & data", order[0]); assertEquals("Transport", order[1])
        assertEquals(Categories.expense.toSet(), order.toSet())
    }

    @Test fun captureTimesStayBoundedAndGiveAMedian() {
        var s = LocalStats()
        repeat(60) { s = s.withCapture(it + 1) }
        assertEquals(50, s.captureSecs.size)
        assertNotNull(s.medianCaptureSecs)
        assertNull(LocalStats(listOf(3, 4)).medianCaptureSecs)
    }

    @Test fun recapIsKindWhenNothingWasRecorded() {
        val d = AppData(jar = Jar(balance = 1000.0))
        val r = d.recap(now)
        assertTrue(r.title, r.title.contains("Anything to add"))
        val withSpend = d.copy(txns = listOf(out(now, 50.0, "Food"), out(now, 13.0, "Transport")))
        assertTrue(withSpend.recap(now).title, withSpend.recap(now).title.contains("2 entries"))
    }

    @Test fun bitzyLogsEverydayFilipinoSpends() {
        val d = AppData(jar = Jar(balance = 1000.0))
        for ((q, cat) in listOf("pamasahe 20 today" to "Transport", "nagpaload 50" to "Load & data",
                "tindahan 35" to "Groceries", "sari sari 40 kanina" to "Groceries", "nagpadala 500 kay mama" to "Family")) {
            val a = Bitzy.reply(q, d, now).action
            assertTrue("$q → $a", a is Bitzy.Action.AddTxn && a.type == TxnType.OUT && a.category == cat)
        }
    }
}
