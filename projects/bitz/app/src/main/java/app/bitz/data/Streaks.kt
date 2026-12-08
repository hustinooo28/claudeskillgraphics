package app.bitz.data

import kotlin.math.max

/** A coin design you earn by keeping a streak going. */
data class CoinReward(val id: String, val days: Int, val blurb: String)

/**
 * Day streak: days in a row with something in Bitz (adding funds, taking some out, saving to a
 * goal, or a "nothing spent today" check-in). Today counts once you do something; until then the
 * streak from yesterday is still alive.
 */
object Streaks {
    val rewards = listOf(
        CoinReward("star", 3, "3 days in a row"),
        CoinReward("heart", 7, "A full week"),
        CoinReward("moon", 14, "Two weeks strong"),
        CoinReward("leaf", 21, "Three weeks: it's a habit now"),
        CoinReward("sun", 30, "A whole month"),
        CoinReward("crown", 60, "Two months"),
        CoinReward("bitz", 100, "100 days. Legend."),
    )

    fun activeDays(d: AppData): Set<Long> {
        val s = HashSet<Long>()
        d.txns.forEach { s += it.epochDay }
        d.goals.forEach { g -> g.history.forEach { s += it.epochDay } }
        s += d.settings.checkIns
        return s
    }

    fun current(d: AppData, now: Long = today()): Int {
        val days = activeDays(d)
        var day = if (now in days) now else now - 1
        var n = 0
        while (day in days) { n++; day-- }
        return n
    }

    fun doneToday(d: AppData, now: Long = today()) = now in activeDays(d)

    /** The next design to earn, or null when all are unlocked. */
    fun next(d: AppData): CoinReward? = rewards.firstOrNull { it.id !in d.settings.unlocked }

    /** Updates best streak and unlocks; newly earned designs go straight into the jar and wait to be celebrated. */
    fun apply(d: AppData, now: Long = today()): AppData {
        val cur = current(d, now)
        val best = max(d.settings.bestStreak, cur)
        val earned = rewards.filter { it.days <= best && it.id !in d.settings.unlocked }.map { it.id }
        if (best == d.settings.bestStreak && earned.isEmpty()) return d
        return d.copy(settings = d.settings.copy(
            bestStreak = best,
            unlocked = d.settings.unlocked + earned,
            designsOn = d.settings.designsOn + earned,
            freshUnlocks = d.settings.freshUnlocks + earned,
        ))
    }
}
