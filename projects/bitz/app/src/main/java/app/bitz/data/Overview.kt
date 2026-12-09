package app.bitz.data

/**
 * The money facts at the top of Home, in one place. Nothing here is a new calculation or a stored
 * number: each figure comes from the same function the rest of the app uses (the jar, Safe to spend,
 * the weekly plan, the loan schedules worked out from recorded payments, the goals), so Home can
 * never disagree with the screen behind it.
 */
data class HomeOverview(
    val jar: Double,
    val canSpend: SafeToSpend,
    /** This week's spending money from the weekly plan; null until income is known. */
    val weekBudget: Double?,
    /** Everyday spending recorded this week (no loan, bill or savings moves). */
    val weekSpent: Double,
    /** Owed on open loans: every unpaid installment, interest included. */
    val debtLeft: Double,
    /** Share of the open loans already paid, from recorded payments only. */
    val debtPaid: Float,
    val openLoans: Int,
    val saved: Double,
    val savingsTarget: Double,
    val savingsProgress: Float,
    val activeGoals: Int,
    /** The next unpaid bill or installment, late ones first. */
    val nextDue: DueItem?,
    val lateCount: Int,
) {
    /** What's left of this week's spending money; can be negative (over). Null without a budget. */
    val weekLeft: Double? get() = weekBudget?.let { (it.cents() - weekSpent.cents()).pesos() }
    val isEmpty: Boolean get() = jar.cents() == 0L && weekBudget == null && openLoans == 0 && activeGoals == 0 && nextDue == null
}

fun AppData.homeOverview(now: Long = today()): HomeOverview {
    val plan = weeklyPlan(now)
    val debt = debtSummary()
    val goals = goalSummary(now)
    // With a repayment plan, this week's plan payment is a payment too (it covers the installments).
    val planDue = planWeek(now)?.takeIf { it.leftCents > 0 && it.status != WeekStatus.PAUSED }?.let { w ->
        DueItem(DueKind.DEBT, PLAN_ID, "This week's loan payment", "Repayment plan", w.left, w.payDay)
    }
    val due = (upcoming(withinDays = 30, includeOverdue = true) + listOfNotNull(planDue)).sortedBy { it.epochDay }
    val late = due.count { it.epochDay < now }
    return HomeOverview(
        jar = jar.balance,
        canSpend = safeToSpend(now),
        weekBudget = if (plan.health == Health.NO_INCOME) null else maxOf(0.0, plan.free),
        weekSpent = spentThisWeek(now),
        debtLeft = debt.remaining,
        debtPaid = debt.progress,
        openLoans = debt.openLoans,
        saved = goals.saved,
        savingsTarget = goals.target,
        savingsProgress = goals.progress,
        activeGoals = goals.active,
        nextDue = due.firstOrNull(),
        lateCount = late,
    )
}
