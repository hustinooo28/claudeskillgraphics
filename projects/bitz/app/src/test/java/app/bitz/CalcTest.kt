package app.bitz

import app.bitz.data.Calc
import org.junit.Assert.*
import org.junit.Test
import java.math.BigDecimal

/** The + menu's calculator: exact decimals, never floating point. */
class CalcTest {
    private fun type(keys: String) = keys.fold(Calc()) { c, k -> c.key(k) }

    @Test fun decimalsAreExact() {
        assertEquals("0.3", type("0.1+0.2=").shown)
        assertEquals(0, BigDecimal("0.3").compareTo(type("0.1+0.2=").value))
        assertEquals("1", type("0.7+0.1+0.2=").shown)
    }

    @Test fun operationsChainLeftToRight() {
        assertEquals("3,750", type("1250×3=").shown)
        // 12 + 8 = 20, then ÷ 4 = 5: each operator works out what came before.
        assertEquals("5", type("12+8÷4=").shown)
        assertEquals("20", type("12+8÷").shown)
        assertEquals("−50", type("50−100=").shown)
        assertEquals("33.333333", type("100÷3=").shown)
    }

    @Test fun theExpressionLineShowsWhatIsBeingWorkedOut() {
        assertEquals("1,250 ×", type("1250×").expression)
        assertEquals("1,250 × 3", type("1250×3").expression)
        assertEquals("", type("1250×3=").expression)
    }

    @Test fun theSumSoFarIsWorkedOutAsYouType() {
        assertEquals(0, BigDecimal("3750").compareTo(type("1250×3").preview))
        assertEquals(0, BigDecimal("3750").compareTo(type("1250×3").answer))
        assertNull(type("1250×").preview)
        assertEquals(0, BigDecimal("1250").compareTo(type("1250×").answer))
        assertNull(type("5÷0").preview)
        assertNull(type("1250×3=").preview)
        assertEquals(0, BigDecimal("3750").compareTo(type("1250×3=").answer))
    }

    @Test fun dividingByZeroSaysSoAndTheNextDigitStartsOver() {
        val c = type("5÷0=")
        assertEquals("Can't divide by 0", c.shown)
        assertNull(c.value)
        assertEquals("7", c.key('7').shown)
        assertEquals("0", c.key('⌫').shown)
    }

    @Test fun afterEqualsADigitStartsOverAndAnOperatorContinues() {
        assertEquals("9", type("2+3=9").shown)
        assertEquals("10", type("2+3=×2=").shown)
        // Changing your mind about the operator.
        assertEquals("6", type("3+×2=").shown)
    }

    @Test fun backspaceClearAndLimits() {
        assertEquals("12", type("123⌫").shown)
        assertEquals("0", type("123C").shown)
        assertEquals("0.5", type(".5").shown)
        assertEquals("1.5", type("1..5").shown)
        assertEquals("999,999,999,999", type("9999999999999").shown)
        assertEquals("1.123456", type("1.1234567").shown)
        assertEquals("Too big", type("999999999999×9999=").shown)
    }

    @Test fun bigNumbersAreGrouped() {
        assertEquals("1,234,567.5", Calc.grouped("1234567.5"))
        assertEquals("−1,000", Calc.grouped("-1000"))
        assertEquals("12.", Calc.grouped("12."))
    }
}
