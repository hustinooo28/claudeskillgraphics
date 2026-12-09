package app.bitz

import app.bitz.data.*
import org.junit.Assert.*
import org.junit.Test

class PlanTest {
    private val now = 20_000L
    private val student = Profile(ProfileKind.STUDENT, "", listOf(Income(label = "Allowance", amount = 1000.0, freq = Freq.WEEKLY)))

    @Test fun noIncomeAsksForIncome() {
        val p = AppData(schema = 2).weeklyPlan(now)
        assertEquals(Health.NO_INCOME, p.health)
        assertEquals(0.0, p.income, 0.0)
    }

    @Test fun incomeFrequenciesConvertToWeekly() {
        val prof = Profile(ProfileKind.EMPLOYEE, "", listOf(
            Income(label = "Salary", amount = 10000.0, freq = Freq.SEMI_MONTHLY),
            Income(label = "Food", amount = 100.0, freq = Freq.DAILY),
        ))
        assertEquals(10000.0 * 24 / 52 + 700.0, prof.weeklyIncome(), 0.01)
    }

    @Test fun noGoalsMeansPayYourselfFirst() {
        val p = AppData(schema = 2, profile = student).weeklyPlan(now)
        val save = p.lines.single()
        assertEquals(PlanLine.Kind.SAVE, save.kind)
        assertEquals(150.0, save.weekly, 0.01) // students: 15 %
        assertEquals(850.0, p.free, 0.01)
        assertEquals(Health.GOOD, p.health)
    }

    @Test fun datedGoalIsSplitOverWeeksLeft() {
        val g = Goal(name = "Laptop", target = 5000.0, saved = 1000.0, deadlineEpochDay = now + 28)
        val p = AppData(schema = 2, profile = student, goals = listOf(g)).weeklyPlan(now)
        // 4000 over the calendar weeks left, counted from this Monday so the amount holds all week.
        val weeks = kotlin.math.ceil((g.deadlineEpochDay!! - periodRange(BudgetPeriod.WEEK, now).first) / 7.0)
        assertEquals(4000.0 / weeks, p.lines.single { it.refId == g.id }.weekly, 0.01)
    }

    @Test fun billSpreadUntilDueAndLateBillInFull() {
        val soon = Bill(name = "Internet", amount = 1400.0, dueEpochDay = now + 14)
        val late = Bill(name = "Water", amount = 300.0, dueEpochDay = now - 2)
        val p = AppData(schema = 2, profile = student, bills = listOf(soon, late)).weeklyPlan(now)
        assertEquals(700.0, p.lines.single { it.refId == soon.id }.weekly, 0.01)
        assertEquals(300.0, p.lines.single { it.refId == late.id }.weekly, 0.01)
    }

    @Test fun overcommittedIsFlagged() {
        val g = Goal(name = "Phone", target = 20000.0, deadlineEpochDay = now + 14)
        val p = AppData(schema = 2, profile = student, goals = listOf(g)).weeklyPlan(now)
        assertEquals(Health.OVER, p.health)
        assertTrue(p.free < 0)
        assertEquals(0.0, p.perDay, 0.0)
    }

    @Test fun undatedGoalsShareTheSavingsBudget() {
        val a = Goal(name = "A", target = 10000.0); val b = Goal(name = "B", target = 10000.0)
        val p = AppData(schema = 2, profile = student, goals = listOf(a, b)).weeklyPlan(now)
        assertEquals(75.0, p.lines.single { it.refId == a.id }.weekly, 0.01)
        assertEquals(75.0, p.lines.single { it.refId == b.id }.weekly, 0.01)
    }
}
