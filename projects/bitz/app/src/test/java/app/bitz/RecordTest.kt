package app.bitz

import app.bitz.ui.KEY_BACK
import app.bitz.ui.groupedAmount
import app.bitz.ui.keypadInput
import org.junit.Assert.assertEquals
import org.junit.Test

class RecordTest {
    private fun type(keys: String) = keys.fold("") { acc, k -> keypadInput(acc, k) }

    @Test fun digitsAndPoint() {
        assertEquals("125.5", type("125.5"))
        assertEquals("0.75", type(".75"))
        assertEquals("7", type("07"))
    }

    @Test fun onePointAtMostTwoDecimals() {
        assertEquals("12.34", type("12.3456"))
        assertEquals("12.3", type("12..3"))
    }

    @Test fun backspace() {
        assertEquals("12", type("123$KEY_BACK"))
        assertEquals("", type("1$KEY_BACK$KEY_BACK"))
    }

    @Test fun neverMoreThanOneEntryCanHold() {
        assertEquals("999999999", type("9999999999"))
        assertEquals("999999999.5", type("999999999.5"))
    }

    @Test fun grouped() {
        assertEquals("0", groupedAmount(""))
        assertEquals("5,666", groupedAmount("5666"))
        assertEquals("1,234,567.8", groupedAmount("1234567.8"))
        assertEquals("0.", groupedAmount("0."))
        assertEquals("999", groupedAmount("999"))
    }
}
