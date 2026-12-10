package app.bitz

import app.bitz.data.*
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class OtherJarsTest {
    private val now = 20_000L
    private val base = AppData(schema = 3, jar = Jar(balance = 1500.0),
        txns = listOf(Txn(epochDay = now - 1, amount = 120.0, type = TxnType.OUT, category = "Food")))

    private fun JarResult.ok(): AppData = (this as? JarResult.Done)?.data ?: error("rejected: ${(this as JarResult.Rejected).message}")
    private fun JarResult.rejected(): String = (this as? JarResult.Rejected)?.message ?: error("should have been rejected")

    private fun council(opening: Double = 1000.0) = base.addOtherJar("Council funds", JarShape.FLASK, opening).ok()
    private fun AppData.cj() = otherJars.single()

    @Test fun balanceIsOpeningPlusEntriesInCentavos() {
        var d = council(1000.10)
        d = d.addJarEntry(d.cj().id, TxnType.IN, 0.1, "dues", now).ok()
        d = d.addJarEntry(d.cj().id, TxnType.IN, 0.2, "dues", now).ok()
        d = d.addJarEntry(d.cj().id, TxnType.OUT, 250.0, "tarpaulin", now).ok()
        assertEquals(1000_10L + 10 + 20 - 250_00, d.cj().balanceCents())
        assertEquals(750.40, d.cj().balance, 0.0)
    }

    @Test fun needsANameNoDuplicatesNoNegativeStart() {
        assertEquals("Give it a name.", base.addOtherJar("  ", JarShape.JAR, 0.0).rejected())
        assertTrue(base.addOtherJar("Fund", JarShape.JAR, -1.0).rejected().contains("below zero"))
        val d = council()
        assertTrue(d.addOtherJar("council FUNDS", JarShape.MILK, 0.0).rejected().contains("already"))
    }

    @Test fun cannotTakeOutMoreThanItHolds() {
        val d = council(100.0)
        val id = d.cj().id
        assertTrue(d.addJarEntry(id, TxnType.OUT, 100.01, "", now).rejected().contains("only has"))
        assertEquals(0L, d.addJarEntry(id, TxnType.OUT, 100.0, "", now).ok().cj().balanceCents())
        assertTrue(d.addJarEntry(id, TxnType.IN, 0.0, "", now).rejected().contains("above zero"))
        assertTrue(d.addJarEntry("nope", TxnType.IN, 5.0, "", now).rejected().contains("isn't there"))
    }

    @Test fun anEntryIsReversedOnceWithACorrectingRecord() {
        var d = council(0.0)
        d = d.addJarEntry(d.cj().id, TxnType.IN, 500.0, "dues", now).ok()
        val e = d.cj().entries.single()
        d = d.reverseJarEntry(d.cj().id, e.id, now).ok()
        assertEquals(0L, d.cj().balanceCents())
        assertEquals(2, d.cj().entries.size)
        assertTrue(d.reverseJarEntry(d.cj().id, e.id, now).rejected().contains("already"))
        val reversal = d.cj().entries.first { it.reversalOf == e.id }
        assertTrue(d.reverseJarEntry(d.cj().id, reversal.id, now).rejected().contains("already"))
        // Undone entries and their reversals aren't counted in the month's flow.
        assertEquals(0.0 to 0.0, d.cj().monthFlow(now))
    }

    @Test fun reversingMoneyInNeedsItToStillBeThere() {
        var d = council(0.0)
        d = d.addJarEntry(d.cj().id, TxnType.IN, 300.0, "", now).ok()
        val inId = d.cj().entries.single().id
        d = d.addJarEntry(d.cj().id, TxnType.OUT, 200.0, "", now).ok()
        assertTrue(d.reverseJarEntry(d.cj().id, inId, now).rejected().contains("enough"))
    }

    @Test fun otherJarsNeverTouchYourOwnMoney() {
        var d = council(5000.0)
        d = d.addJarEntry(d.cj().id, TxnType.OUT, 1200.0, "event", now).ok()
        d = d.addJarEntry(d.cj().id, TxnType.IN, 800.0, "dues", now).ok()
        assertEquals(base.jar, d.jar)
        assertEquals(base.txns, d.txns)
        assertEquals(base.safeToSpend(now), d.safeToSpend(now))
        assertEquals(base.compareWeeks(now, withLoans = true), d.compareWeeks(now, withLoans = true))
        assertEquals(base.weeklyPlan(now), d.weeklyPlan(now))
    }

    @Test fun savedAndLoadedWithOlderBackupsStillReading() {
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        val c = council(42.5)
        val d = c.addJarEntry(c.cj().id, TxnType.IN, 7.5, "x", now).ok()
        val back = json.decodeFromString(AppData.serializer(), json.encodeToString(AppData.serializer(), d))
        assertEquals(d.otherJars, back.otherJars)
        assertEquals(JarShape.FLASK, back.cj().shape)
        // A backup from before other jars existed loads with none, and the main jar as a jar.
        val old = json.decodeFromString(AppData.serializer(), """{"schema":3}""")
        assertTrue(old.otherJars.isEmpty())
        assertEquals(JarShape.JAR, old.jar.shape)
    }

    @Test fun fullDefaultsAboveTheStartingAmount() {
        assertEquals(1000.0, base.addOtherJar("A", JarShape.JAR, 0.0).ok().cj().full, 0.0)
        assertEquals(8000.0, base.addOtherJar("B", JarShape.JAR, 5100.0).ok().cj().full, 0.0)
    }

    @Test fun recordingInAnotherJarCountsAsUpdatingToday() {
        var d = council(0.0)
        d = d.addJarEntry(d.cj().id, TxnType.IN, 50.0, "dues", now).ok()
        assertEquals(1, Streaks.current(Streaks.apply(d.copy(txns = emptyList()), now), now))
    }

    /** 1.15.0 briefly offered a PIGGY jar shape; data that still names it loads, as the classic jar. */
    @Test fun aRemovedJarShapeLoadsAsTheClassicJar() {
        val saved = Repo.json.encodeToString(AppData.serializer(), AppData(otherJars = listOf(OtherJar(name = "Club fund"))))
            .replace("\"shape\":\"JAR\"", "\"shape\":\"PIGGY\"")
        assertTrue(saved.contains("PIGGY"))
        val d = Repo.json.decodeFromString(AppData.serializer(), saved)
        assertEquals(JarShape.JAR, d.jar.shape)
        assertEquals(JarShape.JAR, d.otherJars.single().shape)
        assertEquals("Club fund", d.otherJars.single().name)
    }
}
