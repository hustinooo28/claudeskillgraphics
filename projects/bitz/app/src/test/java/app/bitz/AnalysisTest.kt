package app.bitz

import app.bitz.assistant.Bitzy
import app.bitz.data.*
import org.junit.Assert.*
import org.junit.Test

/** Spending analysis, budgets with periods, forecasting and the questions Bitzy answers from them. */
class AnalysisTest {
    private val now = today()
    private val monday = periodRange(BudgetPeriod.WEEK, now).first
    private val salary = Profile(ProfileKind.EMPLOYEE, "", listOf(Income(label = "Salary", amount = 10000.0, freq = Freq.SEMI_MONTHLY)))
    private fun out(day: Long, amt: Double, cat: String = "Food", note: String = "") =
        Txn(epochDay = day, amount = amt, type = TxnType.OUT, category = cat, note = note)

    @Test fun weeklyBudgetCountsOnlyThisWeekAndRollsOver() {
        val b = Budget(category = "Food", monthlyLimit = 1000.0, period = BudgetPeriod.WEEK, rollover = true)
        val d = AppData(budgets = listOf(b), txns = listOf(out(monday - 3, 600.0), out(monday, 300.0)))
        val st = d.budgetStatus(b, now)
        assertEquals(300.0, st.spent, 0.01)
        assertEquals(400.0, st.carried, 0.01)   // 1000 − 600 left over from last week
        assertEquals(1400.0, st.limit, 0.01)
        assertEquals(1100.0, st.left, 0.01)
    }

    @Test fun eightyPercentOfABudgetRaisesAnAlertBeforeItsGone() {
        val b = Budget(category = "Food", monthlyLimit = 1000.0, period = BudgetPeriod.DAY)
        val d = AppData(profile = salary, budgets = listOf(b), txns = listOf(out(now, 850.0)))
        val i = d.insights(now).first { it.id == "budget-${b.id}" }
        assertTrue(i.title, i.title.contains("85%"))
    }

    @Test fun findsThingsThatRepeat() {
        val txns = listOf(0L, 30L, 61L).map { out(now - 70 + it, 549.0, "Fun", "Netflix") } + out(now - 20, 120.0, "Food", "Lunch")
        val r = AppData(txns = txns).repeatingExpenses(now)
        assertEquals("Netflix", r.single().name)
        assertEquals("monthly", r.single().interval)
        // Once it's a bill, it's planned for and no longer flagged.
        assertTrue(AppData(txns = txns, bills = listOf(Bill(name = "Netflix", amount = 549.0, dueEpochDay = now + 5))).repeatingExpenses(now).isEmpty())
    }

    @Test fun flagsUnusualSpending() {
        val usual = (1..6).map { out(now - 10L * it, 150.0) }
        val d = AppData(txns = usual + out(now - 1, 900.0, note = "Samgyup"))
        assertEquals("Samgyup", d.unusualSpending(now).single().txn.note)
    }

    @Test fun comparesWithTheSameDaysLastWeek() {
        val d = AppData(txns = listOf(out(now, 1000.0), out(now - 7, 500.0), out(now - 1 - (now - monday) - 1, 9999.0)))
        val c = d.compareWeeks(now)
        assertEquals(1000.0, c.current, 0.01)
        assertTrue(c.previous <= 500.0 + (if (now == monday) 0.0 else 9999.0))
    }

    @Test fun analyticsCountsLoanPaymentsAsMoneyOutButNotReversedOnes() {
        val paid = out(now, 265.0, LOAN_PAYMENT)
        val wrong = out(now, 50.0, LOAN_PAYMENT)
        val undo = Txn(epochDay = now, amount = 50.0, type = TxnType.IN, category = LOAN_PAYMENT, reversalOf = wrong.id)
        val d = AppData(txns = listOf(out(now, 20.0, "Transport"), out(now, 3.0, "Others"), out(now, 100.0, "Savings"), paid, wrong, undo))
        // Everyday spending (used for budgets, Bitzy) stays as it was.
        assertEquals(23.0, d.compareWeeks(now).current, 0.01)
        assertEquals(0.0, d.compareWeeks(now).loans, 0.01)
        // Analytics: loans are money out too; savings are not; the reversed ₱50 doesn't count.
        val c = d.compareWeeks(now, withLoans = true)
        assertEquals(288.0, c.current, 0.01)
        assertEquals(265.0, c.loans, 0.01)
        assertEquals(288.0, d.compareMonths(now, withLoans = true).current, 0.01)
    }

    private val student = Profile(ProfileKind.STUDENT, "", listOf(Income(label = "Allowance", amount = 400.0, freq = Freq.SCHOOL_DAYS)))

    @Test fun aDailyAllowanceStillGetsAWeekLongChart() {
        val d = AppData(profile = student, jar = Jar(balance = 1102.0), txns = (0..10).map { out(now - it, 30.0, "Transport") })
        // For Bitzy, the forecast still stops at the next allowance (a day or three away).
        val short = d.forecast(now)!!
        assertEquals(d.nextIncome(now)!!.day, short.until)
        assertEquals(0.0, short.incoming, 0.01)
        // The chart looks a week ahead, adding the allowance on each school day on the way.
        val f = d.forecast(now, minDays = 7)!!
        assertEquals(now + 7, f.until)
        assertEquals(8, f.path.size)
        val schoolDays = (now + 1..now + 7).count { it.date().dayOfWeek.value in 1..5 }
        assertEquals(400.0 * schoolDays, f.incoming, 0.01)
        assertEquals(1102.0 - 7 * 30.0 + 400.0 * schoolDays, f.end, 0.01)
        assertNull(f.untilWhat)
    }

    @Test fun incomesBetweenListsEachDayOnce() {
        val d = AppData(profile = student)
        val days = d.incomesBetween(now, now + 14).map { it.day }
        assertEquals(days.distinct(), days)
        assertTrue(days.all { it in now + 1..now + 14 && it.date().dayOfWeek.value in 1..5 })
        assertEquals(10, days.size)
    }

    @Test fun semiMonthlyPayIsOnThe15thOr30th() {
        val n = AppData(profile = salary).nextIncome(now)!!
        assertTrue(n.day > now)
        assertTrue(n.day.date().dayOfMonth == 15 || n.day.date().dayOfMonth >= 28)
    }

    @Test fun forecastWarnsBeforeTheJarRunsOut() {
        // ₱2,000 a day against a ₱1,500 jar is too fast whatever today's date is: even with payday
        // tomorrow, the safe pace is at most ₱1,500 a day. (At ₱400 a day the test depended on the date.)
        val heavy = (0..20).map { out(now - it, 2000.0) }
        val d = AppData(profile = salary, jar = Jar(balance = 1500.0), txns = heavy)
        val f = d.forecast(now)!!
        assertTrue(f.runsShort)
        // Check-up now speaks in Safe to spend terms: spending faster than is safe.
        assertTrue(d.insights(now).map { it.id }.toString(), d.insights(now).any { it.id == "pace" })
        val calm = d.copy(jar = Jar(balance = 50000.0)).forecast(now)!!
        assertFalse(calm.runsShort)
    }

    @Test fun summaryCountsGoalDepositsAsSaved() {
        val g = Goal(name = "Trip", target = 5000.0, saved = 700.0, history = listOf(Deposit(now, 700.0)))
        val s = AppData(goals = listOf(g), txns = listOf(out(now, 200.0), Txn(epochDay = now, amount = 3000.0, type = TxnType.IN, category = "Salary"))).summary(true, now)
        assertEquals(3000.0, s.income, 0.01); assertEquals(200.0, s.spent, 0.01); assertEquals(700.0, s.saved, 0.01)
    }

    @Test fun bitzyExplainsWhereTheMoneyGoes() {
        val txns = (0..25).map { out(now - it, 300.0, if (it % 3 == 0) "Shopping" else "Food") }
        val d = AppData(profile = salary, jar = Jar(balance = 2000.0), txns = txns)
        assertTrue(Bitzy.reply("why am I running out of money?", d, now).text.startsWith("Here's what I see"))
        assertTrue(Bitzy.reply("how much can I spend this week?", d, now).text.contains("week"))
        assertTrue(Bitzy.reply("will my money last until payday?", d, now).text.let { it.startsWith("Yes") || it.startsWith("Not at this pace") })
        assertTrue(Bitzy.reply("how much should I save every month?", d, now).text.contains("a month"))
    }

    @Test fun whereTheMoneyWentIncludesSavingsAndLoansAsShares() {
        val inc = Txn(epochDay = monday, amount = 600.0, type = TxnType.IN, category = "Allowance")
        val loan = Txn(epochDay = monday, amount = 120.0, type = TxnType.OUT, category = LOAN_PAYMENT)
        val g = Goal(name = "Phone", target = 5000.0, history = listOf(Deposit(monday, 100.0)))
        val d = AppData(txns = listOf(inc, out(monday, 20.0, "Transport"), loan), goals = listOf(g))
        val f = d.moneyFlow(false, monday)
        assertTrue(f.ofIncome)
        assertEquals(600.0, f.base, 0.0)
        assertEquals(listOf("Transport", "Savings", "Loans", "Left over"), f.slices.map { it.name })
        assertEquals(listOf(20.0, 100.0, 120.0, 360.0), f.slices.map { it.amount })
        assertEquals(1.0, f.slices.sumOf { f.share(it) }, 1e-9)
        // Without income recorded, shares are of what went out, never of income nobody logged.
        val noIn = d.copy(txns = d.txns - inc).moneyFlow(false, monday)
        assertFalse(noIn.ofIncome)
        assertEquals(240.0, noIn.base, 0.0)
        assertEquals(100.0 / 240.0, noIn.share(noIn.slices.first { it.kind == FlowSlice.Kind.SAVED }), 1e-9)
        assertTrue(noIn.slices.none { it.kind == FlowSlice.Kind.KEPT })
    }

    @Test fun theFlowBarHasOnePartPerKindInAFixedOrder() {
        val inc = Txn(epochDay = monday, amount = 1000.0, type = TxnType.IN, category = "Allowance")
        val loan = Txn(epochDay = monday, amount = 150.0, type = TxnType.OUT, category = LOAN_PAYMENT)
        val g = Goal(name = "Phone", target = 5000.0, history = listOf(Deposit(monday, 140.0)))
        val d = AppData(txns = listOf(inc, out(monday, 130.0, "Education"), out(monday, 90.0, "Transport"), out(monday, 0.1, "Food"), loan), goals = listOf(g))
        val parts = d.moneyFlow(false, monday).byKind()
        // Every category is one "Spending" part; colours follow the kind, so the order never changes.
        assertEquals(listOf("Spending", "Savings", "Loans", "Left over"), parts.map { it.name })
        assertEquals(listOf(220.1, 140.0, 150.0, 489.9), parts.map { it.amount })
        assertEquals(1000.0, parts.sumOf { it.amount }, 1e-9)
        // Nothing saved and no loans: those parts are left out, not shown at 0%.
        assertEquals(listOf("Spending", "Left over"), AppData(txns = listOf(inc, out(monday, 50.0, "Food"))).moneyFlow(false, monday).byKind().map { it.name })
    }

    @Test fun aNewUserGetsAnEarlyForecastLabelledAsSuch() {
        val d = AppData(profile = student, jar = Jar(balance = 500.0), txns = listOf(out(now - 1, 40.0, "Transport"), out(now, 20.0, "Transport")))
        val f = d.forecast(now, minDays = 7)!!
        assertTrue(f.early)
        assertEquals(2, f.basisDays)
        assertEquals(30.0, f.dailySpend, 1e-9)
        assertTrue(f.path.size >= 8)
        // With nothing recorded there's nothing to go on.
        assertNull(AppData(profile = student).forecast(now))
        // A week or more of records: the usual forecast, not flagged.
        val week = d.copy(txns = d.txns + out(now - 10, 50.0))
        assertFalse(week.forecast(now)!!.early)
    }
}
