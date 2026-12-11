package app.bitz

import app.bitz.data.*
import app.bitz.reminders.morningNote
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class MorningReminderTest {
    private val now = 20_000L
    private val base = AppData(schema = 3, profile = Profile(name = "Justine"), settings = Settings(rankSeen = 0))

    @Test fun aTipEveryDayWithNoRepeatUntilTheListIsDone() {
        val n = MoneyTips.all.size
        assertTrue(n >= 30)
        assertEquals("no duplicate tips", n, MoneyTips.all.toSet().size)
        val run = (now until now + n).map { MoneyTips.forDay(it) }
        assertEquals("every tip once in ${n} days", n, run.toSet().size)
        assertEquals("then the cycle starts again", MoneyTips.forDay(now), MoneyTips.forDay(now + n))
        assertEquals("the same day always gets the same tip", MoneyTips.forDay(now), MoneyTips.forDay(now))
        assertTrue(MoneyTips.all.all { it.length <= 120 })
    }

    @Test fun theMorningNoteGreetsAndSaysTodaysGoal() {
        val note = morningNote(base, now)
        assertEquals("Good morning, Justine", note.title)
        assertEquals("Add, spend or save anything in your jar today and it counts by itself.", note.line)
        assertEquals("Good morning", morningNote(base.copy(profile = Profile(name = " ")), now).title)
    }

    @Test fun aRunningStreakIsNamedWithTheRealSavingGoal() {
        val d = base.copy(settings = base.settings.copy(checkIns = listOf(now - 2, now - 1), streakRule = StreakRule.SAVE, streakSaveDaily = 50.5))
        val note = morningNote(Streaks.apply(d, now), now)
        assertEquals("Keep your 2-day streak: save ₱50.50 more to a goal today and it counts by itself.", note.line)
    }

    @Test fun settingsFromBeforeTheMorningReminderTurnItOn() {
        val old = Json { ignoreUnknownKeys = true }.decodeFromString(Settings.serializer(), """{"streakNudgeOn":false}""")
        assertTrue(old.morningOn)
        assertFalse(old.streakNudgeOn)
    }
}
