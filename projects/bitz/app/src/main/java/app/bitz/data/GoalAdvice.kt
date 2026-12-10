package app.bitz.data

import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/** One way to save for a goal: this much a week, done by then. */
data class SavePace(val name: String, val weekly: Double, val doneDay: Long, val blurb: String, val pick: Boolean = false)

enum class GoalFit { FITS, TIGHT, TOO_MUCH, NO_INCOME }

/**
 * Bitzy's view of a goal before you commit to it.
 *
 * [free] is what's really left each week for this goal: income minus living costs, bills,
 * loan payments, your other goals and a small cushion. The paces split that, and [afterLoans]
 * shows how much sooner you'd finish if the money now going to loans moves here once they're paid.
 */
data class GoalAdvice(
    val room: Room?,
    val loans: Double,
    val otherGoals: Double,
    val free: Double,
    val paces: List<SavePace>,
    /** The pace a chosen date needs, and whether it fits. */
    val wanted: SavePace?,
    val fit: GoalFit,
    val loansDone: Long?,
    /** With the recommended pace now and the loan money added after [loansDone]. */
    val afterLoans: Long?,
    val text: String,
)

/** Rounds down to a friendly amount (₱10s, ₱50s, ₱100s). */
private fun niceDown(v: Double): Double = when {
    v <= 0 -> 0.0
    v < 500 -> floor(v / 10) * 10
    v < 5000 -> floor(v / 50) * 50
    else -> floor(v / 100) * 100
}

private fun doneBy(left: Double, weekly: Double, now: Long): Long = now + 7L * max(1.0, ceil(left / weekly)).toLong()

/** Weeks to save [left] at [a] a week, rising to [a] + [extra] from week [switchWeek]. */
private fun twoPhaseWeeks(left: Double, a: Double, extra: Double, switchWeek: Int): Int {
    if (a <= 0 && extra <= 0) return Int.MAX_VALUE
    val firstPart = a * switchWeek
    if (left <= firstPart) return ceil(left / a).toInt()
    return switchWeek + ceil((left - firstPart) / (a + extra)).toInt()
}

fun AppData.goalAdvice(target: Double, saved: Double, deadline: Long?, name: String = "", exceptGoal: String? = null, now: Long = today()): GoalAdvice {
    val left = max(0.0, target - saved)
    val m = { v: Double -> money(v, "₱", false) }
    val room = loanRoom(now)

    // Loans: your repayment plan if you made one, otherwise the least that keeps every due date.
    val dues = openDues()
    val sim = activePaySim(now)
    val loans = sim?.weekly ?: if (dues.isEmpty()) 0.0 else minimumWeekly(dues, now)
    val loansDone = sim?.doneDay ?: dues.maxOfOrNull { it.day }
    val others = weeklyPlan(now).lines.filter { it.kind == PlanLine.Kind.GOAL && it.refId != exceptGoal }.sumOf { it.weekly }

    // The most expensive loan, if it costs a lot: saving at ~0–4 % while borrowing at 30 %+ loses money.
    val priciest = debts.filter { !it.isCleared() }.maxByOrNull { it.approxApr() }?.takeIf { it.approxApr() >= 24.0 }
    val emergency = name.contains("emergency", true) || name.contains("ipon", true)

    if (room == null) {
        // No income on file: offer plain timeframes and ask for the missing piece.
        val paces = listOf(3, 6, 12).map { mo ->
            val wk = max(1.0, ceil((addMonths(now, mo) - now) / 7.0))
            SavePace(if (mo == 12) "1 year" else "$mo months", (left / wk).upToCentavo(), addMonths(now, mo), "")
        }
        return GoalAdvice(null, loans, others, 0.0, paces, deadline?.let { d ->
            SavePace("Your date", (left / max(1.0, ceil((d - now) / 7.0))).upToCentavo(), d, "")
        }, GoalFit.NO_INCOME, loansDone, null,
            "Add what you earn (Settings → You) and Bitzy can tell you what fits around your loans and bills.")
    }

    val free = max(0.0, room.cap - loans - others)
    val gentlePick = priciest != null && !emergency
    val paces = if (free < 1 || left <= 0) emptyList() else listOf(
        Triple("Easy", 0.35, "Barely noticeable"),
        Triple("Steady", 0.65, "Room left for surprises"),
        Triple("Fastest that fits", 1.0, "Everything that's free"),
    ).map { (n, share, blurb) ->
        val w = min(left, max(10.0, niceDown(free * share)))
        SavePace(n, w, doneBy(left, w, now), blurb, pick = if (gentlePick) n == "Easy" else n == "Steady")
    }.distinctBy { it.weekly }

    val wanted = deadline?.let { d ->
        val w = (left / max(1.0, ceil((d - now) / 7.0))).upToCentavo()
        SavePace("Your date", w, d, "")
    }
    val steady = paces.firstOrNull { it.pick } ?: paces.firstOrNull()
    val fit = when {
        wanted == null -> if (free >= 1) GoalFit.FITS else GoalFit.TOO_MUCH
        wanted.weekly <= (steady?.weekly ?: 0.0) + 0.5 -> GoalFit.FITS
        wanted.weekly <= free + 0.5 -> GoalFit.TIGHT
        else -> GoalFit.TOO_MUCH
    }

    // After the loans are paid, their weekly money can come here.
    val afterLoans = if (loans > 0 && loansDone != null && steady != null && loansDone > now) {
        val sw = max(1, ceil((loansDone - now) / 7.0).toInt())
        val wk = twoPhaseWeeks(left, steady.weekly, loans, sw)
        (now + 7L * wk).takeIf { wk != Int.MAX_VALUE && it < steady.doneDay - 13 }
    } else null

    val text = buildString {
        val week = "Of about ${m(room.income)} a week, ${m(room.living)} is for daily needs and ${m(room.bills)} for bills"
        append(week)
        if (loans > 0) append(", ${m(loans)} goes to loans")
        if (others > 0) append(", ${m(others)} to your other goals")
        append(". ")
        if (free < 1) {
            append("Nothing is left for a new goal right now")
            if (loansDone != null && loans > 0) append(" — once your loans are paid (${loansDone.pretty()}), ${m(loans)} a week frees up")
            append(". You can still start small, or set the goal for later.")
            return@buildString
        }
        append("That leaves about ${m(free)} a week. ")
        when (fit) {
            GoalFit.FITS -> if (wanted != null) append("Your date needs ${m(wanted.weekly)} a week. That fits comfortably. ")
            GoalFit.TIGHT -> append("Your date needs ${m(wanted!!.weekly)} a week. It fits, but it's tight. A later date gives you room to breathe. ")
            GoalFit.TOO_MUCH -> append("Your date needs ${m(wanted!!.weekly)} a week, more than you have free. Pick a pace below, or a later date. ")
            GoalFit.NO_INCOME -> {}
        }
        if (priciest != null) {
            if (emergency) append("Even with loans, a small emergency fund is worth it: it keeps one surprise from becoming new debt. ")
            else append("${priciest.name} costs about ${"%.0f".format(priciest.approxApr())}% a year — more than savings earn — so Bitzy suggests going easy here until it's paid. ")
        }
        if (afterLoans != null && steady != null)
            append("When your loans are done (${loansDone!!.pretty()}), move that ${m(loans)} here too and you'd finish by ${afterLoans.pretty()} instead of ${steady.doneDay.pretty()}.")
    }.trim()

    return GoalAdvice(room, loans, others, free, paces, wanted, fit, loansDone, afterLoans, text)
}
