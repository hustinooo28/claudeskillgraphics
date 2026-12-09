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
    /** Streak days kept (a bit over a year). */
    const val MAX_DAYS = 400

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
     * Streak days: days "Did you do these?" was done. A day is recorded once everything for
     * today is done after you did at least one of them, or when you tap today's ring with nothing
     * left. Just logging spending doesn't count. (Older days were carried over when you upgraded.)
     */
    fun activeDays(d: AppData): Set<Long> = d.settings.checkIns.toSet()

    /** How 1.7 counted streak days; only used once, to carry them over when upgrading. */
    internal fun legacyActiveDays(d: AppData): Set<Long> {
        val s = HashSet<Long>()
        d.txns.forEach { if (it.ref?.startsWith("loan:") == true || it.ref?.startsWith("bill:") == true) s += it.epochDay }
        d.goals.forEach { g -> g.history.forEach { if (it.amount > 0) s += it.epochDay } }
        s += d.settings.checkIns
        return s
    }

    /** Whether [day] is a streak day: one of your allowance days, or any day if you're paid weekly, monthly… */
    fun counts(d: AppData, day: Long): Boolean = d.allowanceDays()?.let { java.time.LocalDate.ofEpochDay(day).dayOfWeek.value in it } ?: true

    /** The day this week's plan payment was complete, or null if it wasn't. */
    private fun planPaidOn(d: AppData, weekStart: Long): Long? {
        val due = d.payPlan?.weekly?.cents() ?: return null
        var cum = 0L
        for (r in d.activeRepayments().filter { it.kind == RepaymentKind.PLAN && it.weekStart == weekStart }.sortedBy { it.at }) {
            cum += r.cents
            if (cum >= due) return r.epochDay
        }
        return null
    }

    /**
     * The weekly loan payment wasn't made yet on [day], which was its pay day or one of the
     * [GRACE_DAYS] after it. Those days don't break the streak (or add to it); after them, it resets.
     */
    fun inGrace(d: AppData, day: Long): Boolean {
        val p = d.payPlan ?: return false
        if (d.debts.isEmpty()) return false
        val since = p.since ?: Long.MIN_VALUE
        for (ws in listOf(weekStartOf(day), weekStartOf(day) - 7)) {
            if (ws < weekStartOf(since)) continue
            val pd = p.payDayIn(ws)
            if (day in pd..pd + GRACE_DAYS) {
                val paidOn = planPaidOn(d, ws)
                if (paidOn == null || paidOn > day) return true
            }
        }
        return false
    }

    /** Days the streak skips without breaking: no allowance that day, the weekly payment's grace days, or paused for lack of money. */
    fun excused(d: AppData, day: Long): Boolean = !counts(d, day) || day in d.settings.pausedDays || inGrace(d, day)

    /** Days in a row. Excused days ([excused]) neither add to the streak nor break it. */
    fun current(d: AppData, now: Long = today()): Int {
        val days = activeDays(d)
        val first = days.minOrNull() ?: return 0
        var day = if (now in days) now else now - 1
        var n = 0
        while (day >= first) {
            if (day in days) n++ else if (!excused(d, day)) break
            day--
        }
        return n
    }

    fun doneToday(d: AppData, now: Long = today()) = now in activeDays(d)

    /** Today is a day off (no allowance): the streak rests. */
    fun restDay(d: AppData, now: Long = today()) = !counts(d, now) && now !in activeDays(d)

    /** Today's ring can only be tapped once "Did you do these?" is clear. */
    fun canCheckIn(d: AppData, now: Long = today()) = now !in activeDays(d) && d.checkOffs(now).none { it.isForToday(now) }

    /** Today's weekly loan payment can't be made: not enough in the jar. The streak pauses instead of breaking. */
    fun paused(d: AppData, now: Long = today()): Boolean = d.planWeek(now)?.let { it.isDue(now) && it.jarShort } ?: false

    /** Today is the plan's pay day (or in its grace days) and this week's payment is still to do. */
    fun payPending(d: AppData, now: Long = today()): Boolean = d.planWeek(now)?.isDue(now) ?: false

    /** Something "Did you do these?" asked about was done today (and not reversed). */
    private fun actedToday(d: AppData, now: Long): Boolean {
        val reversed = d.reversedTxnIds()
        return d.txns.any { t -> t.epochDay == now && t.id !in reversed && t.reversalOf == null &&
            (t.ref?.startsWith("repay:") == true || t.ref?.startsWith("bill:") == true || t.ref?.startsWith("loan:") == true) } ||
            d.goals.any { g -> g.history.any { it.epochDay == now && it.amount > 0 } }
    }

    /** The next design to earn, or null when all are unlocked. */
    fun next(d: AppData): CoinReward? = rewards.firstOrNull { it.id !in d.settings.unlocked }

    /**
     * After every change: records today as a streak day once everything for today is done (and
     * takes it back if something for today is open again, e.g. a payment was reversed); records a
     * pause when the weekly payment can't be made; updates best streak and unlocks. Newly earned
     * designs go straight into the jar and wait to be celebrated.
     */
    fun apply(d0: AppData, now: Long = today()): AppData {
        var d = d0
        val pending = d.checkOffs(now).any { it.isForToday(now) }
        val s0 = d.settings
        var checkIns = s0.checkIns
        if (pending && now in checkIns) checkIns = checkIns - now
        else if (!pending && now !in checkIns && actedToday(d, now)) checkIns = (checkIns + now).sorted().takeLast(MAX_DAYS)
        val pausedDays = if (paused(d, now) && now !in s0.pausedDays) (s0.pausedDays + now).sorted().takeLast(MAX_DAYS) else s0.pausedDays
        if (checkIns != s0.checkIns || pausedDays != s0.pausedDays) d = d.copy(settings = s0.copy(checkIns = checkIns, pausedDays = pausedDays))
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
