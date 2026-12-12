package app.bitz.data

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode

/**
 * A basic four-function calculator (the + menu's Calculator). Exact decimal arithmetic with
 * BigDecimal, never floating point, so ₱0.10 + ₱0.20 is ₱0.30. Immutable: every key returns a new
 * state. It only calculates: nothing is recorded unless the user then records the result.
 */
data class Calc(
    val acc: BigDecimal? = null,
    val op: Char? = null,
    val entry: String = "",
    val error: String? = null,
    /** "=" was just pressed: the next digit starts a new calculation, an operator continues it. */
    val done: Boolean = false,
) {
    /** The big number on screen. */
    val shown: String get() = error ?: grouped(entry.ifEmpty { acc?.let(::plain) ?: "0" })

    /** The line above it: "1,250 × 3". */
    val expression: String get() =
        if (acc != null && op != null) "${grouped(plain(acc))} $op" + (if (entry.isNotEmpty()) " ${grouped(entry)}" else "") else ""

    /** What's on screen as a number (null while showing an error). */
    val value: BigDecimal? get() = if (error != null) null else entry.toBigDecimalOrNull() ?: acc

    /** The sum so far, worked out as you type ("1,250 × 3" → 3,750); null until there's one to work out. */
    val preview: BigDecimal? get() {
        val v = entry.toBigDecimalOrNull() ?: return null
        if (error != null || done || acc == null || op == null) return null
        return compute(acc, op, v).value
    }

    /** The number to use: the sum so far, or what's on screen. */
    val answer: BigDecimal? get() = preview ?: value

    fun key(k: Char): Calc = when (k) {
        in '0'..'9', '.' -> digit(k)
        '+', '−', '×', '÷' -> operator(k)
        '=' -> equals()
        'C' -> Calc()
        '⌫' -> back()
        else -> this
    }

    private fun digit(k: Char): Calc {
        // After "=" or an error a digit starts over.
        val base = if (error != null || done) Calc() else this
        val e = base.entry
        if (e.count { it.isDigit() } >= MAX_DIGITS) return base
        val next = when {
            k == '.' && '.' in e -> e
            k == '.' && e.isEmpty() -> "0."
            k == '.' -> "$e."
            e == "0" -> k.toString()
            '.' in e && e.substringAfter('.').length >= MAX_DECIMALS -> e
            else -> e + k
        }
        return base.copy(entry = next)
    }

    private fun operator(k: Char): Calc {
        if (error != null) return this
        val v = entry.toBigDecimalOrNull()
        // No new number yet: change the operator (or start from what's shown).
        if (v == null) return if (acc == null) copy(acc = BigDecimal.ZERO, op = k, done = false) else copy(op = k, done = false)
        val r = if (acc != null && op != null && !done) compute(acc, op, v) else Result(v)
        return r.error?.let { Calc(error = it) } ?: Calc(acc = r.value, op = k)
    }

    private fun equals(): Calc {
        if (error != null) return this
        val v = entry.toBigDecimalOrNull()
        if (acc == null || op == null || v == null) return if (v != null) Calc(acc = v, done = true) else copy(done = true)
        val r = compute(acc, op, v)
        return r.error?.let { Calc(error = it) } ?: Calc(acc = r.value, done = true)
    }

    private fun back(): Calc = when {
        error != null -> Calc()
        done -> this
        entry.isNotEmpty() -> copy(entry = entry.dropLast(1))
        else -> this
    }

    private class Result(val value: BigDecimal? = null, val error: String? = null)

    companion object {
        const val MAX_DIGITS = 12
        const val MAX_DECIMALS = 6
        private val LIMIT = BigDecimal("1e15")

        private fun compute(a: BigDecimal, op: Char, b: BigDecimal): Result {
            val r = when (op) {
                '+' -> a.add(b)
                '−' -> a.subtract(b)
                '×' -> a.multiply(b)
                '÷' -> if (b.signum() == 0) return Result(error = "Can't divide by 0") else a.divide(b, MathContext(20, RoundingMode.HALF_EVEN))
                else -> b
            }
            if (r.abs() >= LIMIT) return Result(error = "Too big")
            return Result(r.setScale(MAX_DECIMALS, RoundingMode.HALF_EVEN).stripTrailingZeros())
        }

        /** "1250.5" as typed or worked out, without trailing zeros or exponent. */
        fun plain(x: BigDecimal): String = x.stripTrailingZeros().toPlainString().let { if (it == "-0") "0" else it }

        /** "1250.5" → "1,250.5"; a sign and a trailing "." are kept as typed. */
        fun grouped(s: String): String {
            val neg = s.startsWith("-")
            val body = s.removePrefix("-")
            val int = body.substringBefore('.')
            val frac = if ('.' in body) "." + body.substringAfter('.') else ""
            val g = int.reversed().chunked(3).joinToString(",").reversed()
            return (if (neg) "−" else "") + g + frac
        }
    }
}
