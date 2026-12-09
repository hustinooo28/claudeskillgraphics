package app.bitz

import app.bitz.assistant.BitzyAi
import org.junit.Assert.*
import org.junit.Test

class BitzyAiTest {
    @Test fun routeParsing() {
        assertEquals(BitzyAi.routes[5], BitzyAi.parseRoute("6"))
        assertEquals(BitzyAi.routes[0], BitzyAi.parseRoute(" 1."))
        assertNull(BitzyAi.parseRoute("0"))
        assertNull(BitzyAi.parseRoute("99"))
        assertNull(BitzyAi.parseRoute("none"))
        assertNull(BitzyAi.parseRoute(null))
    }

    @Test fun numbersIgnoreFormatting() {
        assertEquals(setOf("1500", "5000", "30"), BitzyAi.numbers("₱1,500.00 of ₱5,000 saved: 30%"))
    }

    private val engine = "You can spend about ₱168 a day until Sunday. That keeps ₱650 for SPayLater on Fri, Dec 12."

    @Test fun rewordKeptWhenNumbersMatch() {
        val ai = "Pwede mong gastusin ₱168 a day hanggang Sunday, para may ₱650 pa rin sa SPayLater sa Fri, Dec 12."
        assertEquals(ai, BitzyAi.checkReword(engine, ai))
        assertEquals(ai, BitzyAi.checkReword(engine, "Bitzy: \"$ai\""))
    }

    @Test fun rewordDroppedWhenANumberChangesOrGoesMissing() {
        assertNull(BitzyAi.checkReword(engine, "You can spend ₱200 a day until Sunday, keeping ₱650 for SPayLater on Dec 12."))
        assertNull(BitzyAi.checkReword(engine, "You can spend ₱168 a day until Sunday."))
        assertNull(BitzyAi.checkReword(engine, "You can spend ₱168 a day. I paid ₱650 to SPayLater on Dec 12."))
        assertNull(BitzyAi.checkReword(engine, ""))
    }

    @Test fun generalAnswersCantBringInFigures() {
        assertNotNull(BitzyAi.checkGeneral("what is an emergency fund?", "Money you keep aside for surprises, so you don't borrow."))
        assertNull(BitzyAi.checkGeneral("what is an emergency fund?", "Keep 3 to 6 months of expenses aside."))
        assertNull(BitzyAi.checkGeneral("how do I save?", "Save ₱500 a week."))
        assertNotNull(BitzyAi.checkGeneral("is 500 a week enough to save?", "500 a week is a good start if it fits your budget."))
    }
}
