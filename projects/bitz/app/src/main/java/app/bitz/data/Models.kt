package app.bitz.data

import kotlinx.serialization.Serializable
import java.util.UUID

fun newId(): String = UUID.randomUUID().toString().take(12)

@Serializable
enum class AccountKind(val label: String) {
    CASH("Cash"), EWALLET("E-wallet"), BANK("Bank"), SAVINGS("Savings"), CREDIT("Credit line"), OTHER("Other")
}

@Serializable
data class Account(
    val id: String = newId(),
    val name: String,
    val kind: AccountKind = AccountKind.EWALLET,
    /** Linked source key, e.g. "gcash", "gotyme", "shopee", "tiktok" (see link/Sources.kt). */
    val source: String? = null,
    val balance: Double = 0.0,
    /** Only for CREDIT: total limit (e.g. SPayLater limit). */
    val creditLimit: Double = 0.0,
)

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
)

@Serializable
data class Budget(
    val id: String = newId(),
    val category: String,
    val monthlyLimit: Double,
)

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
    val source: String? = null,
    val principal: Double,
    val rateType: RateType = RateType.NONE,
    /** Percent. Monthly for FLAT_MONTHLY, yearly for ANNUAL_AMORTIZED. */
    val ratePct: Double = 0.0,
    val termMonths: Int = 1,
    val firstDueEpochDay: Long,
    /** One-time fees added to the first installment (processing fee etc.). */
    val fees: Double = 0.0,
    /** Installment numbers (0-based) already paid. */
    val paid: List<Int> = emptyList(),
    val note: String = "",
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
    val source: String? = null,
    val done: Boolean = false,
)

@Serializable
data class Deposit(val epochDay: Long, val amount: Double)

@Serializable
data class Goal(
    val id: String = newId(),
    val name: String,
    val target: Double,
    val saved: Double = 0.0,
    val deadlineEpochDay: Long? = null,
    val createdEpochDay: Long = java.time.LocalDate.now().toEpochDay(),
    /** Every add (+) or withdrawal (−), for streaks and milestones. */
    val history: List<Deposit> = emptyList(),
)

@Serializable
enum class OrderPay(val label: String) {
    COD("Cash on delivery"), PAYLATER("Pay later"), PAID("Already paid")
}

@Serializable
enum class OrderStatus(val label: String) { TO_SHIP("To ship"), SHIPPED("On the way"), DELIVERED("Received") }

@Serializable
data class Order(
    val id: String = newId(),
    val item: String,
    val source: String? = null,
    val amount: Double,
    val pay: OrderPay = OrderPay.COD,
    val status: OrderStatus = OrderStatus.TO_SHIP,
    val etaEpochDay: Long? = null,
)

@Serializable
enum class CaptureKind(val label: String) {
    INCOME("Money in"), EXPENSE("Money out"), DUE("Payment due"), ORDER("Order update"), OTHER("Other")
}

/** A money-related notification captured on-device, waiting for the user to confirm. */
@Serializable
data class Capture(
    val id: String = newId(),
    val source: String,
    val text: String,
    val postedAt: Long,
    val amount: Double? = null,
    val kind: CaptureKind = CaptureKind.OTHER,
    val dueEpochDay: Long? = null,
)

@Serializable
data class Settings(
    val currency: String = "₱",
    val remindersOn: Boolean = true,
    val remindDaysBefore: Int = 3,
    /** Sources the user has explicitly consented to capture from (opt-in, per source). */
    val captureSources: List<String> = emptyList(),
    /** When consent was given per source (epoch millis) — kept as a consent record. */
    val consents: Map<String, Long> = emptyMap(),
    val theme: Int = 0, // 0 system, 1 light, 2 dark
    val onboarded: Boolean = false,
    val sounds: Boolean = true,
    val haptics: Boolean = true,
    /** Require fingerprint / face / screen lock to open Bitz. */
    val appLock: Boolean = false,
    /** Re-lock after the app has been in the background this long. */
    val lockAfterSec: Int = 60,
    /** FLAG_SECURE: blocks screenshots and screen recording. */
    val blockScreenshots: Boolean = false,
    /** Check GitHub Releases for a newer Bitz (sends nothing about the user). */
    val autoUpdate: Boolean = true,
)

@Serializable
data class AppData(
    val accounts: List<Account> = emptyList(),
    val txns: List<Txn> = emptyList(),
    val budgets: List<Budget> = emptyList(),
    val debts: List<Debt> = emptyList(),
    val bills: List<Bill> = emptyList(),
    val goals: List<Goal> = emptyList(),
    val orders: List<Order> = emptyList(),
    val inbox: List<Capture> = emptyList(),
    val settings: Settings = Settings(),
    /** Last time something was captured per source (epoch millis). */
    val lastCapture: Map<String, Long> = emptyMap(),
    /** Local-only security log: unlocks, links, unlinks, exports, imports, erase. */
    val audit: List<Audit> = emptyList(),
)

@Serializable
data class Audit(val at: Long, val event: String)

object Categories {
    val expense = listOf(
        "Food", "Groceries", "Transport", "Bills", "Load & data", "Rent", "Shopping",
        "Health", "Fun", "Family", "Education", "Loan payment", "Savings", "Others",
    )
    val income = listOf("Salary", "Freelance", "Business", "Allowance", "Gift", "Refund", "Others")
}
