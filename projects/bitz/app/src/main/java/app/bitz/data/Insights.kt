package app.bitz.data

import java.time.DayOfWeek
import java.time.LocalDate
import kotlin.math.ceil
import kotlin.math.max

/** What tapping an insight does. */
sealed interface Do {
    data class Pay(val item: DueItem) : Do
    data object RepaymentPlan : Do
    data class StartGoal(val name: String, val target: Double, val blurb: String) : Do
    data class AddToGoal(val goalId: String, val amount: Double) : Do
    data object AddIncome : Do
    data object AddFunds : Do
    data object SeeSpending : Do
    data object SeeBudgets : Do
    data object SeeAnalysis : Do
    data class AddBill(val name: String, val amount: Double, val category: String, val due: Long, val everyDays: Int = 30) : Do
}

enum class Tone { URGENT, WARN, TIP, GOOD }

/** One thing Bitzy noticed, with the one action that helps. */
data class Insight(val id: String, val priority: Int, val tone: Tone, val title: String, val body: String, val cta: String?, val action: Do?)

private fun nice(v: Double): Double = when {
    v <= 0 -> 0.0
    v < 500 -> ceil(v / 10) * 10
    v < 5000 -> ceil(v / 50) * 50
    else -> ceil(v / 500) * 500
}

/** Money spent this week (Monday to [now]), not counting savings or loan payments. */
fun AppData.spentThisWeek(now: Long = today()): Double {
    val monday = LocalDate.ofEpochDay(now).with(DayOfWeek.MONDAY).toEpochDay()
    return txns.filter { it.type == TxnType.OUT && it.epochDay in monday..now && it.category !in notSpending }.sumOf { it.amount }
}

/**
 * Bitzy's check-up: looks at dues, the jar, this week's spending, loans, goals and budgets,
 * and returns what matters most first. Each insight says what's going on in plain words and
 * offers one action. Nothing is sent anywhere; it's all worked out on the phone.
 */
fun AppData.insights(now: Long = today()): List<Insight> {
    val out = ArrayList<Insight>()
    val m = { v: Double -> money(v, settings.currency, false) }
    val plan = weeklyPlan(now)
    val room = loanRoom(now)
    val openLoans = debts.filter { !it.isCleared() }

    // 1. Late payments.
    upcoming(0).filter { it.epochDay < now }.take(2).forEach { d ->
        out += Insight("late-${d.refId}-${d.installmentIndex}", 100, Tone.URGENT, "${d.title} is late",
            "${m(d.amount)} was due ${d.epochDay.pretty()}. Paying soon avoids late fees and keeps your record clean.", "Pay now", Do.Pay(d))
    }

    // 2. The jar can't cover this week's dues.
    val week = upcoming(7)
    val dueWeek = week.sumOf { it.amount }
    if (dueWeek > 0 && jar.balance + 0.005 < dueWeek) {
        out += Insight("short", 90, Tone.URGENT, "Your jar is ${m(dueWeek - jar.balance)} short",
            "${week.size} payment${if (week.size == 1) "" else "s"} due in the next 7 days add up to ${m(dueWeek)}, and your jar has ${m(jar.balance)}. " +
                "Add money you have outside the jar, or hold off on extras until they're paid.", "Add funds", Do.AddFunds)
    }

    // 3. No income: nothing can be planned.
    if (plan.health == Health.NO_INCOME) {
        out += Insight("income", 95, Tone.WARN, "Add what you earn",
            "Allowance, salary, sales… With it, Bitzy can tell you what's safe to spend and save each week.", "Add income", Do.AddIncome)
    }

    // 4. The repayment plan would miss a due date.
    val sim = activePaySim(now)
    if (sim != null && sim.lateCount > 0) {
        out += Insight("plan-short", 85, Tone.URGENT, "Your repayment plan would miss a due date",
            "At ${m(sim.weekly)} a week, ${sim.lateCount} payment${if (sim.lateCount == 1) "" else "s"} would be late. Raise it a little to stay on time.",
            "Fix my plan", Do.RepaymentPlan)
    }

    // 5. This week's spending pace.
    if (plan.health != Health.NO_INCOME && plan.free > 0) {
        val spent = spentThisWeek(now)
        val dayOfWeek = LocalDate.ofEpochDay(now).dayOfWeek.value // 1 = Monday
        val daysLeft = 8 - dayOfWeek
        when {
            spent > plan.free + 0.5 -> out += Insight("week-over", 80, Tone.WARN, "This week's spending money is used up",
                "You've spent ${m(spent)} of the ${m(plan.free)} free this week. Sticking to needs until Monday keeps your goals and payments on track.",
                "See spending", Do.SeeSpending)
            dayOfWeek >= 3 && spent / dayOfWeek * 7 > plan.free * 1.15 -> {
                val perDay = (plan.free - spent) / daysLeft
                out += Insight("week-fast", 75, Tone.WARN, "Spending is running fast",
                    "${m(spent)} spent so far, ${m(plan.free)} free for the week. About ${m(perDay)} a day for the next $daysLeft day${if (daysLeft == 1) "" else "s"} keeps you on plan.",
                    "See spending", Do.SeeSpending)
            }
            dayOfWeek >= 5 && plan.free - spent > max(100.0, plan.free * 0.25) -> {
                val goal = goals.filter { it.saved < it.target }.minByOrNull { it.deadlineEpochDay ?: Long.MAX_VALUE }
                if (goal != null) {
                    val move = nice((plan.free - spent) * 0.5).coerceAtMost(goal.target - goal.saved)
                    out += Insight("leftover", 40, Tone.TIP, "${m(plan.free - spent)} is still free this week",
                        "Nice pace. Move ${m(move)} to ${goal.name} now, before it quietly gets spent.", "Save ${m(move)}", Do.AddToGoal(goal.id, move))
                }
            }
        }
    }

    // 6. Loans without a repayment plan.
    if (openLoans.isNotEmpty() && payPlan == null) {
        val priciest = openLoans.maxByOrNull { it.approxApr() }?.takeIf { it.approxApr() >= 24.0 }
        out += Insight("no-plan", 70, Tone.TIP, "Make a repayment plan",
            "${openLoans.size} loan${if (openLoans.size == 1) "" else "s"}, ${m(openLoans.sumOf { it.remaining() })} left. One weekly amount keeps every due date and shows your debt-free date." +
                (priciest?.let { " ${it.name} costs about ${"%.0f".format(it.approxApr())}% a year, so the plan pays it first." } ?: ""),
            "Make my plan", Do.RepaymentPlan)
    }

    // 7. No emergency fund yet: the cushion that stops the next surprise from becoming a loan.
    val hasEmergency = goals.any { it.name.contains("emergency", true) || it.label.equals("Emergency", true) }
    if (!hasEmergency && room != null) {
        val starter = nice(room.living * 4.33)
        out += Insight("emergency", 60, Tone.TIP, "Start a small emergency fund",
            "Aim for one month of daily needs first, about ${m(starter)}. It's what keeps a sick day or a broken phone from turning into new utang." +
                if (openLoans.isNotEmpty()) " Bitzy sizes it around your loan payments." else "",
            "Start it", Do.StartGoal("Emergency fund", starter, "One month of daily needs, to start"))
    }

    // 8. Goals falling behind.
    goals.filter { it.pace().pace == Pace.BEHIND }.sortedBy { it.deadlineEpochDay }.take(1).forEach { g ->
        val gap = nice(g.pace().gap)
        out += Insight("behind-${g.id}", 55, Tone.WARN, "${g.name} is falling behind",
            "You're ${m(gap)} behind to reach it by ${g.deadlineEpochDay!!.pretty()}. Add a little extra, or give it a later date.",
            "Add ${m(gap.coerceAtMost(max(0.0, jar.balance)).takeIf { it > 0 } ?: gap)}", Do.AddToGoal(g.id, gap))
    }

    // 9. Budgets: warn at 80 %, before it's gone, not after.
    budgets.map { budgetStatus(it, now) }.filter { it.used >= 0.8 }.sortedByDescending { it.used }.take(2).forEach { b ->
        val c = b.budget.category
        val per = when (b.budget.period) { BudgetPeriod.DAY -> "today"; BudgetPeriod.WEEK -> "this week"; BudgetPeriod.MONTH -> "this month" }
        out += if (b.used >= 1.0) Insight("budget-${b.budget.id}", 65, Tone.WARN, "Over your $c budget",
            "${m(b.spent)} of ${m(b.limit)} $per. Try a few days with no ${c.lowercase()} spending to even it out.", "See budgets", Do.SeeBudgets)
        else Insight("budget-${b.budget.id}", 58, Tone.WARN, "You've used ${(b.used * 100).toInt()}% of your $c budget",
            "${m(b.left)} left $per" + (if (b.daysLeft > 1) ", about ${m(b.perDayLeft)} a day for the next ${b.daysLeft} days." else "."), "See budgets", Do.SeeBudgets)
    }

    // 11. Forecast: will the jar last until the next income?
    forecast(now)?.let { f ->
        val until = f.untilWhat?.let { "$it (${f.until.pretty()})" } ?: f.until.pretty()
        when {
            f.runsShort -> out += Insight("forecast-short", 88, Tone.URGENT, "You may run short before ${f.untilWhat ?: f.until.pretty()}",
                "At your usual ${m(f.dailySpend)} a day" + (if (f.dues > 0) ", with ${m(f.dues)} due" else "") +
                    ", your jar could hit zero around ${f.lowestDay.pretty()}. Cutting to ${m(max(0.0, (f.start - f.dues) / max(1, (f.until - now).toInt())))} a day gets you to $until.",
                "See forecast", Do.SeeAnalysis)
            f.end < max(300.0, f.start * 0.15) -> out += Insight("forecast-low", 68, Tone.WARN, "Money will be tight before ${f.untilWhat ?: f.until.pretty()}",
                "At your current spending rate, your jar may be down to ${m(f.end)} by $until.", "See forecast", Do.SeeAnalysis)
        }
    }

    // 12. Payments coming up (when the jar covers them; if it doesn't, rule 2 already warned).
    if (dueWeek > 0 && jar.balance + 0.005 >= dueWeek) {
        out += Insight("upcoming", 35, Tone.TIP, "${m(dueWeek)} in payments this week",
            week.take(3).joinToString(", ") { "${it.title} ${it.epochDay.relative()}" } + ". Your jar covers it, so keep that much in.", null, null)
    }

    // 13. This week vs last week.
    compareWeeks(now).let { c ->
        val ch = c.change
        if (ch != null && ch >= 0.25 && c.current - c.previous >= 300) {
            val top = c.byCategory.firstOrNull { it.diff > 0 }
            out += Insight("vs-week", 62, Tone.WARN, "Spending is ${(ch * 100).toInt()}% higher than last week",
                "${m(c.current)} so far, vs ${m(c.previous)} by this day last week." + (top?.let { " Most of the jump is ${it.category} (+${m(it.diff)})." } ?: ""),
                "See why", Do.SeeAnalysis)
        }
    }

    // 14. A one-off that's far above usual.
    unusualSpending(now).firstOrNull()?.let { u ->
        out += Insight("unusual-${u.txn.id}", 30, Tone.TIP, "${m(u.txn.amount)} on ${u.txn.category} stood out",
            "${u.txn.note.ifBlank { u.txn.category }} on ${u.txn.epochDay.pretty()} was about ${u.times.toInt()}× your usual ${u.txn.category.lowercase()} spend (${m(u.typical)}). " +
                "Fine if it was planned. If not, it's worth a look.", "See analysis", Do.SeeAnalysis)
    }

    // 15. Something that repeats but isn't planned for.
    repeatingExpenses(now).firstOrNull()?.let { r ->
        val treat = r.category in setOf("Fun", "Shopping", "Food")
        out += Insight("repeat-${r.name.lowercase()}", 33, Tone.TIP,
            if (treat) "${r.name}: ${m(r.perMonth)} a month" else "${r.name} repeats ${r.interval}",
            (if (treat) "You've paid ${m(r.amount)} for it ${r.times} times, ${r.interval}. Still worth it? If yes, " else "Looks like ${m(r.amount)}, ${r.interval}. ") +
                "add it as a bill so it's planned for and you get a reminder.",
            "Add as bill", Do.AddBill(r.name, r.amount, r.category, r.next, r.everyDays))
    }

    // 16. How long the emergency fund would last.
    val ef = goals.firstOrNull { it.name.contains("emergency", true) || it.label.equals("Emergency", true) }
    if (ef != null && room != null && room.living > 0) {
        val months = ef.saved / (room.living * 4.33)
        if (months < 1) out += Insight("ef-months", 25, Tone.TIP, "Your emergency fund covers ${if (months < 0.1) "a few days" else "%.1f months".format(months)}",
            "One month of daily needs is about ${m(room.living * 4.33)}. Getting there first makes everything else less stressful.", "Add to it", Do.AddToGoal(ef.id, 0.0))
    }

    // 10. Nothing to fix.
    if (out.none { it.tone == Tone.URGENT || it.tone == Tone.WARN } && plan.health != Health.NO_INCOME) {
        out += Insight("good", 10, Tone.GOOD, "You're on track",
            "About ${m(plan.perDay)} a day is free this week" + (if (week.isNotEmpty()) " and your jar covers what's due." else ".") +
                " Keep logging and Bitzy keeps the plan honest.", null, null)
    }
    return out.sortedByDescending { it.priority }
}
