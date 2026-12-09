package app.bitz.data

/**
 * How Bitz is working for you, worked out from your own records on this phone.
 * Nothing here is sent anywhere.
 */
data class Metrics(
    /** Days in the last 30 with at least one entry or check-in. */
    val daysRecorded: Int,
    val entriesThisMonth: Int,
    /** Median seconds to add a spend; null with too few samples. */
    val captureSecs: Int?,
    /** Payments recorded and goal deposits this month. */
    val paymentsThisMonth: Int,
    val savesThisMonth: Int,
)

fun AppData.metrics(now: Long = today()): Metrics {
    val from = now - 29
    val days = (txns.filter { it.epochDay in from..now }.map { it.epochDay } + settings.checkIns.filter { it in from..now }).toSet().size
    val ms = monthStart(now)
    val month = txns.filter { it.epochDay in ms..now }
    return Metrics(
        daysRecorded = days,
        entriesThisMonth = month.size,
        captureSecs = stats.medianCaptureSecs,
        paymentsThisMonth = month.count { it.ref?.startsWith("loan:") == true || it.ref?.startsWith("bill:") == true },
        savesThisMonth = goals.sumOf { g -> g.history.count { it.epochDay in ms..now && it.amount > 0 } },
    )
}
