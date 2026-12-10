package app.bitz.data

import kotlinx.serialization.Serializable

/**
 * What a jar looks like: the classic jar or one of five bottles. Every shape holds coins the same way.
 * (1.15.0 briefly had a PIGGY shape; data naming it loads as the classic jar, see Repo.json.)
 */
@Serializable
enum class JarShape(val label: String) {
    JAR("Jar"), BOTTLE("Soda"), MILK("Milk"), FLASK("Flask"), TALL("Tall"), SQUARE("Square");
    val isBottle get() = this != JAR
}

/**
 * Money you look after that isn't yours to spend: a council or org treasury, a class fund, a
 * paluwagan pot. Each has its own records and balance, kept apart from your own jar, so it never
 * shows up in your spending, plan, safe-to-spend or analytics.
 */
@Serializable
data class OtherJar(
    val id: String = newId(),
    val name: String,
    val shape: JarShape = JarShape.JAR,
    val lid: LidStyle = LidStyle.ORANGE,
    /** The amount at which it shows as full. */
    val full: Double = 10_000.0,
    /** Money already in it when it was made. */
    val opening: Double = 0.0,
    val entries: List<JarEntry> = emptyList(),
    val createdEpochDay: Long = today(),
)

/** Money in or out of an [OtherJar]. A mistake is undone with a reversal, never edited away. */
@Serializable
data class JarEntry(
    val id: String = newId(),
    val epochDay: Long,
    val amount: Double,
    val type: TxnType,
    val note: String = "",
    val minute: Int? = null,
    /** This entry reverses the entry with that id. */
    val reversalOf: String? = null,
)

/** The balance, from the opening amount and every entry, in whole centavos (the entries are the record). */
fun OtherJar.balanceCents(): Long = opening.cents() + entries.sumOf { if (it.type == TxnType.IN) it.amount.cents() else -it.amount.cents() }
val OtherJar.balance: Double get() = balanceCents() / 100.0
fun OtherJar.reversedIds(): Set<String> = entries.mapNotNullTo(HashSet()) { it.reversalOf }

/** Money in and out of [j] this month (reversed entries and their reversals left out). */
fun OtherJar.monthFlow(now: Long = today()): Pair<Double, Double> {
    val from = now.date().withDayOfMonth(1).toEpochDay()
    val rev = reversedIds()
    val live = entries.filter { it.epochDay in from..now && it.reversalOf == null && it.id !in rev }
    return live.filter { it.type == TxnType.IN }.sumOf { it.amount.cents() } / 100.0 to
        live.filter { it.type == TxnType.OUT }.sumOf { it.amount.cents() } / 100.0
}

sealed interface JarResult {
    data class Done(val data: AppData) : JarResult
    data class Rejected(val message: String) : JarResult
}

/** A new jar: needs a name; the opening amount can't be negative. */
fun AppData.addOtherJar(name: String, shape: JarShape, opening: Double, full: Double? = null): JarResult {
    val n = name.trim()
    if (n.isEmpty()) return JarResult.Rejected("Give it a name.")
    if (opening < 0 || opening.isNaN()) return JarResult.Rejected("The starting amount can't be below zero.")
    if (otherJars.any { it.name.equals(n, ignoreCase = true) }) return JarResult.Rejected("You already have a jar called $n.")
    val f = full?.takeIf { it > 0 } ?: maxOf(1000.0, kotlin.math.ceil(opening * 1.5 / 500) * 500)
    return JarResult.Done(copy(otherJars = otherJars + OtherJar(name = n.take(24), shape = shape, opening = opening, full = f)))
}

/** Money in or out of another jar. Above zero; out never more than it holds. */
fun AppData.addJarEntry(jarId: String, type: TxnType, amount: Double, note: String, day: Long = today(), minute: Int? = nowMinute()): JarResult {
    val j = otherJars.find { it.id == jarId } ?: return JarResult.Rejected("That jar isn't there any more.")
    val c = amount.cents()
    if (amount.isNaN() || c <= 0) return JarResult.Rejected("Enter an amount above zero.")
    if (type == TxnType.OUT && c > j.balanceCents()) return JarResult.Rejected("${j.name} only has ${money(j.balance, settings.currency)}.")
    val e = JarEntry(epochDay = day, amount = c / 100.0, type = type, note = note.trim().take(60), minute = minute)
    return JarResult.Done(copy(otherJars = otherJars.map { if (it.id == jarId) it.copy(entries = listOf(e) + it.entries) else it }))
}

/** Undoes an entry by recording its opposite. Once only; a reversal can't itself be reversed. */
fun AppData.reverseJarEntry(jarId: String, entryId: String, day: Long = today()): JarResult {
    val j = otherJars.find { it.id == jarId } ?: return JarResult.Rejected("That jar isn't there any more.")
    val e = j.entries.find { it.id == entryId } ?: return JarResult.Rejected("That entry isn't there any more.")
    if (e.reversalOf != null || e.id in j.reversedIds()) return JarResult.Rejected("That's already been reversed.")
    // Reversing money that came in takes it back out: only if it's still there.
    if (e.type == TxnType.IN && e.amount.cents() > j.balanceCents()) return JarResult.Rejected("${j.name} doesn't have enough left to reverse that.")
    val r = JarEntry(epochDay = day, amount = e.amount, type = if (e.type == TxnType.IN) TxnType.OUT else TxnType.IN,
        note = "Reversed: ${e.note.ifBlank { if (e.type == TxnType.IN) "money in" else "money out" }}".take(60), minute = nowMinute(), reversalOf = e.id)
    return JarResult.Done(copy(otherJars = otherJars.map { if (it.id == jarId) it.copy(entries = listOf(r) + it.entries) else it }))
}
