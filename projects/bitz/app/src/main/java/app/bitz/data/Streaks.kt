package app.bitz.data

import kotlin.math.max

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

    /**
     * Streak days. Since 1.13.2 a day is recorded by itself once that day's goal is met ([goalMet]):
     * you updated your jar, or saved the amount you set. Nothing to tap. (Older days, from check-ins
     * and finished to-do lists, stay as they were.)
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

    /** One of your allowance days, or any day if you're paid weekly, monthly… */
    fun allowanceDay(d: AppData, day: Long): Boolean = d.allowanceDays()?.let { java.time.LocalDate.ofEpochDay(day).dayOfWeek.value in it } ?: true

    /**
     * Whether [day] is a streak day. Since 1.18 every day is, weekends included: on a day without
     * allowance, opening Bitz keeps the streak ([openedApp]). Before [Settings.everyDaySince] only
     * allowance days were, so streaks from then stay whole.
     */
    fun counts(d: AppData, day: Long): Boolean = day >= (d.settings.everyDaySince ?: Long.MAX_VALUE) || allowanceDay(d, day)

    /** A day without allowance that counts: opening Bitz is enough to keep the streak. */
    fun openDay(d: AppData, day: Long): Boolean = !allowanceDay(d, day) && counts(d, day)

    /** Opening the app: on a day without allowance, that alone keeps the streak. Unchanged data if there's nothing to record. */
    fun openedApp(d: AppData, now: Long = today()): AppData {
        val s = d.settings
        val since = s.everyDaySince ?: now
        val add = !allowanceDay(d, now) && now !in s.checkIns
        if (!add && since == s.everyDaySince) return d
        return d.copy(settings = s.copy(everyDaySince = since,
            checkIns = if (add) (s.checkIns + now).sorted().takeLast(MAX_DAYS) else s.checkIns))
    }

    /** The day this week's plan payment was complete (plan or direct loan payments, or paid ahead), or null. */
    private fun planPaidOn(d: AppData, weekStart: Long): Long? = d.planPaidOn(weekStart)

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

    /**
     * Days the streak skips without breaking: no allowance that day. Before the daily goal (1.13.2) the
     * weekly loan payment's grace days and paused days also did, so streaks from then stay whole.
     */
    fun excused(d: AppData, day: Long): Boolean = !counts(d, day) || day in d.settings.pausedDays ||
        (day < (d.settings.streakRuleSince ?: Long.MAX_VALUE) && inGrace(d, day))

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

    /** Net centavos saved to savings goals on [day] (withdrawals that day taken off). Set-asides aren't savings. */
    fun savedCentsOn(d: AppData, day: Long): Long =
        d.goals.filter { it.kind == GoalKind.SAVINGS }.sumOf { g -> g.history.filter { it.epochDay == day }.sumOf { it.amount.cents() } }

    /** You updated your jar on [day]: anything added, spent, paid or saved (reversals and reversed entries don't count). */
    fun updatedOn(d: AppData, day: Long): Boolean {
        val reversed = d.reversedTxnIds()
        return d.txns.any { it.epochDay == day && it.reversalOf == null && it.id !in reversed } ||
            d.goals.any { g -> g.history.any { it.epochDay == day && it.amount > 0 } } ||
            d.otherJars.any { j -> val rev = j.reversedIds(); j.entries.any { it.epochDay == day && it.reversalOf == null && it.id !in rev } }
    }

    /** The daily amount to save, or null when the goal is just to update the jar. */
    fun saveTarget(d: AppData, now: Long = today()): Double? = when (d.settings.streakRule) {
        StreakRule.SAVE -> d.settings.streakSaveDaily.takeIf { it > 0 }
        StreakRule.UPDATE -> null
        StreakRule.AUTO -> autoSaveTarget(d, now)
    }

    /**
     * What Bitz sets the goal to: this week's planned amount for your savings goals (from the weekly
     * plan, nothing worked out twice) spread over the days that count, exact to the centavo. Null,
     * so the goal is updating the jar, with no savings goal, no income set up, or a plan already over
     * your income.
     */
    fun autoSaveTarget(d: AppData, now: Long = today()): Double? {
        if (d.savingsGoals().none { it.saved < it.target }) return null
        val plan = d.weeklyPlan(now)
        if (plan.health == Health.NO_INCOME || plan.health == Health.OVER) return null
        val weekly = plan.lines.filter { it.kind == PlanLine.Kind.GOAL }.sumOf { it.weekly.cents() }
        if (weekly <= 0) return null
        val days = d.allowanceDays()?.size ?: 7
        return ((weekly + days - 1) / days).pesos()
    }

    /** [day]'s goal is met: the jar was updated, or (with a saving goal) the daily amount was saved. Whole centavos, no rounding. */
    fun goalMet(d: AppData, day: Long): Boolean {
        // A day without allowance has no saving goal: updating the jar (or just opening Bitz) keeps it.
        if (!allowanceDay(d, day)) return updatedOn(d, day)
        val target = saveTarget(d, day) ?: return updatedOn(d, day)
        return savedCentsOn(d, day) >= target.cents()
    }

    /** The next design to earn, or null when all are unlocked. */

    /**
     * After every change: records today as a streak day once today's goal is met (and takes it back if
     * it no longer is, e.g. a save was reversed) and updates the best streak. Rewards come from ranks ([Ranks]).
     */
    fun apply(d0: AppData, now: Long = today()): AppData {
        var d = d0
        val s0 = d.settings
        var checkIns = s0.checkIns
        val met = goalMet(d, now)
        // On a day without allowance, opening Bitz checked the day in; that stays.
        if (!met && now in checkIns && allowanceDay(d, now)) checkIns = checkIns - now
        else if (met && now !in checkIns) checkIns = (checkIns + now).sorted().takeLast(MAX_DAYS)
        val since = s0.streakRuleSince ?: now
        val everyDay = s0.everyDaySince ?: now
        if (checkIns != s0.checkIns || since != s0.streakRuleSince || everyDay != s0.everyDaySince)
            d = d.copy(settings = s0.copy(checkIns = checkIns, streakRuleSince = since, everyDaySince = everyDay))
        val cur = current(d, now)
        val best = max(d.settings.bestStreak, cur)
        return if (best == d.settings.bestStreak) d else d.copy(settings = d.settings.copy(bestStreak = best))
    }
}
