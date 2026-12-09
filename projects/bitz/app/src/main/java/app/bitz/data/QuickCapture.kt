package app.bitz.data

/** A spend the user records often: one tap fills the form. */
data class Template(val category: String, val amount: Double, val note: String) {
    val label: String get() = (note.ifBlank { category }) + " " + amount.plainAmount()
}

private fun Double.plainAmount(): String = if (this % 1.0 == 0.0) "%.0f".format(this) else "%.2f".format(this)

/** Quick amounts when recording an expense: small cash spends are the most common. */
val quickAmounts = listOf(10.0, 20.0, 50.0, 100.0)

/** Everyday entries the user typed themselves (not payments, savings or transfers). */
private fun AppData.manualSpends(now: Long, days: Int): List<Txn> =
    txns.filter { it.epochDay in (now - days)..now && isEveryday(it) }

/** [all] with the categories used most in the last 30 days first; the rest keep their order. */
fun AppData.categoriesByUse(all: List<String>, now: Long = today()): List<String> {
    val counts = manualSpends(now, 30).groupingBy { it.category }.eachCount()
    return all.withIndex().sortedWith(compareByDescending<IndexedValue<String>> { counts[it.value] ?: 0 }.thenBy { it.index }).map { it.value }
}

/** Spends repeated at least twice in the last 60 days (same category, amount and note), most frequent first. */
fun AppData.templates(now: Long = today(), max: Int = 4): List<Template> =
    manualSpends(now, 60)
        .groupBy { Triple(it.category, it.amount, it.note.trim().lowercase()) }
        .filter { it.value.size >= 2 }
        .entries
        .sortedWith(compareByDescending<Map.Entry<Triple<String, Double, String>, List<Txn>>> { it.value.size }
            .thenByDescending { e -> e.value.maxOf { it.epochDay } })
        .take(max)
        .map { (k, v) -> Template(k.first, k.second, v.first().note.trim()) }

/** The last spend the user typed, for "Same as last". */
fun AppData.lastSpend(): Txn? = txns.filter { isEveryday(it) }.maxWithOrNull(compareBy<Txn> { it.epochDay }.thenBy { it.minute ?: -1 })

/** Keeps the last 50 capture times, on this device only. */
fun LocalStats.withCapture(secs: Int): LocalStats =
    copy(captureSecs = (captureSecs + secs.coerceIn(1, 600)).takeLast(50))

/** Median seconds to record a spend, or null with fewer than 3 samples. */
val LocalStats.medianCaptureSecs: Int?
    get() = captureSecs.takeIf { it.size >= 3 }?.sorted()?.let { it[it.size / 2] }

/** The optional evening recap: what was recorded today and what's safe from here. No guilt, one line each. */
data class Recap(val title: String, val body: String)

fun AppData.recap(now: Long = today()): Recap {
    val cur = settings.currency
    val todays = txns.filter { it.epochDay == now && isEveryday(it) }
    val s = safeToSpend(now)
    val tomorrow = upcoming(1).filter { it.epochDay == now + 1 }
    val dueLine = if (tomorrow.isNotEmpty()) " Due tomorrow: ${tomorrow.joinToString { it.title }} (${money(tomorrow.sumOf { it.amount }, cur)})." else ""
    val safeLine = if (s.short > 0) "You're ${money(s.short, cur)} short for what's due ${s.untilText}."
        else "You can spend about ${money(s.perDay, cur)} a day ${s.untilText}."
    return if (todays.isEmpty()) Recap("Anything to add from today?",
        "Nothing recorded today. If you spent something, it takes a few seconds. If not, nice. $safeLine$dueLine")
    else Recap("Today: ${money(todays.sumOf { it.amount }, cur)} in ${todays.size} entr${if (todays.size == 1) "y" else "ies"}",
        "$safeLine$dueLine")
}
