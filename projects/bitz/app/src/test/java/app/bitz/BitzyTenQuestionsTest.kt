package app.bitz

import app.bitz.assistant.Bitzy
import app.bitz.data.*
import org.junit.Assert.*
import org.junit.Test

/** The ten everyday questions from the next-phase brief, answered from the user's own records. */
class BitzyTenQuestionsTest {
    private val now = today()
    private val loan = Debt(name = "SPayLater", kind = DebtKind.BNPL, principal = 3000.0, rateType = RateType.FLAT_MONTHLY, ratePct = 3.0,
        termMonths = 3, firstDueEpochDay = now + 3)
    private val data = AppData(
        profile = Profile(ProfileKind.STUDENT, "", listOf(Income(label = "Allowance", amount = 3000.0, freq = Freq.WEEKLY))),
        jar = Jar(balance = 4000.0), debts = listOf(loan),
        bills = listOf(Bill(name = "Netflix", amount = 549.0, dueEpochDay = now + 2)),
        budgets = listOf(Budget(category = "Groceries", monthlyLimit = 500.0, period = BudgetPeriod.WEEK)),
        goals = listOf(Goal(name = "Phone", target = 10000.0, deadlineEpochDay = now + 70),
            Goal(name = "Padala", target = 1500.0, deadlineEpochDay = now + 20, kind = GoalKind.SET_ASIDE, repeat = Repeat.MONTHLY)),
        txns = (0..20).flatMap { listOf(Txn(epochDay = now - it, amount = 26.0, type = TxnType.OUT, category = "Transport", note = "Jeep"),
            Txn(epochDay = now - it, amount = 45.0, type = TxnType.OUT, category = "Food", note = "Kape")) } +
            Txn(epochDay = now - 3, amount = 3000.0, type = TxnType.IN, category = "Allowance"),
    )
    private fun ask(q: String) = Bitzy.reply(q, data, now)

    @Test fun fareThisWeek() = assertTrue(ask("magkano pamasahe ko this week").text.let { it.contains("on transport this week") })

    @Test fun keepForGroceries() {
        val r = ask("how much should i keep for groceries?")
        assertTrue(r.text, r.text.contains("groceries budget is ₱500 a week"))
    }

    @Test fun allowanceDelayed() {
        val r = ask("my allowance is delayed")
        assertTrue(r.text, r.text.contains("3 days late") && r.text.contains("week late"))
        assertTrue(r.text, r.text.contains("only the money already in your jar"))
    }

    @Test fun padalaUsesTheSetAside() = assertTrue(ask("can i send padala this month?").text.contains("Padala set-aside"))

    @Test fun padalaWithoutASetAsideChecksSafeToSpend() {
        val r = Bitzy.reply("pwede ba magpadala ng 300?", data.copy(goals = emptyList()), now)
        assertTrue(r.text, r.text.startsWith("Yes. ₱300 fits"))
    }

    @Test fun skipSaving() {
        val r = ask("can i skip saving this week?")
        assertTrue(r.text, r.text.startsWith("You can. Skipping frees"))
    }

    @Test fun reduceLeavesNeedsOutWhenThereAreWants() {
        val d = data.copy(txns = data.txns + (0..5).map { Txn(epochDay = now - it, amount = 300.0, type = TxnType.OUT, category = "Shopping", note = "Shopee") })
        val r = Bitzy.reply("which expenses should i reduce?", d, now)
        assertTrue(r.text, r.text.contains("Shopping") && !r.text.contains("• Food"))
    }

    @Test fun smallPurchases() = assertTrue(ask("are my small purchases adding up?").text.contains("spends under ₱100"))

    @Test fun extraOnALoanIsAnEstimateWhenItHasInterest() {
        val r = ask("what if i pay 2500 extra on my spaylater?")
        assertTrue(r.text, r.text.contains("sooner") || r.text.contains("finish"))
        assertTrue(r.text, r.text.contains("estimate"))
    }

    @Test fun beforeTheFifteenthIsADateNotAnAmount() {
        val r = ask("will i have enough before the 15th?")
        assertTrue(r.text, r.text.contains("safe to spend") || r.text.contains("short"))
        assertFalse(r.text, r.text.contains("₱15 "))
        assertTrue(r.text, r.text.contains("only count money already in your jar") || !r.text.contains("allowance"))
    }

    @Test fun nextMonthLabelsIncomeAsAnEstimate() {
        val r = ask("what about next month?")
        assertTrue(r.text, r.text.contains("Due:"))
        assertTrue(r.text, r.text.contains("estimate") || r.text.contains("more than"))
    }
}
