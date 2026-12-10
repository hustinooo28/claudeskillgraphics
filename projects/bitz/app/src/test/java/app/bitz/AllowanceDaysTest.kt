package app.bitz

import app.bitz.assistant.Bitzy
import app.bitz.data.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

/** An allowance that only comes on some days: plans, Safe to spend, "Did you do these?" and streaks all follow those days. */
class AllowanceDaysTest {
    // Monday 2026-12-07.
    private val mon = LocalDate.of(2026, 12, 7).toEpochDay()
    private fun onDays(vararg d: Int, goal: Boolean = false) = AppData(
        schema = 2,
        profile = Profile(ProfileKind.STUDENT, "", listOf(Income(label = "Allowance", amount = 100.0, freq = Freq.DAILY, days = d.toList()))),
        jar = Jar(balance = 2000.0),
        goals = if (goal) listOf(Goal(id = "g", name = "Phone", target = 3000.0, deadlineEpochDay = mon + 60, payDay = 3)) else emptyList(),
    )

    @Test fun weekdaysOnlyMeansFiveAllowancesAWeek() {
        val inc = Income(label = "Allowance", amount = 100.0, freq = Freq.SCHOOL_DAYS)
        assertEquals(setOf(1, 2, 3, 4, 5), inc.allowanceDays())
        assertEquals(500.0, inc.amount * inc.perWeek(), 0.001)
        val three = Income(label = "Allowance", amount = 100.0, freq = Freq.DAILY, days = listOf(1, 3, 5))
        assertEquals(300.0, three.amount * three.perWeek(), 0.001)
        assertEquals(300.0, Profile(incomes = listOf(three)).weeklyIncome(), 0.001)
        // Weekly or monthly pay has no allowance days.
        assertTrue(Income(label = "Salary", amount = 1.0, freq = Freq.MONTHLY).allowanceDays().isEmpty())
    }

    @Test fun nextAllowanceSkipsDaysItDoesNotCome() {
        // Monday, Wednesday, Friday: on Friday the next one is Monday; on Monday it's Wednesday.
        val d = onDays(1, 3, 5)
        assertEquals(mon + 7, d.nextIncome(mon + 4)!!.day)
        assertEquals(mon + 2, d.nextIncome(mon)!!.day)
        // School days: Friday → Monday.
        val s = d.copy(profile = Profile(incomes = listOf(Income(label = "Allowance", amount = 100.0, freq = Freq.SCHOOL_DAYS))))
        assertEquals(mon + 7, s.nextIncome(mon + 4)!!.day)
    }

    @Test fun safeToSpendLastsUntilTheNextAllowanceDay() {
        // Friday with weekdays only: the money has to last the weekend.
        val s = onDays(1, 2, 3, 4, 5).safeToSpend(mon + 4)
        assertEquals(mon + 7, s.until)
    }

    @Test fun planAmountIsPerAllowanceDay() {
        assertEquals(PayEvery.WORKDAY, onDays(1, 2, 3, 4, 5).payEvery())
        assertEquals(PayEvery.DAY, onDays().payEvery())
        val three = onDays(1, 3, 5).payEvery()
        assertEquals(3.0, three.perWeek, 0.001)
        assertEquals(20.0, three.of(60.0), 0.001)
        assertEquals("each allowance day", three.each)
    }

    @Test fun goalsAskForTheWeeksAmountOnTheirPayDay() {
        val d = onDays(1, 3, 5, goal = true)
        val wed = mon + 2
        // Monday: its pay day (Wednesday) hasn't come yet.
        assertTrue(d.checkOffs(mon).none { it.kind == CheckOff.Kind.GOAL })
        val onDay = d.checkOffs(wed).filter { it.kind == CheckOff.Kind.GOAL }
        assertEquals(1, onDay.size)
        assertTrue(onDay[0].isForToday(wed))
        // Not saved Wednesday: still asked Thursday.
        assertEquals(1, d.checkOffs(wed + 1).count { it.kind == CheckOff.Kind.GOAL })
        // Saving the week's amount clears it for the week.
        val saved = d.applyCheckOff(onDay[0], onDay[0].amount, wed)!!.first
        assertTrue(saved.checkOffs(wed).none { it.kind == CheckOff.Kind.GOAL })
        assertTrue(saved.checkOffs(wed + 2).none { it.kind == CheckOff.Kind.GOAL })
    }

    @Test fun streakCountsOnlyDidYouDoTheseAndRestsOnDaysOff() {
        val base = onDays(1, 3, 5)
        // Logging spending alone doesn't count.
        val spent = base.copy(txns = listOf(Txn(epochDay = mon, amount = 50.0, type = TxnType.OUT, category = "Food")))
        assertEquals(0, Streaks.current(spent, mon))
        // Checked in Mon, Wed, Fri: three days, and Tue/Thu (no allowance) don't break it.
        val kept = base.copy(settings = base.settings.copy(checkIns = listOf(mon, mon + 2, mon + 4)))
        assertEquals(3, Streaks.current(kept, mon + 4))
        // Saturday and Sunday rest; on Monday it's still 3 until Monday is done.
        assertEquals(3, Streaks.current(kept, mon + 7))
        assertTrue(Streaks.restDay(kept, mon + 5))
        // Missing an allowance day breaks it.
        val missed = base.copy(settings = base.settings.copy(checkIns = listOf(mon, mon + 4)))
        assertEquals(1, Streaks.current(missed, mon + 4))
        // Monthly pay: every day counts.
        val monthly = kept.copy(profile = Profile(incomes = listOf(Income(label = "Salary", amount = 20000.0, freq = Freq.MONTHLY))))
        assertEquals(1, Streaks.current(monthly, mon + 4))
    }

    @Test fun todayCountsByItselfOnceTheJarIsUpdated() {
        val d = onDays(1, 3, 5).copy(settings = Settings(streakRule = StreakRule.UPDATE))
        val wed = mon + 2
        assertFalse(Streaks.doneToday(Streaks.apply(d, wed), wed))
        val spent = d.copy(txns = listOf(Txn(epochDay = wed, amount = 50.0, type = TxnType.OUT, category = "Food")))
        assertTrue("nothing to tap", Streaks.doneToday(Streaks.apply(spent, wed), wed))
        // Reversed, it no longer counts, and today is taken back.
        val t = spent.txns.single()
        val undone = Streaks.apply(spent, wed).copy(txns = spent.txns + Txn(epochDay = wed, amount = 50.0, type = TxnType.IN, category = "Food", reversalOf = t.id))
        assertFalse(Streaks.doneToday(Streaks.apply(undone, wed), wed))
    }

    @Test fun aSavingGoalCountsOnlyOnceTheAmountIsSaved() {
        val wed = mon + 2
        val g = Goal(id = "g", name = "Phone", target = 3000.0)
        fun saved(vararg amts: Double) = onDays(1, 3, 5).copy(
            goals = listOf(g.copy(saved = amts.sum(), history = amts.map { Deposit(wed, it) })),
            txns = listOf(Txn(epochDay = wed, amount = 50.0, type = TxnType.OUT, category = "Food")),
            settings = Settings(streakRule = StreakRule.SAVE, streakSaveDaily = 50.0),
        )
        assertFalse("spending alone isn't saving", Streaks.doneToday(Streaks.apply(saved(), wed), wed))
        assertFalse("₱30 of ₱50", Streaks.doneToday(Streaks.apply(saved(30.0), wed), wed))
        assertTrue(Streaks.doneToday(Streaks.apply(saved(30.0, 20.0), wed), wed))
        assertFalse("taken back out the same day", Streaks.doneToday(Streaks.apply(saved(30.0, 20.0, -20.0), wed), wed))
    }

    @Test fun bitzSetsTheDailyGoalFromThePlan() {
        val wed = mon + 2
        // No savings goal: the goal is to update the jar.
        assertNull(Streaks.autoSaveTarget(onDays(1, 3, 5), wed))
        // A goal in the plan: its weekly share over the 3 allowance days, rounded up to the peso.
        val d = onDays(1, 3, 5, goal = true).copy(profile = Profile(ProfileKind.STUDENT, "", listOf(Income(label = "Allowance", amount = 500.0, freq = Freq.DAILY, days = listOf(1, 3, 5)))))
        val weekly = d.weeklyPlan(wed).lines.filter { it.kind == PlanLine.Kind.GOAL }.sumOf { it.weekly.cents() }
        assertTrue(weekly > 0)
        val target = Streaks.autoSaveTarget(d, wed)!!
        assertEquals(kotlin.math.ceil(weekly / 100.0 / 3), target, 0.0)
        assertEquals("AUTO is the default", target, Streaks.saveTarget(d, wed))
        // Over income: Bitz doesn't ask for saving it can't see room for.
        val broke = d.copy(profile = Profile(ProfileKind.STUDENT, "", listOf(Income(label = "Allowance", amount = 1.0, freq = Freq.DAILY, days = listOf(1, 3, 5)))))
        assertNull(Streaks.autoSaveTarget(broke, wed))
    }

    @Test fun bitzyKeepsTheDaysYouSay() {
        val said = Bitzy.statedIncome("i get 80 pesos daily, 3 days a week")!!
        assertEquals(80.0, said.amount, 0.001)
        assertEquals(listOf(1, 2, 3), said.days)
        assertEquals(240.0, said.weekly, 0.001)
        val five = Bitzy.statedIncome("80 pesos daily 5 days a week")!!
        assertEquals(Freq.SCHOOL_DAYS, five.freq)
        assertEquals(400.0, five.weekly, 0.001)
    }
}
