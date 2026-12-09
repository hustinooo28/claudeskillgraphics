package app.bitz

import app.bitz.assistant.Bitzy
import app.bitz.data.*
import org.junit.Assert.*
import org.junit.Test

/** The questions from real use that Bitzy used to miss. */
class BitzyUnderstandsTest {
    private val now = today()
    private val loan = Debt(name = "SPayLater", kind = DebtKind.BNPL, principal = 3000.0, termMonths = 3, firstDueEpochDay = now + 3)
    private val data = AppData(
        profile = Profile(ProfileKind.STUDENT, "", listOf(Income(label = "Allowance", amount = 2000.0, freq = Freq.WEEKLY))),
        jar = Jar(balance = 4000.0), debts = listOf(loan),
        bills = listOf(Bill(name = "Netflix", amount = 549.0, dueEpochDay = now + 2)),
        goals = listOf(Goal(name = "Phone", target = 10000.0, deadlineEpochDay = now + 70, payDay = now.date().dayOfWeek.value)),
        txns = listOf(Txn(epochDay = now, amount = 150.0, type = TxnType.OUT, category = "Food", note = "Lunch"),
            Txn(epochDay = now - 7, amount = 300.0, type = TxnType.OUT, category = "Food")),
    )
    private fun ask(q: String) = Bitzy.reply(q, data, now)

    @Test fun fixesTyposWithoutBreakingWords() {
        assertEquals("how much did i spend today", Bitzy.fixTypos("how much fid i spend today"))
        assertEquals("will my money last", Bitzy.fixTypos("will my money last"))
        assertEquals("spent 150 on lunch", Bitzy.fixTypos("spent 150 on lunch"))
    }

    @Test fun didSpendIsAboutThePastNotTheBudget() {
        val r = ask("how much fid i spend today?")
        assertTrue(r.text, r.text.startsWith("You spent ₱150 today"))
        assertTrue(r.text, r.text.contains("less than the same day last week"))
        assertFalse(ask("how much can I spend today?").text.startsWith("You spent"))
    }

    @Test fun answersWhetherSomethingWasRepaid() {
        val r = ask("did i repay something?")
        assertTrue(r.text, r.text.startsWith("I don't see any loan or bill payments"))
        assertTrue(r.text, r.text.contains("Still to pay"))
        assertTrue(r.action is Bitzy.Action.Check)
        assertTrue(ask("did I pay spaylater?").text.startsWith("Not yet"))
    }

    @Test fun listsWhatToPayAndOffersToTickIt() {
        val r = ask("is there something i should pay?")
        assertTrue(r.text, r.text.startsWith("To pay"))
        assertTrue(r.text.contains("SPayLater") && r.text.contains("Netflix") && r.text.contains("To save this week"))
        assertEquals("Yes, I paid it", r.action!!.label)
    }

    @Test fun iPaidMarksThatLoan() {
        val r = ask("I already paid spaylater")
        val c = (r.action as Bitzy.Action.Check).item
        assertEquals("SPayLater", c.name); assertEquals(1000.0, c.amount, 0.01)
        assertTrue((ask("paid netflix 549 na").action as? Bitzy.Action.Check)?.item?.name == "Netflix")
    }

    @Test fun owedAndSaved() {
        assertTrue(ask("how much do i owe?").text.startsWith("You owe ₱3,000"))
        assertTrue(ask("how much have I saved?").text.startsWith("You've saved ₱0"))
        assertTrue(ask("blah pay thing").chips.contains("Is there something I should pay?"))
    }

    @Test fun loggingStillWorks() {
        assertTrue(ask("spent 85 on jeep").action is Bitzy.Action.AddTxn)
        assertTrue(ask("plan my loans in 6 months").text.isNotBlank())
    }
}
