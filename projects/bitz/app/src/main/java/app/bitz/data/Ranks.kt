package app.bitz.data

/**
 * Ranks: points for good money habits, and ten medals to climb (I to X).
 *
 * Points are earned once per thing (a day, a week, a goal, a loan) and kept in
 * [Settings.points] under a key, so the same thing never counts twice and deleting a record later
 * doesn't take points away. Points are a game, not money: they never touch the jar or any total.
 * A medal needs its points and its condition; once reached, it's kept ([Settings.rank]).
 */
object Ranks {
    /** Medal colours: copper (I–III), violet (IV–VI), gold (VII–X). */
    enum class Tier { COPPER, VIOLET, GOLD }

    /** One medal: the points it needs, and a condition on top (null = points only). */
    data class Medal(val numeral: String, val name: String, val tier: Tier, val points: Int, val condition: String?,
                     val met: (Progress) -> Boolean = { true })

    /** What a medal unlocks: coin designs (ids in [app.bitz.ui.CoinArt]) and jar looks. */
    data class Reward(val coins: List<String> = emptyList(), val shapes: List<JarShape> = emptyList())

    /** What the conditions look at. All of it only grows. */
    data class Progress(val points: Int, val bestStreak: Int, val finished: Int)

    val medals = listOf(
        Medal("I", "Copper I", Tier.COPPER, 0, null),
        Medal("II", "Copper II", Tier.COPPER, 100, null),
        Medal("III", "Copper III", Tier.COPPER, 250, "Keep a 3-day streak") { it.bestStreak >= 3 },
        Medal("IV", "Violet I", Tier.VIOLET, 500, "Keep a 7-day streak") { it.bestStreak >= 7 },
        Medal("V", "Violet II", Tier.VIOLET, 900, "Keep a 14-day streak") { it.bestStreak >= 14 },
        Medal("VI", "Violet III", Tier.VIOLET, 1500, "Reach a savings goal or pay off a loan") { it.finished >= 1 },
        Medal("VII", "Gold I", Tier.GOLD, 2400, "Keep a 21-day streak") { it.bestStreak >= 21 },
        Medal("VIII", "Gold II", Tier.GOLD, 3600, "Keep a 30-day streak") { it.bestStreak >= 30 },
        Medal("IX", "Gold III", Tier.GOLD, 5000, "Finish 3 goals or loans") { it.finished >= 3 },
        Medal("X", "Legend", Tier.GOLD, 7000, "Keep a 60-day streak") { it.bestStreak >= 60 },
    )

    /** What each medal unlocks, by index. Medal I starts you with the glass jar and the classic coin. */
    val rewards = listOf(
        Reward(),
        Reward(shapes = listOf(JarShape.BOTTLE)),
        Reward(coins = listOf("star")),
        Reward(coins = listOf("heart"), shapes = listOf(JarShape.MILK)),
        Reward(coins = listOf("moon")),
        Reward(coins = listOf("leaf"), shapes = listOf(JarShape.FLASK)),
        Reward(coins = listOf("sun"), shapes = listOf(JarShape.TALL)),
        Reward(shapes = listOf(JarShape.SQUARE)),
        Reward(coins = listOf("crown")),
        Reward(coins = listOf("bitz"), shapes = listOf(JarShape.PIGGY)),
    )

    /** The medal that unlocks a coin design or a jar look. */
    fun medalForCoin(id: String): Int? = rewards.indexOfFirst { id in it.coins }.takeIf { it >= 0 }
    fun medalForShape(shape: JarShape): Int = if (shape == JarShape.JAR) 0 else rewards.indexOfFirst { shape in it.shapes }.coerceAtLeast(0)

    /** Every coin design you can earn, in the order you earn them. */
    val coinOrder: List<String> = rewards.flatMap { it.coins }

    /** You can use this look: your medal unlocks it, or you were already using it before ranks came in. */
    fun shapeUnlocked(d: AppData, shape: JarShape): Boolean = medalForShape(shape) <= rank(d) || shape.name in d.settings.keptShapes

    /** The next medal that unlocks something, from your medal up, or null when everything is yours. */
    fun nextReward(d: AppData): Int? = ((rank(d) + 1)..medals.lastIndex).firstOrNull { rewards[it].coins.isNotEmpty() || rewards[it].shapes.isNotEmpty() }

    /** How points are earned, for the ranks sheet. Same numbers as [earnable]. */
    val howToEarn = listOf(
        "A streak day" to DAY,
        "Saving to a goal that day" to SAVE_DAY,
        "Paying your loan plan's weekly amount" to PLAN_WEEK,
        "Reaching a savings goal" to GOAL,
        "Paying off a loan" to LOAN,
        "Finishing Get started" to SETUP,
    )

    const val DAY = 10
    const val SAVE_DAY = 5
    const val PLAN_WEEK = 30
    const val GOAL = 100
    const val LOAN = 150
    const val SETUP = 50
    /** Extra points when a streak reaches these lengths. */
    val streakBonus = mapOf(3 to 20, 7 to 50, 14 to 100, 21 to 150, 30 to 200, 60 to 400, 100 to 700)

    /** Goals and loans this small don't earn the big rewards (so they can't be farmed). */
    private const val MIN_FINISH_CENTS = 100_00L

    /** Everything that can be earned right now, by key. Keys already in [Settings.points] are skipped by [apply]. */
    fun earnable(d: AppData, now: Long = today()): Map<String, Int> {
        val out = LinkedHashMap<String, Int>()
        val days = d.settings.checkIns.filter { it <= now }
        days.forEach { out["d:$it"] = DAY }
        // Days with money saved to a goal (net of withdrawals that day), only on streak days.
        val saved = HashMap<Long, Long>()
        d.goals.filter { it.kind == GoalKind.SAVINGS }.forEach { g -> g.history.forEach { saved.merge(it.epochDay, it.amount.cents(), Long::plus) } }
        days.forEach { day -> if ((saved[day] ?: 0) > 0) out["s:$day"] = SAVE_DAY }
        // Weeks the loan plan's amount was paid (looks back a year at most).
        d.payPlan?.let { p ->
            var ws = weekStartOf(maxOf(p.since ?: now, now - 371))
            while (ws <= now) { if (d.planPaidOn(ws) != null) out["w:$ws"] = PLAN_WEEK; ws += 7 }
        }
        d.goals.filter { it.kind == GoalKind.SAVINGS && it.target.cents() >= MIN_FINISH_CENTS && it.saved.cents() >= it.target.cents() }
            .forEach { out["g:${it.id}"] = GOAL }
        d.debts.filter { it.principal.cents() >= MIN_FINISH_CENTS && it.isCleared() }.forEach { out["l:${it.id}"] = LOAN }
        streakBonus.forEach { (len, pts) -> if (d.settings.bestStreak >= len) out["m:$len"] = pts }
        if (d.profile != null && Setup.steps(d).all { it.second }) out["setup"] = SETUP
        return out
    }

    fun points(d: AppData): Int = d.settings.points.values.sum()

    fun progress(d: AppData) = Progress(
        points(d), d.settings.bestStreak,
        d.settings.points.keys.count { it.startsWith("g:") || it.startsWith("l:") },
    )

    /** The highest medal reached now: medals are climbed in order, each needing its points and its condition (0 = Copper I). */
    fun reached(p: Progress): Int = medals.indexOfFirst { p.points < it.points || !it.met(p) }.let { if (it < 0) medals.lastIndex else it - 1 }.coerceAtLeast(0)

    /** Your medal: the best one ever reached. */
    fun rank(d: AppData): Int = maxOf(d.settings.rank, reached(progress(d))).coerceIn(0, medals.lastIndex)

    /** The next medal, or null at Legend. */
    fun next(d: AppData): Medal? = medals.getOrNull(rank(d) + 1)

    /** After every change: adds newly earned points, keeps the best medal, and hands out its rewards. */
    fun apply(d: AppData, now: Long = today()): AppData {
        if (d.profile == null) return d
        val s = d.settings
        val fresh = earnable(d, now).filterKeys { it !in s.points }
        val points = if (fresh.isEmpty()) s.points else s.points + fresh
        val rank = maxOf(s.rank, reached(Progress(points.values.sum(), s.bestStreak, points.keys.count { it.startsWith("g:") || it.startsWith("l:") })))
        val first = s.rankSeen < 0
        val coins = (0..rank).flatMap { rewards[it].coins }.filter { it !in s.unlocked }
        if (fresh.isEmpty() && rank == s.rank && coins.isEmpty() && !first) return d
        // First time ranks are worked out (an update from before ranks): the medal earned from past
        // records counts as already celebrated, and any bottle already in use stays yours.
        val kept = if (first) (s.keptShapes + (listOf(d.jar.shape) + d.otherJars.map { it.shape }).filter { it != JarShape.JAR }.map { it.name }).distinct()
            else s.keptShapes
        return d.copy(settings = s.copy(
            points = points, rank = rank, rankSeen = if (first) rank else s.rankSeen, keptShapes = kept,
            unlocked = s.unlocked + coins, designsOn = (s.designsOn + coins).distinct(),
        ))
    }
}
