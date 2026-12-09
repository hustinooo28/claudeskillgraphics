package app.bitz.data

import kotlin.math.max

/** A coin design you earn by keeping a streak going. */
data class CoinReward(val id: String, val days: Int, val blurb: String)

/**
 * Day streak: days in a row with something in Bitz (adding funds, taking some out, saving to a
 * goal, or a "nothing spent today" check-in). Today counts once you do something; until then the
 * streak from yesterday is still alive.
 */
/**
 * What a streak looks like as it grows: from one coin to cash. Day 1 is a single coin, a week is a
 * ₱20 bill, a month a ₱500 bill, 100 days a bundle of cash. Bills use the colours of the peso notes.
 */
data class MoneyStage(val days: Int, val name: String, val kind: Kind, val bill: Int = 0, val color: Long = 0) {
    enum class Kind { COIN, COINS, STACK, BILL, BUNDLE }
}

object Streaks {
    val stages = listOf(
        MoneyStage(1, "One coin", MoneyStage.Kind.COIN),
        MoneyStage(3, "A few coins", MoneyStage.Kind.COINS),
        MoneyStage(5, "A coin stack", MoneyStage.Kind.STACK),
        MoneyStage(7, "A 20 bill", MoneyStage.Kind.BILL, 20, 0xFFF0892A),
        MoneyStage(14, "A 50 bill", MoneyStage.Kind.BILL, 50, 0xFFD9474B),
        MoneyStage(21, "A 100 bill", MoneyStage.Kind.BILL, 100, 0xFF8C62C9),
        MoneyStage(30, "A 500 bill", MoneyStage.Kind.BILL, 500, 0xFFE2B634),
        MoneyStage(60, "A 1,000 bill", MoneyStage.Kind.BILL, 1000, 0xFF3D7BC8),
        MoneyStage(100, "A cash bundle", MoneyStage.Kind.BUNDLE, 1000, 0xFF3D7BC8),
    )

    /** The stage a [days]-long streak has reached, or null at 0 days. */
    fun stage(days: Int): MoneyStage? = stages.lastOrNull { it.days <= days }
    /** The next stage to grow into, or null after the bundle. */
    fun nextStage(days: Int): MoneyStage? = stages.firstOrNull { it.days > days }

    val rewards = listOf(
        CoinReward("star", 3, "3 days in a row"),
        CoinReward("heart", 7, "A full week"),
        CoinReward("moon", 14, "Two weeks strong"),
        CoinReward("leaf", 21, "Three weeks: it's a habit now"),
        CoinReward("sun", 30, "A whole month"),
        CoinReward("crown", 60, "Two months"),
        CoinReward("bitz", 100, "100 days. Legend."),
    )

    /**
     * Days you did "Did you do these?": paid a loan or bill, saved to a goal, or (on a day with nothing
     * left to do) tapped today's ring. Just logging spending doesn't count.
     */
    fun activeDays(d: AppData): Set<Long> {
        val s = HashSet<Long>()
        d.txns.forEach { if (it.ref?.startsWith("loan:") == true || it.ref?.startsWith("bill:") == true) s += it.epochDay }
        d.goals.forEach { g -> g.history.forEach { if (it.amount > 0) s += it.epochDay } }
        s += d.settings.checkIns
        return s
    }

    /** Whether [day] is a streak day: one of your allowance days, or any day if you're paid weekly, monthly… */
    fun counts(d: AppData, day: Long): Boolean = d.allowanceDays()?.let { java.time.LocalDate.ofEpochDay(day).dayOfWeek.value in it } ?: true

    /** Days in a row. Days without allowance are skipped: they neither add to the streak nor break it. */
    fun current(d: AppData, now: Long = today()): Int {
        val days = activeDays(d)
        val first = days.minOrNull() ?: return 0
        var day = if (now in days) now else now - 1
        var n = 0
        while (day >= first) {
            if (day in days) n++ else if (counts(d, day)) break
            day--
        }
        return n
    }

    fun doneToday(d: AppData, now: Long = today()) = now in activeDays(d)

    /** Today is a day off (no allowance): the streak rests. */
    fun restDay(d: AppData, now: Long = today()) = !counts(d, now) && now !in activeDays(d)

    /** Today's ring can only be tapped once "Did you do these?" is clear. */
    fun canCheckIn(d: AppData, now: Long = today()) = now !in activeDays(d) && d.checkOffs(now).none { it.isForToday(now) }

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
