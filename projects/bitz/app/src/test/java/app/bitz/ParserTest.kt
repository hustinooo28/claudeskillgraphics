package app.bitz

import app.bitz.data.CaptureKind
import app.bitz.link.Parser
import app.bitz.link.Sources
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class ParserTest {
    @Test fun otpAndLoginMessagesAreNeverRead() {
        listOf(
            "Your GCash OTP is 482913. Do not share this with anyone.",
            "123456 is your Shopee verification code. Never share it.",
            "GoTyme: Your one-time PIN is 551203",
            "Huwag ibigay ang code na ito: 773201 - GCash",
            "New device login detected on your Maya account",
            "Enter your MPIN to continue",
        ).forEach { assertTrue(it, Parser.isSensitive(it)) }
    }

    @Test fun normalMoneyMessagesAreNotSensitive() {
        assertFalse(Parser.isSensitive("You have received PHP 1,500.00 of GCash from JUAN D."))
        assertFalse(Parser.isSensitive("Your SPayLater bill of ₱1,378.23 is due on Dec 15."))
    }

    @Test fun parsesIncome() {
        val r = Parser.parse("You have received PHP 1,500.00 of GCash from JUAN D.")!!
        assertEquals(1500.0, r.amount!!, 0.001)
        assertEquals(CaptureKind.INCOME, r.kind)
    }

    @Test fun parsesDueWithDate() {
        val r = Parser.parse("Your SPayLater bill of ₱1,378.23 is due on Dec 15. Pay now to avoid late fees.")!!
        assertEquals(1378.23, r.amount!!, 0.001)
        assertEquals(CaptureKind.DUE, r.kind)
        val d = LocalDate.ofEpochDay(r.due!!)
        assertEquals(12, d.monthValue); assertEquals(15, d.dayOfMonth)
    }

    @Test fun ordersWithoutAmountAreKept() {
        val r = Parser.parse("Your parcel is out for delivery today. Prepare exact amount for COD.")!!
        assertEquals(CaptureKind.ORDER, r.kind)
    }

    @Test fun wordsLikeMarketAreNotMonths() {
        assertNull(Parser.findDate("visit the market 12 times"))
        assertNull(Parser.parse("TOP 3 deals for you"))
    }

    @Test fun redactsLongNumbers() {
        assertEquals("Ref No. •••789 sent", Parser.redact("Ref No. 1234567789 sent"))
    }

    @Test fun onlyLinkedSourcesMatch() {
        assertNull(Sources.match("com.globe.gcash.android", "You received PHP 50", enabled = emptyList()))
        assertEquals("gcash", Sources.match("com.globe.gcash.android", "You received PHP 50", listOf("gcash"))?.key)
        assertNull(Sources.match("com.facebook.orca", "send me PHP 500 pls", listOf("gcash")))
        assertEquals("shopee", Sources.match("com.google.android.apps.messaging", "SPayLater due ₱500", listOf("shopee"))?.key)
    }
}
