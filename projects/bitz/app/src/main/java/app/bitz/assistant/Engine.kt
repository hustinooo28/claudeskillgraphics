package app.bitz.assistant

import app.bitz.data.*
import app.bitz.assistant.Bitzy.Reply
import app.bitz.assistant.Bitzy.Action

/**
 * Bitzy's engine: the part that understands a question before anything is answered. Runs on the
 * phone; nothing is sent anywhere.
 *
 * 1. Parse: pulls out what the message is about (the cart, the streak, one of your goals or loans
 *    by name, an item you bought), the time it covers (today, this week, last week, this month)
 *    and what kind of answer it wants (a total, a count, a list, the biggest, a date).
 * 2. Rank: every skill scores the parse from those features. Only a clear winner answers;
 *    otherwise the message goes on to Bitzy's older rules.
 * 3. Answer: from the same domain functions the screens use, never a guessed figure. Money is
 *    added up in centavos.
 *
 * It also remembers the topic of its last answer, so "and last week?" or "which was the biggest?"
 * after a cart answer stay about the cart.
 */
internal object Engine {

    enum class Skill { CART, CART_ITEM, STREAK, GOAL, LOAN }

    enum class Ask { TOTAL, COUNT, LIST, BIGGEST, SMALLEST, WHEN, STATUS }

    data class Period(val label: String, val from: Long, val to: Long, val key: String)

    data class Parsed(
        val text: String,
        val period: Period?,
        val asks: Set<Ask>,
        /** 0..1: how strongly the message is about the cart. */
        val cart: Double,
        val streak: Boolean,
        val goal: Goal?,
        val debt: Debt?,
        val items: List<CartItem>,
        /** An amount plus a doing word ("paid 265", "saved 100"): a change, not a question. */
        val doing: Boolean,
        val question: Boolean,
    )

    // ---------- 1. parse ----------

    private fun has(t: String, vararg words: String) = words.any { w ->
        if (w.contains(' ')) t.contains(w) else Regex("\\b${Regex.escape(w)}\\b").containsMatchIn(t)
    }

    private val strongCart = arrayOf("cart", "carts", "kart", "basket", "shopping cart")
    private val weakCart = arrayOf("items", "item", "bought", "buy", "binili", "nabili", "pinamili", "purchases", "purchase", "bili")

    fun period(t: String, now: Long): Period? {
        val ws = weekStartOf(now)
        return when {
            has(t, "last week", "noong isang linggo", "nakaraang linggo", "previous week") -> Period("last week", ws - 7, ws - 1, "last week")
            has(t, "yesterday", "kahapon") -> Period("yesterday", now - 1, now - 1, "yesterday")
            has(t, "today", "ngayon", "ngayong araw", "kanina") -> Period("today", now, now, "today")
            has(t, "this month", "ngayong buwan", "month") -> Period("this month", monthStart(now), now, "this month")
            has(t, "this week", "ngayong linggo", "week", "linggo") -> Period("this week", ws, ws + 6, "this week")
            else -> null
        }
    }

    private fun asks(t: String): Set<Ask> {
        val out = HashSet<Ask>()
        if (has(t, "how much", "magkano", "total", "sum", "cost", "costs", "kabuuan", "lahat lahat", "worth", "price", "presyo", "spent", "gastos")) out += Ask.TOTAL
        if (has(t, "how many", "ilan", "count", "number of")) out += Ask.COUNT
        if (has(t, "what", "ano", "list", "show", "which", "alin", "items", "laman", "inside", "nasa")) out += Ask.LIST
        if (has(t, "biggest", "most expensive", "priciest", "pinakamahal", "largest", "highest", "top")) out += Ask.BIGGEST
        if (has(t, "cheapest", "smallest", "pinakamura", "lowest")) out += Ask.SMALLEST
        if (has(t, "when", "kailan", "what day", "anong araw", "date")) out += Ask.WHEN
        if (has(t, "how is", "how's", "hows", "status", "kumusta", "progress", "left", "natitira", "how far", "remaining", "doing")) out += Ask.STATUS
        return out
    }

    private fun words(s: String) = s.lowercase().replace(Regex("[^a-z0-9ñ ]+"), " ").split(' ').filter { it.length >= 2 }

    /** Damerau–Levenshtein ≤ 1, for long words only: "tiktok" ~ "tiktk". */
    private fun near(a: String, b: String): Boolean {
        if (a == b) return true
        if (a.length < 4 || b.length < 4 || kotlin.math.abs(a.length - b.length) > 1) return false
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

    private val filler = setOf("my", "the", "for", "and", "new", "fund", "loan", "goal", "of", "sa", "ng", "ko", "na", "item")

    /**
     * How well a name ("TikTok PayLater", "New phone") is mentioned in [t], 0..1: the share of its
     * telling words found (allowing one typo in longer words). Generic words like "loan" don't count.
     */
    fun mention(name: String, t: String): Double {
        val tw = words(t)
        val all = words(name)
        val nw = all.filter { it !in filler }.ifEmpty { all }
        if (nw.isEmpty()) return 0.0
        // Words run together count too: "paylater" for "Pay Later".
        val joined = tw.joinToString("")
        val hit = nw.count { w -> tw.any { near(it, w) } || (w.length >= 4 && w in joined) }
        return hit.toDouble() / nw.size
    }

    private fun <T> best(list: List<T>, name: (T) -> String, t: String): T? =
        list.map { it to mention(name(it), t) }.filter { it.second >= 0.99 || (it.second >= 0.5 && words(name(it.first)).size >= 2) }
            .maxByOrNull { it.second }?.first

    fun parse(t: String, data: AppData, now: Long): Parsed {
        val strong = has(t, *strongCart)
        val weak = data.cart.isNotEmpty() && has(t, *weakCart)
        val cart = if (strong) 1.0 else if (weak) 0.5 else 0.0
        val amount = Bitzy.amountIn(t) != null
        val doing = amount && has(t, "paid", "pay", "bayad", "nagbayad", "saved", "save", "ipon", "spent", "spend", "got", "received",
            "add", "put", "bought", "bumili", "earned", "repaid", "deposit", "itabi")
        // Items named in the message: whole names, so "tea" alone doesn't pick "milk tea".
        val items = data.cart.filter { it.name.isNotBlank() && !it.name.equals("item", true) && mention(it.name, t) >= 0.99 }
        return Parsed(
            text = t,
            period = period(t, now),
            asks = asks(t),
            cart = cart,
            streak = has(t, "streak", "streaks", "check in", "check-in", "days kept", "sunod sunod"),
            goal = best(data.goals, { it.name }, t),
            debt = best(data.debts.filter { !it.isCleared() }.ifEmpty { data.debts }, { it.name }, t),
            items = items,
            doing = doing,
            question = t.contains('?') || Regex("^(how|what|when|which|is|are|did|do|magkano|ilan|ano|kailan|kumusta|alin|show|list|tell)\\b").containsMatchIn(t) ||
                asks(t).isNotEmpty(),
        )
    }

    // ---------- 2. rank ----------

    fun rank(p: Parsed): List<Pair<Skill, Double>> {
        val s = HashMap<Skill, Double>()
        if (p.doing) return emptyList()       // changes go to the rules that make them
        s[Skill.CART] = p.cart * 1.2 + (if (p.cart > 0 && p.asks.isNotEmpty()) 0.6 else 0.0) +
            (if (p.cart > 0 && p.period != null) 0.2 else 0.0) - (if (p.goal != null || p.debt != null) 0.4 else 0.0)
        s[Skill.CART_ITEM] = (if (p.items.isNotEmpty()) 0.9 else 0.0) + (if (p.items.isNotEmpty() && (Ask.TOTAL in p.asks || Ask.WHEN in p.asks)) 0.6 else 0.0)
        s[Skill.STREAK] = if (p.streak) 1.6 else 0.0
        s[Skill.GOAL] = (if (p.goal != null) 1.0 else 0.0) + (if (p.goal != null && p.question) 0.5 else 0.0)
        // "Did I pay SPayLater?" is about payments made: the older rules answer that from the ledger.
        val payments = has(p.text, "pay", "paid", "repay", "repaid", "bayad", "nabayaran", "nagbayad", "settle", "settled")
        s[Skill.LOAN] = if (p.debt == null || payments) 0.0 else 1.0 + (if (p.question) 0.5 else 0.0)
        return s.entries.map { it.key to it.value }.filter { it.second > 0 }.sortedByDescending { it.second }
    }

    // ---------- 3. answer ----------

    /** Bitzy's answer when the engine is sure, or null to let the older rules try. */
    fun handle(t: String, data: AppData, now: Long, prev: String?): Reply? {
        val p = parse(t, data, now)
        // A short follow-up to a cart answer: "and last week?", "which was the biggest?"
        if (prev != null && prev.startsWith("ENGINE_CART") && !p.doing && p.goal == null && p.debt == null && !p.streak &&
            t.split(' ').size <= 6 && (p.period != null || p.asks.isNotEmpty())
        ) return cart(p.copy(cart = 1.0), data, now, prevPeriod = prev.substringAfter(':', ""))
        val ranked = rank(p)
        val (top, score) = ranked.firstOrNull() ?: return null
        val second = ranked.getOrNull(1)?.second ?: 0.0
        if (score < 1.4 || score - second < 0.3) return null
        return when (top) {
            Skill.CART -> cart(p, data, now, null)
            Skill.CART_ITEM -> item(p, data, now)
            Skill.STREAK -> streak(data, now)
            Skill.GOAL -> goal(p.goal!!, data, now)
            Skill.LOAN -> loan(p.debt!!, data, now)
        }
    }

    private fun pesos(c: Long, data: AppData) = money(c.pesos(), data.settings.currency, c % 100 != 0L)

    private fun dayName(d: Long) = java.time.LocalDate.ofEpochDay(d).dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.getDefault())

    private fun cart(p: Parsed, data: AppData, now: Long, prevPeriod: String?): Reply {
        val ws = weekStartOf(now)
        val per = p.period ?: prevPeriod?.let { period(it, now) } ?: Period("this week", ws, ws + 6, "this week")
        val items = data.cart.filter { it.epochDay in per.from..per.to }.sortedWith(compareBy({ it.epochDay }, { it.minute ?: 0 }))
        val topic = "ENGINE_CART:${per.key}"
        val chips = buildList {
            if (per.key != "last week") add("What was in my cart last week?")
            if (Ask.BIGGEST !in p.asks) add("Biggest item in my cart?")
            add("How much can I spend this week?")
        }
        if (items.isEmpty()) return Reply(
            "Your cart is empty ${per.label}." + if (per.key == "this week" || per.key == "today") " Tap + on the cart to add what you buy." else "",
            action = if (per.to >= now) Action.Open("addcart", "Add to cart") else null, chips = chips, topic = topic,
        )
        val priced = items.mapNotNull { i -> data.priceCents(i)?.let { i to it } }
        val total = priced.sumOf { it.second }
        val unpriced = items.size - priced.size
        val note = if (unpriced > 0) " ($unpriced without a price, not counted)" else ""
        val text = when {
            Ask.BIGGEST in p.asks && priced.isNotEmpty() -> priced.maxBy { it.second }.let { (i, c) ->
                "The biggest ${per.label}: ${i.name}, ${pesos(c, data)} on ${dayName(i.epochDay)}." +
                    if (total > 0) " That's ${(c * 100 / total)}% of the ${pesos(total, data)} total." else ""
            }
            Ask.SMALLEST in p.asks && priced.isNotEmpty() -> priced.minBy { it.second }.let { (i, c) ->
                "The smallest ${per.label}: ${i.name}, ${pesos(c, data)} on ${dayName(i.epochDay)}."
            }
            Ask.COUNT in p.asks && Ask.TOTAL !in p.asks -> "${items.size} item${if (items.size == 1) "" else "s"} in your cart ${per.label}."
            Ask.LIST in p.asks && Ask.TOTAL !in p.asks -> "In your cart ${per.label}:\n" + lines(items, data) + "\nTotal ${pesos(total, data)}$note."
            else -> "Your cart ${per.label}: ${pesos(total, data)} for ${items.size} item${if (items.size == 1) "" else "s"}$note.\n" + lines(items.take(5), data) +
                if (items.size > 5) "\n…and ${items.size - 5} more" else ""
        }
        return Reply(text, chips = chips, topic = topic)
    }

    private fun lines(items: List<CartItem>, data: AppData) = items.joinToString("\n") { i ->
        "• ${i.emoji ?: suggestEmoji(i.name)} ${i.name}: " + (data.priceCents(i)?.let { pesos(it, data) } ?: "no price") + " · ${dayName(i.epochDay)}"
    }

    private fun item(p: Parsed, data: AppData, now: Long): Reply {
        val found = p.items.sortedByDescending { it.epochDay }
        val first = found.first()
        val priced = found.mapNotNull { data.priceCents(it) }
        val text = if (found.size == 1) {
            val c = data.priceCents(first)
            "${first.name}: ${c?.let { pesos(it, data) } ?: "no price saved"}, ${first.epochDay.relative()}" +
                (if (first.txnId != null) ", paid from ${data.jar.name}." else ".")
        } else {
            "You bought ${first.name} ${found.size} times: ${pesos(priced.sum(), data)} in all.\n" +
                found.take(5).joinToString("\n") { i -> "• ${i.epochDay.pretty()}: " + (data.priceCents(i)?.let { pesos(it, data) } ?: "no price") }
        }
        return Reply(text, chips = listOf("What's in my cart this week?"), topic = "ENGINE_CART:this week")
    }

    private fun streak(data: AppData, now: Long): Reply {
        val cur = Streaks.current(data, now)
        val best = maxOf(data.settings.bestStreak, cur)
        val today = when {
            Streaks.doneToday(data, now) -> "Today is already kept."
            Streaks.restDay(data, now) -> "Today is a rest day, so it's safe."
            Streaks.paused(data, now) -> "It's paused: the jar is short for this week's loan payment."
            Streaks.payPending(data, now) -> "Record this week's loan payment to keep it today."
            Streaks.canCheckIn(data, now) -> "Everything's done today: tap today's square to keep it."
            else -> {
                val n = data.checkOffs(now).count { it.isForToday(now) }
                "$n thing${if (n == 1) "" else "s"} to do today to keep it."
            }
        }
        val head = if (cur == 0) "No streak running yet (best: $best)." else "You're on a $cur-day streak (best: $best)."
        val next = Streaks.nextStage(cur)?.let { " ${it.days - cur} more day${if (it.days - cur == 1) "" else "s"} to the next coin stage." } ?: ""
        return Reply("$head $today$next", action = Action.Open("coins", "See my coins"),
            chips = listOf("Is there something I should pay?"), topic = "STREAK")
    }

    private fun goal(g: Goal, data: AppData, now: Long): Reply {
        val saved = g.saved.cents(); val target = g.target.cents()
        if (saved >= target) return Reply("${g.name} is done: ${pesos(saved, data)} saved. 🎉", chips = listOf("How much have I saved?"), topic = "SAVED")
        val pct = if (target > 0) saved * 100 / target else 0
        val next = data.goalSummary(now).next?.takeIf { it.goal.id == g.id }
        val pace = g.pace()
        val paceText = when (pace.pace) {
            Pace.AHEAD -> " Ahead of schedule."
            Pace.ON_TRACK -> " On track for ${g.deadlineEpochDay?.pretty()}."
            Pace.BEHIND -> " Behind by ${pesos(pace.gap.cents(), data)} for ${g.deadlineEpochDay?.pretty()}."
            else -> ""
        }
        val text = "${g.name}: ${pesos(saved, data)} of ${pesos(target, data)} ($pct%). ${pesos(target - saved, data)} to go." + paceText +
            (next?.let { "\nNext: ${pesos(it.amount.cents(), data)} ${it.day.relative()}." } ?: "")
        return Reply(text, action = next?.let { Action.Save(g.id, g.name, it.amount) },
            chips = listOf("When will I reach my goal?", "How much have I saved?"), topic = "SAVED")
    }

    private fun loan(d: Debt, data: AppData, now: Long): Reply {
        if (d.isCleared()) return Reply("${d.name} is fully paid. 🎉", chips = listOf("How much do I owe?"), topic = "OWE")
        val sched = d.schedule()
        val paid = sched.count { it.paid }
        val left = d.remaining().cents()
        val next = d.nextDue()
        val text = "${d.name}: ${pesos(left, data)} left to pay ($paid of ${sched.size} installments done)." +
            (next?.let { n ->
                val late = n.dueEpochDay < now
                "\nNext: ${pesos(n.leftCents, data)} ${if (late) "was due ${n.dueEpochDay.pretty()} (late)" else "due ${n.dueEpochDay.relative()}"}."
            } ?: "") +
            (if (d.rateType == RateType.NONE) "" else "\nFrom the loan's own schedule, interest included.")
        return Reply(text, action = Action.Open("loan:${d.id}", "Open ${d.name}"),
            chips = listOf("Is there something I should pay?", "Plan my loans in 6 months"), topic = "OWE")
    }

    // ---------- when nothing fits ----------

    private val examples = listOf(
        "What's in my cart this week?", "How much did I spend today?", "How much can I spend this week?", "Is there something I should pay?",
        "How much do I owe?", "How much have I saved?", "What's my streak?", "Will my money last until payday?",
        "Why am I running out of money?", "When will I reach my goal?", "Plan my loans in 6 months", "Can I afford ₱2,000 shoes?",
        "How am I doing this month?", "How much should I save every month?", "Spent 150 on lunch",
    )

    private val stop = setOf("i", "my", "me", "the", "a", "an", "is", "are", "do", "did", "to", "in", "of", "on", "this", "can", "how", "what", "it", "ba", "ko", "na", "sa")

    /** The example questions closest to what was typed, by shared words (allowing typos). */
    fun closest(t: String, n: Int = 3): List<String> {
        val tw = words(t).filter { it !in stop }
        if (tw.isEmpty()) return emptyList()
        return examples.map { ex ->
            val ew = words(ex).filter { it !in stop }
            ex to ew.count { e -> tw.any { near(it, e) || (e.length >= 4 && it.startsWith(e.take(4))) } }.toDouble() / (ew.size + 1)
        }.filter { it.second > 0 }.sortedByDescending { it.second }.take(n).map { it.first }
    }
}
