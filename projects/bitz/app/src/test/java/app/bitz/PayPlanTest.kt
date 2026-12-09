package app.bitz

import app.bitz.assistant.Bitzy
import app.bitz.data.*
import org.junit.Assert.*
import org.junit.Test

class PayPlanTest {
    private val now = 20_000L
    private fun due(id: String, i: Int, amt: Double, day: Long, rate: Double = 1.0) = OpenDue(id, id, i, amt, day, rate)

    @Test fun minimumNeverMissesADueDate() {
        // ₱1,000 due in 1 week, ₱1,000 in 5 weeks → the first due date is the bottleneck: 1000 over 2 set-asides.
        val dues = listOf(due("a", 0, 1000.0, now + 7), due("a", 1, 1000.0, now + 35))
        val w = minimumWeekly(dues, now)
        assertEquals(500.0, w, 0.01)
        val sim = simulatePayPlan(dues, w, Strategy.AVALANCHE, now)
        assertEquals(0, sim.lateCount)
        assertNotNull(sim.doneDay)
    }

    @Test fun belowMinimumIsFlaggedLate() {
        val dues = listOf(due("a", 0, 1000.0, now + 7))
        val sim = simulatePayPlan(dues, 300.0, Strategy.AVALANCHE, now)
        assertTrue(sim.lateCount > 0)
    }

    @Test fun extraPaysAheadOnPriorityLoanWithoutRiskingOthers() {
        val dues = listOf(
            due("cheap", 0, 500.0, now + 28, rate = 0.5), due("cheap", 1, 500.0, now + 56, rate = 0.5),
            due("pricey", 0, 500.0, now + 28, rate = 3.0), due("pricey", 1, 500.0, now + 56, rate = 3.0),
        )
        val sim = simulatePayPlan(dues, 600.0, Strategy.AVALANCHE, now)
        assertEquals(0, sim.lateCount)
        val firstEarly = sim.weeks.flatMap { it.payments }.first { it.second }.first
        assertEquals("pricey", firstEarly.debtId)
        assertTrue(sim.doneDay!! < now + 56)
        // Every peso paid goes to an installment: nothing sits in a fund.
        assertEquals(sim.total, sim.weeks.sumOf { it.paid }, 0.01)
    }

    @Test fun targetDateRaisesTheAmount() {
        val dues = (0 until 12).map { due("a", it, 1000.0, addMonths(now, it + 1)) }
        val relaxed = minimumWeekly(dues, now)
        val fast = minimumWeekly(dues, now, target = addMonths(now, 6))
        assertTrue(fast > relaxed)
        val sim = simulatePayPlan(dues, fast, Strategy.AVALANCHE, now)
        assertTrue(sim.doneDay!! <= addMonths(now, 6) + 7)
    }

    private val data = AppData(
        schema = 2,
        profile = Profile(ProfileKind.EMPLOYEE, "", listOf(Income(label = "Salary", amount = 5000.0, freq = Freq.WEEKLY))),
        debts = listOf(Debt(name = "Loan", principal = 24000.0, termMonths = 12, firstDueEpochDay = now + 20)),
    )

    @Test fun optimizerNeverChokes() {
        // Asking to finish in 1 month would need ~₱6,000/week: more than the ₱5,000 income. Bitzy caps it.
        val a = data.optimizePayPlan(addMonths(now, 1), now = now)!!
        val room = data.loanRoom(now)!!
        assertTrue(a.weekly <= room.cap + 0.01)
        assertTrue(room.income - a.weekly >= room.living - 0.01)
        assertTrue(a.text, a.text.contains("most that still keeps"))
    }

    @Test fun optimizerMeetsAReachableTarget() {
        val target = addMonths(now, 9)
        val a = data.optimizePayPlan(target, now = now)!!
        assertEquals(0, a.sim.lateCount)
        assertTrue(a.sim.doneDay!! <= target + 7)
    }

    @Test fun planReplacesLoanLinesInTheWeek() {
        val d = data.copy(payPlan = PayPlan(700.0))
        val lines = d.weeklyPlan(now).lines.filter { it.kind == PlanLine.Kind.LOAN }
        assertEquals(1, lines.size)
        assertEquals(PLAN_ID, lines[0].refId)
        assertEquals(700.0, lines[0].weekly, 0.0)
    }

    @Test fun bitzyPlansFromChat() {
        val r = Bitzy.reply("plan my loans in 9 months", data, now)
        val a = r.action as Bitzy.Action.UsePayPlan
        assertTrue(a.plan.weekly > 0)
        assertEquals(addMonths(now, 9), a.plan.targetEpochDay)
    }
}
