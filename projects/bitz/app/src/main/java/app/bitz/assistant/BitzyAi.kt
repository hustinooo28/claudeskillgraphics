package app.bitz.assistant

/**
 * What Bitzy's on-device model is allowed to do, and the checks on what it says. Bitz's own engine
 * ([Bitzy.reply]) stays the only source of figures and the only thing that can suggest a change to
 * your records. The model only:
 * 1. **routes** a question the engine didn't understand to one it does (its answer then comes from the engine),
 * 2. **rewords** an engine answer in your language, kept only if every number is unchanged,
 * 3. answers **general** money questions, kept only if it adds no figures of its own.
 * Anything that fails a check is dropped and the engine's own answer is shown.
 */
object BitzyAi {
    /** Questions the engine answers well; the model picks one of these, or none. */
    val routes = listOf(
        "How much can I spend this week?", "How much did I spend today?", "Is there something I should pay?",
        "How much do I owe?", "How much have I saved?", "Why am I running out of money?", "Will my money last until payday?",
        "How much should I save every month?", "Can I afford it?", "What's in my cart this week?", "What's my streak?",
        "How am I doing this month?", "When will I reach my goal?", "Plan my loans",
    )

    val routePrompt = "You map a user's message to the closest question from a numbered list. Reply with only the number. " +
        "Reply 0 if none fits.\n" + routes.mapIndexed { i, q -> "${i + 1}. $q" }.joinToString("\n")

    const val REWORD_PROMPT = "Rewrite the answer below as Bitzy, a friendly money helper, in 1 to 3 short sentences, in the same language " +
        "as the question (English or Taglish). Keep every number, peso amount and date exactly as written. Do not add any new numbers, " +
        "facts, praise or advice. Never say anything was recorded, paid or saved. Output only the rewritten answer."

    const val GENERAL_PROMPT = "You are Bitzy, a friendly money helper in a budgeting app for students and young workers in the Philippines. " +
        "Answer general money questions in 1 to 3 short sentences, in the same language as the question (English or Taglish). " +
        "You cannot see the user's records. Do not mention any peso amount, number, percentage or date unless the user wrote it. " +
        "If the question needs their records, say they can ask about their spending, loans or savings. " +
        "If it isn't about money, answer kindly in one sentence and steer back to money."

    fun rewordInput(question: String, answer: String) = "Question: $question\nAnswer: $answer"

    /** The route the model picked: one of [routes], or null for "none" or an answer that isn't a number in range. */
    fun parseRoute(out: String?): String? {
        val n = out?.trim()?.let { Regex("^\\D*(\\d{1,2})").find(it)?.groupValues?.get(1)?.toIntOrNull() } ?: return null
        return routes.getOrNull(n - 1)
    }

    private val numberRx = Regex("\\d[\\d,]*(?:\\.\\d+)?")

    /** Every number in [s], commas dropped and trailing ".0"/".00" trimmed, so "₱1,500.00" and "1500" match. */
    fun numbers(s: String): Set<String> = numberRx.findAll(s).map {
        it.value.replace(",", "").let { v -> if (v.contains('.')) v.trimEnd('0').trimEnd('.') else v }
    }.toSet()

    private val claims = Regex("\\b(i|i've|i have|bitzy) (recorded|saved|paid|added|moved|transferred|logged)\\b|\\b(na-record|nai-record|nabayaran ko|na-save ko)\\b", RegexOption.IGNORE_CASE)

    /** Strips "Bitzy:", "Answer:" and quotes a model sometimes puts around its answer. */
    fun clean(out: String): String = out.trim()
        .replace(Regex("^(bitzy|answer|sagot|bitz's answer)\\s*:\\s*", RegexOption.IGNORE_CASE), "")
        .trim().trim('"', '“', '”').trim()

    /**
     * A rewording of [original], or null if it can't be trusted: it must keep every number in the
     * original, add none, claim nothing was done, and stay short.
     */
    fun checkReword(original: String, out: String?): String? {
        val t = out?.let(::clean)?.takeIf { it.isNotBlank() } ?: return null
        if (t.length > original.length * 2 + 80) return null
        if (claims.containsMatchIn(t)) return null
        return t.takeIf { numbers(it) == numbers(original) }
    }

    /** A general answer, or null if it brings in any number the question didn't have, or claims an action. */
    fun checkGeneral(question: String, out: String?): String? {
        val t = out?.let(::clean)?.takeIf { it.isNotBlank() && it.length <= 600 } ?: return null
        if (claims.containsMatchIn(t) || '₱' in t && '₱' !in question) return null
        return t.takeIf { numbers(question).containsAll(numbers(it)) }
    }
}
