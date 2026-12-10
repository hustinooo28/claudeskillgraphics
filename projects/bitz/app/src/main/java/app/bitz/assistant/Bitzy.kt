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
        /** Changes the jar: how much makes it full, its name, its lid. */
        data class SetJar(val full: Double? = null, val name: String? = null, val lid: LidStyle? = null, override val label: String) : Action
        /** Turns an app setting on or off ("recap", "reminders", "alerts", "sounds", "haptics", "clinks", "screenshots"), or sets the theme. */
        data class SetPref(val key: String, val on: Boolean, override val label: String, val theme: Int? = null) : Action
        /** Saves the income you told Bitzy about (replacing the one in your profile) and, with loans, the plan built on it. */
        data class UseIncomeAndPlan(val income: Income, val plan: PayPlan?) : Action {
            override val label get() = if (plan != null) "Use this income and plan" else "Save this income"
        }
        /** Same as ticking it on Home: pays the loan/bill or fills the goal from the jar. */
        data class Check(val item: CheckOff) : Action {
            override val label get() = if (item.kind == CheckOff.Kind.GOAL) "Yes, I saved it" else "Yes, I paid it"
        }
    }

    /** How Bitzy feels about its answer: the character on screen acts it out. */
    enum class Mood { IDLE, LISTENING, THINKING, HAPPY, CELEBRATE, WORRIED, CONFUSED }

    data class Reply(
        val text: String, val action: Action? = null, val chips: List<String> = emptyList(),
        val mood: Mood = Mood.IDLE,
        /** What this answer was about, so a follow-up ("why?", "what about 6 months?") knows what "that" is. */
        val topic: String = "",
    )

    val starters = listOf(
        "Is there something I should pay?", "How much did I spend today?", "How much can I spend this week?",
        "Why am I running out of money?", "Will my money last until payday?", "How much should I save every month?",
        "Did I repay something?", "How much do I owe?", "How much have I saved?", "Spent 150 on lunch", "What's in my cart this week?", "What's my streak?",
        "Can I afford ₱2,000 shoes?", "Plan my loans in 6 months", "When will I reach my goal?", "How am I doing this month?",
    )

    /** Starter questions that fit this person's data right now, most useful first. */
    fun suggestions(data: AppData, now: Long = today()): List<String> {
        val out = ArrayList<String>()
        if (data.checkOffs(now).isNotEmpty()) out += "Is there something I should pay?"
        out += "How much did I spend today?"
        out += "How much can I spend this week?"
        if (data.cart.isNotEmpty()) out += "What's in my cart this week?"
        if (data.debts.any { !it.isCleared() }) { out += "How much do I owe?"; out += "Did I repay something?" }
        if (data.goals.isNotEmpty()) out += "How much have I saved?"
        out += listOf("Will my money last until payday?", "Why am I running out of money?", "How much should I save every month?")
        return out.distinct()
    }

    private enum class Intent { SPENT, PAID, TODO, MARK, OWE, SAVED, PAYPLAN, HOW_MUCH, WHY, WEEK, LAST, HELP, SPEND, INCOME, SAVE, AFFORD, TODAY, GOAL_WHEN, DUE, MONTH, JAR, TIPS, PLAN, THANKS, UNKNOWN,
        KEEP_FOR, DELAYED, PADALA, SKIP, REDUCE, SMALL, EXTRA, BEFORE, NEXT_MONTH, ANALYZE }

    /**
     * Answers [input]. [prev] is the topic of Bitzy's last answer in this conversation (kept in
     * memory only), so short follow-ups like "why?", "what about 1 year?" or "use my jar" work.
     */
    fun reply(input: String, data: AppData, now: Long = today(), prev: String? = null): Reply {
        val t = fixTypos(normalize(input))
        // The engine first: it answers only when it clearly understood (the cart, a goal or loan by name, the streak).
        Engine.handle(t, data, now, prev)?.let { return it.withMood(it.topic) }
        prev?.let { followUp(t, it, data, now) }?.let { return it.withMood(it.topic.ifEmpty { prev }) }
        change(t, data)?.let { return it.withMood("CHANGE") }
        val intent = intentOf(t, amountIn(dayRef(t, now)?.let { t.replace(it.first, " ") } ?: t),
            (if (amountIn(t) == null || markWords(t)) payableFor(t, data, now) else null) != null && markWords(t), dayRef(t, now) != null)
        return answer(t, intent, data, now).withMood(intent.name)
    }

    /** "yes", "sige", "go", "do it", "ok": agreeing to what Bitzy just suggested. */
    fun isYes(input: String): Boolean = Regex("^(yes|yep|yeah|yup|oo|opo|sige|go|go ahead|do it|ok|okay|sure|tara|g|game|please do|yes please|save it|use it|use this plan)\\b")
        .containsMatchIn(normalize(input)) && normalize(input).split(' ').size <= 4

    private fun Reply.withMood(topic: String): Reply {
        val lower = text.lowercase()
        val mood = when {
            mood != Mood.IDLE -> mood
            topic == Intent.UNKNOWN.name -> Mood.CONFUSED
            topic == Intent.THANKS.name -> Mood.HAPPY
            listOf("late", "short", "isn't enough", "more than you earn", "heads up", "can't", "won't last", "run out", "over budget", "behind")
                .any { it in lower } -> Mood.WORRIED
            listOf("nice", "done!", "loan-free", "on track", "great", "ahead", "well done", "no-spend", "every due date kept", "comfortable")
                .any { it in lower } -> Mood.HAPPY
            else -> Mood.IDLE
        }
        return copy(mood = mood, topic = this.topic.ifEmpty { topic })
    }

    private fun answer(t: String, intent: Intent, data: AppData, now: Long): Reply {
        // "before the 15th": a date, not an amount.
        val dr = dayRef(t, now)
        val amount = amountIn(dr?.let { t.replace(it.first, " ") } ?: t)
        val mark = if (amount == null || markWords(t)) payableFor(t, data, now) else null
        return when (intent) {
            Intent.ANALYZE -> analyze(t, data, now)
            Intent.KEEP_FOR -> keepFor(t, data, now)
            Intent.DELAYED -> delayed(data, now)
            Intent.PADALA -> padala(amount, data, now)
            Intent.SKIP -> skip(data, now)
            Intent.REDUCE -> reduce(data, now)
            Intent.SMALL -> small(data, now)
            Intent.EXTRA -> extraOnLoan(t, amount!!, data, now)
            Intent.BEFORE -> before(dr!!.second, amount, data, now)
            Intent.NEXT_MONTH -> nextMonth(data, now)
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

    private fun intentOf(t: String, amount: Double?, mark: Boolean, dated: Boolean): Intent = when {
        has(t, "thanks", "thank you", "salamat", "ty") -> Intent.THANKS
        // "I have 3185 balance, how should I pay it with 80 a day?": income stated in the question, so plan around it.
        statedIncome(t) != null && has(t, "how", "paano", "should", "plan", "pay", "bayad", "bayaran", "utang", "owe", "loan", "loans",
            "debt", "balance", "budget", "manage", "save", "ipon", "enough", "kaya", "can i") -> Intent.ANALYZE
        has(t, "analyze", "analyse", "analysis of my", "review my", "check my finances", "look at my", "suriin", "make me a plan",
            "make a plan for me", "plan for me", "help me plan", "create a plan", "gawan mo ako", "plano ko", "my financial plan",
            "financial plan", "money plan", "budget plan", "manage my money", "how should i manage", "how do i manage", "fix my finances",
            "what's my plan", "whats my plan", "how am i doing overall", "where do i stand") -> Intent.ANALYZE
        has(t, "next month", "susunod na buwan", "sa susunod na buwan") && !mark -> Intent.NEXT_MONTH
        amount != null && has(t, "extra", "pay ahead", "advance", "dagdag", "additional") &&
            !has(t, "save", "ipon", "goal", "income", "got", "received", "earned") -> Intent.EXTRA
        has(t, "delayed", "delay", "late", "na-late", "nalate", "hindi pa dumating", "di pa dumating", "wala pa", "postponed", "moved") &&
            has(t, "allowance", "salary", "sweldo", "sahod", "payday", "baon", "income", "pay", "padala", "sahod ko", "my pay") &&
            !has(t, "bill", "bills", "loan", "installment", "pay my", "pay the") -> Intent.DELAYED
        has(t, "skip", "pause", "hindi muna", "laktawan", "skip muna") && has(t, "save", "saving", "savings", "ipon", "mag-ipon", "goal", "goals") -> Intent.SKIP
        has(t, "small purchases", "small spends", "small spending", "small expenses", "small things", "little things", "maliliit",
            "maliit na gastos", "adding up", "add up", "tingi") -> Intent.SMALL
        has(t, "reduce", "cut back", "cut down", "bawasan", "spend less", "lower my", "which expenses", "what expenses", "what should i cut",
            "what can i cut", "where can i save", "where to cut") -> Intent.REDUCE
        has(t, "padala", "magpadala", "send money", "remit", "remittance", "send to my", "send my") &&
            has(t, "can i", "pwede", "kaya", "should i", "how much", "magkano", "enough", "afford") -> Intent.PADALA
        has(t, "keep for", "set aside for", "reserve for", "budget for", "itabi para", "keep aside for", "how much should i keep",
            "how much to keep", "how much do i keep", "magkano itatabi", "magkano ang itatabi", "should i keep") && categoryOf(t) != null -> Intent.KEEP_FOR
        dated && !mark && !has(t, "goal", "reach") -> Intent.BEFORE
        // "magkano pamasahe ko this week": how much went to one kind of spending.
        amount == null && has(t, "how much", "magkano") && categoryOf(t) != null &&
            !has(t, "keep", "budget", "should", "can i", "save", "reserve", "afford", "owe", "left") -> Intent.SPENT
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
        // "pamasahe 20 today", "nagpaload 50 kanina": an amount with an everyday word is a spend, not a question.
        amount != null && categoryOf(t) != null && !has(t, "can i", "should i", "pwede", "how much", "magkano") -> Intent.SPEND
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
        "Transport" to listOf("grab", "jeep", "jeepney", "tricycle", "trike", "mrt", "lrt", "bus", "taxi", "angkas", "joyride", "fare", "pamasahe", "pasahe", "sakay", "gas", "gasolina", "parking", "uber", "commute"),
        "Load & data" to listOf("load", "nagpaload", "paload", "eload", "data", "globe", "smart", "dito", "tnt", "promo"),
        "Groceries" to listOf("grocery", "groceries", "palengke", "market", "puregold", "supermarket", "7-eleven", "711", "sari-sari", "sari sari", "sarisari", "tindahan"),
        "Bills" to listOf("bill", "meralco", "electric", "kuryente", "water", "tubig", "internet", "wifi", "pldt", "converge"),
        "Rent" to listOf("rent", "upa", "boarding", "dorm"),
        "Education" to listOf("tuition", "school", "books", "book", "project", "printing", "print", "school supplies", "uniform"),
        "Shopping" to listOf("shopee", "lazada", "tiktok", "clothes", "damit", "shoes", "sapatos", "bag", "shirt", "online"),
        "Health" to listOf("medicine", "gamot", "doctor", "hospital", "clinic", "vitamins", "checkup", "dentist"),
        "Fun" to listOf("movie", "sine", "netflix", "spotify", "game", "games", "gala", "concert", "bar", "inuman", "date"),
        "Family" to listOf("family", "pamilya", "nanay", "tatay", "mama", "papa", "kapatid", "lola", "lolo", "nagpadala", "pinadala"),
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
            "keep", "skip", "extra", "reduce", "small", "delayed", "late", "padala", "magpadala", "send", "purchases", "adding", "before",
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
        // Words for changing the jar and settings: left alone, never a correction target ("fid" is still "did", not "lid").
        "lid", "wood", "metal", "orange", "capacity", "limit", "bigger", "larger", "smaller", "rename", "coins", "coin", "recap",
        "reminders", "alerts", "dark", "light", "mode", "sounds", "vibration", "increase", "decrease",
        "some", "same", "time", "times", "months", "weeks", "years", "well", "good", "bad", "lot", "lots", "kaya", "wala", "meron", "ito",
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
            return CheckOff("loan:${d.id}:${i.index}", CheckOff.Kind.LOAN, d.id, i.index, d.name, i.left,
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
            lines += "• ${d.name}: ${m(d.remaining(), data)} left" + (n?.let { ", next ${m(it.left, data)} ${if (it.dueEpochDay < now) "late" else it.dueEpochDay.relative()}" } ?: "")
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
            else -> Engine.closest(t).ifEmpty { suggestions(data, now).take(4) }
        }
        return Reply("I'm not sure I got that. Did you mean one of these?", chips = chips)
    }

    // ---------- doing things: changing the jar and settings ----------

    private fun nicePick(v: Double): Double = when {
        v <= 1000 -> kotlin.math.ceil(v / 100) * 100
        v <= 20000 -> kotlin.math.ceil(v / 1000) * 1000
        else -> kotlin.math.ceil(v / 5000) * 5000
    }

    /**
     * Requests to change something in the app: "increase my jar capacity to 20k", "make my jar
     * bigger", "rename my jar to Ipon", "wood lid", "dark mode", "turn on the evening recap",
     * "my income is 80 a day", "customize my coins". Bitzy says what it will change and the button
     * (or "yes") does it. Null when the message isn't one of these.
     */
    private fun change(t: String, data: AppData): Reply? {
        val j = data.jar
        val asksQuestion = Regex("^(how|what|why|when|is|are|can i afford|magkano|ilan)\\b").containsMatchIn(t)
        // The jar's size.
        if (has(t, "jar", "garapon", "alkansya") && has(t, "capacity", "limit", "size", "full at", "bigger", "larger", "smaller", "laki", "lakihan",
                "increase", "raise", "decrease", "lower", "reduce", "max", "maximum", "expand", "upgrade", "dagdagan", "liitan") && !asksQuestion) {
            val n = amountIn(t)
            val smaller = has(t, "smaller", "decrease", "lower", "reduce", "liitan", "bawasan")
            val by = has(t, "by", "ng", "dagdag", "add", "plus", "more") && !has(t, " to ", "into", "gawing")
            val full = when {
                n != null && by -> if (smaller) j.full - n else j.full + n
                n != null -> n
                smaller -> nicePick(max(j.balance * 1.1, j.full / 2))
                else -> nicePick(max(j.full * 2, j.balance * 1.25))
            }
            if (full <= 0) return Reply("A jar needs room for at least a little. Try something like \"jar limit 20000\".", topic = "CHANGE")
            val pct = (j.balance / full * 100).toInt()
            return Reply(
                "Your jar fills at ${m(j.full, data)} now. I'll make it ${m(full, data)}: with ${m(j.balance, data)} inside it'll be $pct% full" +
                    (if (j.balance > full) ", so it overflows. That's fine, it just looks full." else ".") + " Tap the button or say yes.",
                Action.SetJar(full = full, label = "Make it ${m(full, data)}"), listOf("Make it smaller", "Customize my coins"), Mood.HAPPY, "CHANGE",
            )
        }
        // The jar's name and lid.
        Regex("\\b(?:rename|call|name)\\s+(?:my\\s+)?jar\\s+(?:to\\s+|as\\s+)?(.{1,24})$").find(t)?.let { mr ->
            val name = mr.groupValues[1].trim().replaceFirstChar { it.uppercase() }
            return Reply("Rename \"${j.name}\" to \"$name\"?", Action.SetJar(name = name, label = "Rename it"), topic = "CHANGE")
        }
        if (has(t, "lid", "takip")) LidStyle.values().firstOrNull { has(t, it.name.lowercase(), it.label.lowercase()) }?.let { lid ->
            return Reply("A ${lid.label.lowercase()} lid for your jar?", Action.SetJar(lid = lid, label = "Use the ${lid.label.lowercase()} lid"), topic = "CHANGE")
        }
        // Coins.
        if (has(t, "customize", "customise", "change", "design", "my own", "photo", "picture") && has(t, "coin", "coins", "barya"))
            return Reply("Your coins: pick designs you've earned or make one from a photo.", Action.Open("coins", "Customize coins"), topic = "CHANGE")
        // Theme.
        if (has(t, "dark mode", "dark theme", "night mode")) return Reply("Switch Bitz to dark?", Action.SetPref("theme", true, "Go dark", theme = 2), topic = "CHANGE")
        if (has(t, "light mode", "light theme")) return Reply("Switch Bitz to light?", Action.SetPref("theme", true, "Go light", theme = 1), topic = "CHANGE")
        // Switches.
        val on = has(t, "turn on", "enable", "switch on", "start", "i want", "send me", "buksan")
        val off = has(t, "turn off", "disable", "switch off", "stop", "no more", "mute", "silence", "patayin", "ayoko")
        if (on != off) {
            val key = when {
                has(t, "recap", "evening", "summary every") -> "recap"
                has(t, "reminder", "reminders", "remind") -> "reminders"
                has(t, "alert", "alerts", "warning", "warnings") -> "alerts"
                has(t, "streak nudge", "streak reminder") -> "streak"
                has(t, "payday", "allowance day", "income day") -> "payday"
                has(t, "sound", "sounds", "tunog") -> "sounds"
                has(t, "vibration", "vibrate", "haptic", "haptics") -> "haptics"
                has(t, "clink", "clinks") -> "clinks"
                has(t, "screenshot", "screenshots") -> "screenshots"
                else -> null
            }
            if (key != null) {
                val what = mapOf("recap" to "the evening recap", "reminders" to "payment reminders", "alerts" to "money alerts", "streak" to "streak nudges",
                    "payday" to "payday nudges", "sounds" to "sounds", "haptics" to "vibration", "clinks" to "jar clinks", "screenshots" to "screenshot blocking")[key]!!
                return Reply("Turn ${if (on) "on" else "off"} $what?", Action.SetPref(key, on, "Turn ${if (on) "on" else "off"}"), topic = "CHANGE")
            }
        }
        // Income: "my income is 80 a day", "set my allowance to 500 a week".
        val said = statedIncome(t)
        if (said != null && has(t, "my income is", "set my income", "change my income", "update my income", "i earn", "i make", "my allowance is",
                "set my allowance", "my salary is", "sahod ko", "baon ko", "kita ko") && !has(t, "how", "paano", "should", "plan", "pay", "utang", "owe")) {
            val inc = said.income.copy(label = (data.profile?.kind ?: ProfileKind.OTHER).incomeLabel)
            val e = said.income.payEvery()
            if ((data.profile?.incomes?.size ?: 0) > 1)
                return Reply("You have more than one income saved, so change this one in Settings → You.", Action.Open("profile", "Open your income"), topic = "CHANGE")
            return Reply("Save your income as ${m(said.amount, data)} ${e.each}? Plans and what you can spend will use it.",
                Action.UseIncomeAndPlan(inc, null), topic = "CHANGE")
        }
        return null
    }

    // ---------- follow-ups ----------

    private val planTopics = setOf(Intent.PAYPLAN.name, Intent.ANALYZE.name, Intent.OWE.name, Intent.DUE.name, Intent.TODO.name)
    private val safeTopics = setOf(Intent.TODAY.name, Intent.WEEK.name, Intent.LAST.name, Intent.AFFORD.name, Intent.KEEP_FOR.name,
        Intent.BEFORE.name, Intent.DELAYED.name, Intent.PADALA.name, Intent.PLAN.name)

    /** A short reply that only makes sense after Bitzy's last answer, or null to treat it as a new question. */
    private fun followUp(t: String, prev: String, data: AppData, now: Long): Reply? {
        val words = t.split(' ').size
        if (words <= 6 && Regex("^(why|bakit|how come|explain|paano|how did you|how do you know|saan galing|where did that come from)\\b").containsMatchIn(t))
            return explain(prev, data, now)
        if (words <= 4 && Regex("^(no|nope|hindi|huwag|wag|not now|later|mamaya na|cancel)\\b").containsMatchIn(t))
            return Reply("Okay, I won't change anything. Ask me anytime.", mood = Mood.IDLE, topic = prev)
        if (prev in planTopics && words <= 8) {
            val jarYes = has(t, "use my jar", "with my jar", "include my jar", "jar too", "with jar", "gamitin ang jar", "gamitin jar", "money i have", "what i have now", "include what i have")
            val jarNo = has(t, "without jar", "without my jar", "income only", "only income", "from income", "don't use", "dont use", "keep my jar", "wag gamitin")
            val target = timeframeIn(t, now)
            if (jarYes || jarNo || (target != null && has(t, "what about", "how about", "paano kung", "in", "within", "instead", "pano kung") )) {
                val strategy = data.payPlan?.strategy ?: Strategy.AVALANCHE
                val a = data.optimizePayPlan(target, strategy, now, useJar = jarYes)
                    ?: return Reply("You don't have any loans to plan.", topic = Intent.PAYPLAN.name)
                val action = if (a.fits || a.room == null) Action.UsePayPlan(PayPlan(a.weekly, strategy, target, a.payNow.isNotEmpty()))
                    else Action.Open("payplan", "Open repayment plan")
                return Reply(a.text, action, listOf(if (jarYes) "Income only" else "Use my jar too", "Why?"), topic = Intent.PAYPLAN.name)
            }
        }
        return null
    }

    /** "Why?": how the last answer was worked out, in plain words, from the user's own numbers. */
    private fun explain(prev: String, data: AppData, now: Long): Reply {
        val room = data.loanRoom(now)
        val e = data.payEvery()
        val per = { v: Double -> "${m(e.of(v), data)} ${e.each}" }
        return when (prev) {
            in planTopics -> {
                if (room == null) return Reply("I plan around your income, and I don't know it yet. Add it and I'll redo the math.",
                    Action.Open("profile", "Add income"), topic = prev, mood = Mood.THINKING)
                val kind = data.profile?.kind ?: ProfileKind.OTHER
                Reply(
                    "Here's how I worked it out:\n" +
                        "1. You earn about ${per(room.income)} (${m(room.income, data)} a week).\n" +
                        "2. I keep ${per(room.living)} for food, fare and daily needs: ${(kind.needsPct * 100).toInt()}% for a ${kind.label.lowercase()}, or 80% of what you actually spend if that's more.\n" +
                        (if (room.bills > 0) "3. I keep ${per(room.bills)} for bills coming up.\n" else "3. No bills coming up.\n") +
                        "4. I keep 5% as a small cushion.\n" +
                        "5. What's left, about ${per(room.cap)}, can go to loans without leaving you short.\n" +
                        "Then I go week by week through every installment so none is missed, and any extra pays ahead on " +
                        "${if ((data.payPlan?.strategy ?: Strategy.AVALANCHE) == Strategy.SNOWBALL) "the smallest loan" else "the priciest loan"}. " +
                        "From your jar I only use what isn't needed before your next income (${m(data.jarForLoans(now), data)} right now). " +
                        "Lenders differ on early payment, so ask yours before paying ahead.",
                    chips = listOf("Use my jar too", "Income only", "Plan my loans in 6 months"), mood = Mood.THINKING, topic = prev,
                )
            }
            in safeTopics -> {
                val s = data.safeToSpend(now)
                Reply(
                    "Here's how I got that: your jar has ${m(data.jar.balance, data)}. From it I keep everything due ${s.untilText}" +
                        (s.payments + s.essentials + s.commitments).let { r -> if (r.isNotEmpty()) " (" + r.take(4).joinToString(", ") { "${it.name} ${m(it.amount, data)}" } + ")" else "" } +
                        ". Income you're still waiting for doesn't count until it arrives. What's left is safe to spend" +
                        (if (s.short > 0) ", and right now nothing is: you're ${m(s.short, data)} short." else ": ${m(s.safe, data)}."),
                    Action.Open("safe", "See the breakdown"), mood = Mood.THINKING, topic = prev,
                )
            }
            else -> Reply(
                "I only use what's in Bitz: your jar, your entries, loans, bills and goals. Nothing leaves your phone, and I don't guess numbers I don't have. Ask me about any of them.",
                chips = listOf("Analyze my finances", "How much can I spend today?"), mood = Mood.THINKING, topic = prev,
            )
        }
    }

    // ---------- analysis and planning ----------

    /** Income someone states in a question: "80 pesos daily", "₱500 a week", "sahod 8000 kinsenas", "80/day, 5 days a week". */
    internal data class StatedIncome(val amount: Double, val freq: Freq, val daysPerWeek: Int?, val parts: List<String>) {
        /** "5 days a week" → Monday to Friday; "3 days a week" → Monday to Wednesday (changeable in your profile). */
        val days: List<Int> get() = if (freq == Freq.DAILY && daysPerWeek != null && daysPerWeek in 1..6) (1..daysPerWeek).toList() else emptyList()
        val income: Income get() = Income(label = "", amount = amount, freq = freq, days = days)
        val weekly: Double get() = amount * income.perWeek()
    }

    private val daysPerWeekRx = Regex("\\b([1-7])\\s*(?:days?|araw)\\s*(?:a|per|every|each|kada|sa isang|sa)?\\s*(?:week|linggo)\\b")
    private const val num = "(\\d{1,3}(?:,\\d{3})+|\\d+)(\\.\\d+)?\\s?(k)?"
    private val unitAfterRx = Regex("(?:₱|php|p)?\\s?$num\\s*(?:pesos?|php)?\\s*(?:a|per|every|each|kada|/|isang)?\\s*" +
        "(daily|day|araw-araw|araw|weekly|week|linggo|lingguhan|monthly|month|buwanan|buwan|kinsenas|cutoff|cut-off|semi-monthly)\\b")
    private val unitBeforeRx = Regex("\\b(daily|weekly|monthly|araw-araw|kinsenas)\\s+(?:income|allowance|baon|salary|sweldo|sahod|kita|pay)?\\s*" +
        "(?:is|of|ko|na|ay)?\\s*(?:₱|php|p)?\\s?$num")

    internal fun statedIncome(t: String): StatedIncome? {
        val days = daysPerWeekRx.find(t)
        val rest = days?.let { t.replace(it.value, " ") } ?: t
        fun amt(n: String, dec: String, k: String) = ((n.replace(",", "") + dec).toDoubleOrNull() ?: 0.0) * (if (k.isNotEmpty()) 1000 else 1)
        // "in 9 months", "within 2 weeks" is a timeframe, not an income.
        val after = unitAfterRx.findAll(rest).firstOrNull { mr -> !Regex("\\b(in|within|by|after|for)\\s*$").containsMatchIn(rest.substring(0, mr.range.first)) }
        val (amount, unit, matched) = after?.let { Triple(amt(it.groupValues[1], it.groupValues[2], it.groupValues[3]), it.groupValues[4], it.value) }
            ?: unitBeforeRx.find(rest)?.let { Triple(amt(it.groupValues[2], it.groupValues[3], it.groupValues[4]), it.groupValues[1], it.value) }
            ?: return null
        if (amount <= 0) return null
        val n = days?.groupValues?.get(1)?.toInt()
        val freq = when (unit) {
            "daily", "day", "araw-araw", "araw" -> if (n == 5) Freq.SCHOOL_DAYS else Freq.DAILY
            "weekly", "week", "linggo", "lingguhan" -> Freq.WEEKLY
            "kinsenas", "cutoff", "cut-off", "semi-monthly" -> Freq.SEMI_MONTHLY
            else -> Freq.MONTHLY
        }
        // 6 days a week (or 3): the amount stays per allowance day; the days say when it comes.
        return StatedIncome(amount, freq, n, listOfNotNull(matched, days?.value))
    }

    /** A balance stated in the question ("i have 3185 balance", "utang ko 5k"), or null. */
    private fun statedBalance(t: String, income: StatedIncome?): Double? {
        if (!has(t, "balance", "owe", "utang", "loan", "loans", "debt", "remaining", "left to pay", "bayaran", "payable", "pay it", "pay off", "pay this")) return null
        var rest = t
        income?.parts?.forEach { rest = rest.replace(it, " ") }
        daysPerWeekRx.find(rest)?.let { rest = rest.replace(it.value, " ") }
        return amountIn(rest)?.takeIf { income == null || kotlin.math.abs(it - income.amount) > 0.01 }
    }

    /**
     * "Analyze my money and make me a plan", or a what-if with your own numbers. Reads income, jar,
     * spending, late payments and loans; says what's missing; then gives numbered steps and one
     * button that saves the plan. Nothing changes until that button is tapped.
     */
    private fun analyze(t: String, data: AppData, now: Long): Reply {
        val said = statedIncome(t)
        val balance = statedBalance(t, said)
        val strategy = data.payPlan?.strategy ?: Strategy.AVALANCHE
        val kind = data.profile?.kind ?: ProfileKind.OTHER
        val stated = said?.let { it.income.copy(label = kind.incomeLabel) }
        // Plan with the income they told me about; their saved records stay as they are until they say so.
        val d = if (stated != null) data.copy(profile = (data.profile ?: Profile(kind)).copy(incomes = listOf(stated))) else data
        val room = d.loanRoom(now)
        val e = d.payEvery()
        val per = { v: Double -> "${m(e.of(v), data)} ${e.each}" }
        val owed = data.debts.filter { !it.isCleared() }.sumOf { it.remaining() }
        val dues = data.openDues()
        val late = dues.filter { it.day < now }
        val lines = ArrayList<String>()
        val steps = ArrayList<String>()
        val chips = ArrayList<String>()

        // 1. Where things stand.
        if (room != null) lines += "• You earn about ${per(room.income)}" +
            (if (e != PayEvery.WEEK) " (${m(room.income, data)} a week)" else "") + "."
        else lines += "• I don't know your income yet, so I can't tell what's comfortable."
        val spend = data.recentWeeklySpending(now)
        if (spend != null && room != null) {
            lines += "• You've been spending about ${per(spend)}" + when {
                spend > room.income * 1.05 -> ", more than you earn. The jar is covering the gap."
                spend > room.living * 1.1 -> ", a bit more than your needs share (${per(room.living)})."
                else -> ", within what you earn."
            }
        } else if (spend == null) lines += "• Only a few days of spending logged, so I'm using a typical needs share instead."
        val jarFree = d.jarForLoans(now)
        lines += "• Your jar has ${m(data.jar.balance, data)}" +
            (if (data.jar.balance > 0) "; about ${m(jarFree, data)} isn't needed before your next income." else ".")
        val useLoans = dues.isNotEmpty() && (balance == null || kotlin.math.abs(balance - owed) <= max(50.0, owed * 0.1))
        if (useLoans) lines += "• You owe ${m(owed, data)}" + (if (late.isNotEmpty()) ", and ${late.size} installment${if (late.size == 1) " is" else "s are"} already late." else ".")
        else if (balance != null) lines += "• You owe ${m(balance, data)}" + (if (dues.isNotEmpty()) " (your Loans tab says ${m(owed, data)}; I'll use your number)." else ".")

        var action: Action? = null
        if (useLoans) {
            // 2. Compare paying from income only with using the jar now, and pick the better one.
            val inc = d.optimizePayPlan(null, strategy, now, useJar = false)!!
            val jar = d.optimizePayPlan(null, strategy, now, useJar = true)!!
            val pickJar = jar.payNow.isNotEmpty() && (jar.sim.lateCount < inc.sim.lateCount ||
                (jar.sim.doneDay ?: Long.MAX_VALUE) < (inc.sim.doneDay ?: Long.MAX_VALUE))
            val a = if (pickJar) jar else inc
            if (a.payNow.isNotEmpty()) steps += "Pay ${m(a.payNowTotal, data)} now from your jar: " +
                a.payNow.groupBy { it.name }.entries.joinToString(", ") { (n, l) -> "$n ×${l.size}" } +
                (if (a.payNow.any { it.day < now }) " (the late ones first)." else ".")
            if (a.weekly > 0) steps += "Set aside ${per(a.weekly)} for loans" +
                (room?.let { r -> ". That leaves ${per(max(0.0, r.income - r.bills - a.weekly))} for food, fare and the rest." } ?: ".")
            a.sim.doneDay?.let { steps += "You're loan-free by ${it.pretty()}" + (if (a.sim.lateCount > 0) ", with ${a.sim.lateCount} payment${if (a.sim.lateCount == 1) "" else "s"} still late on the way." else ", every due date kept.") }
            if (!a.fits) steps += "Your income can't keep every due date, so ask your lender early about a payment arrangement. It's easier before more fees pile up."
            if (pickJar && inc.sim.doneDay != null && jar.sim.doneDay != null && inc.sim.doneDay != jar.sim.doneDay)
                lines += "• Income only would finish ${inc.sim.doneDay.pretty()}" + (if (inc.sim.lateCount > jar.sim.lateCount) " and miss more due dates." else ".")
            val plan = PayPlan(a.weekly, strategy, null, useJar = a.payNow.isNotEmpty())
            action = when {
                stated != null && (data.profile?.incomes?.size ?: 0) <= 1 && !sameIncome(data, stated) -> Action.UseIncomeAndPlan(stated, plan)
                stated != null && !sameIncome(data, stated) -> Action.Open("payplan", "Open repayment plan")
                else -> Action.UsePayPlan(plan)
            }
            chips += listOf("Plan my loans in 6 months", "Is there something I should pay?")
        } else if (balance != null) {
            // A balance Bitz has no schedule for: a pace, not a schedule.
            val fromJar = if (has(t, "jar", "ipon", "savings", "have now", "meron ako", "what i have")) min(jarFree, balance) else 0.0
            val pace = room?.let { e.round(max(it.cap, it.income * 0.10), up = false) } ?: 0.0
            if (fromJar > 0) steps += "Pay ${m(fromJar, data)} now from your jar."
            if (pace > 0) {
                val weeks = ceil((balance - fromJar) / pace).toLong()
                steps += "Set aside ${per(pace)}. You'd clear ${m(balance - fromJar, data)} in about $weeks week${if (weeks == 1L) "" else "s"} (${(now + weeks * 7).pretty()})."
                if (fromJar == 0.0 && jarFree > 0) steps += "Using ${m(min(jarFree, balance), data)} of your jar now would finish it about ${(ceil(min(jarFree, balance) / pace)).toLong()} weeks sooner."
                steps += "I don't know this balance's due dates, so this is a pace, not a schedule. Add it in Loans and I'll check every due date."
            } else steps += "Tell me what you earn and how often, and I'll work out a pace."
            action = if (stated != null && (data.profile?.incomes?.size ?: 0) <= 1 && !sameIncome(data, stated)) Action.UseIncomeAndPlan(stated, null)
                else Action.Open("newloan", "Add it as a loan")
            chips += listOf("How much can I spend today?")
        } else {
            // No loans: the week's plan and what's safe to spend.
            val p = d.weeklyPlan(now)
            if (p.health == Health.NO_INCOME) return Reply(lines.joinToString("\n") + "\nAdd your income and I'll build the plan around it.", Action.Open("profile", "Add income"))
            val sts = data.safeToSpend(now)
            steps += if (sts.short > 0) "Your jar is ${m(sts.short, data)} short for what's due ${sts.untilText}: hold off on extras until then."
                else "Spend up to ${m(sts.perDay, data)} a day ${sts.untilText}. That's after everything due."
            p.lines.take(3).forEach { steps += "${it.title}: ${per(it.weekly)}." }
            if (p.lines.none { it.kind == PlanLine.Kind.GOAL }) steps += "No goal yet. Even ${per(e.round(p.income * 0.05, up = true))} into one builds the habit."
            action = if (stated != null && (data.profile?.incomes?.size ?: 0) <= 1 && !sameIncome(data, stated)) Action.UseIncomeAndPlan(stated, null) else Action.Open("plan", "Open plan")
            chips += listOf("How much should I save every month?", "Why am I running out of money?")
        }
        if (stated != null && !sameIncome(data, stated) && (data.profile?.incomes?.isNotEmpty() == true))
            lines += "• Your profile has a different income. I used yours from this message."
        val text = "Here's where you stand:\n" + lines.joinToString("\n") +
            (if (steps.isNotEmpty()) "\n\nMy plan:\n" + steps.mapIndexed { i, x -> "${i + 1}. $x" }.joinToString("\n") else "")
        return Reply(text, action, chips.distinct())
    }

    private fun sameIncome(data: AppData, i: Income) = data.profile?.incomes?.any { it.freq == i.freq && it.allowanceDays() == i.allowanceDays() && kotlin.math.abs(it.amount - i.amount) < 0.5 } == true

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
        val sts = data.safeToSpend()
        val extraLine = when {
            sts.safe - amount < 0 && sts.safe >= 0 -> " That dips into money kept for what's due ${sts.untilText}."
            sts.safe < 0 -> " Heads up: your jar is already short for what's due."
            else -> ""
        }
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
        val a = amount ?: weekly.upToCentavo().takeIf { it > 0 } ?: 100.0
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
        val s = data.safeToSpend(now)
        if (data.jar.balance <= 0 && data.txns.isEmpty()) return Reply(
            "Your jar is empty, so there's nothing to spend yet. Add the money you have and I'll work out a safe daily amount.",
            Action.Open("addfunds", "Add money"),
        )
        val stale = if (s.stale && data.txns.isNotEmpty()) " Your spending isn't updated for a few days, so the real number may be lower." else ""
        val reserved = if (s.reserved > 0) " after keeping ${m(s.reserved, data)} for what's due and your plans" else ""
        return Reply(
            when {
                s.short > 0 -> "Nothing extra today. Your jar is ${m(s.short, data)} short for what's due ${s.untilText}, so stick to needs and add funds when you can."
                else -> "You can spend about ${m(s.perDay, data)} a day ${s.untilText}$reserved." +
                    (if (s.spentToday > 0) " You've spent ${m(s.spentToday, data)} today." else "") +
                    " You can still spend ${m(s.safe, data)} in total." + stale
            },
            Action.Open("safe", "See how it's worked out"),
            chips = listOf("What's due this week?", "Tips to save more"),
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
        if (f != null && f.runsShort) parts += "At this pace your jar runs out around ${f.lowestDay.pretty()}, before ${f.untilWhat ?: f.until.pretty()}." +
            if (f.early) " That's an early guess from ${f.basisDays} day${if (f.basisDays == 1) "" else "s"} of records." else ""
        if (parts.isEmpty()) return Reply("I don't see enough entries yet to tell. Log what you spend for a week (even small buys), and I'll show you where it goes.",
            chips = listOf("Spent 150 on lunch"))
        return Reply("Here's what I see:\n" + parts.joinToString("\n") { "• $it" }, Action.Open("analysis", "See the full picture"),
            chips = listOf("How much can I spend this week?", "Tips to save more"))
    }

    /** "How much can I spend this week?" */
    private fun week(data: AppData, now: Long): Reply {
        val s = data.safeToSpend(now)
        val spent = data.spentThisWeek(now)
        val spentLine = if (spent > 0) " You've spent ${m(spent, data)} so far this week." else ""
        return Reply(
            if (s.short > 0) "You're ${m(s.short, data)} short for what's due ${s.untilText}.$spentLine Needs only until money comes in keeps your payments safe."
            else "You can still spend ${m(s.safe, data)} ${s.untilText}, about ${m(s.perDay, data)} a day.$spentLine" +
                (if (s.noIncome) " I don't know when money comes in next, so I've spread it over 7 days." else ""),
            Action.Open("safe", "See how it's worked out"),
            chips = listOf("Why am I running out of money?", "What's due this week?"))
    }

    /** "Will my money last until payday?" Uses only money in the jar; expected income is never counted. */
    private fun last(data: AppData, now: Long): Reply {
        val s = data.safeToSpend(now)
        if (s.noIncome) return Reply("I don't know when money comes in next. Add your income and payday and I can check if your jar lasts.",
            Action.Open("profile", "Add income"))
        val usual = data.dailySpending(now)
        val stale = if (s.stale) " Your spending isn't fully recorded, so treat this as a rough guess." else ""
        val est = if (s.incomeEstimated) " The date is an estimate." else ""
        return Reply(
            when {
                s.short > 0 -> "Not yet. Your jar is ${m(s.short, data)} short for what's due ${s.untilText}, even before daily spending.$est"
                usual == null -> "Probably. After what's due, ${m(s.safe, data)} is left ${s.untilText}, about ${m(s.perDay, data)} a day. I need about a week of entries to compare it with your usual spending.$est"
                usual > s.perDay * 1.1 + 1 -> "Not at this pace. You usually spend about ${m(usual, data)} a day, but ${m(s.perDay, data)} a day is what's safe ${s.untilText}.$est$stale"
                else -> "Yes. You usually spend about ${m(usual, data)} a day, and up to ${m(s.perDay, data)} a day is safe ${s.untilText}.$est$stale"
            },
            Action.Open("safe", "See how it's worked out"))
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
        val earned = data.txns.filter { it.isIncome && it.epochDay in s..e }.sumOf { it.amount }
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
        val inc = data.optimizePayPlan(target, strategy, now)
            ?: return Reply("You don't have any loans to plan. Nice! Add one in Loans if that changes.", chips = listOf("What's due this week?"))
        // Using what's already in the jar helps when it keeps more due dates or finishes sooner.
        val jar = data.optimizePayPlan(target, strategy, now, useJar = true)!!
        val a = if (jar.payNow.isNotEmpty() && (jar.sim.lateCount < inc.sim.lateCount ||
                (jar.sim.doneDay ?: Long.MAX_VALUE) < (inc.sim.doneDay ?: Long.MAX_VALUE))) jar else inc
        val action = if (a.fits || a.room == null) Action.UsePayPlan(PayPlan(a.weekly, strategy, target, a.payNow.isNotEmpty())) else Action.Open("payplan", "Open repayment plan")
        return Reply(a.text, action, chips = listOf("Plan my loans in 6 months", "Pay off in 1 year", "Analyze my finances"))
    }

    private fun plan(data: AppData): Reply {
        val p = data.weeklyPlan()
        if (p.health == Health.NO_INCOME) return Reply(p.tip, Action.Open("profile", "Add income"))
        val lines = p.lines.take(5).joinToString("\n") { "• ${it.title}: ${m(it.weekly, data)}" }
        val sts = data.safeToSpend()
        val safe = if (sts.short > 0) "Right now your jar is ${m(sts.short, data)} short for what's due ${sts.untilText}."
            else "You can still spend ${m(sts.safe, data)}, about ${m(sts.perDay, data)} a day ${sts.untilText}."
        return Reply("This week, set aside ${m(p.committed, data)} of about ${m(p.income, data)}:\n$lines\n${p.tip} $safe", Action.Open("plan", "Open plan"))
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


    // ---------- the questions people ask most ----------

    /** "before the 15th", "by the 30th", "bago mag 15" → (matched text, that day). */
    internal fun dayRef(t: String, now: Long): Pair<String, Long>? {
        val mr = Regex("\\b(?:before|by|until|till|bago|hanggang)\\s+(?:the\\s+|ang\\s+|mag\\s+)?(\\d{1,2})(?:st|nd|rd|th)?\\b").find(t) ?: return null
        val dom = mr.groupValues[1].toInt().takeIf { it in 1..31 } ?: return null
        val d = now.date()
        var target = d.withDayOfMonth(minOf(dom, d.lengthOfMonth()))
        if (!target.isAfter(d)) { val n = d.plusMonths(1); target = n.withDayOfMonth(minOf(dom, n.lengthOfMonth())) }
        return mr.value to target.toEpochDay()
    }

    /** "How much should I keep for groceries?" */
    private fun keepFor(t: String, data: AppData, now: Long): Reply {
        val cat = categoryOf(t) ?: return unknown(t, data, now)
        val b = data.budgets.firstOrNull { it.category == cat }
        val s = data.safeToSpend(now)
        if (b != null) {
            val st = data.budgetStatus(b, now)
            val held = s.essentials.firstOrNull { it.name == cat }?.amount
            return Reply("Your ${cat.lowercase()} budget is ${m(b.limit, data)} ${b.period.per}, and ${m(max(0.0, st.left), data)} of it is left." +
                (if (held != null) " Bitz keeps ${m(held, data)} for it out of what you can spend ${s.untilText}." else ""),
                Action.Open("safe", "What can I spend?"))
        }
        val usual = spentIn(data, now - 27, now, cat).sumOf { it.amount } / 4
        return Reply(
            if (usual > 0) "You usually spend about ${m(usual, data)} a week on ${cat.lowercase()}. Make that a budget and Bitz keeps it aside before showing what's safe to spend."
            else "I don't see ${cat.lowercase()} spending yet. Add a weekly budget for it and Bitz keeps it aside before showing what's safe to spend.",
            Action.Open("budget", "Add a budget"))
    }

    /** "My allowance is delayed": how far the jar stretches if money comes 3 or 7 days late. */
    private fun delayed(data: AppData, now: Long): Reply {
        val s = data.safeToSpend(now)
        if (s.noIncome) return Reply("Add your income and when it comes, and I'll show how long your jar lasts if it's late.", Action.Open("profile", "Add income"))
        val l3 = data.safeToSpend(now, s.until + 3); val l7 = data.safeToSpend(now, s.until + 7)
        fun line(x: SafeToSpend) = if (x.short > 0) "you'd be ${m(x.short, data)} short" else "about ${m(x.perDay, data)} a day"
        return Reply(
            "Right now it's ${m(s.perDay, data)} a day. If it's 3 days late: ${line(l3)}. A week late: ${line(l7)}. " +
                "That counts payments due in the meantime and only the money already in your jar." +
                (if (s.reservedCommitments > 0) " If it gets tight, pausing this week's savings frees ${m(s.reservedCommitments, data)}." else ""),
            Action.Open("safe", "What can I spend?"), chips = listOf("Can I skip saving this week?", "What's due this week?"))
    }

    /** "Can I send padala this month?" */
    private fun padala(amount: Double?, data: AppData, now: Long): Reply {
        val s = data.safeToSpend(now)
        val aside = data.goals.firstOrNull { it.isSetAside && normalize(it.name).contains("padala") }
        if (aside != null) {
            val need = amount ?: aside.target
            val missing = max(0.0, need - aside.saved)
            return Reply(
                if (missing <= 0.005) "Yes. Your ${aside.name} set-aside has ${m(aside.saved, data)}, so it's ready. Tap Use it in Goals when you send it. Your jar stays the same."
                else "Your ${aside.name} set-aside has ${m(aside.saved, data)} of ${m(need, data)}" + (aside.deadlineEpochDay?.let { ", needed ${it.relative()}" } ?: "") + ". " +
                    (if (s.safe >= missing) "The ${m(missing, data)} still missing fits in what you can still spend (${m(s.safe, data)})."
                    else "The ${m(missing, data)} still missing is more than is safe to spend now (${m(max(0.0, s.safe), data)})."),
                Action.Open("goals", "Open Goals"))
        }
        return Reply(
            when {
                amount != null && s.safe >= amount -> "Yes. ${m(amount, data)} fits: you can still spend ${m(s.safe, data)} ${s.untilText}, after what's due. You'd have about ${m((s.safe - amount) / s.days, data)} a day left."
                amount != null -> "Not without cutting into what's due. you can still spend ${m(max(0.0, s.safe), data)} ${s.untilText}."
                else -> "Up to ${m(max(0.0, s.safe), data)} won't touch what's due ${s.untilText}."
            } + " If you send padala regularly, a Padala set-aside keeps it ready.",
            Action.Open("setaside", "Set aside for padala"))
    }

    /** "Can I skip saving this week?" Yes, with what it frees and what it costs. Set-asides needed before payday stay. */
    private fun skip(data: AppData, now: Long): Reply {
        val s = data.safeToSpend(now)
        // This week's goal amounts still to go in (goal amounts are a choice, never held back from Safe to spend).
        val left = data.weeklyPlan(now).lines.filter { it.kind == PlanLine.Kind.GOAL }.mapNotNull { l ->
            val g = data.goals.find { it.id == l.refId } ?: return@mapNotNull null
            (g to minOf(l.weekly.upToCentavo() - max(0.0, g.savedThisWeek(now)), g.target - g.saved)).takeIf { it.second >= 0.01 }
        }
        val needed = left.filter { (g, _) -> g.isSetAside && (g.deadlineEpochDay ?: Long.MAX_VALUE) <= s.until }
        val skippable = left - needed.toSet()
        val free = skippable.sumOf { it.second }
        if (free <= 0) return Reply(
            if (left.isEmpty()) "There's nothing left to save this week, so there's nothing to skip."
            else "What's left is for set-asides needed before your next income, so I'd keep it.",
            chips = listOf("How much can I spend this week?"))
        return Reply(
            "You can. Skipping frees ${m(free, data)}: it simply stays in your jar this week. " +
                "${skippable.joinToString { it.first.name }} would finish about a week later. Nothing to undo, just don't tick them this week." +
                (if (needed.isNotEmpty()) " ${needed.joinToString { it.first.name }} is needed before your next income, so keep that one." else ""),
            Action.Open("safe", "What can I spend?"))
    }

    /** "Which expenses should I reduce?" Wants before needs, with the trend. */
    private fun reduce(data: AppData, now: Long): Reply {
        val recent = spentIn(data, now - 29, now).filter { data.isEveryday(it) }
        if (recent.size < 5) return Reply("I need a few more weeks of spending to see what to cut. Keep logging and ask me again.")
        val prev = spentIn(data, now - 59, now - 30).filter { data.isEveryday(it) }.groupBy { it.category }.mapValues { (_, v) -> v.sumOf { it.amount } }
        val by = recent.groupBy { it.category }.mapValues { (_, v) -> v.sumOf { it.amount } }.entries.sortedByDescending { it.value }
        val wants = by.filter { it.key !in essentialCategories }
        val lines = wants.take(2).ifEmpty { by.take(2) }.map { e ->
            val p = prev[e.key]
            val trend = if (p != null && p > 0) ((e.value - p) / p * 100).toInt() else null
            "• ${e.key}: ${m(e.value, data)} in 30 days" +
                (trend?.let { if (it >= 10) ", up $it%" else if (it <= -10) ", down ${-it}%" else "" } ?: "") +
                ". A fifth less frees ${m(e.value * 0.2 / 4.3, data)} a week."
        }
        return Reply(
            (if (wants.isEmpty()) "Most of your spending is on needs. The biggest:\n" else "Start with these:\n") + lines.joinToString("\n") +
                (if (wants.isNotEmpty()) "\nFood and fare are needs, so I left them out." else ""),
            Action.Open("analysis", "See where it went"), chips = listOf("Are my small purchases adding up?"))
    }

    /** "Are my small purchases adding up?" Spends under ₱100 in 30 days. */
    private fun small(data: AppData, now: Long): Reply {
        val all = spentIn(data, now - 29, now).filter { data.isEveryday(it) }
        val small = all.filter { it.amount < 100 }
        if (small.isEmpty()) return Reply("No spends under ${m(100.0, data)} in the last 30 days, so nothing small is adding up.")
        val total = small.sumOf { it.amount }
        val share = total / all.sumOf { it.amount }.coerceAtLeast(1.0)
        val top = small.groupBy { it.note.trim().lowercase().ifBlank { it.category.lowercase() } }.maxByOrNull { (_, v) -> v.sumOf { it.amount } }!!.value
        val topName = top.first().note.trim().ifBlank { top.first().category }
        return Reply(
            (if (share >= 0.2) "Yes. " else "A little. ") + "${small.size} spends under ${m(100.0, data)} came to ${m(total, data)} in 30 days " +
                "(${(share * 100).toInt()}% of your spending), about ${m(total / 4.3, data)} a week. The biggest: $topName, ${m(top.sumOf { it.amount }, data)} over ${top.size} time${if (top.size == 1) "" else "s"}.",
            Action.Open("analysis", "See where it went"))
    }

    /** "What if I pay ₱500 extra on my loan?" The end date moves; interest only when it's certain. */
    private fun extraOnLoan(t: String, amount: Double, data: AppData, now: Long): Reply {
        val open = data.debts.filter { !it.isCleared() }
        if (open.isEmpty()) return Reply("You don't have loans in Bitz. Add one and I'll show what paying extra does.", Action.Open("newloan", "Add a loan"))
        val named = open.firstOrNull { x -> nameWords(x.name).any { has(t, it) } }
        val d = named ?: open.maxByOrNull { it.effectiveMonthlyRatePct() }!!
        val p = d.extraPaymentPreview(amount)
        val s = data.safeToSpend(now)
        val effect = when {
            p.newDoneDay == null -> "${m(amount, data)} clears ${d.name} completely."
            p.installmentsSooner == 0 -> "${m(amount, data)} is less than one ${d.name} installment, so it lowers what's left but the end date stays ${p.oldDoneDay?.pretty()}."
            else -> "${m(amount, data)} extra on ${d.name} covers ${p.installmentsSooner} installment${if (p.installmentsSooner > 1) "s" else ""}, so you'd finish ${p.newDoneDay.pretty()} instead of ${p.oldDoneDay?.pretty()}."
        }
        val interest = if (p.interestSaved != null) " It has no interest, so it saves time, not money."
            else " Whether it also lowers the interest depends on ${d.name}'s own rules for paying early, so this is an estimate. Check with them first."
        val fit = if (s.safe >= amount) " It fits: you can still spend ${m(s.safe, data)}." else " Careful: you can still spend ${m(max(0.0, s.safe), data)}, so it would cut into what's due."
        return Reply(effect + interest + fit + (if (named == null && open.size > 1) " (I picked ${d.name}, your costliest loan.)" else ""),
            Action.Open("payplan", "Open repayment plan"))
    }

    /** "Will I have enough before the 15th?" / "Can I buy ₱500 shoes before the 30th?" */
    private fun before(day: Long, amount: Double?, data: AppData, now: Long): Reply {
        val s = data.safeToSpend(now, day)
        val inc = data.nextIncome(now)
        val incomeNote = if (inc != null && inc.day <= day) " Your ${inc.label.lowercase()} should come ${inc.day.relative()}, but I only count money already in your jar." else ""
        val dues = if (s.reservedPayments > 0) " after ${m(s.reservedPayments, data)} due by then" else ""
        return Reply(
            when {
                amount != null && s.safe >= amount -> "Yes. Until ${day.pretty()} you have ${m(s.safe, data)} safe to spend$dues, so ${m(amount, data)} leaves ${m(s.safe - amount, data)}."
                amount != null -> "Not safely. Until ${day.pretty()} only ${m(max(0.0, s.safe), data)} is safe to spend$dues."
                s.short > 0 -> "You're ${m(s.short, data)} short for what's due by ${day.pretty()}."
                else -> "Yes. Until ${day.pretty()}: ${m(s.safe, data)} safe to spend$dues, about ${m(s.perDay, data)} a day."
            } + incomeNote,
            Action.Open("safe", "What can I spend?"))
    }

    /** "What about next month?" Dues are known; income and spending are estimates and say so. */
    private fun nextMonth(data: AppData, now: Long): Reply {
        val ms = monthStart(addMonths(monthStart(now), 1)); val me = monthEnd(ms)
        val days = (me - ms + 1).toInt()
        val name = ms.date().month.getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.ENGLISH)
        val dues = data.duesBetween(ms, me)
        val due = dues.sumOf { it.amount }
        val income = (data.profile?.weeklyIncome() ?: 0.0) * days / 7
        val goals = data.weeklyPlan(now).lines.filter { it.kind == PlanLine.Kind.GOAL }.sumOf { it.weekly } * days / 7
        val living = (data.dailySpending(now) ?: 0.0) * days
        val lines = mutableListOf<String>()
        lines += "• Due: ${m(due, data)}" + (if (dues.isNotEmpty()) " (${dues.map { it.name }.distinct().take(3).joinToString()})" else "")
        if (goals > 0) lines += "• Goals and set-asides: about ${m(goals, data)}"
        if (living > 0) lines += "• Daily spending at your usual pace: about ${m(living, data)}"
        val left = income - due - goals - living
        val end = when {
            income <= 0 -> "Add your income and I can tell you if it fits."
            left >= 0 -> "Expected income is about ${m(income, data)}, which leaves around ${m(left, data)} spare. Income is an estimate until it's in your jar."
            else -> "That's about ${m(-left, data)} more than the ${m(income, data)} you usually bring in. Moving a goal date or cutting a want would close the gap."
        }
        return Reply("$name, roughly:\n" + lines.joinToString("\n") + "\n" + end, Action.Open("plan", "Open plan"))
    }

    private fun pick(seed: Long, vararg s: String) = s[(seed % s.size).toInt()]

    // ---------- proactive ----------

    /** One short, useful nudge for the home screen. */
    fun insight(data: AppData, now: Long = today()): String {
        // The same top check-up item Home and Analysis show, so Bitzy never says something different.
        val top = data.insights(now).firstOrNull()
        if (top != null) return "${top.title}. ${top.body}".replace("..", ".")
        if (data.profile == null) return "Tell me what you earn and I'll plan what to save and pay each week."
        val s = data.safeToSpend(now)
        return "You can spend about ${m(s.perDay, data)} a day ${s.untilText}."
    }
}
