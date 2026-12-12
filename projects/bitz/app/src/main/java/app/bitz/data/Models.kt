package app.bitz.data

import kotlinx.serialization.Serializable
import java.util.UUID

fun newId(): String = UUID.randomUUID().toString().take(12)

// ---------- profile & income ----------

/** Who the user is. Sets the default savings share and how much of income is assumed to go to needs. */
@Serializable
enum class ProfileKind(val label: String, val blurb: String, val savePct: Double, val needsPct: Double, val incomeLabel: String) {
    STUDENT("Student", "Allowance, stipend or a part-time job", 0.15, 0.60, "Allowance"),
    EMPLOYEE("Employee", "A regular salary", 0.20, 0.50, "Salary"),
    FREELANCER("Freelancer", "Projects and gigs, income that varies", 0.25, 0.50, "Projects"),
    BUSINESS("Business owner", "Sales from your own business", 0.20, 0.50, "Sales"),
    OTHER("Something else", "Pension, remittance, support from family", 0.20, 0.50, "Income"),
}

@Serializable
enum class Freq(val label: String, val perWeek: Double) {
    DAILY("Every day", 7.0),
    SCHOOL_DAYS("School / work days", 5.0),
    WEEKLY("Weekly", 1.0),
    BIWEEKLY("Every 2 weeks", 0.5),
    SEMI_MONTHLY("15th & 30th", 24.0 / 52.0),
    MONTHLY("Monthly", 12.0 / 52.0),
    VARIES("It varies (monthly avg)", 12.0 / 52.0),
}

@Serializable
data class Income(
    val id: String = newId(),
    val label: String,
    val amount: Double,
    val freq: Freq = Freq.MONTHLY,
    /** For a daily or school-day allowance: which days it comes (1 = Monday … 7 = Sunday). Empty = the usual days. */
    val days: List<Int> = emptyList(),
)

/** The days a daily or school-day allowance comes (Mon–Fri for school days unless you chose others); empty for other incomes. */
fun Income.allowanceDays(): Set<Int> = when (freq) {
    Freq.DAILY -> days.filter { it in 1..7 }.toSet().ifEmpty { (1..7).toSet() }
    Freq.SCHOOL_DAYS -> days.filter { it in 1..7 }.toSet().ifEmpty { (1..5).toSet() }
    else -> emptySet()
}

/** How many times a week this comes in, counting the allowance days you chose. */
fun Income.perWeek(): Double = allowanceDays().takeIf { it.isNotEmpty() }?.size?.toDouble() ?: freq.perWeek

@Serializable
data class Profile(
    val kind: ProfileKind = ProfileKind.OTHER,
    val name: String = "",
    val incomes: List<Income> = emptyList(),
)

fun Profile.weeklyIncome(): Double = incomes.sumOf { it.amount * it.perWeek() }

/** Your main income (the one that brings in the most each week). */
fun Profile.mainIncome(): Income? = incomes.filter { it.amount > 0 }.maxByOrNull { it.amount * it.perWeek() }

/** The weekdays your main allowance comes, if it comes daily or on school days; null for weekly, monthly… pay. */
fun AppData.allowanceDays(): Set<Int>? = profile?.mainIncome()?.allowanceDays()?.takeIf { it.isNotEmpty() }

// ---------- the jar ----------

@Serializable
enum class LidStyle(val label: String) { ORANGE("Orange"), WOOD("Wood"), METAL("Metal") }

/** The money you actually have. [full] is the amount at which the jar shows as full. */
@Serializable
data class Jar(
    val name: String = "My jar",
    val balance: Double = 0.0,
    val full: Double = 10_000.0,
    val lid: LidStyle = LidStyle.ORANGE,
    val shape: JarShape = JarShape.JAR,
)

/** A custom coin face: a compressed photo in the app's private storage. */
@Serializable
data class CoinSlot(val file: String? = null, val on: Boolean = true)

object Labels {
    val presets = listOf("Needs", "School", "Family", "Emergency", "Gadget", "Travel", "Business", "Treat")
}

// ---------- legacy (read only, for upgrading 1.0.x data) ----------

@Serializable
enum class AccountKind { CASH, EWALLET, BANK, SAVINGS, CREDIT, OTHER }

@Serializable
data class Account(val id: String = newId(), val name: String = "", val kind: AccountKind = AccountKind.CASH, val balance: Double = 0.0)

// ---------- money records ----------

@Serializable
enum class TxnType { IN, OUT }

@Serializable
data class Txn(
    val id: String = newId(),
    val epochDay: Long,
    val amount: Double,
    val type: TxnType,
    val category: String,
    val accountId: String? = null,
    val note: String = "",
    /**
     * What this entry paid or moved, if anything: "bill:<id>", "loan:<id>:<n>", "aside:<id>".
     * Linked entries are planned payments, not everyday spending, so averages skip them
     * (otherwise a bill would be counted once as spending and again as a due).
     */
    val ref: String? = null,
    /** Minute of the day it was recorded (0–1439), when known. */
    val minute: Int? = null,
    /**
     * Set only on a reversal entry: the id of the entry it reverses. The original is never edited
     * or deleted; the pair together shows what happened.
     */
    val reversalOf: String? = null,
)

/** Money that really came in: income, gifts, refunds. Not a reversal of an earlier payment. */
val Txn.isIncome: Boolean get() = type == TxnType.IN && reversalOf == null

/** Ids of entries that have been reversed. */
fun AppData.reversedTxnIds(): Set<String> = txns.mapNotNullTo(HashSet()) { it.reversalOf }

@Serializable
enum class BudgetPeriod(val label: String, val per: String) { DAY("Daily", "a day"), WEEK("Weekly", "a week"), MONTH("Monthly", "a month") }

/**
 * A spending limit for one category. [monthlyLimit] keeps its old name so saved data still loads;
 * it is the limit for one [period]. With [rollover], what's left of last period's limit carries over.
 */
@Serializable
data class Budget(
    val id: String = newId(),
    val category: String,
    val monthlyLimit: Double,
    val period: BudgetPeriod = BudgetPeriod.MONTH,
    val rollover: Boolean = false,
) {
    val limit: Double get() = monthlyLimit
}

@Serializable
enum class DebtKind(val label: String) {
    LOAN("Loan"), BNPL("Pay later"), CREDIT_CARD("Credit card"), PERSONAL("Owed to a person"), OTHER("Other")
}

@Serializable
enum class RateType(val label: String, val hint: String) {
    NONE("No interest", "0% — just split into equal parts"),
    FLAT_MONTHLY("Add-on % per month", "Common for SPayLater, TikTok PayLater, lending apps"),
    ANNUAL_AMORTIZED("Annual % (diminishing)", "Banks, salary & housing loans"),
}

@Serializable
data class Debt(
    val id: String = newId(),
    val name: String,
    val kind: DebtKind = DebtKind.LOAN,
    val label: String = "",
    val principal: Double,
    val rateType: RateType = RateType.NONE,
    /** Percent. Monthly for FLAT_MONTHLY, yearly for ANNUAL_AMORTIZED. */
    val ratePct: Double = 0.0,
    val termMonths: Int = 1,
    val firstDueEpochDay: Long,
    /** One-time fees added to the first installment (processing fee etc.). */
    val fees: Double = 0.0,
    /**
     * Installment numbers (0-based) marked paid to the lender (lender-confirmed). Money Bitz moved
     * toward an installment is in [AppData.repayments] instead, and shows up here as [credited].
     */
    val paid: List<Int> = emptyList(),
    val note: String = "",
    /**
     * Bitz-tracked contributions per installment, in centavos. Never saved: it's worked out from the
     * repayment ledger every time data loads or changes (see [withLedger]), so it can't drift from it.
     */
    @kotlinx.serialization.Transient val credited: Map<Int, Long> = emptyMap(),
)

@Serializable
enum class Repeat(val label: String) { NONE("Once"), WEEKLY("Weekly"), MONTHLY("Monthly"), YEARLY("Yearly") }

@Serializable
data class Bill(
    val id: String = newId(),
    val name: String,
    val amount: Double,
    val dueEpochDay: Long,
    val repeat: Repeat = Repeat.MONTHLY,
    val category: String = "Bills",
    val label: String = "",
    val done: Boolean = false,
)

@Serializable
data class Deposit(val epochDay: Long, val amount: Double)

/**
 * A goal is something you're saving up to keep. A set-aside is money for something that's
 * coming and will be spent: padala, school fees, a birthday, an annual subscription.
 * Both are jars: money moved in has left the main jar, so it's never counted twice.
 */
@Serializable
enum class GoalKind { SAVINGS, SET_ASIDE }

@Serializable
data class Goal(
    val id: String = newId(),
    val name: String,
    val target: Double,
    val saved: Double = 0.0,
    val deadlineEpochDay: Long? = null,
    val label: String = "",
    val lid: LidStyle = LidStyle.WOOD,
    val createdEpochDay: Long = java.time.LocalDate.now().toEpochDay(),
    /** Every add (+) or withdrawal (−), for streaks and milestones. */
    val history: List<Deposit> = emptyList(),
    val kind: GoalKind = GoalKind.SAVINGS,
    /** For a set-aside that comes back (monthly padala, yearly fees): after it's used, the date moves on. */
    val repeat: Repeat = Repeat.NONE,
    /** The weekday (1 = Monday … 7 = Sunday) this week's amount goes in; null = the plan's pay day. */
    val payDay: Int? = null,
    /** Archived goals stay in history but aren't planned, asked about or counted in progress. */
    val archived: Boolean = false,
)

val Goal.isSetAside: Boolean get() = kind == GoalKind.SET_ASIDE

@Serializable
data class Settings(
    val currency: String = "₱",
    val remindersOn: Boolean = true,
    val remindDaysBefore: Int = 3,
    val theme: Int = 0, // 0 system, 1 light, 2 dark
    val onboarded: Boolean = false,
    /** The short first-launch tour has been seen (or skipped). Settings can show it again. */
    val tutorialSeen: Boolean = false,
    /** The one-time Home walkthrough (what the money card, + and tabs are) has been shown. */
    val tipsSeen: Boolean = false,
    val sounds: Boolean = true,
    val haptics: Boolean = true,
    /** FLAG_SECURE: blocks screenshots and screen recording. */
    val blockScreenshots: Boolean = false,
    /** Check GitHub Releases for a newer Bitz (sends nothing about the user). */
    val autoUpdate: Boolean = true,
    /** The built-in 3D coin is in the mix. */
    val defaultCoin: Boolean = true,
    /** Up to three photo coins. */
    val coinSlots: List<CoinSlot> = List(3) { CoinSlot() },
    /** Coins clink and tap as they hit the glass. */
    val jarFeedback: Boolean = true,
    /** Days you checked in with "nothing spent today" (last 120 kept). */
    val checkIns: List<Long> = emptyList(),
    /** Longest day streak ever: unlocks stay unlocked even if a streak breaks. */
    val bestStreak: Int = 0,
    /** Coin designs earned (see [Ranks.rewards]). */
    val unlocked: List<String> = emptyList(),
    /** Earned designs that are in the jar. */
    val designsOn: List<String> = emptyList(),
    /** Just unlocked, waiting to be celebrated. */
    val freshUnlocks: List<String> = emptyList(),
    /** The "Get started" checklist on Home was closed. */
    val guideHidden: Boolean = false,
    /** Said "I have no loans" in the checklist. */
    val noLoans: Boolean = false,
    /** "Get started" steps done at least once ([Setup]): they stay done even if undone later. */
    val guideDone: List<String> = emptyList(),
    /** Points earned, by what earned them ([Ranks]): each thing counts once. */
    val points: Map<String, Int> = emptyMap(),
    /** Best medal reached (index into [Ranks.medals]); never goes down. */
    val rank: Int = 0,
    /** The medal last celebrated; -1 until ranks are first worked out. */
    val rankSeen: Int = -1,
    /** Jar looks ([JarShape] names) in use before ranks came in: they stay unlocked. */
    val keptShapes: List<String> = emptyList(),
    /** Bitzy's heads-ups (budget at 80 %, may run short before payday…) as notifications. */
    val alertsOn: Boolean = true,
    /** Bitzy's on-device AI: the id of the model the user chose to download ([app.bitz.assistant.AiModels]), or null (off). */
    val aiModel: String? = null,
    /** Optional evening recap of today's spending. Off unless the user turns it on. */
    val recapOn: Boolean = false,
    /** Evening nudge when today isn't logged yet and a streak would break. */
    val streakNudgeOn: Boolean = true,
    /** Morning nudge on the day your income usually arrives, with one tap to add it. */
    val paydayOn: Boolean = true,
    /** Morning nudge on the day a goal's weekly amount is planned. */
    val savingsNudgeOn: Boolean = true,
    /** Every morning around 8 am: today's streak goal and a money tip ([MoneyTips]). At most one morning notification a day. */
    val morningOn: Boolean = true,
    /** Bought the optional "Support Bitz" (Play version). A thank-you only: nothing is locked without it. */
    val supporter: Boolean = false,
    /** Share of weekly income kept as a buffer when working out how much can go to loans (0.05 = 5 %). */
    val bufferPct: Double = 0.05,
    /** Days the streak was paused because the weekly loan payment couldn't be made (before 1.13.2; kept as history). */
    val pausedDays: List<Long> = emptyList(),
    /** What keeps the streak each day; today counts by itself once it's done. */
    val streakRule: StreakRule = StreakRule.AUTO,
    /** With [StreakRule.SAVE]: how much to save to goals each day. */
    val streakSaveDaily: Double = 0.0,
    /** The day the streak started following [streakRule]. Loan grace days before it still don't break old streaks. */
    val streakRuleSince: Long? = null,
    /**
     * The day every day started counting for the streak (1.18). On days without allowance, opening
     * Bitz keeps it. Days before this keep the old rule (days without allowance were skipped).
     */
    val everyDaySince: Long? = null,
)

/**
 * The daily goal behind the streak. AUTO: Bitz sets it from your plan (save your goals' share each
 * day, or just update the jar). Weekly things (like the loan payment) never count for or against it.
 */
@Serializable
enum class StreakRule { AUTO, UPDATE, SAVE }

@Serializable
data class AppData(
    /** 1 = 1.0.x (wallets), 2 = jar, 3 = repayment ledger + streak days. Missing in old files, so the default is 1. */
    val schema: Int = 1,
    val profile: Profile? = null,
    val jar: Jar = Jar(),
    val txns: List<Txn> = emptyList(),
    val budgets: List<Budget> = emptyList(),
    val debts: List<Debt> = emptyList(),
    val bills: List<Bill> = emptyList(),
    val goals: List<Goal> = emptyList(),
    /** Your loan payment plan (weekly amount + strategy), if you made one. */
    val payPlan: PayPlan? = null,
    val settings: Settings = Settings(),
    /** Local-only security log: unlocks, exports, imports, erase. */
    val audit: List<Audit> = emptyList(),
    /** Only read when upgrading from 1.0.x (wallet balances become the jar). */
    val accounts: List<Account> = emptyList(),
    /** On-device usage numbers (never sent anywhere). */
    val stats: LocalStats = LocalStats(),
    /** The loan repayment ledger: every payment Bitz recorded, with where it went. Never deleted. */
    val repayments: List<Repayment> = emptyList(),
    /** Things you bought, shown in this week's cart; older weeks are archived (kept for the calendar). */
    val cart: List<CartItem> = emptyList(),
    /** Money you look after for others (a council treasury…), each with its own records. Never counted as yours. */
    val otherJars: List<OtherJar> = emptyList(),
)

/**
 * Something you bought, for the weekly cart. It's a memory with a picture (a cut-out photo or an
 * emoji) and, optionally, a price. If it was logged as a spend, [txnId] points at that entry: the
 * money is counted there and only there, never again here.
 */
@Serializable
data class CartItem(
    val id: String = newId(),
    val name: String,
    val emoji: String? = null,
    /** File name of the cut-out photo in the app's private storage. */
    val photo: String? = null,
    val price: Double? = null,
    val epochDay: Long,
    val minute: Int? = null,
    val txnId: String? = null,
)

/**
 * The few things that can't be worked out from the records themselves. Kept on the phone,
 * shown only to the user in Settings, never sent.
 */
@Serializable
data class LocalStats(
    /** Seconds from opening an expense to saving, last 50. */
    val captureSecs: List<Int> = emptyList(),
    /** Safe-to-spend forecasts to check later: what we expected the jar to hold on a day. */
    val forecastChecks: List<ForecastCheck> = emptyList(),
)

@Serializable
data class ForecastCheck(val madeOn: Long, val forDay: Long, val expected: Double, val actual: Double? = null)

@Serializable
data class Audit(val at: Long, val event: String)

/** Spending you can't skip. Budgets in these categories are kept aside in Safe to spend. */
val essentialCategories = setOf("Food", "Groceries", "Transport", "Load & data", "Rent", "Health", "Family", "Education")

object Categories {
    val expense = listOf(
        "Food", "Groceries", "Transport", "Bills", "Load & data", "Rent", "Shopping",
        "Health", "Fun", "Family", "Education", "Loan payment", "Savings", "Others",
    )
    val income = listOf("Allowance", "Salary", "Projects", "Sales", "Gift", "Refund", "Others")
}
