package app.bitz

import app.bitz.data.*
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class RanksTest {
    private val now = 20_000L
    private val base = AppData(schema = 3, profile = Profile(name = "Justine"), settings = Settings(rankSeen = 0))

    private fun streak(n: Int, d: AppData = base) = d.copy(settings = d.settings.copy(checkIns = (0 until n).map { now - it }, bestStreak = n))

    @Test fun tenMedalsClimbInOrder() {
        assertEquals(10, Ranks.medals.size)
        assertEquals(listOf("I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X"), Ranks.medals.map { it.numeral })
        assertTrue(Ranks.medals.zipWithNext().all { (a, b) -> a.points < b.points })
        assertEquals(10, Ranks.rewards.size)
        assertTrue("every medal after the first unlocks something", Ranks.rewards.drop(1).all { it.coins.isNotEmpty() || it.shapes.isNotEmpty() })
        assertTrue("Legend unlocks the Bitz coin", "bitz" in Ranks.rewards.last().coins)
    }

    @Test fun streakDaysEarnPointsOnceEach() {
        val a = Ranks.apply(streak(3), now)
        // 3 days × 10, plus the 3-day bonus.
        assertEquals(3 * Ranks.DAY + 20, Ranks.points(a))
        assertEquals(Ranks.points(a), Ranks.points(Ranks.apply(a, now)))
    }

    @Test fun pointsStayWhenRecordsAreDeleted() {
        val goal = Goal(id = "g", name = "Shoes", target = 500.0, saved = 500.0, history = listOf(Deposit(epochDay = now, amount = 500.0)))
        val a = Ranks.apply(streak(1, base.copy(goals = listOf(goal))), now)
        assertTrue("g:g" in a.settings.points)
        assertEquals(Ranks.DAY + Ranks.SAVE_DAY + Ranks.GOAL, Ranks.points(a))
        val deleted = Ranks.apply(a.copy(goals = emptyList()), now)
        assertEquals(Ranks.points(a), Ranks.points(deleted))
    }

    @Test fun tinyGoalsDontEarnTheBigReward() {
        val tiny = Goal(id = "t", name = "Gum", target = 20.0, saved = 20.0)
        assertFalse("g:t" in Ranks.apply(base.copy(goals = listOf(tiny)), now).settings.points)
    }

    @Test fun aMedalNeedsItsConditionAsWellAsPoints() {
        // Plenty of points but only a 2-day best streak: stuck below Copper III (needs a 3-day streak).
        val rich = base.copy(settings = base.settings.copy(bestStreak = 2, points = mapOf("x" to 5000)))
        assertEquals(1, Ranks.rank(Ranks.apply(rich, now)))
        assertEquals(4, Ranks.rank(Ranks.apply(rich.copy(settings = rich.settings.copy(bestStreak = 14)), now)))
    }

    @Test fun medalsAndTheirCoinsAreKept() {
        val a = Ranks.apply(base.copy(settings = base.settings.copy(bestStreak = 7, points = mapOf("x" to 600))), now)
        assertEquals(3, a.settings.rank)
        assertTrue(listOf("star", "heart").all { it in a.settings.unlocked && it in a.settings.designsOn })
        assertTrue(Ranks.shapeUnlocked(a, JarShape.MILK))
        assertFalse(Ranks.shapeUnlocked(a, JarShape.SQUARE))
        // Points can't go down, and even if they did the medal stays.
        val later = Ranks.apply(a.copy(settings = a.settings.copy(points = emptyMap())), now)
        assertEquals(3, Ranks.rank(later))
    }

    @Test fun updatingKeepsBottlesAlreadyInUseAndDoesntCelebrateThePast() {
        val old = AppData(schema = 3, profile = Profile(name = "J"), jar = Jar(shape = JarShape.FLASK),
            settings = Settings(bestStreak = 4, checkIns = listOf(now, now - 1, now - 2, now - 3)))
        val a = Ranks.apply(old, now)
        assertTrue(Ranks.shapeUnlocked(a, JarShape.FLASK))
        assertEquals(a.settings.rank, a.settings.rankSeen)
        assertTrue(a.settings.freshUnlocks.isEmpty())
    }

    @Test fun newMedalWaitsToBeCelebrated() {
        val a = Ranks.apply(base.copy(settings = base.settings.copy(bestStreak = 3, points = mapOf("x" to 300))), now)
        assertEquals(2, a.settings.rank)
        assertEquals(0, a.settings.rankSeen)
    }

    @Test fun oldFilesLoadWithNoPoints() {
        val s = Json { ignoreUnknownKeys = true }.decodeFromString(Settings.serializer(), "{}")
        assertTrue(s.points.isEmpty()); assertEquals(0, s.rank); assertEquals(-1, s.rankSeen)
    }

    /** The points chip names the real daily goal: with a saving goal, adding funds alone isn't it. */
    @Test fun todaysPointsSayWhatTheGoalIs() {
        val g = Goal(id = "g", name = "Phone", target = 3000.0)
        fun day(vararg saved: Double, rule: StreakRule = StreakRule.SAVE): AppData {
            val d = base.copy(
                goals = listOf(g.copy(saved = saved.sum(), history = saved.map { Deposit(now, it) })),
                txns = listOf(Txn(epochDay = now, amount = 500.0, type = TxnType.IN, category = "Allowance")),
                settings = base.settings.copy(streakRule = rule, streakSaveDaily = 50.5),
            )
            return Ranks.apply(Streaks.apply(d, now), now)
        }
        // Funds added, nothing saved: the chip asks for the saving, to the centavo.
        assertEquals("Save ₱50.50 to a goal today for +10 points", app.bitz.ui.todayPointsText(day(), now))
        assertEquals("Save ₱30.50 more to a goal for +10 points", app.bitz.ui.todayPointsText(day(20.0), now))
        assertEquals("Today counts · +15 points", app.bitz.ui.todayPointsText(day(20.0, 30.5), now))
        // With the goal set to updating the jar, adding funds is enough.
        assertEquals("Today counts · +10 points", app.bitz.ui.todayPointsText(day(rule = StreakRule.UPDATE), now))
    }
}
