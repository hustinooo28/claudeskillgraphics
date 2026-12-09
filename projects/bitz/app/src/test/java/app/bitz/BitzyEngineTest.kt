package app.bitz

import app.bitz.assistant.Bitzy
import app.bitz.assistant.Engine
import app.bitz.data.*
import org.junit.Assert.*
import org.junit.Test

/** Bitzy's engine: questions about the cart, the streak, and one goal or loan by name, answered from the records. */
class BitzyEngineTest {
    private val now = today()
    private val ws = weekStartOf(now)
    private val loan = Debt(name = "TikTok PayLater", kind = DebtKind.BNPL, principal = 3185.0, termMonths = 12, firstDueEpochDay = now + 20)
    private val data = AppData(
        jar = Jar(balance = 1150.0),
        debts = listOf(loan),
        goals = listOf(Goal(name = "New phone", target = 25000.0, saved = 100.0)),
        cart = listOf(
            CartItem(name = "Milk tea", emoji = "🧋", price = 120.0, epochDay = now),
            CartItem(name = "Airpods case", price = 450.0, epochDay = now),
            CartItem(name = "Shampoo", price = null, epochDay = now),
            CartItem(name = "Rubber shoes", price = 1200.0, epochDay = ws - 3),
        ),
    )
    private fun ask(q: String, prev: String? = null) = Bitzy.reply(q, data, now, prev)

    @Test fun theCartTotalFromTheScreenshot() {
        val r = ask("what is the total of the items in my cart this week")
        assertTrue(r.text, r.text.startsWith("Your cart this week: ₱570 for 3 items"))
        assertTrue(r.text, r.text.contains("1 without a price, not counted"))
        assertFalse(r.text, r.text.contains("set aside"))
    }

    @Test fun aFollowUpStaysOnTheCart() {
        val first = ask("magkano laman ng cart ko")
        val r = ask("and last week?", first.topic)
        assertTrue(r.text, r.text.contains("₱1,200") && r.text.contains("last week"))
    }

    @Test fun biggestCountAndList() {
        assertTrue(ask("biggest item in my cart?").text.contains("Airpods case, ₱450"))
        assertEquals("3 items in your cart this week.", ask("how many items are in my cart").text)
        assertTrue(ask("what's in my cart").text.contains("Milk tea: ₱120"))
    }

    @Test fun oneItemByName() = assertTrue(ask("how much was the milk tea?").text.startsWith("Milk tea: ₱120"))

    @Test fun oneLoanByName() {
        val r = ask("how much is left on tiktok?")
        assertTrue(r.text, r.text.startsWith("TikTok PayLater: ₱3,185") && r.text.contains("left to pay"))
        assertEquals("loan:${loan.id}", (r.action as Bitzy.Action.Open).where)
    }

    @Test fun oneGoalByName() = assertTrue(ask("how is my phone goal").text.startsWith("New phone: ₱100 of ₱25,000 (0%)"))

    @Test fun theStreak() = assertTrue(ask("what's my streak").text.contains("streak"))

    @Test fun anEmptyCartSaysSo() {
        val r = Bitzy.reply("what's in my cart", data.copy(cart = emptyList()), now)
        assertTrue(r.text, r.text.startsWith("Your cart is empty this week"))
    }

    @Test fun changesStillGoToTheRulesThatMakeThem() {
        assertTrue(ask("spent 150 on lunch").action is Bitzy.Action.AddTxn)
        assertNull(Engine.handle("paid tiktok 265", data, now, null))
        assertNull(Engine.handle("how much do i owe", data, now, null))
    }

    @Test fun unknownQuestionsOfferTheClosestOnes() =
        assertTrue(Engine.closest("cart totl pls").first().contains("cart"))
}
