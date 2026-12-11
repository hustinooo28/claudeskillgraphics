package app.bitz

import app.bitz.data.Goal
import app.bitz.data.milestoneMessage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Milestones state the fact, with no pep talk tacked on. */
class PlainWordsTest {
    private val g = Goal(name = "Laptop", target = 1000.0, saved = 0.0)

    @Test fun milestonesAreStatedPlainly() {
        assertEquals("A quarter of the way to Laptop.", g.milestoneMessage(200.0, 250.0))
        assertEquals("Halfway to Laptop.", g.milestoneMessage(400.0, 500.0))
        assertEquals("75% of the way to Laptop.", g.milestoneMessage(700.0, 760.0))
        assertEquals("Goal reached: Laptop.", g.milestoneMessage(900.0, 1000.0))
        assertNull(g.milestoneMessage(510.0, 600.0))
    }
}
