package app.bitz

import app.bitz.data.*
import app.bitz.ui.shortPesos
import org.junit.Assert.*
import org.junit.Test

/** The streak's flame and the month archive: every square comes from the records. */
class StreakArchiveTest {
    private val now = today()

    @Test fun flameGrowsWithTheStreak() {
        assertEquals("Ember", Flames.stage(0).name)
        assertEquals("Spark", Flames.stage(1).name)
        assertEquals("Spark", Flames.stage(2).name)
        assertEquals("Blaze", Flames.stage(7).name)
        assertEquals("Blue flame", Flames.stage(45).name)
        assertEquals("Sun flame", Flames.stage(400).name)
        assertEquals("Flame", Flames.next(1)?.name)
        assertNull(Flames.next(100))
        assertEquals("Ember", Flames.stage(-3).name)
    }

    @Test fun dayShowsKeptSpendingAndCart() {
        val d = AppData(schema = 3, jar = Jar(balance = 1000.0),
            settings = Settings(checkIns = listOf(now - 1)),
            txns = listOf(
                Txn(id = "a", epochDay = now - 1, amount = 120.0, type = TxnType.OUT, category = "Food"),
                Txn(id = "b", epochDay = now - 1, amount = 30.5, type = TxnType.OUT, category = "Transport"),
                // Not everyday spending: a loan payment and money in.
                Txn(id = "c", epochDay = now - 1, amount = 500.0, type = TxnType.OUT, category = "Loan payment", ref = "repay:x"),
                Txn(id = "d", epochDay = now - 1, amount = 900.0, type = TxnType.IN, category = "Salary"),
            ),
            cart = listOf(CartItem(id = "k1", name = "Milk tea", emoji = "🧋", epochDay = now - 1, minute = 600),
                CartItem(id = "k2", name = "Fries", emoji = "🍟", epochDay = now - 1, minute = 60)))
        val a = d.streakArchive(now - 2, now)
        assertEquals(3, a.size)
        val y = a.getValue(now - 1)
        assertTrue(y.kept)
        assertEquals(15050L, y.spentCents)
        assertEquals(2, y.entries)
        assertEquals("k2", y.cartItem?.id)   // the earliest of the day
        assertEquals(2, y.cartCount)
        assertTrue(a.getValue(now - 2).empty)
    }

    @Test fun reversedSpendingDoesNotShow() {
        val t = Txn(id = "a", epochDay = now, amount = 200.0, type = TxnType.OUT, category = "Food")
        val r = Txn(id = "r", epochDay = now, amount = 200.0, type = TxnType.IN, category = "Food", reversalOf = "a", ref = "reverse:a")
        val day = AppData(schema = 3, txns = listOf(t, r)).streakArchive(now, now).getValue(now)
        assertEquals(0L, day.spentCents)
    }

    @Test fun archiveStartsAtTheFirstRecordButNoMoreThanAYearBack() {
        assertEquals(now, AppData(schema = 3).archiveStart(now))
        val d = AppData(schema = 3, txns = listOf(Txn(epochDay = now - 20, amount = 1.0, type = TxnType.OUT, category = "Food")))
        assertEquals(now - 20, d.archiveStart(now))
        val old = AppData(schema = 3, txns = listOf(Txn(epochDay = now - 900, amount = 1.0, type = TxnType.OUT, category = "Food")))
        assertEquals(java.time.LocalDate.ofEpochDay(now).minusMonths(12).withDayOfMonth(1).toEpochDay(), old.archiveStart(now))
        assertTrue(d.streakArchive(now, now - 1).isEmpty())
    }

    @Test fun shortAmounts() {
        assertEquals("₱250", shortPesos(25000))
        assertEquals("₱1.2k", shortPesos(123400))
        assertEquals("₱15k", shortPesos(1500000))
        assertEquals("₱2k", shortPesos(200000))
    }
}

class StreakWeekTest {
    private fun dots(vararg kept: Boolean) = kept.mapIndexed { i, k -> WeekDot(i.toLong(), k, false, false, false) }

    @Test fun runsJoinNeighbours() {
        assertEquals(listOf(0..2), keptRuns(dots(true, true, true, false, false, false, false)))
        assertEquals(listOf(1..1, 3..4, 6..6), keptRuns(dots(false, true, false, true, true, false, true)))
        assertEquals(emptyList<IntRange>(), keptRuns(dots(false, false, false, false, false, false, false)))
        assertEquals(listOf(0..6), keptRuns(dots(true, true, true, true, true, true, true)))
    }

    @Test fun weekIsMondayToSundayAroundToday() {
        val now = today()
        val w = AppData(schema = 3, settings = Settings(checkIns = listOf(now))).streakWeek(now)
        assertEquals(7, w.size)
        assertEquals(weekStartOf(now), w.first().day)
        assertTrue(w.single { it.today }.kept)
        assertTrue(w.filter { it.day > now }.all { it.future && !it.kept })
    }
}
