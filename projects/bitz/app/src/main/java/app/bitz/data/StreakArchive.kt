package app.bitz.data

/**
 * The streak's flame grows as the streak does: an ember at 0 days, a spark on day 1, then a flame,
 * a blaze, a bonfire, a blue flame at a month, a purple one at two, and a sun at 100 days.
 */
data class FlameStage(val days: Int, val name: String, val level: Int)

object Flames {
    val stages = listOf(
        FlameStage(0, "Ember", 0),
        FlameStage(1, "Spark", 1),
        FlameStage(3, "Flame", 2),
        FlameStage(7, "Blaze", 3),
        FlameStage(14, "Bonfire", 4),
        FlameStage(30, "Blue flame", 5),
        FlameStage(60, "Purple flame", 6),
        FlameStage(100, "Sun flame", 7),
    )

    fun stage(days: Int): FlameStage = stages.last { it.days <= days.coerceAtLeast(0) }
    fun next(days: Int): FlameStage? = stages.firstOrNull { it.days > days }
}

/** One square of the streak archive: what that day holds, all from the records. */
data class ArchiveDay(
    val day: Long,
    val kept: Boolean,
    /** Everyday spending that day, in centavos (no loan payments, savings or reversed entries). */
    val spentCents: Long,
    val entries: Int,
    /** The day's first cart item, for its picture. */
    val cartItem: CartItem?,
    val cartCount: Int,
    /** Skipped without breaking the streak: no allowance, a loan-payment grace day or a pause. */
    val excused: Boolean,
) {
    val empty: Boolean get() = !kept && entries == 0 && cartCount == 0
}

/** Every day from [from] to [to], in one pass over the records. */
fun AppData.streakArchive(from: Long, to: Long): Map<Long, ArchiveDay> {
    if (to < from) return emptyMap()
    val range = from..to
    val kept = Streaks.activeDays(this)
    val reversed = reversedTxnIds()
    val spends = txns.filter { it.epochDay in range && isEveryday(it) && it.id !in reversed && it.reversalOf == null }.groupBy { it.epochDay }
    val carts = cart.filter { it.epochDay in range }.sortedWith(compareBy<CartItem> { it.epochDay }.thenBy { it.minute ?: -1 }).groupBy { it.epochDay }
    return range.associateWith { d ->
        val s = spends[d].orEmpty()
        val c = carts[d].orEmpty()
        ArchiveDay(d, d in kept, s.sumOf { it.amount.cents() }, s.size, c.firstOrNull(), c.size, d !in kept && Streaks.excused(this, d))
    }
}

/** The first day worth showing in the archive: the earliest record, at most [maxMonths] months back. */
fun AppData.archiveStart(now: Long = today(), maxMonths: Long = 12): Long {
    val earliest = listOfNotNull(
        settings.checkIns.minOrNull(), txns.minOfOrNull { it.epochDay }, cart.minOfOrNull { it.epochDay },
    ).minOrNull() ?: now
    val limit = java.time.LocalDate.ofEpochDay(now).minusMonths(maxMonths).withDayOfMonth(1).toEpochDay()
    return maxOf(earliest, limit).coerceAtMost(now)
}

/** One day in the streak screen's week row. */
data class WeekDot(val day: Long, val kept: Boolean, val today: Boolean, val future: Boolean, val excused: Boolean)

/** This week, Monday to Sunday, as the streak screen shows it. */
fun AppData.streakWeek(now: Long = today()): List<WeekDot> {
    val kept = Streaks.activeDays(this)
    val start = weekStartOf(now)
    return (0..6).map { i ->
        val d = start + i
        WeekDot(d, d in kept, d == now, d > now, d <= now && d !in kept && d != now && Streaks.excused(this, d))
    }
}

/** Runs of kept days next to each other in [week], as index ranges: they're drawn as one pill. */
fun keptRuns(week: List<WeekDot>): List<IntRange> {
    val runs = mutableListOf<IntRange>()
    var s = -1
    week.forEachIndexed { i, w ->
        if (w.kept && s < 0) s = i
        if (!w.kept && s >= 0) { runs += s until i; s = -1 }
    }
    if (s >= 0) runs += s until week.size
    return runs
}
