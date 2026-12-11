package app.bitz

import app.bitz.data.money
import app.bitz.data.upToCentavo
import org.junit.Assert.assertEquals
import org.junit.Test

/** Amounts are shown as they are: centavos whenever there are any, never rounded to the peso. */
class MoneyTextTest {
    @Test fun wholeAmountsStayShort() {
        assertEquals("₱1,250", money(1250.0, "₱", false))
        assertEquals("₱1,250.00", money(1250.0, "₱", true))
        assertEquals("₱0", money(0.0, "₱", false))
    }

    @Test fun centavosAreAlwaysShown() {
        assertEquals("₱1,250.50", money(1250.5, "₱", false))
        assertEquals("₱1,810.20", money(9051.0 / 5, "₱", false))
        assertEquals("₱0.99", money(0.99, "₱", false))
        assertEquals("₱0.30", money(0.1 + 0.2, "₱", false))
        assertEquals("−₱45.75", money(-45.75, "₱", false))
    }

    @Test fun neverRoundedUpToThePeso() {
        // ₱1,250.49 used to show as ₱1,250 and ₱1,250.50 as ₱1,251 (or ₱1,250, half-even).
        assertEquals("₱1,250.49", money(1250.49, "₱", false))
        assertEquals("₱999.99", money(999.99, "₱", false))
    }

    @Test fun amountsThatMustCoverATotalGoUpOnlyToTheCentavo() {
        assertEquals(33.34, (100.0 / 3).upToCentavo(), 1e-9)
        assertEquals(25.0, (100.0 / 4).upToCentavo(), 1e-9)
        assertEquals(0.01, 0.001.upToCentavo(), 1e-9)
        assertEquals(1233.34, (3700.0 / 3).upToCentavo(), 1e-9)
    }

    @Test fun activityLabelsTimesAndSmallShares() {
        assertEquals("12:00 am", app.bitz.ui.clockLabel(0))
        assertEquals("2:05 pm", app.bitz.ui.clockLabel(14 * 60 + 5))
        assertEquals("12:30 pm", app.bitz.ui.clockLabel(12 * 60 + 30))
        assertEquals("<1%", app.bitz.ui.shareLabel(1.5, 207.5))
        assertEquals("72%", app.bitz.ui.shareLabel(150.0, 207.5))
        assertEquals("8%", app.bitz.ui.shareLabel(16.0, 207.5))
        assertEquals("0%", app.bitz.ui.shareLabel(0.0, 207.5))
    }
}
