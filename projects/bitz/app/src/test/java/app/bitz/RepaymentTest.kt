package app.bitz

import app.bitz.data.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

/**
 * Weekly direct repayment: money goes straight from the jar to real installments through the
 * ledger, earliest first. Coverage, the week's status, the checklist, Safe to spend and the streak
 * are all worked out from that ledger.
 */
class RepaymentTest {
    private val mon = LocalDate.of(2026, 12, 7).toEpochDay()   // a Monday
    private val fri = mon + 4

    private fun loan(id: String, principal: Double, months: Int, first: Long, rate: RateType = RateType.NONE, pct: Double = 0.0, fees: Double = 0.0, paid: List<Int> = emptyList()) =
        Debt(id = id, name = id, principal = principal, termMonths = months, firstDueEpochDay = first, rateType = rate, ratePct = pct, fees = fees, paid = paid)
    private fun data(jar: Double, vararg debts: Debt, weekly: Double = 500.0, payDay: Int = 5, plan: Boolean = true) = AppData(
        schema = 3, jar = Jar(balance = jar), debts = debts.toList(),
        payPlan = if (plan) PayPlan(weekly, payDay = payDay, since = mon - 28) else null,
    )
    private fun planReq(cents: Long, id: String = newId(), week: Long = mon) = RepayRequest(id, RepaymentKind.PLAN, cents, weekStart = week)
    private fun instReq(debt: String, index: Int, cents: Long, id: String = newId()) = RepayRequest(id, RepaymentKind.INSTALLMENT, cents, debtId = debt, index = index)
    private fun RepayResult.ok() = this as RepayResult.Done
    private fun RepayResult.error() = (this as RepayResult.Rejected).error

    // ---------- weekly direct repayment ----------

    @Test fun weeklyPaymentLeavesTheJarAndIsCreditedToTheEarliestInstallment() {
        val d = data(2000.0, loan("a", 3000.0, 3, fri + 10))
        val r = d.applyRepayment(planReq(50000), fri).ok()
        val n = r.data
        assertEquals(1500.0, n.jar.balance, 0.0)
        val s = n.debts[0].schedule()
        assertEquals(500.0, s[0].credited, 0.0)
        assertEquals(500.0, s[0].left, 0.0)
        assertFalse(s[0].paid)
        assertEquals(2500.0, n.debts[0].outstandingPrincipal(), 0.0)
        assertEquals("one expense entry", 1, n.txns.size)
        assertEquals("Loan payment", n.txns[0].category)
        assertEquals(500.0, n.txns[0].amount, 0.0)
        assertEquals(listOf(Allocation("a", 0, 50000, 50000)), r.repayment.allocations)
        assertEquals(WeekStatus.PAID, n.planWeek(fri)!!.status)
    }

    @Test fun partPaymentsAddUpAndAWeekCantBePaidTwice() {
        val d = data(2000.0, loan("a", 3000.0, 3, fri + 10))
        val a = d.applyRepayment(planReq(20000), fri).ok().data
        assertEquals(WeekStatus.PARTIALLY_PAID, a.planWeek(fri)!!.status)
        assertEquals(300.0, a.planWeek(fri)!!.left, 0.0)
        assertEquals(RepayError.EXCEEDS_OWED, a.applyRepayment(planReq(30001), fri).error())
        val b = a.applyRepayment(planReq(30000), fri).ok().data
        assertEquals(WeekStatus.PAID, b.planWeek(fri)!!.status)
        assertEquals("same-day duplicate", RepayError.ALREADY_PAID, b.applyRepayment(planReq(100), fri).error())
        assertEquals(1500.0, b.jar.balance, 0.0)
    }

    @Test fun payingALoanDirectlyCountsForTheWeek() {
        // ₱500 a week plan; ₱300 paid straight on an installment on Wednesday: the week needs only ₱200 more.
        val d = data(2000.0, loan("a", 3000.0, 3, fri + 10))
        val a = d.applyRepayment(instReq("a", 0, 30000), mon + 2).ok().data
        assertEquals(200.0, a.planWeek(fri)!!.left, 0.0)
        assertEquals(WeekStatus.PARTIALLY_PAID, a.planWeek(fri)!!.status)
        val b = a.applyRepayment(instReq("a", 0, 20000), mon + 3).ok().data
        assertEquals(WeekStatus.PAID, b.planWeek(fri)!!.status)
        assertTrue("nothing left to tick", b.checkOffs(fri).none { it.kind == CheckOff.Kind.PLAN })
        assertEquals(RepayError.ALREADY_PAID, b.applyRepayment(planReq(100), fri).error())
    }

    @Test fun payingMoreCarriesIntoNextWeek() {
        // ₱1,250 paid directly this week on a ₱500 plan: this week and next are covered, ₱250 of the one after.
        val d = data(3000.0, loan("a", 3000.0, 3, fri + 10))
        val a = d.applyRepayment(instReq("a", 0, 100000), mon + 1).ok().data
            .applyRepayment(instReq("a", 1, 25000), mon + 1).ok().data
        assertEquals(WeekStatus.PAID, a.planWeek(fri)!!.status)
        val next = a.planWeek(fri + 7, mon + 7)!!
        assertEquals(WeekStatus.PAID, next.status)
        assertEquals(250.0, a.planWeek(fri + 14, mon + 14)!!.left, 0.0)
    }

    @Test fun aLaterPaymentNeverFillsAMissedWeek() {
        val d = data(3000.0, loan("a", 3000.0, 3, fri + 10))
        // Nothing paid last week; ₱900 paid this Monday covers this week only, and carries ₱400 forward.
        val a = d.applyRepayment(instReq("a", 0, 90000), mon).ok().data
        assertEquals(WeekStatus.MISSED, a.planWeek(fri, mon - 7)!!.status)
        assertEquals(WeekStatus.PAID, a.planWeek(fri)!!.status)
        assertEquals(100.0, a.planWeek(fri + 7, mon + 7)!!.left, 0.0)
    }

    @Test fun overdueFirstThenEarliestAcrossLoans() {
        val d = data(2000.0, loan("late", 900.0, 3, fri - 5), loan("soon", 1200.0, 3, fri + 2))
        val r = d.applyRepayment(planReq(50000), fri).ok()
        assertEquals(listOf(Allocation("late", 0, 30000, 30000), Allocation("soon", 0, 20000, 20000)), r.repayment.allocations)
    }

    @Test fun severalOverdueInstallmentsAreCoveredOldestFirst() {
        val d = data(2000.0, loan("a", 900.0, 3, addMonths(fri, -2)), weekly = 1000.0)
        val r = d.applyRepayment(planReq(45000), fri).ok()
        assertEquals(listOf(Allocation("a", 0, 30000, 30000), Allocation("a", 1, 15000, 15000)), r.repayment.allocations)
    }

    @Test fun moneyBeyondThisWeeksDuesGoesToTheStrategysLoan() {
        val cheap = loan("cheap", 3000.0, 3, fri + 40)
        val pricey = loan("pricey", 3000.0, 3, fri + 40, RateType.FLAT_MONTHLY, 3.0)
        val r = data(2000.0, cheap, pricey).applyRepayment(planReq(50000), fri).ok()
        assertEquals("pricey", r.repayment.allocations.single().debtId)
    }

    @Test fun neverMoreThanAnInstallmentNeeds() {
        val d = data(5000.0, loan("a", 3000.0, 3, fri + 10), weekly = 2000.0)
        assertEquals(RepayError.EXCEEDS_OWED, d.applyRepayment(instReq("a", 0, 150000), fri).error())
        val r = d.applyRepayment(planReq(150000), fri).ok()
        assertEquals(listOf(Allocation("a", 0, 100000, 100000), Allocation("a", 1, 50000, 50000)), r.repayment.allocations)
        assertTrue(r.data.debts[0].schedule()[0].paid)
        assertEquals(150000L, r.repayment.allocations.sumOf { it.cents })
    }

    // ---------- validation ----------

    @Test fun invalidPaymentsAreRejectedAndChangeNothing() {
        val d = data(1000.0, loan("a", 3000.0, 3, fri + 10))
        assertEquals(RepayError.NOT_POSITIVE, d.applyRepayment(planReq(0), fri).error())
        assertEquals(RepayError.NOT_POSITIVE, d.applyRepayment(planReq(-500), fri).error())
        assertEquals("over the jar", RepayError.INSUFFICIENT_JAR, data(100.0, loan("a", 3000.0, 3, fri + 10)).applyRepayment(planReq(20000), fri).error())
        assertEquals("a new week started", RepayError.STALE, d.applyRepayment(planReq(10000, week = mon - 7), fri).error())
        assertEquals("the amount on screen changed", RepayError.STALE,
            d.applyRepayment(planReq(10000).copy(expectedLeftCents = 40000), fri).error())
        assertEquals(RepayError.NOT_FOUND, d.applyRepayment(instReq("gone", 0, 100), fri).error())
        assertEquals(RepayError.STALE, d.copy(payPlan = null).applyRepayment(planReq(100), fri).error())
    }

    @Test fun aFullyPaidLoanTakesNoMore() {
        val d = data(1000.0, loan("a", 900.0, 3, fri + 10, paid = listOf(0, 1, 2)))
        assertEquals(RepayError.NOTHING_OWED, d.applyRepayment(planReq(100), fri).error())
        assertNull("no plan week once everything is paid", d.planWeek(fri))
    }

    @Test fun neverMoreThanWhatsOwed() {
        // ₱300 left in total, plan says ₱500: this week is only ₱300, never padded.
        val d = data(1000.0, loan("a", 300.0, 1, fri + 10))
        assertEquals(300.0, d.planWeek(fri)!!.due, 0.0)
        assertEquals(RepayError.EXCEEDS_OWED, d.applyRepayment(planReq(40000), fri).error())
    }

    @Test fun theSameRequestTwiceIsRecordedOnce() {
        val d = data(2000.0, loan("a", 3000.0, 3, fri + 10))
        val first = d.applyRepayment(planReq(20000, id = "req-1"), fri).ok()
        val again = first.data.applyRepayment(planReq(20000, id = "req-1"), fri).ok()
        assertTrue(again.duplicate)
        assertSame(first.data, again.data)
        assertEquals(1, again.data.repayments.size)
        assertEquals(1800.0, again.data.jar.balance, 0.0)
    }

    // ---------- reversal ----------

    @Test fun reversalRestoresBalancesAndCoverageAndKeepsHistory() {
        val d = data(2000.0, loan("a", 3000.0, 3, fri + 10))
        val paid = d.applyRepayment(planReq(50000, id = "r1"), fri).ok().data
        val rev = paid.applyReversal("r1", fri, at = 99, reason = "mis-tap").ok()
        val n = rev.data
        assertEquals(2000.0, n.jar.balance, 0.0)
        assertEquals(0.0, n.debts[0].schedule()[0].credited, 0.0)
        assertEquals(3000.0, n.debts[0].outstandingPrincipal(), 0.0)
        assertEquals("original kept, reversal added", 2, n.txns.size)
        val reversal = n.txns.first { it.reversalOf != null }
        assertEquals(paid.txns.single().id, reversal.reversalOf)
        assertFalse("a reversal isn't income", reversal.isIncome)
        assertTrue(n.repayments.single().reversed)
        assertEquals(99L, n.repayments.single().reversedAt)
        assertEquals(WeekStatus.PENDING, n.planWeek(fri)!!.status)
        assertEquals(RepayError.DUPLICATE, n.applyReversal("r1", fri).error())
        assertEquals("reversed pair isn't counted as paid or earned", 0.0, n.summary(false, fri).paid, 0.0)
        assertEquals(0.0, n.summary(false, fri).income, 0.0)
    }

    @Test fun reversingAfterAllocationOverSeveralInstallments() {
        val d = data(5000.0, loan("a", 3000.0, 3, fri + 10), weekly = 2000.0)
        val paid = d.applyRepayment(planReq(150000, id = "r1"), fri).ok().data
        val n = paid.applyReversal("r1", fri).ok().data
        assertTrue(n.debts[0].schedule().all { it.credited == 0.0 && !it.paid })
        assertEquals(3000.0, n.debts[0].remaining(), 0.0)
    }

    // ---------- interest, fees, principal ----------

    @Test fun interestAndFeesAreCoveredBeforePrincipal() {
        // 3 × (₱1,000 principal + ₱60 interest), ₱100 fee on the first: ₱1,160, of which ₱160 interest and fees.
        val d = data(5000.0, loan("a", 3000.0, 3, fri + 10, RateType.FLAT_MONTHLY, 2.0, fees = 100.0), weekly = 5000.0)
        val r = d.applyRepayment(instReq("a", 0, 50000), fri).ok()
        assertEquals(34000L, r.repayment.allocations.single().principalCents)
        assertEquals(340.0, r.data.debts[0].principalRepaid(), 0.0)
        assertEquals(2660.0, r.data.debts[0].outstandingPrincipal(), 0.0)
        // The cap is what's owed (₱3,280 with interest and fees), more than the principal.
        assertEquals(3280.0, d.planWeek(fri)!!.due, 0.0)
        val all = d.applyRepayment(planReq(328000), fri).ok().data
        assertTrue(all.debts[0].isCleared())
        assertEquals(3000.0, all.debts[0].principalRepaid(), 0.0)
        assertEquals(0.0, all.debts[0].outstandingPrincipal(), 0.0)
    }

    @Test fun lenderConfirmedIsSeparateFromContributions() {
        val d = data(2000.0, loan("a", 3000.0, 3, fri + 10, paid = listOf(0)))
        val s = d.debts[0].schedule()
        assertTrue(s[0].confirmed && s[0].paid)
        val n = d.applyRepayment(planReq(50000), fri).ok().data.debts[0].schedule()
        assertTrue("confirmed stays confirmed", n[0].confirmed)
        assertEquals("contribution goes to the next open one", 500.0, n[1].credited, 0.0)
        assertFalse(n[1].confirmed)
    }

    // ---------- checklist sync ----------

    @Test fun aCoveredInstallmentIsntAskedAbout() {
        val d = data(2000.0, loan("a", 3000.0, 3, fri + 2), plan = false)
        val paid = d.applyRepayment(instReq("a", 0, 100000), fri).ok().data
        assertTrue(paid.checkOffs(fri).none { it.kind == CheckOff.Kind.LOAN })
    }

    @Test fun aShortfallWithinThreeDaysAsksOnlyForTheRest() {
        val d = data(2000.0, loan("a", 3000.0, 3, fri + 2), plan = false)
        val part = d.applyRepayment(instReq("a", 0, 60000), fri - 3).ok().data
        val c = part.checkOffs(fri).single()
        assertEquals(400.0, c.amount, 0.0)
        assertTrue(c.question, c.question.contains("the rest"))
        assertTrue("further out than 3 days isn't asked yet", data(2000.0, loan("a", 3000.0, 3, fri + 5), plan = false).checkOffs(fri).isEmpty())
    }

    @Test fun thisWeeksPlanPaymentCountsTowardAnInstallmentDueAfterIt() {
        val d = data(2000.0, loan("a", 3000.0, 3, fri + 2))
        val c = d.checkOffs(fri)
        assertEquals(500.0, c.single { it.kind == CheckOff.Kind.PLAN }.amount, 0.0)
        assertEquals("only what the plan won't cover", 500.0, c.single { it.kind == CheckOff.Kind.LOAN }.amount, 0.0)
        val after = d.applyRepayment(planReq(50000), fri).ok().data.checkOffs(fri)
        assertTrue(after.none { it.kind == CheckOff.Kind.PLAN })
        assertEquals(500.0, after.single().amount, 0.0)
    }

    @Test fun aPlanPayDayAfterTheDueDateDoesntCount() {
        // Paid on Sundays; the installment is due Saturday: the plan's money comes too late for it.
        val d = data(2000.0, loan("a", 3000.0, 3, fri + 1), payDay = 7)
        val c = d.checkOffs(fri)
        assertTrue("not the pay day yet", c.none { it.kind == CheckOff.Kind.PLAN })
        assertEquals(1000.0, c.single().amount, 0.0)
    }

    @Test fun thePlanIsAskedAboutFromItsPayDay() {
        val d = data(2000.0, loan("a", 3000.0, 3, fri + 30))
        assertTrue(d.checkOffs(fri - 1).isEmpty())
        assertEquals(WeekStatus.PENDING, d.planWeek(fri - 1)!!.status)
        assertEquals(1, d.checkOffs(fri).size)
        assertTrue("late after the pay day", d.checkOffs(fri + 1).single().late)
    }

    // ---------- Safe to spend ----------

    @Test fun safeToSpendHoldsTheWeeksPaymentAndWhatItWontCoverOnce() {
        val d = data(3000.0, loan("a", 3000.0, 3, fri + 2))
        val before = d.safeToSpend(fri)
        // ₱500 plan payment + the ₱500 of the installment the plan won't cover.
        assertEquals(1000.0, before.reservedPayments, 0.0)
        assertEquals(2000.0, before.safe, 0.0)
        val after = d.applyRepayment(planReq(50000), fri).ok().data.safeToSpend(fri)
        assertEquals("paying it isn't subtracted twice", before.safe, after.safe, 0.0)
        assertTrue(after.payments.none { it.name == "This week's loan payment" })
    }

    @Test fun nothingIsHeldForLaterWeeks() {
        val d = data(3000.0, loan("a", 30000.0, 10, fri + 60))
        val paid = d.applyRepayment(planReq(50000), fri).ok().data
        assertEquals("no virtual loan fund", 0.0, paid.safeToSpend(fri).reservedPayments, 0.0)
        assertEquals(2500.0, paid.safeToSpend(fri).safe, 0.0)
    }

    @Test fun shortIsShownAsShortNeverAsMoney() {
        val s = data(300.0, loan("a", 3000.0, 3, fri + 2)).safeToSpend(fri)
        assertTrue(s.safe < 0)
        assertEquals(700.0, s.short, 0.0)
        assertEquals(0.0, s.perDay, 0.0)
    }

    @Test fun incomeNotReceivedIsNeverCounted() {
        val withIncome = data(1000.0, loan("a", 3000.0, 3, fri + 30), plan = false)
            .copy(profile = Profile(ProfileKind.STUDENT, "", listOf(Income(label = "Allowance", amount = 5000.0, freq = Freq.WEEKLY))))
        assertEquals(1000.0, withIncome.safeToSpend(fri).safe, 0.0)
    }

    // ---------- capacity ----------

    @Test fun capacityIsNeverNegativeAndKeepsTheBuffer() {
        assertEquals(0.0, Room(1000.0, 600.0, 300.0, 150.0).cap, 0.0)
        assertEquals(250.0, Room(1000.0, 500.0, 200.0, 50.0).cap, 0.0)
        val d = AppData(schema = 3, profile = Profile(ProfileKind.EMPLOYEE, "", listOf(Income(label = "Salary", amount = 5000.0, freq = Freq.WEEKLY))))
        val five = d.loanRoom(fri)!!.cap
        val ten = d.copy(settings = d.settings.copy(bufferPct = 0.10)).loanRoom(fri)!!.cap
        assertEquals("a bigger buffer leaves less for loans", 250.0, five - ten, 0.01)
    }

    @Test fun theOptimizerNeverAsksForMoreThanFits() {
        val d = AppData(schema = 3, profile = Profile(ProfileKind.EMPLOYEE, "", listOf(Income(label = "Salary", amount = 2000.0, freq = Freq.WEEKLY))),
            debts = listOf(loan("a", 30000.0, 2, fri + 10)))
        val a = d.optimizePayPlan(null, now = fri)!!
        assertFalse(a.fits)
        assertTrue(a.weekly <= d.loanRoom(fri)!!.cap + 0.01)
    }

    @Test fun irregularIncomeIsAnEstimate() {
        val d = data(1000.0, loan("a", 3000.0, 3, fri + 30), plan = false)
            .copy(profile = Profile(ProfileKind.FREELANCER, "", listOf(Income(label = "Projects", amount = 10000.0, freq = Freq.VARIES))))
        assertTrue(d.safeToSpend(fri).incomeEstimated)
        assertEquals(10000.0 * 12 / 52, d.loanRoom(fri)!!.income, 0.01)
        assertEquals(1000.0, d.safeToSpend(fri).safe, 0.0)
    }

    // ---------- projection ----------

    @Test fun projectionPaysDirectlyWithNoFund() {
        val d = data(0.0, loan("a", 3000.0, 3, fri + 30))
        val sim = d.activePaySim(fri)!!
        assertEquals("first payment on the pay day", fri, sim.weeks[0].start)
        assertEquals(3000.0, sim.weeks.sumOf { it.paid }, 0.01)
        assertEquals(0, sim.lateCount)
        // Part of this week already paid: the projection starts from what's left of it.
        val part = data(2000.0, loan("a", 3000.0, 3, fri + 30)).applyRepayment(planReq(20000), fri).ok().data
        assertEquals(300.0, part.activePaySim(fri)!!.weeks[0].paid, 0.01)
    }

    @Test fun changingThePayDayMidweekKeepsWhatsPaid() {
        val d = data(2000.0, loan("a", 3000.0, 3, fri + 30), payDay = 3)
        val paid = d.applyRepayment(planReq(50000), mon + 2).ok().data
        val moved = paid.copy(payPlan = paid.payPlan!!.copy(payDay = 5))
        assertEquals(WeekStatus.PAID, moved.planWeek(fri)!!.status)
        assertEquals("never raised", 500.0, moved.payPlan!!.weekly, 0.0)
        assertTrue(moved.checkOffs(fri).isEmpty())
    }

    // ---------- streak gating ----------

    @Test fun theWeeklyLoanPaymentNeverHoldsTheStreak() {
        // Pay day, payment not made yet: updating the jar still keeps today.
        val d = data(2000.0, loan("a", 3000.0, 3, fri + 30)).let { it.copy(settings = it.settings.copy(checkIns = listOf(fri - 1), streakRule = StreakRule.UPDATE)) }
        val spent = Streaks.apply(d.copy(txns = listOf(Txn(epochDay = fri, amount = 40.0, type = TxnType.OUT, category = "Food"))), fri)
        assertEquals(WeekStatus.PENDING, spent.planWeek(fri)!!.status)
        assertTrue(Streaks.doneToday(spent, fri))
        assertEquals(2, Streaks.current(spent, fri))
        assertEquals("no duplicate increments", 1, Streaks.apply(spent, fri).settings.checkIns.count { it == fri })
        // And an unpaid week doesn't excuse a missed day any more (only days before the change).
        val after = d.copy(settings = d.settings.copy(streakRuleSince = mon))
        assertEquals(0, Streaks.current(after, fri + 2))
        assertTrue(Streaks.apply(after, fri).settings.pausedDays.isEmpty())
    }

    /** Days from before the daily goal (no streakRuleSince yet): the old grace days still hold, so old streaks stay whole. */
    @Test fun aMissedPaymentPausesForTheGraceDaysThenResets() {
        val d = data(2000.0, loan("a", 3000.0, 3, fri + 30)).let { it.copy(settings = it.settings.copy(checkIns = listOf(fri - 1))) }
        // Fri, Sat, Sun unpaid: excused. Monday it's still 1.
        assertEquals(1, Streaks.current(d, fri + 3))
        // After the grace days, Monday wasn't done: it resets.
        assertEquals(0, Streaks.current(d, fri + 4))
        assertEquals(WeekStatus.MISSED, d.planWeek(fri + GRACE_DAYS + 1, weekStartOf(fri))!!.status)
        assertNotNull(d.lastWeekMissed(fri + GRACE_DAYS + 1))
    }

    @Test fun payingWithinGraceKeepsTheStreak() {
        val d = data(2000.0, loan("a", 3000.0, 3, fri + 30)).let { it.copy(settings = it.settings.copy(checkIns = listOf(fri - 1))) }
        val sat = fri + 1
        val paid = Streaks.apply(d.applyRepayment(planReq(50000), sat).ok().data, sat)
        assertTrue(Streaks.doneToday(paid, sat))
        assertEquals("Thursday, (Friday excused), Saturday", 2, Streaks.current(paid, sat))
    }

    @Test fun aReversedPaymentDoesntKeepTheDay() {
        val d = data(2000.0, loan("a", 3000.0, 3, fri + 30))
        val paid = Streaks.apply(d.applyRepayment(planReq(50000, id = "r1"), fri).ok().data, fri)
        assertTrue(Streaks.doneToday(paid, fri))
        val back = Streaks.apply(paid.applyReversal("r1", fri).ok().data, fri)
        assertFalse(Streaks.doneToday(back, fri))
    }

    @Test fun aFailedPaymentIsNeverRewarded() {
        val d = data(100.0, loan("a", 3000.0, 3, fri + 30))
        assertTrue(d.applyRepayment(planReq(50000), fri) is RepayResult.Rejected)
        assertFalse(Streaks.doneToday(Streaks.apply(d, fri), fri))
    }

    // ---------- several loans ----------

    @Test fun severalLoansProgressAddsUpFromTheLedger() {
        val d = data(5000.0, loan("a", 3000.0, 3, fri + 2), loan("b", 2000.0, 2, fri + 20), weekly = 2000.0)
        val n = d.applyRepayment(planReq(150000), fri).ok().data
        assertEquals(1500.0, n.debts.sumOf { it.principalRepaid() }, 0.0)
        assertEquals(3500.0, n.debts.sumOf { it.outstandingPrincipal() }, 0.0)
        assertEquals(3500.0, n.owedCents().pesos(), 0.0)
    }

    @Test fun aPlanStartedMidWeekOnlyAsksForTheAllowanceDaysLeft() {
        val student = Profile(ProfileKind.STUDENT, "", listOf(Income(label = "Allowance", amount = 120.0, freq = Freq.SCHOOL_DAYS)))
        val base = data(0.0, loan("a", 3000.0, 3, mon + 60), weekly = 150.0).copy(profile = student)
        // Started Thursday: Thursday and Friday are left, 2 of 5 school days, so ₱60 this week.
        val thu = base.copy(payPlan = base.payPlan!!.copy(since = mon + 3))
        assertEquals(60_00L, thu.planDueCents(mon))
        assertEquals(60.0, thu.planWeek(mon + 3)!!.due, 0.0)
        // Every later week asks for the full amount.
        assertEquals(150_00L, thu.planDueCents(mon + 7))
        // Started on a Monday: the full week. (Started on a Saturday there are no school days left, so nothing is asked that week.)
        assertEquals(0L, base.copy(payPlan = base.payPlan!!.copy(since = mon + 5)).planDueCents(mon))
        assertEquals(150_00L, base.copy(payPlan = base.payPlan!!.copy(since = mon)).planDueCents(mon))
        // Rounded up to the peso: 3 of 5 days of ₱155 is ₱93.
        val odd = thu.copy(payPlan = thu.payPlan!!.copy(weekly = 155.0, since = mon + 2))
        assertEquals(93_00L, odd.planDueCents(mon))
        // Paying the smaller first week in full doesn't carry anything into the next.
        assertEquals(0L, thu.planCarryCents(mon + 7))
    }

    @Test fun weeklyPayOrNoIncomeKeepsTheFullFirstWeek() {
        val salaried = Profile(ProfileKind.EMPLOYEE, "", listOf(Income(label = "Salary", amount = 5000.0, freq = Freq.WEEKLY)))
        val d = data(0.0, loan("a", 3000.0, 3, mon + 60), weekly = 150.0).let { it.copy(profile = salaried, payPlan = it.payPlan!!.copy(since = mon + 3)) }
        assertEquals(150_00L, d.planDueCents(mon))
        assertEquals(150_00L, d.copy(profile = null).planDueCents(mon))
    }
}
