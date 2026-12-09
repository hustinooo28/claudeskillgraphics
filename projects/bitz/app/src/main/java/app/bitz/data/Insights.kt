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
    data object SeeSafe : Do
    data object AddSpending : Do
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
    return txns.filter { it.epochDay in monday..now && isEveryday(it) }.sumOf { it.amount }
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

    // 2. Safe to spend: the jar can't cover what's due before the next income.
    val sts = safeToSpend(now)
    if (sts.short > 0) {
        out += Insight("short", 90, Tone.URGENT, "You're ${m(sts.short)} short before ${sts.untilText.removePrefix("until ").removePrefix("about ")}",
            "${m(sts.reservedPayments)} is due" + (if (sts.reservedEssentials > 0) " and ${m(sts.reservedEssentials)} is set aside for essentials" else "") +
                ", and your jar has ${m(jar.balance)}. Add money you have outside the jar, or pay the most urgent first.", "Add funds", Do.AddFunds)
    }
    // Records out of date: say so before anyone trusts the numbers.
    if (sts.gap != null && sts.gap >= 2 && txns.isNotEmpty()) {
        out += Insight("stale", 72, Tone.WARN, "Your spending may not be up to date",
            "Your recorded spending is ${m(sts.spentToday)} today, but you haven't updated your expenses for ${sts.gap} days. " +
                "Your actual available spending money may be lower.", "Add what you spent", Do.AddSpending)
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

    // 5. Spending pace against what's safe until the next income.
    val usual = dailySpending(now)
    if (sts.short <= 0 && usual != null && sts.jar > 0) {
        when {
            usual > sts.perDay * 1.1 + 1 -> out += Insight("pace", 80, Tone.WARN, "You're spending faster than is safe",
                "You usually spend about ${m(usual)} a day. To cover what's due ${sts.untilText}, keep it to about ${m(sts.perDay)} a day.",
                "View breakdown", Do.SeeSafe)
            LocalDate.ofEpochDay(now).dayOfWeek.value >= 5 && sts.perDay > usual * 1.5 && sts.safe > 300 -> {
                val goal = goals.filter { it.saved < it.target && !it.isSetAside }.minByOrNull { it.deadlineEpochDay ?: Long.MAX_VALUE }
                if (goal != null) {
                    val move = nice((sts.safe - usual * sts.days) * 0.5).coerceAtMost(goal.target - goal.saved)
                    if (move >= 50) out += Insight("leftover", 40, Tone.TIP, "You have room to spare",
                        "At your usual pace you'll still have about ${m(sts.safe - usual * sts.days)} left ${sts.untilText}. Move ${m(move)} to ${goal.name} now, before it quietly gets spent.",
                        "Save ${m(move)}", Do.AddToGoal(goal.id, move))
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

    // 12. Payments coming up (when the jar covers them; if it doesn't, rule 2 already warned).
    val week = upcoming(7)
    val dueWeek = week.sumOf { it.amount }
    if (dueWeek > 0 && sts.short <= 0) {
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
    if (out.none { it.tone == Tone.URGENT || it.tone == Tone.WARN } && jar.balance > 0) {
        out += Insight("good", 10, Tone.GOOD, "You're on track",
            "About ${m(sts.perDay)} a day is safe to spend ${sts.untilText}" + (if (week.isNotEmpty()) ", and your jar covers what's due." else ".") +
                " Keep recording and the numbers stay honest.", null, null)
    }
    return out.sortedByDescending { it.priority }
}
