package app.bitz.assistant

import app.bitz.data.*
import java.time.DayOfWeek
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/**
 * Bitzy: the money assistant. Runs entirely on the phone. It reads what you type (English,
 * Filipino and Taglish), works out what you mean, and answers from your own numbers. It never
 * changes anything without you tapping "Do it".
 *
 * It's deliberately not a generative model: every number it says is computed, not guessed.
 */
object Bitzy {

    sealed interface Action {
        val label: String
        data class AddTxn(val type: TxnType, val amount: Double, val category: String, val note: String) : Action {
            override val label get() = if (type == TxnType.IN) "Add to jar" else "Take it out"
        }
        data class Save(val goalId: String, val goalName: String, val amount: Double) : Action {
            override val label get() = "Save it"
        }
        data class NewGoal(val name: String, val target: Double, val deadline: Long?) : Action {
            override val label get() = "Start this goal"
        }
        data class Pay(val item: DueItem) : Action { override val label get() = "Pay from jar" }
        data class Open(val where: String, override val label: String) : Action
        data class UsePayPlan(val plan: PayPlan) : Action { override val label get() = "Use this plan" }
        /** Same as ticking it on Home: pays the loan/bill or fills the goal from the jar. */
        data class Check(val item: CheckOff) : Action {
            override val label get() = if (item.kind == CheckOff.Kind.GOAL) "Yes, I saved it" else "Yes, I paid it"
        }
    }

    data class Reply(val text: String, val action: Action? = null, val chips: List<String> = emptyList())

    val starters = listOf(
        "Is there something I should pay?", "How much did I spend today?", "How much can I spend this week?",
        "Why am I running out of money?", "Will my money last until payday?", "How much should I save every month?",
        "Did I repay something?", "How much do I owe?", "How much have I saved?", "Spent 150 on lunch",
        "Can I afford ₱2,000 shoes?", "Plan my loans in 6 months", "When will I reach my goal?", "How am I doing this month?",
    )

    /** Starter questions that fit this person's data right now, most useful first. */
    fun suggestions(data: AppData, now: Long = today()): List<String> {
        val out = ArrayList<String>()
        if (data.checkOffs(now).isNotEmpty()) out += "Is there something I should pay?"
        out += "How much did I spend today?"
        out += "How much can I spend this week?"
        if (data.debts.any { !it.isCleared() }) { out += "How much do I owe?"; out += "Did I repay something?" }
        if (data.goals.isNotEmpty()) out += "How much have I saved?"
        out += listOf("Will my money last until payday?", "Why am I running out of money?", "How much should I save every month?")
        return out.distinct()
    }

    private enum class Intent { SPENT, PAID, TODO, MARK, OWE, SAVED, PAYPLAN, HOW_MUCH, WHY, WEEK, LAST, HELP, SPEND, INCOME, SAVE, AFFORD, TODAY, GOAL_WHEN, DUE, MONTH, JAR, TIPS, PLAN, THANKS, UNKNOWN }

    fun reply(input: String, data: AppData, now: Long = today()): Reply {
        val t = fixTypos(normalize(input))
        val amount = amountIn(t)
        val mark = if (amount == null || markWords(t)) payableFor(t, data, now) else null
        return when (intentOf(t, amount, mark != null && markWords(t))) {
            Intent.SPENT -> spent(t, data, now)
            Intent.PAID -> paid(t, data, now)
            Intent.TODO -> toDo(data, now)
            Intent.MARK -> markPaid(mark!!, data)
            Intent.OWE -> owe(data, now)
            Intent.SAVED -> saved(data, now)
            Intent.PAYPLAN -> payPlan(t, data, now)
            Intent.HELP -> help(data)
            Intent.THANKS -> Reply(pick(now, "Anytime! Bit by bit.", "Walang anuman! Keep filling that jar.", "You got this."), chips = listOf("How much can I spend today?"))
            Intent.SPEND -> logSpend(t, amount!!, data)
            Intent.INCOME -> logIncome(t, amount!!, data)
            Intent.SAVE -> save(t, amount, data)
            Intent.AFFORD -> afford(t, amount!!, data, now)
            Intent.HOW_MUCH -> howMuch(data, now)
            Intent.WHY -> why(data, now)
            Intent.WEEK -> week(data, now)
            Intent.LAST -> last(data, now)
            Intent.TODAY -> today(data, now)
            Intent.GOAL_WHEN -> goalWhen(t, data, now)
            Intent.DUE -> due(data, now)
            Intent.MONTH -> month(data, now)
            Intent.JAR -> jar(data)
            Intent.TIPS -> tips(data, now)
            Intent.PLAN -> plan(data)
            Intent.UNKNOWN -> unknown(t, data, now)
        }
    }

    // ---------- understanding ----------

    internal fun normalize(s: String): String = s.lowercase()
        .replace('’', '\'')
        .replace(Regex("[!?.,;:]+(?=\\s|$)"), " ")
        .replace(Regex("\\s+"), " ").trim()

    /** "₱1,250", "1250", "1.5k", "2k", "php 300", "300 pesos" → amount. */
    internal fun amountIn(t: String): Double? {
        val m = Regex("(?:₱|php|p)?\\s?(\\d{1,3}(?:,\\d{3})+|\\d+)(\\.\\d+)?\\s?(k|thousand|libo)?\\b").findAll(t)
            .map { mr ->
                val whole = mr.groupValues[1].replace(",", "")
                val n = (whole + mr.groupValues[2]).toDoubleOrNull() ?: return@map null
                if (mr.groupValues[3].isNotEmpty()) n * 1000 else n
            }.filterNotNull().filter { it > 0 }.toList()
        return m.maxOrNull()
    }

    private fun has(t: String, vararg words: String) = words.any { w ->
        if (w.contains(' ')) t.contains(w) else Regex("\\b${Regex.escape(w)}\\b").containsMatchIn(t)
    }

    private fun intentOf(t: String, amount: Double?, mark: Boolean): Intent = when {
        has(t, "thanks", "thank you", "salamat", "ty") -> Intent.THANKS
        // Asking about the past comes before "how much can I spend": "how much did I spend today?"
        amount == null && has(t, "did i spend", "did i spent", "have i spent", "i spent", "i've spent", "ive spent", "spent so far",
            "much spent", "did i use", "nagastos", "gastos ko", "what did i buy", "my spending", "where did i spend", "did i waste",
            "much have i spent", "i spend today", "i spend yesterday", "i spend this", "i spend last") &&
            !has(t, "can i", "should i", "pwede") -> Intent.SPENT
        amount == null && has(t, "did i pay", "did i repay", "have i paid", "have i repaid", "did i already pay", "paid already",
            "repaid", "nabayaran", "nagbayad ba", "bayad na ba", "did i settle", "what did i pay", "my payments", "did i pay anything",
            "payments so far", "paid so far") -> Intent.PAID
        mark -> Intent.MARK
        has(t, "should i pay", "should pay", "need to pay", "have to pay", "what to pay", "what do i pay", "anything to pay", "something to pay",
            "what should i do", "to do", "todo", "to-do", "dapat bayaran", "kailangan bayaran", "what's next", "whats next", "what now",
            "anything due", "pay next", "pay first", "pending", "what do i need", "is there something", "is there anything", "unpaid",
            "hindi pa bayad", "di pa bayad") -> Intent.TODO
        amount == null && has(t, "how much do i owe", "how much i owe", "total debt", "my debt", "my debts", "utang ko", "magkano utang",
            "how much debt", "do i owe", "owe in total", "how much is left on my loans", "left to pay", "debt free", "debt-free", "loan-free") &&
            !has(t, "plan", "in ", "within", "by ") -> Intent.OWE
        amount == null && has(t, "how much have i saved", "how much did i save", "have i saved", "my savings", "total savings", "naipon",
            "ipon ko", "saved so far", "how much i saved", "how much is saved", "how are my goals", "my goals") -> Intent.SAVED
        has(t, "afford", "kaya ko ba", "kaya ba", "can i buy", "should i buy", "pwede ba bumili", "can i get") && amount != null -> Intent.AFFORD
        has(t, "why am i running out", "running out of money", "why am i broke", "where does my money go", "where did my money go",
            "where is my money going", "why no money", "bakit ubos", "bakit wala na", "bakit laging ubos", "saan napunta", "naubos") -> Intent.WHY
        has(t, "will my money last", "will i run out", "run out", "last until", "last till", "aabot ba", "forecast", "until payday",
            "until my allowance", "before payday") -> Intent.LAST
        has(t, "this week", "ngayong linggo", "for the week") && has(t, "spend", "gastos", "gastusin", "budget", "can i") -> Intent.WEEK
        has(t, "how much should i save", "how much can i save", "how much to save", "how much should i put", "magkano dapat ipon",
            "magkano ipon", "magkano ang ipon", "magkano itatabi", "how much do i save", "save every month", "save each month", "save per month", "save monthly") -> Intent.HOW_MUCH
        amount != null && has(t, "spent", "spend", "bought", "paid for", "gastos", "nagastos", "gumastos", "bumili", "binili", "nagbayad", "used", "lost") -> Intent.SPEND
        amount != null && has(t, "got", "received", "earned", "receive", "income", "allowance", "baon", "salary", "sweldo", "sahod", "kita", "paid me", "bigay", "binigyan", "padala", "sold", "benta") -> Intent.INCOME
        has(t, "save", "ipon", "mag-ipon", "itabi", "put", "add") && (amount != null || has(t, "goal")) && !has(t, "how") -> Intent.SAVE
        has(t, "spend today", "can i spend", "pwede gastusin", "budget today", "for today", "today", "ngayon") -> Intent.TODAY
        has(t, "when", "kailan", "reach", "finish", "matapos", "abot") && (has(t, "goal") || has(t, "reach", "finish")) -> Intent.GOAL_WHEN
        has(t, "repayment plan", "payment plan", "pay plan", "payoff", "pay off", "debt free", "debt-free", "optimize", "optimise",
            "plan my loans", "plan my loan", "plano sa utang", "bayaran utang", "bayaran ang utang", "faster", "mabayaran") &&
            (has(t, "loan", "loans", "utang", "debt", "payment", "pay", "plan", "bayaran", "mabayaran")) -> Intent.PAYPLAN
        has(t, "due", "bills", "bill", "loan", "loans", "utang", "bayaran", "babayaran", "owe", "installment") -> Intent.DUE
        has(t, "month", "buwan", "summary", "report", "how am i doing", "kumusta ako", "overview") -> Intent.MONTH
        has(t, "jar", "balance", "how much do i have", "magkano pera", "pera ko", "how much money") -> Intent.JAR
        has(t, "tip", "tips", "advice", "save more", "how to save", "paano mag-ipon", "help me save") -> Intent.TIPS
        has(t, "plan", "week", "linggo", "weekly", "set aside") -> Intent.PLAN
        has(t, "hi", "hello", "hey", "help", "kumusta", "musta", "what can you do", "yo") -> Intent.HELP
        amount != null && categoryOf(t) != null -> Intent.SPEND
        else -> Intent.UNKNOWN
    }

    private val categoryWords = linkedMapOf(
        "Food" to listOf("lunch", "dinner", "breakfast", "food", "kain", "ulam", "merienda", "snack", "snacks", "coffee", "kape", "milk tea", "milktea", "jollibee", "mcdo", "chowking", "burger", "pizza", "rice", "drinks", "meal"),
        "Transport" to listOf("grab", "jeep", "jeepney", "tricycle", "trike", "mrt", "lrt", "bus", "taxi", "angkas", "joyride", "fare", "pamasahe", "gas", "gasolina", "parking", "uber", "commute"),
        "Load & data" to listOf("load", "data", "globe", "smart", "dito", "tnt", "promo"),
        "Groceries" to listOf("grocery", "groceries", "palengke", "market", "puregold", "supermarket", "7-eleven", "711", "sari-sari"),
        "Bills" to listOf("bill", "meralco", "electric", "kuryente", "water", "tubig", "internet", "wifi", "pldt", "converge"),
        "Rent" to listOf("rent", "upa", "boarding", "dorm"),
        "Education" to listOf("tuition", "school", "books", "book", "project", "printing", "print", "school supplies", "uniform"),
        "Shopping" to listOf("shopee", "lazada", "tiktok", "clothes", "damit", "shoes", "sapatos", "bag", "shirt", "online"),
        "Health" to listOf("medicine", "gamot", "doctor", "hospital", "clinic", "vitamins", "checkup", "dentist"),
        "Fun" to listOf("movie", "sine", "netflix", "spotify", "game", "games", "gala", "concert", "bar", "inuman", "date"),
        "Family" to listOf("family", "pamilya", "nanay", "tatay", "mama", "papa", "kapatid", "lola", "lolo"),
    )

    internal fun categoryOf(t: String): String? = categoryWords.entries.firstOrNull { (_, ws) -> ws.any { has(t, it) } }?.key

    /** The words after "on"/"for"/"sa", used as a note: "spent 150 on chicken joy" → "Chicken joy". */
    private fun noteOf(t: String): String {
        val m = Regex("\\b(?:on|for|sa|para sa)\\s+([a-z][a-z0-9 '\\-]{1,30})").find(t) ?: return ""
        return m.groupValues[1].replace(Regex("\\b(today|kanina|yesterday|kahapon|lang|po)\\b"), "").trim()
            .replaceFirstChar { it.uppercase() }
    }

    // ---------- typos ----------

    /** Words Bitzy listens for. An unknown word one letter away from exactly one of these is read as it. */
    private val vocab: Set<String> by lazy {
        (listOf(
            "did", "spend", "spent", "spending", "today", "yesterday", "week", "month", "last", "this", "pay", "paid", "repay",
            "repaid", "owe", "loan", "loans", "bill", "bills", "due", "save", "saved", "saving", "savings", "goal", "goals",
            "afford", "money", "payday", "allowance", "salary", "budget", "should", "something", "anything", "have", "what",
            "when", "why", "where", "running", "jar", "balance", "income", "plan", "payment", "payments", "installment",
            "debt", "utang", "ipon", "gastos", "nagastos", "bayaran", "need", "next", "tips", "help", "enough", "until",
            "thanks", "much", "already", "there", "pending", "unpaid", "reach", "summary", "forecast", "spare",
        ) + categoryWords.values.flatten().filter { ' ' !in it }).toSet()
    }
    /** Ordinary words that must never be "corrected" into one of the above (will → bill, day → pay). */
    private val known = setOf(
        "i", "a", "an", "the", "my", "me", "you", "your", "it", "is", "am", "are", "was", "be", "do", "does", "can", "will",
        "would", "could", "to", "for", "on", "in", "of", "and", "or", "so", "any", "get", "got", "buy", "new", "all", "by",
        "with", "from", "at", "not", "no", "yes", "ok", "okay", "how", "day", "days", "say", "way", "may", "fill", "feel",
        "sa", "ang", "ng", "ko", "ba", "na", "po", "lang", "ako", "mo", "kung", "pa", "ka", "si", "ni", "and", "much", "more",
        "less", "too", "now", "out", "per", "each", "every", "still", "yet", "if", "but", "just", "want", "like", "know",
        "go", "use", "used", "make", "made", "one", "two", "far", "left", "many", "who", "which", "that", "then", "than",
        "some", "same", "time", "times", "times", "well", "good", "bad", "lot", "lots", "kaya", "wala", "meron", "ito",
    )

    private fun close(a: String, b: String): Boolean {
        if (kotlin.math.abs(a.length - b.length) > 1) return false
        // Damerau–Levenshtein distance ≤ 1.
        val n = a.length; val m = b.length
        val d = Array(n + 1) { IntArray(m + 1) }
        for (i in 0..n) d[i][0] = i
        for (j in 0..m) d[0][j] = j
        for (i in 1..n) for (j in 1..m) {
            val c = if (a[i - 1] == b[j - 1]) 0 else 1
            d[i][j] = minOf(d[i - 1][j] + 1, d[i][j - 1] + 1, d[i - 1][j - 1] + c)
            if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) d[i][j] = minOf(d[i][j], d[i - 2][j - 2] + 1)
        }
        return d[n][m] <= 1
    }

    /** "how much fid i spend" → "how much did i spend". Leaves amounts, names and anything ambiguous alone. */
    internal fun fixTypos(t: String): String = t.split(' ').joinToString(" ") { w ->
        if (w.length < 3 || w in vocab || w in known || w.any { it.isDigit() } || !w.all { it.isLetter() }) w
        else vocab.filter { close(w, it) }.singleOrNull() ?: w
    }

    // ---------- periods and names ----------

    internal data class Span(val label: String, val from: Long, val to: Long, val prevFrom: Long, val prevTo: Long)

    internal fun spanIn(t: String, now: Long): Span? {
        val mon = weekStart(now)
        val ms = monthStart(now); val lms = monthStart(addMonths(now, -1))
        val dom = now - ms
        return when {
            has(t, "yesterday", "kahapon") -> Span("yesterday", now - 1, now - 1, now - 2, now - 2)
            has(t, "last week", "nakaraang linggo", "past week") -> Span("last week", mon - 7, mon - 1, mon - 14, mon - 8)
            has(t, "last month", "nakaraang buwan", "past month") -> Span("last month", lms, ms - 1, monthStart(addMonths(now, -2)), lms - 1)
            has(t, "this month", "month", "buwan", "monthly") -> Span("this month", ms, now, lms, minOf(lms + dom, ms - 1))
            has(t, "this week", "week", "linggo", "weekly") -> Span("this week", mon, now, mon - 7, now - 7)
            has(t, "today", "ngayon", "kanina", "so far") -> Span("today", now, now, now - 7, now - 7)
            else -> null
        }
    }

    private val nameNoise = setOf("loan", "loans", "plan", "bill", "bills", "the", "on", "my", "for", "and", "of", "to", "installment", "fund", "pay", "later", "card")

    /** Words of a loan, bill or goal name that someone would actually type ("SPayLater", "Netflix", "phone"). */
    private fun nameWords(name: String) = normalize(name).split(' ', '-', '/').filter { it.length >= 3 && it !in nameNoise } +
        listOf(normalize(name).replace(" ", "")).filter { it.length >= 4 }

    private fun markWords(t: String) = has(t, "paid", "nagbayad", "binayaran", "i paid", "i already paid", "already paid", "i've paid", "ive paid", "just paid",
        "nagbayad na", "bayad na", "nabayaran ko", "paid off", "i settled", "settled", "paid my", "paid the", "paid na")

    /** The loan or bill named in [t], as a check-off for its next payment. */
    private fun payableFor(t: String, data: AppData, now: Long): CheckOff? {
        val open = data.checkOffs(now).filter { it.kind != CheckOff.Kind.GOAL }
        open.firstOrNull { c -> nameWords(c.name).any { has(t, it) } }?.let { return it }
        for (d in data.debts) {
            if (nameWords(d.name).none { has(t, it) }) continue
            val sched = d.schedule()
            val i = sched.firstOrNull { !it.paid } ?: continue
            return CheckOff("loan:${d.id}:${i.index}", CheckOff.Kind.LOAN, d.id, i.index, d.name, i.amount,
                "Did you pay ${d.name}?", "Due ${i.dueEpochDay.pretty()}", i.dueEpochDay < now, i.dueEpochDay)
        }
        for (b in data.bills) {
            if (b.done || nameWords(b.name).none { has(t, it) }) continue
            return CheckOff("bill:${b.id}:${b.dueEpochDay}", CheckOff.Kind.BILL, b.id, -1, b.name, b.amount,
                "Did you pay ${b.name}?", "Due ${b.dueEpochDay.pretty()}", b.dueEpochDay < now, b.dueEpochDay)
        }
        return null
    }

    private fun spentIn(data: AppData, from: Long, to: Long, category: String? = null) = data.txns.filter {
        it.type == TxnType.OUT && it.epochDay in from..to && it.category !in notSpending && (category == null || it.category == category)
    }

    // ---------- answers about what already happened ----------

    private fun spent(t: String, data: AppData, now: Long): Reply {
        val span = spanIn(t, now) ?: Span("today", now, now, now - 7, now - 7)
        val cat = categoryOf(t)?.takeIf { c -> !has(t, "bills") || c == "Bills" }
        val list = spentIn(data, span.from, span.to, cat)
        val total = list.sumOf { it.amount }
        val what = if (cat != null) " on ${cat.lowercase()}" else ""
        val loanPaid = data.txns.filter { it.type == TxnType.OUT && it.category == "Loan payment" && it.epochDay in span.from..span.to }.sumOf { it.amount }
        val chips = listOf("How much can I spend this week?", "Why am I running out of money?")
        if (total == 0.0) return Reply(
            "You haven't logged any spending$what ${span.label}." +
                (if (span.label == "today") " A no-spend day so far. Nice!" else "") +
                (if (loanPaid > 0) " (${m(loanPaid, data)} went to loans, which I count separately.)" else "") +
                "\nIf you did spend, tell me like \"spent 85 on jeep\".",
            chips = chips,
        )
        val lines = mutableListOf("You spent ${m(total, data)}$what ${span.label} across ${list.size} ${if (list.size == 1) "entry" else "entries"}.")
        if (cat == null) {
            val byCat = list.groupBy { it.category }.mapValues { (_, v) -> v.sumOf { it.amount } }.entries.sortedByDescending { it.value }
            if (byCat.size > 1) lines += "Most went to " + byCat.take(3).joinToString(", ") { "${it.key} ${m(it.value, data)}" } + "."
        }
        val big = list.maxByOrNull { it.amount }!!
        if (list.size > 1) lines += "Biggest: ${big.note.ifBlank { big.category }}, ${m(big.amount, data)} (${big.epochDay.ago()})."
        val before = spentIn(data, span.prevFrom, span.prevTo, cat).sumOf { it.amount }
        if (before > 0) {
            val pct = ((total - before) / before * 100).toInt()
            val vs = when (span.label) { "today" -> "the same day last week"; "yesterday" -> "the day before"; "this week" -> "the same days last week"
                "this month" -> "the same days last month"; else -> "the one before" }
            lines += when {
                pct >= 10 -> "That's $pct% more than $vs (${m(before, data)})."
                pct <= -10 -> "That's ${-pct}% less than $vs (${m(before, data)}). Nice!"
                else -> "About the same as $vs."
            }
        }
        if (loanPaid > 0) lines += "Not counting ${m(loanPaid, data)} paid to loans."
        return Reply(lines.joinToString(" "), Action.Open("analysis", "See where it went"), chips)
    }

    private fun paid(t: String, data: AppData, now: Long): Reply {
        // A named loan: "did I pay SPayLater?"
        data.debts.firstOrNull { d -> nameWords(d.name).any { has(t, it) } }?.let { d ->
            val sched = d.schedule()
            val done = sched.count { it.paid }
            val next = sched.firstOrNull { !it.paid }
            val last = data.txns.filter { it.category == "Loan payment" && it.note.startsWith(d.name) }.maxByOrNull { it.epochDay }
            val head = when {
                next == null -> "Yes, ${d.name} is fully paid. All ${sched.size} payments done."
                done == 0 -> "Not yet. No payments on ${d.name} are marked paid."
                else -> "You've paid $done of ${sched.size} on ${d.name}" + (last?.let { ", the last one ${it.epochDay.ago()} (${m(it.amount, data)})" } ?: "") + "."
            }
            val tail = next?.let { " Next: ${m(it.amount, data)}, " + if (it.dueEpochDay < now) "late since ${it.dueEpochDay.pretty()}." else "due ${it.dueEpochDay.relative()}." } ?: ""
            val action = next?.let { Action.Check(CheckOff("loan:${d.id}:${it.index}", CheckOff.Kind.LOAN, d.id, it.index, d.name, it.amount, "", "", it.dueEpochDay < now, it.dueEpochDay)) }
            return Reply(head + tail, action?.takeIf { next.dueEpochDay <= now + 14 }, listOf("Is there something I should pay?", "How much do I owe?"))
        }
        val billNames = data.bills.map { it.name }.toSet()
        val from = now - 30
        val pays = data.txns.filter { it.type == TxnType.OUT && it.epochDay in from..now && (it.category == "Loan payment" || it.note in billNames) }
            .sortedByDescending { it.epochDay }
        val todo = data.checkOffs(now).filter { it.kind != CheckOff.Kind.GOAL }
        val parts = mutableListOf<String>()
        parts += if (pays.isEmpty()) "I don't see any loan or bill payments in the last 30 days."
        else "In the last 30 days you paid ${m(pays.sumOf { it.amount }, data)}:\n" +
            pays.take(4).joinToString("\n") { "• ${it.note.substringBefore(" · ").ifBlank { it.category }}: ${m(it.amount, data)} (${it.epochDay.ago()})" }
        parts += if (todo.isEmpty()) "Nothing else is due this week." else
            "Still to pay this week:\n" + todo.take(3).joinToString("\n") { "• ${it.name}: ${m(it.amount, data)}, ${it.sub.substringBefore(" · ").replaceFirstChar { c -> c.lowercase() }}" }
        return Reply(parts.joinToString("\n"), todo.firstOrNull()?.let { Action.Check(it) },
            todo.drop(1).take(2).map { "I paid ${it.name}" } + "How much do I owe?")
    }

    private fun toDo(data: AppData, now: Long): Reply {
        val all = data.checkOffs(now)
        if (all.isEmpty()) {
            val next = data.upcoming(60).firstOrNull()
            return Reply("You're all caught up: nothing due this week and this week's goal money is in." +
                (next?.let { " Next up: ${it.title}, ${m(it.amount, data)} ${it.epochDay.relative()}." } ?: ""),
                chips = listOf("How much can I spend this week?", "How much have I saved?"))
        }
        val pays = all.filter { it.kind != CheckOff.Kind.GOAL }
        val goals = all.filter { it.kind == CheckOff.Kind.GOAL }
        val lines = mutableListOf<String>()
        if (pays.isNotEmpty()) lines += "To pay (${m(pays.sumOf { it.amount }, data)}):\n" +
            pays.joinToString("\n") { "• ${it.name}: ${m(it.amount, data)}, ${it.sub.substringBefore(" · ").replaceFirstChar { c -> c.lowercase() }}" }
        if (goals.isNotEmpty()) lines += "To save this week:\n" + goals.joinToString("\n") { "• ${it.name}: ${m(it.amount, data)}" }
        val total = all.sumOf { it.amount }
        lines += if (data.jar.balance >= total) "Your jar (${m(data.jar.balance, data)}) covers all of it. Did you already do the first one?"
        else "Your jar has ${m(data.jar.balance, data)}, so pay what's due first and save the rest when money comes in."
        return Reply(lines.joinToString("\n"), Action.Check(all.first()),
            all.drop(1).take(3).map { if (it.kind == CheckOff.Kind.GOAL) "Save ${it.amount.toLong()} to ${it.name}" else "I paid ${it.name}" })
    }

    private fun markPaid(c: CheckOff, data: AppData): Reply = Reply(
        "${c.name}: ${m(c.amount, data)}" + (c.day?.let { if (c.late) ", late since ${it.pretty()}" else ", due ${it.relative()}" } ?: "") +
            ". Tap below and I'll mark it paid and take ${m(c.amount, data)} out of your jar." +
            (if (data.jar.balance < c.amount) " Heads up: your jar only has ${m(data.jar.balance, data)}." else ""),
        Action.Check(c), listOf("Is there something I should pay?"),
    )

    private fun owe(data: AppData, now: Long): Reply {
        val open = data.debts.filter { !it.isCleared() }
        if (open.isEmpty()) return Reply("You don't owe anything that I know of. If you have a loan or pay-later plan, add it and I'll plan it.",
            Action.Open("newloan", "Add a loan"))
        val total = open.sumOf { it.remaining() }
        val lines = mutableListOf("You owe ${m(total, data)} across ${open.size} ${if (open.size == 1) "loan" else "loans"}:")
        open.sortedByDescending { it.remaining() }.take(4).forEach { d ->
            val n = d.nextDue()
            lines += "• ${d.name}: ${m(d.remaining(), data)} left" + (n?.let { ", next ${m(it.amount, data)} ${if (it.dueEpochDay < now) "late" else it.dueEpochDay.relative()}" } ?: "")
        }
        val sim = data.activePaySim(now)
        lines += when {
            sim?.doneDay != null -> "With your repayment plan you're loan-free by ${sim.doneDay.pretty()}."
            else -> open.mapNotNull { d -> d.schedule().lastOrNull()?.dueEpochDay }.maxOrNull()?.let { "On the lenders' schedules you're done by ${it.pretty()}. A repayment plan can show a faster way." } ?: ""
        }
        return Reply(lines.filter { it.isNotBlank() }.joinToString("\n"), Action.Open("payplan", "Open repayment plan"), listOf("Did I repay something?", "Is there something I should pay?"))
    }

    private fun saved(data: AppData, now: Long): Reply {
        if (data.goals.isEmpty()) return Reply("You don't have a goal yet. Start one and I'll suggest how much to put in each week around your loans.",
            Action.Open("newgoal", "Start a goal"))
        val total = data.goals.sumOf { it.saved }
        val week = data.goals.sumOf { it.savedThisWeek(now) }
        val ms = monthStart(now)
        val month = data.goals.sumOf { g -> g.history.filter { it.epochDay in ms..now }.sumOf { it.amount } }
        val lines = mutableListOf("You've saved ${m(total, data)} in your goals (${m(week, data)} this week, ${m(month, data)} this month).")
        data.goals.sortedByDescending { it.saved / it.target }.take(4).forEach { g ->
            val pct = (g.saved / g.target * 100).toInt().coerceAtMost(100)
            lines += "• ${g.name}: ${m(g.saved, data)} of ${m(g.target, data)} ($pct%)" + when (g.pace().pace) {
                Pace.BEHIND -> ", a bit behind"; Pace.AHEAD -> ", ahead of plan"; Pace.DONE -> ", done!"; else -> ""
            }
        }
        val next = data.checkOffs(now).firstOrNull { it.kind == CheckOff.Kind.GOAL }
        return Reply(lines.joinToString("\n"), next?.let { Action.Check(it) }, listOf("How much should I save every month?", "When will I reach my goal?"))
    }

    private fun unknown(t: String, data: AppData, now: Long): Reply {
        val chips = when {
            has(t, "pay", "paid", "bayad", "bayaran", "repay", "due") -> listOf("Is there something I should pay?", "Did I repay something?", "How much do I owe?")
            has(t, "spend", "spent", "gastos", "bought", "buy") -> listOf("How much did I spend today?", "How much can I spend this week?", "Why am I running out of money?")
            has(t, "save", "saved", "ipon", "goal", "goals") -> listOf("How much have I saved?", "How much should I save every month?", "When will I reach my goal?")
            has(t, "loan", "loans", "utang", "debt", "owe") -> listOf("How much do I owe?", "Plan my loans in 6 months", "Did I repay something?")
            else -> suggestions(data, now).take(4)
        }
        return Reply("I'm not sure I got that. Did you mean one of these?", chips = chips)
    }

    // ---------- answers ----------

    private fun m(v: Double, data: AppData) = money(v, data.settings.currency, false)

    private fun help(data: AppData): Reply {
        val name = data.profile?.name?.takeIf { it.isNotBlank() }?.let { ", $it" } ?: ""
        return Reply(
            "Hi$name! I'm Bitzy. Tell me things like \"spent 120 on jeep\" or \"got 500 allowance\" and I'll update your jar. " +
                "Ask me what you can spend today, whether you can afford something, or when you'll reach a goal.",
            chips = starters,
        )
    }

    private fun logSpend(t: String, amount: Double, data: AppData): Reply {
        val cat = categoryOf(t) ?: "Others"
        val note = noteOf(t)
        val after = data.jar.balance - amount
        if (after < -0.005) return Reply(
            "Your jar only has ${m(data.jar.balance, data)}, so I can't take out ${m(amount, data)}. If someone else paid, or the money came from outside your jar, add it as funds first.",
            chips = listOf("How much do I have?"),
        )
        val todayLeft = data.weeklyPlan().perDay - spentOn(data, today()) - amount
        val extraLine = if (data.profile != null && todayLeft < 0) " That puts you ${m(-todayLeft, data)} over today's comfortable spend." else ""
        return Reply(
            "Take ${m(amount, data)} out for $cat${if (note.isNotBlank()) " ($note)" else ""}? Your jar will have ${m(after, data)} left.$extraLine",
            Action.AddTxn(TxnType.OUT, amount, cat, note),
        )
    }

    private fun logIncome(t: String, amount: Double, data: AppData): Reply {
        val sources = data.profile?.incomes?.map { it.label }.orEmpty()
        val cat = sources.firstOrNull { has(t, it.lowercase()) } ?: when {
            has(t, "allowance", "baon") -> "Allowance"
            has(t, "salary", "sweldo", "sahod") -> "Salary"
            has(t, "sold", "benta", "sales") -> "Sales"
            has(t, "gift", "bigay", "regalo", "binigyan") -> "Gift"
            has(t, "project", "client", "gig", "commission") -> "Projects"
            else -> sources.firstOrNull() ?: "Others"
        }
        val plan = data.weeklyPlan()
        val save = if (plan.income > 0) amount * plan.savePct else 0.0
        val tip = if (save >= 1) " Tip: move ${m(save, data)} to a goal right away. Pay yourself first." else ""
        return Reply("Add ${m(amount, data)} from $cat to your jar? That makes ${m(data.jar.balance + amount, data)}.$tip",
            Action.AddTxn(TxnType.IN, amount, cat, noteOf(t)))
    }

    private fun matchGoal(t: String, data: AppData): Goal? {
        val open = data.goals.filter { it.saved < it.target }
        return open.firstOrNull { g -> g.name.lowercase().split(" ").filter { it.length > 2 }.any { has(t, it) } }
            ?: open.firstOrNull { g -> g.label.isNotBlank() && has(t, g.label.lowercase()) }
    }

    private fun save(t: String, amount: Double?, data: AppData): Reply {
        val goal = matchGoal(t, data) ?: data.goals.filter { it.saved < it.target }.let { if (it.size == 1) it.first() else null }
        if (goal == null) {
            if (data.goals.none { it.saved < it.target }) return Reply(
                "You don't have a savings goal yet. Want to start one? An emergency fund is a great first jar.",
                Action.Open("newgoal", "New goal"),
            )
            return Reply("Which goal? You have: ${data.goals.filter { it.saved < it.target }.joinToString { it.name }}.",
                chips = data.goals.filter { it.saved < it.target }.take(3).map { "Save ${amount?.let { a -> m(a, data) } ?: "100"} to ${it.name}" })
        }
        val weekly = data.weeklyPlan().lines.find { it.refId == goal.id }?.weekly ?: 0.0
        val a = amount ?: ceil(weekly).takeIf { it > 0 } ?: 100.0
        if (a > data.jar.balance + 0.005) return Reply("Your jar has ${m(data.jar.balance, data)}, so that's a bit much for now. Try ${m(data.jar.balance, data)} or less.")
        val after = goal.saved + a
        val ms = goal.milestoneMessage(goal.saved, after)
        return Reply(
            "Move ${m(a, data)} from your jar to ${goal.name}? You'll be at ${m(min(after, goal.target), data)} of ${m(goal.target, data)}." + (ms?.let { " $it" } ?: ""),
            Action.Save(goal.id, goal.name, a),
        )
    }

    private fun spentOn(data: AppData, day: Long) =
        data.txns.filter { it.type == TxnType.OUT && it.epochDay == day && it.category !in notSpending }.sumOf { it.amount }

    private fun weekStart(now: Long): Long = now - (now.date().dayOfWeek.value - DayOfWeek.MONDAY.value)

    private fun today(data: AppData, now: Long): Reply {
        val plan = data.weeklyPlan(now)
        if (plan.health == Health.NO_INCOME) return Reply(
            "I need to know what you earn first. Set up your income and I'll tell you a comfortable daily spend.",
            Action.Open("profile", "Add income"),
        )
        val spentWeek = data.txns.filter { it.type == TxnType.OUT && it.epochDay in weekStart(now)..now && it.category !in notSpending }.sumOf { it.amount }
        val daysLeft = 7 - (now - weekStart(now)).toInt()
        val left = max(0.0, plan.free - spentWeek)
        val perDay = left / max(1, daysLeft)
        val spentToday = spentOn(data, now)
        return Reply(
            when {
                plan.free <= 0 -> "This week's plan already uses all your income, so try to keep today to needs only. Want tips to free up some room?"
                left <= 0 -> "You've used this week's free money (${m(spentWeek, data)} spent). Stick to needs until Monday."
                else -> "You can spend about ${m(perDay, data)} today" +
                    (if (spentToday > 0) " (you've spent ${m(spentToday, data)} so far)" else "") +
                    " and still hit every target. ${m(left, data)} is free for the rest of the week."
            },
            chips = listOf("Tips to save more", "What's due this week?"),
        )
    }

    private fun afford(t: String, price: Double, data: AppData, now: Long): Reply {
        val plan = data.weeklyPlan(now)
        val dues = data.upcoming(14).sumOf { it.amount }
        val spare = data.jar.balance - dues
        val what = Regex("\\b(?:a|an|the|ng|yung)?\\s*(?:₱|php|p)?\\s?[\\d,.]+\\s?k?\\s+([a-z][a-z ]{1,24})").find(t)?.groupValues?.get(1)?.trim()
            ?.replace(Regex("\\b(now|today|ba|po|na)\\b"), "")?.trim()?.takeIf { it.isNotBlank() } ?: "it"
        val name = what.replaceFirstChar { it.uppercase() }
        // The same loan-aware pace the goal screen suggests.
        val pace = data.goalAdvice(price, 0.0, null, name, now = now).paces.let { ps -> ps.firstOrNull { it.pick } ?: ps.firstOrNull() }
        val weeklyRoom = pace?.weekly ?: max(plan.free * 0.5, plan.income * 0.05)
        val weeks = if (weeklyRoom > 0) ceil(price / weeklyRoom).toInt() else 0
        val byDate = pace?.doneDay ?: (now + weeks * 7L)
        return when {
            spare >= price * 1.5 -> Reply("Yes. After setting aside ${m(dues, data)} for the next 2 weeks of dues, you'd still have ${m(spare - price, data)} in your jar.",
                Action.AddTxn(TxnType.OUT, price, categoryOf(t) ?: "Shopping", name.takeIf { it != "It" } ?: ""))
            spare >= price -> Reply("You can, but it's tight: your jar would drop to ${m(spare - price, data)} after upcoming dues. Waiting a week or two would be safer.",
                if (weeks > 0) Action.NewGoal(name.takeIf { it != "It" } ?: "Treat", price, byDate) else null)
            weeks > 0 -> Reply("Not yet. With dues coming up, you're ${m(price - max(0.0, spare), data)} short. Save ${m(weeklyRoom, data)} a week and you can buy $what by ${byDate.pretty()}, no utang needed.",
                Action.NewGoal(name.takeIf { it != "It" } ?: "Treat", price, byDate))
            else -> Reply("Not right now. Your jar and income are already spoken for. Add your income so I can plan a way to get there.",
                Action.Open("profile", "Add income"))
        }
    }

    /** "How much should I save?": what's free after needs, bills and loans, and a pace that leaves room. */
    private fun howMuch(data: AppData, now: Long): Reply {
        val a = data.goalAdvice(1e9, 0.0, null, now = now)
        val r = a.room ?: return Reply("Tell me what you earn first, then I can work out a weekly amount around your bills and loans.",
            Action.Open("profile", "Add income"))
        if (a.free < 1) return Reply(
            "Right now your week is fully used: ${m(r.living, data)} for daily needs, ${m(r.bills, data)} for bills" +
                (if (a.loans > 0) " and ${m(a.loans, data)} for loans" else "") + ". " +
                (if (a.loans > 0 && a.loansDone != null) "Once your loans are paid (${a.loansDone.pretty()}), ${m(a.loans, data)} a week frees up for saving. " else "") +
                "Until then, even ₱20 a day into a goal keeps the habit going.",
            chips = listOf("Tips to save more"))
        val pick = a.paces.firstOrNull { it.pick } ?: a.paces.first()
        val pct = (pick.weekly / r.income * 100).toInt()
        val priciest = data.debts.filter { !it.isCleared() }.maxByOrNull { it.approxApr() }?.takeIf { it.approxApr() >= 24.0 }
        return Reply(
            "Of about ${m(r.income, data)} a week, ${m(r.living, data)} goes to daily needs and ${m(r.bills, data)} to bills" +
                (if (a.loans > 0) ", ${m(a.loans, data)} to loans" else "") + (if (a.otherGoals > 0) ", ${m(a.otherGoals, data)} to your goals" else "") +
                ". That leaves about ${m(a.free, data)}.\n" +
                "I'd save ${m(pick.weekly, data)} a week, about ${m(pick.weekly * 4.33, data)} a month ($pct% of your income)" +
                (if (priciest != null) ", and keep it gentle until ${priciest.name} is paid: it costs about ${"%.0f".format(priciest.approxApr())}% a year." else ". Steady beats big.") +
                (if (a.loans > 0 && a.loansDone != null) " When your loans are done (${a.loansDone.pretty()}), add the ${m(a.loans, data)} you pay now." else ""),
            Action.Open("newgoal", "Start a goal"),
        )
    }

    /** "Why am I running out of money?": what changed, what repeats, what stood out, and where the jar is heading. */
    private fun why(data: AppData, now: Long): Reply {
        val cmp = data.compareMonths(now)
        val f = data.forecast(now)
        val parts = ArrayList<String>()
        val up = cmp.byCategory.filter { it.diff >= 200 }.take(2)
        if (cmp.change != null && cmp.change!! > 0.1) parts += "You've spent ${(cmp.change!! * 100).toInt()}% more than by this time last month (${m(cmp.current, data)} vs ${m(cmp.previous, data)})" +
            (if (up.isNotEmpty()) ", mostly ${up.joinToString(" and ") { "${it.category} (+${m(it.diff, data)})" }}." else ".")
        else data.txns.filter { it.type == TxnType.OUT && it.epochDay >= now - 27 && it.category !in notSpending }.groupBy { it.category }
            .mapValues { (_, l) -> l.sumOf { it.amount } }.maxByOrNull { it.value }?.let { (c, v) -> parts += "Your biggest spend in the last 4 weeks is $c: ${m(v, data)}." }
        data.habits(now).firstOrNull()?.let { parts += it }
        data.repeatingExpenses(now).firstOrNull()?.let { parts += "${it.name} repeats ${it.interval}, about ${m(it.perMonth, data)} a month." }
        data.unusualSpending(now).firstOrNull()?.let { parts += "${m(it.txn.amount, data)} on ${it.txn.category} (${it.txn.epochDay.pretty()}) was ${it.times.toInt()}× your usual." }
        val dues = data.upcoming(14).sumOf { it.amount }
        if (dues > 0) parts += "${m(dues, data)} in bills and installments is due in the next 2 weeks."
        if (f != null && f.runsShort) parts += "At this pace your jar runs out around ${f.lowestDay.pretty()}, before ${f.untilWhat ?: f.until.pretty()}."
        if (parts.isEmpty()) return Reply("I don't see enough entries yet to tell. Log what you spend for a week (even small buys), and I'll show you where it goes.",
            chips = listOf("Spent 150 on lunch"))
        return Reply("Here's what I see:\n" + parts.joinToString("\n") { "• $it" }, Action.Open("analysis", "See the full picture"),
            chips = listOf("How much can I spend this week?", "Tips to save more"))
    }

    /** "How much can I spend this week?" */
    private fun week(data: AppData, now: Long): Reply {
        val plan = data.weeklyPlan(now)
        if (plan.health == Health.NO_INCOME) return Reply("Tell me what you earn first and I'll work out your week.", Action.Open("profile", "Add income"))
        val spent = data.spentThisWeek(now)
        val daysLeft = 8 - now.date().dayOfWeek.value
        val left = plan.free - spent
        return Reply(
            if (left <= 0) "This week's free money (${m(plan.free, data)}) is used up: you've spent ${m(spent, data)}. Needs only until Monday keeps your goals and payments safe."
            else "You have ${m(left, data)} left to spend this week (${m(plan.free, data)} free, ${m(spent, data)} spent). That's about ${m(left / daysLeft, data)} a day for the next $daysLeft day${if (daysLeft == 1) "" else "s"}.",
            chips = listOf("Why am I running out of money?", "What's due this week?"))
    }

    /** "Will my money last until payday?" */
    private fun last(data: AppData, now: Long): Reply {
        val f = data.forecast(now) ?: return Reply("I need about a week of entries to see your usual spending. Keep logging and ask me again.")
        val until = f.untilWhat?.let { "$it (${f.until.pretty()})" } ?: f.until.pretty()
        return Reply(
            if (f.runsShort) "Not at this pace. You usually spend about ${m(f.dailySpend, data)} a day" + (if (f.dues > 0) " and ${m(f.dues, data)} is due" else "") +
                ", so your jar could run out around ${f.lowestDay.pretty()}. Keeping to ${m(max(0.0, (f.start - f.dues) / max(1, (f.until - now).toInt())), data)} a day gets you to $until."
            else "Yes. At about ${m(f.dailySpend, data)} a day" + (if (f.dues > 0) ", with ${m(f.dues, data)} due," else "") +
                " your jar should be around ${m(f.end, data)} by $until.",
            Action.Open("analysis", "See forecast"))
    }

    private fun goalWhen(t: String, data: AppData, now: Long): Reply {
        val open = data.goals.filter { it.saved < it.target }
        if (open.isEmpty()) return Reply(
            if (data.goals.isNotEmpty()) "You've reached every goal. Time for a new one?" else "No goals yet. Start one and I'll tell you when you'll get there.",
            Action.Open("newgoal", "New goal"),
        )
        val plan = data.weeklyPlan(now)
        val list = (matchGoal(t, data)?.let { listOf(it) } ?: open).take(3)
        val lines = list.map { g ->
            val w = plan.lines.find { it.refId == g.id }?.weekly ?: 0.0
            val left = g.target - g.saved
            if (w <= 0) "${g.name}: ${m(left, data)} to go. Add your income so I can estimate."
            else {
                val weeks = ceil(left / w).toInt()
                "${g.name}: ${m(left, data)} to go. At ${m(w, data)} a week you'll get there around ${(now + weeks * 7L).pretty()}."
            }
        }
        return Reply(lines.joinToString("\n"), chips = listOf("Save 200 to ${list.first().name}", "Tips to save more"))
    }

    private fun due(data: AppData, now: Long): Reply {
        val items = data.upcoming(7)
        if (items.isEmpty()) {
            val next = data.upcoming(60).firstOrNull()
            return Reply("Nothing due in the next 7 days." + (next?.let { " Next up: ${it.title}, ${m(it.amount, data)} ${it.epochDay.relative()}." } ?: ""))
        }
        val late = items.filter { it.epochDay < now }
        val total = items.sumOf { it.amount }
        val list = items.take(4).joinToString("\n") { "• ${it.title}: ${m(it.amount, data)}, ${if (it.epochDay < now) "late" else it.epochDay.relative()}" }
        val enough = data.jar.balance >= total
        return Reply(
            (if (late.isNotEmpty()) "Heads up, ${late.size} ${if (late.size == 1) "is" else "are"} late.\n" else "") +
                "Due this week (${m(total, data)}):\n$list\n" +
                if (enough) "Your jar covers all of it." else "Your jar has ${m(data.jar.balance, data)}, ${m(total - data.jar.balance, data)} short.",
            items.first().let { if (data.jar.balance >= it.amount) Action.Pay(it) else null },
        )
    }

    private fun month(data: AppData, now: Long): Reply {
        val s = monthStart(now); val e = monthEnd(now)
        val ls = monthStart(addMonths(now, -1)); val le = monthEnd(ls)
        val out = data.txns.filter { it.type == TxnType.OUT && it.epochDay in s..e && it.category !in notSpending }
        val spent = out.sumOf { it.amount }
        val lastSpent = data.txns.filter { it.type == TxnType.OUT && it.epochDay in ls..le && it.category !in notSpending }.sumOf { it.amount }
        val earned = data.txns.filter { it.type == TxnType.IN && it.epochDay in s..e }.sumOf { it.amount }
        val saved = data.goals.sumOf { g -> g.history.filter { it.epochDay in s..e }.sumOf { it.amount } }
        val top = out.groupBy { it.category }.mapValues { (_, v) -> v.sumOf { it.amount } }.maxByOrNull { it.value }
        if (spent == 0.0 && earned == 0.0) return Reply("Nothing logged this month yet. Tell me what you spend, like \"spent 80 on jeep\".")
        val parts = mutableListOf("This month: ${m(earned, data)} in, ${m(spent, data)} spent, ${m(saved, data)} saved to goals.")
        top?.let { parts += "Most went to ${it.key} (${m(it.value, data)}, ${(it.value / spent * 100).toInt()}%)." }
        if (lastSpent > 0) {
            val dayOfMonth = now.date().dayOfMonth
            val pace = spent / dayOfMonth * now.date().lengthOfMonth()
            parts += if (pace > lastSpent * 1.1) "At this pace you'll spend about ${m(pace - lastSpent, data)} more than last month."
            else "You're on track to spend less than last month (${m(lastSpent, data)}). Nice!"
        }
        return Reply(parts.joinToString(" "), chips = listOf("Tips to save more"))
    }

    private fun jar(data: AppData): Reply {
        val j = data.jar
        val pct = if (j.full > 0) (j.balance / j.full * 100).toInt() else 0
        return Reply("${j.name} has ${m(j.balance, data)}, $pct% full (full at ${m(j.full, data)}). " +
            "Saved in goals: ${m(data.goals.sumOf { it.saved }, data)}.", chips = listOf("How much can I spend today?"))
    }

    /** "in 6 months", "within 10 weeks", "in a year", "by 1 year" → target day. */
    internal fun timeframeIn(t: String, now: Long): Long? {
        Regex("(\\d{1,3})\\s?(weeks?|linggo|months?|buwan|years?|taon)").find(t)?.let { m ->
            val n = m.groupValues[1].toLong()
            return when (m.groupValues[2].first()) { 'w', 'l' -> now + 7 * n; 'm', 'b' -> addMonths(now, n.toInt()); else -> addMonths(now, 12 * n.toInt()) }
        }
        if (has(t, "a year", "one year", "isang taon")) return addMonths(now, 12)
        if (has(t, "half a year", "six months")) return addMonths(now, 6)
        return null
    }

    private fun payPlan(t: String, data: AppData, now: Long): Reply {
        val target = timeframeIn(t, now)
        val strategy = if (has(t, "smallest", "snowball", "pinakamaliit")) Strategy.SNOWBALL else data.payPlan?.strategy ?: Strategy.AVALANCHE
        val a = data.optimizePayPlan(target, strategy, now)
            ?: return Reply("You don't have any loans to plan. Nice! Add one in Loans if that changes.", chips = listOf("What's due this week?"))
        val action = if (a.fits || a.room == null) Action.UsePayPlan(PayPlan(a.weekly, strategy, target)) else Action.Open("payplan", "Open repayment plan")
        return Reply(a.text, action, chips = listOf("Plan my loans in 6 months", "Pay off in 1 year", "What's due this week?"))
    }

    private fun plan(data: AppData): Reply {
        val p = data.weeklyPlan()
        if (p.health == Health.NO_INCOME) return Reply(p.tip, Action.Open("profile", "Add income"))
        val lines = p.lines.take(5).joinToString("\n") { "• ${it.title}: ${m(it.weekly, data)}" }
        return Reply("This week, set aside ${m(p.committed, data)} of about ${m(p.income, data)}:\n$lines\n${p.tip}", Action.Open("plan", "Open plan"))
    }

    private fun tips(data: AppData, now: Long): Reply {
        val out = data.txns.filter { it.type == TxnType.OUT && it.epochDay >= now - 30 && it.category !in notSpending }
        val top = out.groupBy { it.category }.mapValues { (_, v) -> v.sumOf { it.amount } }.maxByOrNull { it.value }
        val tips = mutableListOf<String>()
        top?.let { tips += "${it.key} is your biggest spend (${m(it.value, data)} in 30 days). Cutting it by a fifth frees ${m(it.value * 0.2 / 4.3, data)} a week." }
        val kind = data.profile?.kind
        tips += when (kind) {
            ProfileKind.STUDENT -> "Save first, then spend: move a part of your baon to a goal the moment you get it."
            ProfileKind.FREELANCER -> "Income that varies needs a buffer: keep one slow month of expenses in an emergency jar."
            ProfileKind.BUSINESS -> "Keep business and personal money apart: pay yourself a fixed amount each week."
            ProfileKind.EMPLOYEE -> "On payday, set aside savings and loan payments before anything else."
            else -> "Pay yourself first: set aside savings the day money comes in."
        }
        tips += "Use the 24-hour rule for anything over ${m(500.0, data)}: wait a day before buying."
        if (data.debts.any { it.rateType == RateType.FLAT_MONTHLY && !it.isCleared() })
            tips += "Add-on pay-later rates cost about twice what they look like. Avoid new ones until your current dues are cleared."
        return Reply(tips.joinToString("\n") { "• $it" })
    }

    private fun pick(seed: Long, vararg s: String) = s[(seed % s.size).toInt()]

    // ---------- proactive ----------

    /** One short, useful nudge for the home screen. */
    fun insight(data: AppData, now: Long = today()): String {
        val late = data.upcoming(0).firstOrNull { it.epochDay < now }
        if (late != null) return "${late.title} is late (${m(late.amount, data)}). Pay it soon to avoid extra fees."
        val soon = data.upcoming(3).firstOrNull()
        if (soon != null) return "${soon.title} is due ${soon.epochDay.relative()}: ${m(soon.amount, data)}." +
            if (data.jar.balance >= soon.amount) " Your jar has it covered." else " Your jar is ${m(soon.amount - data.jar.balance, data)} short."
        val plan = data.weeklyPlan(now)
        if (plan.health == Health.NO_INCOME) return "Tell me what you earn and I'll plan what to save and pay each week."
        if (plan.health == Health.OVER) return plan.tip
        val close = data.goals.filter { it.target > 0 && it.saved < it.target && it.saved / it.target >= 0.85 }.maxByOrNull { it.saved / it.target }
        if (close != null) return "${close.name} is ${(close.saved / close.target * 100).toInt()}% there. Just ${m(close.target - close.saved, data)} to go!"
        return "You can spend about ${m(plan.perDay, data)} a day this week and still hit every target."
    }
}
