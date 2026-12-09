package app.bitz

import app.bitz.assistant.Bitzy
import app.bitz.data.*
import org.junit.Assert.*
import org.junit.Test

/** The repayment plan follows how much and how often you earn, and never asks for the impossible. */
class IncomePlanTest {
    private val now = 20_500L

    // ₱3,180 left on a pay-later: 12 × ₱265 monthly, the first two already late. ₱80 a school day. ₱1,150 in the jar.
    private val payLater = Debt(name = "TikTok PayLater", kind = DebtKind.BNPL, principal = 3180.0, termMonths = 12,
        firstDueEpochDay = addMonths(now, -2) + 3)
    private val student = AppData(
        schema = 2,
        profile = Profile(ProfileKind.STUDENT, "", listOf(Income(label = "Allowance", amount = 80.0, freq = Freq.SCHOOL_DAYS))),
        jar = Jar(balance = 1150.0),
        debts = listOf(payLater),
    )

    @Test fun dailyIncomeGetsAPerDayAmountNotAnUpfrontLump() {
        val a = student.optimizePayPlan(null, now = now)!!
        assertEquals(PayEvery.WORKDAY, a.every)
        // Never more than the income itself per school day, and never the whole balance up front.
        assertTrue("each=${a.each}", a.each in 1.0..80.0)
        assertTrue(a.weekly < 400.0)
        assertTrue(a.text, a.text.contains("school or work day"))
        assertFalse(a.text, a.text.contains("3,2") || a.text.contains("3,1"))
        // Round amounts: ₱5 steps under ₱100.
        assertEquals(0.0, a.each % 5.0, 0.001)
    }

    @Test fun lateInstallmentsAreHonestNotImpossible() {
        val a = student.optimizePayPlan(null, now = now)!!
        val room = student.loanRoom(now)!!
        assertTrue(a.weekly <= room.income)
        if (!a.fits) assertTrue(a.text, a.text.contains("lender"))
    }

    @Test fun jarPaysTheLateOnesFirst() {
        val a = student.optimizePayPlan(null, now = now, useJar = true)!!
        assertTrue(a.payNow.isNotEmpty())
        assertTrue(a.payNow.first().day < now)
        // Only what isn't needed before the next income, never the whole jar.
        assertTrue(a.payNowTotal <= student.jarForLoans(now) + 0.01)
        assertTrue(student.jarForLoans(now) < 1150.0)
        val inc = student.optimizePayPlan(null, now = now)!!
        assertTrue(a.sim.lateCount <= inc.sim.lateCount)
    }

    @Test fun jarKeepsDailyNeedsAndBillsUntilNextIncome() {
        val d = student.copy(bills = listOf(Bill(name = "Load", amount = 200.0, dueEpochDay = now)))
        assertTrue(d.jarForLoans(now) <= student.jarForLoans(now) - 199.0)
        assertEquals(0.0, d.copy(jar = Jar(balance = 50.0)).jarForLoans(now), 0.0)
    }

    @Test fun cadenceMatchesTheMainIncome() {
        fun every(f: Freq) = student.copy(profile = Profile(incomes = listOf(Income(label = "x", amount = 100.0, freq = f)))).payEvery()
        assertEquals(PayEvery.DAY, every(Freq.DAILY))
        assertEquals(PayEvery.PAYDAY, every(Freq.SEMI_MONTHLY))
        assertEquals(PayEvery.MONTH, every(Freq.MONTHLY))
        assertEquals(PayEvery.WEEK, AppData(schema = 2).payEvery())
        assertEquals(500.0, PayEvery.PAYDAY.of(PayEvery.PAYDAY.weekly(500.0)), 0.001)
    }

    @Test fun activePlanCountsJarWhenChosen() {
        val w = student.optimizePayPlan(null, now = now, useJar = true)!!.weekly
        val withJar = student.copy(payPlan = PayPlan(w, useJar = true)).activePaySim(now)!!
        val without = student.copy(payPlan = PayPlan(w, useJar = false)).activePaySim(now)!!
        assertTrue(withJar.lateCount <= without.lateCount)
    }

    // ---------- Bitzy ----------

    @Test fun readsIncomeFromTheQuestion() {
        val i = Bitzy.statedIncome(Bitzy.normalize("i have 3185 balance how should i pay it with 80 pesos daily income? 5 days a week?"))!!
        assertEquals(80.0, i.amount, 0.0)
        assertEquals(Freq.SCHOOL_DAYS, i.freq)
        assertEquals(Freq.WEEKLY, Bitzy.statedIncome("sahod ko 1500 a week")!!.freq)
        assertEquals(Freq.SEMI_MONTHLY, Bitzy.statedIncome("8000 kinsenas")!!.freq)
        assertEquals(Freq.DAILY, Bitzy.statedIncome("my daily allowance is 150")!!.freq)
        assertNull(Bitzy.statedIncome("plan my loans in 9 months"))
        assertNull(Bitzy.statedIncome("spent 150 on lunch today"))
    }

    @Test fun answersTheRealQuestionWithAPlan() {
        val r = Bitzy.reply("i have 3185 balance how should i pay it with 80 pesos daily income? 5 days a week?", student, now)
        assertTrue(r.text, r.text.contains("My plan"))
        assertTrue(r.text, r.text.contains("school or work day"))
        assertTrue(r.text, r.text.contains("late"))
        assertFalse(r.text, r.text.contains("Did you already do"))
        assertTrue(r.action is Bitzy.Action.UsePayPlan)
    }

    @Test fun usesTheStatedIncomeWhenProfileDiffers() {
        val d = student.copy(profile = Profile(ProfileKind.STUDENT, "", listOf(Income(label = "Allowance", amount = 3000.0, freq = Freq.MONTHLY))))
        val r = Bitzy.reply("how should i pay my loan with 80 a day 5 days a week", d, now)
        assertTrue(r.text, r.text.contains("school or work day"))
        val a = r.action as Bitzy.Action.UseIncomeAndPlan
        assertEquals(80.0, a.income.amount, 0.0)
        assertNotNull(a.plan)
    }

    @Test fun analyzesWithoutLoans() {
        val d = student.copy(debts = emptyList(), profile = student.profile!!.copy(incomes = listOf(Income(label = "Allowance", amount = 500.0, freq = Freq.WEEKLY))))
        val r = Bitzy.reply("analyze my finances and make me a plan", d, now)
        assertTrue(r.text, r.text.contains("Here's where you stand"))
        assertTrue(r.text, r.text.contains("My plan"))
    }

    @Test fun balanceWithoutLoansIsAPaceNotASchedule() {
        val d = student.copy(debts = emptyList())
        val r = Bitzy.reply("i owe 2000 how do i pay it with 80 a day", d, now)
        assertTrue(r.text, r.text.contains("pace, not a schedule"))
    }

    // ---------- conversation ----------

    @Test fun followUpsRememberTheTopic() {
        val first = Bitzy.reply("analyze my finances", student, now)
        assertEquals("ANALYZE", first.topic)
        val why = Bitzy.reply("why?", student, now, prev = first.topic)
        assertTrue(why.text, why.text.contains("how I worked it out"))
        assertEquals(Bitzy.Mood.THINKING, why.mood)
        val later = Bitzy.reply("what about 1 year", student, now, prev = first.topic)
        assertEquals("PAYPLAN", later.topic)
        val jar = Bitzy.reply("use my jar", student, now, prev = first.topic)
        assertTrue(jar.text, jar.text.contains("from your jar"))
        val no = Bitzy.reply("no", student, now, prev = first.topic)
        assertTrue(no.text.contains("won't change"))
        // Without a previous topic, "why" isn't treated as a follow-up.
        assertNotEquals("Here's how I worked it out", Bitzy.reply("why", student, now).text.take(26))
    }

    @Test fun yesMeansDoIt() {
        assertTrue(Bitzy.isYes("sige"))
        assertTrue(Bitzy.isYes("Yes please"))
        assertTrue(Bitzy.isYes("ok"))
        assertFalse(Bitzy.isYes("yes I spent 150 on lunch today ok"))
        assertFalse(Bitzy.isYes("okra 50"))
    }

    @Test fun moodsFollowTheAnswer() {
        assertEquals(Bitzy.Mood.CONFUSED, Bitzy.reply("blorp zibble", student, now).mood)
        assertEquals(Bitzy.Mood.HAPPY, Bitzy.reply("thanks", student, now).mood)
        assertEquals(Bitzy.Mood.WORRIED, Bitzy.reply("plan my loans in 6 months", student, now).mood)
    }

    // ---------- doing things ----------

    @Test fun bitzyChangesTheJar() {
        val big = Bitzy.reply("increase my jar capacity to 20000", student, now)
        assertEquals(20000.0, (big.action as Bitzy.Action.SetJar).full!!, 0.0)
        val bigger = Bitzy.reply("make my jar bigger", student, now).action as Bitzy.Action.SetJar
        assertTrue(bigger.full!! > student.jar.full)
        val by = Bitzy.reply("increase jar limit by 5k", student, now).action as Bitzy.Action.SetJar
        assertEquals(student.jar.full + 5000, by.full!!, 0.0)
        assertEquals("Ipon", (Bitzy.reply("rename my jar to ipon", student, now).action as Bitzy.Action.SetJar).name)
        assertEquals(LidStyle.WOOD, (Bitzy.reply("use the wood lid", student, now).action as Bitzy.Action.SetJar).lid)
        // A question about the jar is still a question.
        assertNull(Bitzy.reply("how much is in my jar", student, now).action as? Bitzy.Action.SetJar)
    }

    @Test fun bitzyChangesSettings() {
        val r = Bitzy.reply("turn on the evening recap", student, now).action as Bitzy.Action.SetPref
        assertEquals("recap", r.key); assertTrue(r.on)
        val off = Bitzy.reply("stop payment reminders", student, now).action as Bitzy.Action.SetPref
        assertEquals("reminders", off.key); assertFalse(off.on)
        assertEquals(2, (Bitzy.reply("dark mode please", student, now).action as Bitzy.Action.SetPref).theme)
        val inc = Bitzy.reply("my income is 100 a day", student, now).action as Bitzy.Action.UseIncomeAndPlan
        assertEquals(100.0, inc.income.amount, 0.0)
        assertTrue(Bitzy.reply("customize my coins", student, now).action is Bitzy.Action.Open)
    }
}
