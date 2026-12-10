package app.bitz.data

/**
 * The "Get started" steps on Home. A step that was done once stays done, even if what finished
 * it is deleted later (the only expense, the goal, the loan). Once every step is done the
 * checklist is closed for good, so it never comes back.
 */
object Setup {
    const val JAR = "jar"
    const val EXPENSE = "expense"
    const val INCOME = "income"
    const val GOAL = "goal"
    const val LOANS = "loans"
    const val PLAN = "plan"

    /** The steps that apply, in order, each with whether it's done now or was done before. */
    fun steps(d: AppData): List<Pair<String, Boolean>> {
        val before = d.settings.guideDone.toSet()
        val hasLoans = d.debts.isNotEmpty()
        val now = buildList {
            add(JAR to true)
            add(EXPENSE to d.txns.any { it.type == TxnType.OUT })
            add(INCOME to !d.profile?.incomes.isNullOrEmpty())
            add(GOAL to d.goals.isNotEmpty())
            add(LOANS to (hasLoans || d.settings.noLoans))
            if (hasLoans || PLAN in before) add(PLAN to (d.payPlan != null))
        }
        return now.map { (k, done) -> k to (done || k in before) }
    }

    /** Remembers newly done steps, and closes the checklist once all of them are done. */
    fun apply(d: AppData): AppData {
        if (d.profile == null) return d   // not set up yet: nothing to remember
        val s = d.settings
        val steps = steps(d)
        val done = (s.guideDone + steps.filter { it.second }.map { it.first }).distinct()
        val hidden = s.guideHidden || steps.all { it.second }
        if (done == s.guideDone && hidden == s.guideHidden) return d
        return d.copy(settings = s.copy(guideDone = done, guideHidden = hidden))
    }
}
