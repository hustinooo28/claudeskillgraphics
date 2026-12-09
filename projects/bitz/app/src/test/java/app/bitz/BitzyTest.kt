package app.bitz

import app.bitz.assistant.Bitzy
import app.bitz.data.*
import org.junit.Assert.*
import org.junit.Test

class BitzyTest {
    private val now = 20_000L
    private val goal = Goal(name = "Beach trip", target = 15000.0, saved = 2000.0, deadlineEpochDay = now + 70)
    private val data = AppData(
        schema = 2,
        profile = Profile(ProfileKind.STUDENT, "", listOf(Income(label = "Allowance", amount = 1500.0, freq = Freq.WEEKLY))),
        jar = Jar(balance = 3000.0, full = 10000.0),
        goals = listOf(goal),
    )

    @Test fun amounts() {
        assertEquals(1250.0, Bitzy.amountIn("₱1,250 for books")!!, 0.0)
        assertEquals(1500.0, Bitzy.amountIn("got 1.5k allowance")!!, 0.0)
        assertEquals(300.0, Bitzy.amountIn("php 300 load")!!, 0.0)
        assertEquals(2000.0, Bitzy.amountIn("can i buy shoes for 2k")!!, 0.0)
        assertNull(Bitzy.amountIn("how much can i spend today"))
    }

    @Test fun logsSpendingWithCategoryAndAsksFirst() {
        val r = Bitzy.reply("spent 150 on jeep and mrt", data, now)
        val a = r.action as Bitzy.Action.AddTxn
        assertEquals(TxnType.OUT, a.type)
        assertEquals(150.0, a.amount, 0.0)
        assertEquals("Transport", a.category)
    }

    @Test fun taglishIncome() {
        val r = Bitzy.reply("nakuha ko sahod ko 8000", data, now)
        val a = r.action as Bitzy.Action.AddTxn
        assertEquals(TxnType.IN, a.type)
        assertEquals(8000.0, a.amount, 0.0)
    }

    @Test fun saveFindsTheGoalByName() {
        val a = Bitzy.reply("save 500 to beach trip", data, now).action as Bitzy.Action.Save
        assertEquals(goal.id, a.goalId)
        assertEquals(500.0, a.amount, 0.0)
    }

    @Test fun answersUseRealNumbers() {
        val r = Bitzy.reply("how much do i have", data, now)
        assertTrue(r.text, r.text.contains("3,000"))
        assertNull(r.action)
    }

    @Test fun affordNeverActsOnItsOwn() {
        val r = Bitzy.reply("can i afford a 2500 jacket", data, now)
        assertTrue(r.action == null || r.action !is Bitzy.Action.AddTxn)
    }

    @Test fun unknownIsHonest() {
        val r = Bitzy.reply("what's the capital of peru", data, now)
        assertNull(r.action)
        assertTrue(r.text.contains("not sure"))
    }
}
