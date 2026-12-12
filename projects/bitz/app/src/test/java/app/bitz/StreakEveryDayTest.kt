package app.bitz

import app.bitz.data.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

/** Since 1.18 weekends and other days without allowance count too: opening Bitz keeps them. */
class StreakEveryDayTest {
    // Monday 2026-12-07; allowance on school days only.
    private val mon = LocalDate.of(2026, 12, 7).toEpochDay()
    private val sat = mon + 5
    private val sun = mon + 6
    private fun weekdays(checkIns: List<Long>, since: Long? = null) = AppData(
        schema = 2,
        profile = Profile(ProfileKind.STUDENT, "", listOf(Income(label = "Allowance", amount = 100.0, freq = Freq.SCHOOL_DAYS))),
        jar = Jar(balance = 2000.0),
        settings = Settings(onboarded = true, checkIns = checkIns, everyDaySince = since),
    )

    @Test fun openingBitzOnADayWithoutAllowanceKeepsTheStreak() {
        val d = weekdays((0L..4).map { mon + it }, since = mon)
        assertTrue(Streaks.openDay(d, sat))
        assertFalse(Streaks.restDay(d, sat))
        val opened = Streaks.openedApp(d, sat)
        assertTrue(Streaks.doneToday(opened, sat))
        assertEquals(6, Streaks.current(opened, sat))
        // Opening again changes nothing.
        assertSame(opened, Streaks.openedApp(opened, sat))
        // After apply (nothing logged that day) the day stays kept.
        assertTrue(Streaks.doneToday(Streaks.apply(opened, sat), sat))
    }

    @Test fun skippingAWeekendNowBreaksTheStreak() {
        val d = weekdays((0L..4).map { mon + it } + (mon + 7), since = mon)
        assertEquals(1, Streaks.current(d, mon + 7))
        assertFalse(Streaks.excused(d, sat))
    }

    @Test fun weekendsBeforeTheChangeStillRest() {
        // Last week's weekend was before the new rule: it doesn't break the streak.
        val d = weekdays((0L..4).map { mon + it } + (mon + 7), since = mon + 7)
        assertTrue(Streaks.excused(d, sat))
        assertEquals(6, Streaks.current(d, mon + 7))
    }

    @Test fun theFirstOpenStartsTheNewRuleAndAllowanceDaysAreUnchanged() {
        val d = weekdays(listOf(mon, mon + 1))
        // A weekday: opening Bitz alone doesn't count, the usual goal still applies.
        val tue = Streaks.openedApp(d, mon + 2)
        assertEquals(mon + 2, tue.settings.everyDaySince)
        assertFalse(Streaks.doneToday(tue, mon + 2))
        assertFalse(Streaks.doneToday(Streaks.apply(tue, mon + 2), mon + 2))
        val spent = tue.copy(txns = listOf(Txn(epochDay = mon + 2, amount = 50.0, type = TxnType.OUT, category = "Food")))
        assertTrue(Streaks.doneToday(Streaks.apply(spent, mon + 2), mon + 2))
        // A Sunday: opening is enough.
        val sunday = Streaks.openedApp(weekdays(emptyList()), sun)
        assertEquals(listOf(sun), sunday.settings.checkIns)
    }

    @Test fun payWithoutAllowanceDaysCountsEveryDayAsBefore() {
        val d = weekdays(emptyList()).let { it.copy(profile = Profile(incomes = listOf(Income(label = "Salary", amount = 20000.0, freq = Freq.MONTHLY)))) }
        assertFalse(Streaks.openDay(d, sat))
        assertFalse(Streaks.doneToday(Streaks.openedApp(d, sat), sat))
    }
}
