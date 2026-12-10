package app.bitz

import app.bitz.data.*
import org.junit.Assert.*
import org.junit.Test

class StreakTest {
    private val now = 20_000L
    /** Streak days already recorded. */
    private fun days(vararg d: Long) = AppData(schema = 3, settings = Settings(checkIns = d.toList()))

    @Test fun countsConsecutiveDaysAndForgivesTodayUntilItEnds() {
        val d = days(now - 1, now - 2, now - 3, now - 5)
        assertEquals(3, Streaks.current(d, now))
        assertFalse(Streaks.doneToday(d, now))
        assertEquals(4, Streaks.current(days(now, now - 1, now - 2, now - 3, now - 5), now))
    }

    @Test fun doingTodaysListCompletesTheDay() {
        val g = Goal(id = "g", name = "G", target = 100.0, history = listOf(Deposit(now, 5.0)))
        val d = Streaks.apply(AppData(schema = 3, goals = listOf(g)), now)
        assertEquals(1, Streaks.current(d, now))
    }

    @Test fun updatingTheJarKeepsTheDayByItself() {
        val spend = Txn(epochDay = now, amount = 50.0, type = TxnType.OUT, category = "Food")
        assertEquals(1, Streaks.current(Streaks.apply(AppData(schema = 3, txns = listOf(spend)), now), now))
        assertEquals("nothing done today", 0, Streaks.current(Streaks.apply(AppData(schema = 3), now), now))
    }

    @Test fun brokenStreakStartsOver() {
        assertEquals(0, Streaks.current(days(now - 2, now - 3), now))
    }

    @Test fun bestStreakIsKeptWhenTheStreakBreaks() {
        val d = days(*(0L..7L).map { now - it }.toLongArray()).copy(txns = listOf(Txn(epochDay = now, amount = 20.0, type = TxnType.OUT, category = "Food")))
        val a = Streaks.apply(d, now)
        assertEquals(8, a.settings.bestStreak)
        assertTrue("coins now come from ranks", a.settings.unlocked.isEmpty())
        assertEquals(8, Streaks.apply(a, now + 10).settings.bestStreak)
    }
}
