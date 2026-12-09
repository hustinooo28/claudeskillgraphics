package app.bitz.data

/** The Loans tab at a glance: how much is left, how much is repaid, what's next and when it ends. */
data class DebtSummary(
    val remaining: Double,
    val repaid: Double,
    val next: DueItem?,
    /** Last unpaid installment's date if every installment is paid on schedule; null without loans. */
    val debtFreeDay: Long?,
    val openLoans: Int,
    /** Original principal of the loans still open, in centavos. */
    val principalCents: Long = 0,
    /** Principal actually repaid on those loans (confirmed, or covered by contributions after interest and fees). */
    val principalRepaidCents: Long = 0,
    /** Principal still outstanding on those loans. */
    val outstandingPrincipalCents: Long = 0,
) {
    val total: Double get() = remaining + repaid
    val progress: Float get() = if (total > 0) (repaid / total).toFloat() else 0f
    val principal: Double get() = principalCents.pesos()
    val principalRepaid: Double get() = principalRepaidCents.pesos()
    val outstandingPrincipal: Double get() = outstandingPrincipalCents.pesos()
    /** Share of the principal repaid, 0–1 (never above 1). */
    val principalProgress: Float get() =
        if (principalCents <= 0) 0f else (principalRepaidCents.toDouble() / principalCents).toFloat().coerceIn(0f, 1f)
}

fun AppData.debtSummary(): DebtSummary {
    val open = debts.filter { !it.isCleared() }
    val next = open.flatMap { d ->
        val sched = d.schedule()
        sched.filter { !it.paid }.take(1).map {
            DueItem(DueKind.DEBT, d.id, d.name, "Installment ${it.index + 1} of ${sched.size}", it.left, it.dueEpochDay, d.label, it.index)
        }
    }.minByOrNull { it.epochDay }
    return DebtSummary(
        remaining = open.sumOf { it.remaining() },
        repaid = open.sumOf { it.paidAmount() },
        next = next,
        debtFreeDay = open.mapNotNull { d -> d.schedule().lastOrNull { !it.paid }?.dueEpochDay }.maxOrNull(),
        openLoans = open.size,
        principalCents = open.sumOf { it.principal.cents() },
        principalRepaidCents = open.sumOf { it.principalRepaid().cents() },
        outstandingPrincipalCents = open.sumOf { it.outstandingPrincipal().cents() },
    )
}

/**
 * "What if I pay ₱500 extra?" Extra money covers installments from the end, so the loan ends sooner.
 * Interest savings are only stated when they're certain (a loan with no interest saves none). Providers
 * have different early-payment rules, so for loans with interest the saving is left for the user to check.
 */
data class ExtraPreview(
    val extra: Double,
    val oldDoneDay: Long?,
    val newDoneDay: Long?,
    /** Installments no longer needed. */
    val installmentsSooner: Int,
    /** Known saving (0 for a no-interest loan); null when it depends on the lender's rules. */
    val interestSaved: Double?,
)

fun Debt.extraPaymentPreview(extra: Double): ExtraPreview {
    val unpaid = schedule().filter { !it.paid }
    val oldDone = unpaid.lastOrNull()?.dueEpochDay
    var money = extra
    var covered = 0
    for (i in unpaid.asReversed()) { if (money + 0.005 >= i.left) { money -= i.left; covered++ } else break }
    // Null when the extra clears the whole loan today.
    val newDone = if (covered >= unpaid.size) null else unpaid[unpaid.size - 1 - covered].dueEpochDay
    return ExtraPreview(extra, oldDone, newDone, covered, if (rateType == RateType.NONE) 0.0 else null)
}
