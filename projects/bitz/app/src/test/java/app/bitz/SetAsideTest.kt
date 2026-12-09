package app.bitz

import app.bitz.data.*
import org.junit.Assert.*
import org.junit.Test

/** Set aside for irregular costs, and the payday split preview. */
class SetAsideTest {
    private val now = today()
    private val weekly = Profile(ProfileKind.EMPLOYEE, "", listOf(Income(label = "Salary", amount = 5000.0, freq = Freq.WEEKLY)))
    private val paid = Txn(epochDay = now - 3, amount = 5000.0, type = TxnType.IN, category = "Salary")
    private val base = AppData(profile = weekly, jar = Jar(balance = 3000.0), txns = listOf(paid))

    @Test fun usingASetAsideRecordsTheSpendWithoutTouchingTheJar() {
        val padala = Goal(name = "Padala", target = 2000.0, saved = 2000.0, deadlineEpochDay = now, kind = GoalKind.SET_ASIDE, repeat = Repeat.MONTHLY)
        val d = base.copy(goals = listOf(padala)).useSetAside(padala.id, 2000.0, now)!!
        assertEquals(3000.0, d.jar.balance, 0.01)
        val t = d.txns.first()
        assertEquals("aside:${padala.id}", t.ref); assertEquals("Family", t.category)
        assertFalse("not everyday spending", d.isEveryday(t))
        val g = d.goals.single()
        assertEquals(0.0, g.saved, 0.01)
        assertEquals("moves to next month", addMonths(now, 1), g.deadlineEpochDay)
    }

    @Test fun aOneOffSetAsideIsRemovedOnceUsedUp() {
        val fees = Goal(name = "School fees", target = 1500.0, saved = 1500.0, deadlineEpochDay = now + 3, kind = GoalKind.SET_ASIDE)
        val d = base.copy(goals = listOf(fees)).useSetAside(fees.id, 1500.0, now)!!
        assertTrue(d.goals.isEmpty())
        assertNull("can't use more than is set aside", base.copy(goals = listOf(fees.copy(saved = 0.0))).useSetAside(fees.id, 10.0, now))
    }

    @Test fun aSetAsideNeededBeforePaydayIsHeldBackInFull() {
        val med = Goal(name = "Medicine", target = 800.0, saved = 200.0, deadlineEpochDay = now + 2, kind = GoalKind.SET_ASIDE)
        val s = base.copy(goals = listOf(med)).safeToSpend(now)
        assertEquals(600.0, s.reservedCommitments, 0.01)
        assertEquals(2400.0, s.safe, 0.01)
    }

    @Test fun safeToSpendAfterTheSuggestedSplitIsTheSameAsBefore() {
        val net = Bill(name = "Net", amount = 1000.0, dueEpochDay = now + 1, repeat = Repeat.MONTHLY)
        val bike = Goal(name = "Bike", target = 4000.0, deadlineEpochDay = now + 56, payDay = now.date().dayOfWeek.value)
        val d = base.copy(bills = listOf(net), goals = listOf(bike))
        val before = d.safeToSpend(now)
        val chosen = d.checkOffs(now).map { it to it.amount }
        val after = d.previewAllocation(chosen, now)
        // The bill was already held back, so paying it changes nothing; the goal amount wasn't (it's a choice, not a due).
        val goalPart = chosen.filter { it.first.kind == CheckOff.Kind.GOAL }.sumOf { it.second }
        assertTrue(goalPart > 0)
        assertEquals("paying what's held back isn't subtracted twice", before.safe - goalPart, after.safe, 0.01)
        assertEquals(before.jar - chosen.sumOf { it.second }, after.jar, 0.01)
        // The preview doesn't save anything.
        assertEquals(3000.0, d.jar.balance, 0.01)
    }

    @Test fun savingMoreThanPlannedLowersSafeToSpend() {
        val bike = Goal(name = "Bike", target = 4000.0, deadlineEpochDay = now + 56, payDay = now.date().dayOfWeek.value)
        val d = base.copy(goals = listOf(bike))
        val c = d.checkOffs(now).first { it.kind == CheckOff.Kind.GOAL }
        val after = d.previewAllocation(listOf(c to c.amount + 300.0), now)
        assertEquals(d.safeToSpend(now).safe - c.amount - 300.0, after.safe, 0.01)
    }
}
