package app.bitz

import app.bitz.data.*
import org.junit.Assert.*
import org.junit.Test

class StreakTest {
    private val now = 20_000L
    // A "Did you do these?" payment (a bill marked paid). Plain spending no longer counts.
    private fun txn(day: Long) = Txn(epochDay = day, amount = 10.0, type = TxnType.OUT, category = "Bills", ref = "bill:b")

    @Test fun countsConsecutiveDaysAndForgivesTodayUntilItEnds() {
        val d = AppData(schema = 2, txns = listOf(txn(now - 1), txn(now - 2), txn(now - 3), txn(now - 5)))
        assertEquals(3, Streaks.current(d, now))
        assertFalse(Streaks.doneToday(d, now))
        val withCheckIn = d.copy(settings = d.settings.copy(checkIns = listOf(now)))
        assertEquals(4, Streaks.current(withCheckIn, now))
    }

    @Test fun goalDepositsCount() {
        val d = AppData(schema = 2, goals = listOf(Goal(name = "G", target = 100.0, history = listOf(Deposit(now, 5.0)))))
        assertEquals(1, Streaks.current(d, now))
    }

    @Test fun brokenStreakStartsOver() {
        val d = AppData(schema = 2, txns = listOf(txn(now - 2), txn(now - 3)))
        assertEquals(0, Streaks.current(d, now))
    }

    @Test fun unlocksAreEarnedOnceAndKept() {
        val d = AppData(schema = 2, txns = (0L..7L).map { txn(now - it) })
        val a = Streaks.apply(d, now)
        assertEquals(8, a.settings.bestStreak)
        assertEquals(listOf("star", "heart"), a.settings.unlocked)
        assertEquals(listOf("star", "heart"), a.settings.freshUnlocks)
        assertTrue("star" in a.settings.designsOn)
        // Streak breaks: unlocks stay, nothing new is celebrated.
        val later = Streaks.apply(a.copy(settings = a.settings.copy(freshUnlocks = emptyList())), now + 10)
        assertEquals(listOf("star", "heart"), later.settings.unlocked)
        assertTrue(later.settings.freshUnlocks.isEmpty())
        assertEquals(8, later.settings.bestStreak)
    }

    @Test fun nextRewardIsTheFirstLockedOne() {
        val d = AppData(schema = 2, settings = Settings(unlocked = listOf("star")))
        assertEquals("heart", Streaks.next(d)!!.id)
    }
}
