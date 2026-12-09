package app.bitz.data

/*
 * The weekly cart: what you bought this week, as pictures. It runs Monday to Sunday like the rest
 * of Bitz. On Monday the cart starts empty again and last week's items are archived: still kept, and
 * shown when you tap a day of that week on the streak calendar.
 *
 * Money stays in one place. An item logged as a spend points at that spend (CartItem.txnId); totals
 * of what you spent always come from the entries, never from the cart, so nothing is counted twice.
 */

/** Items in the cart for the week starting [ws] (this week by default), in the order they were bought. */
fun AppData.cartWeek(ws: Long = weekStartOf(today())): List<CartItem> =
    cart.filter { weekStartOf(it.epochDay) == ws }.sortedWith(compareBy<CartItem> { it.epochDay }.thenBy { it.minute ?: 0 })

/** Archived: bought in a week that has ended. */
fun CartItem.archived(now: Long = today()): Boolean = weekStartOf(epochDay) < weekStartOf(now)

/** The most recent week with an archived cart, if any. */
fun AppData.lastArchivedWeek(now: Long = today()): Long? =
    cart.filter { it.archived(now) }.maxOfOrNull { weekStartOf(it.epochDay) }

/** What the prices of a week's items add up to (items without a price don't count). */
fun List<CartItem>.totalCents(): Long = sumOf { it.price?.cents() ?: 0L }

/**
 * The price shown on an item's tag. When the item was logged as a spend, the spend is the truth
 * (it may have been edited since); a spend that was deleted or reversed falls back to the price
 * written on the item. Null when no price was given.
 */
fun AppData.priceCents(item: CartItem): Long? {
    val t = item.txnId?.let { id -> txns.find { it.id == id } }
    if (t != null && t.id !in reversedTxnIds()) return t.amount.cents()
    return item.price?.cents()
}

/** The week's items priced through [priceCents], added up. */
fun AppData.cartTotalCents(items: List<CartItem>): Long = items.sumOf { priceCents(it) ?: 0L }

/** One day on the calendar, with its week: what was spent, saved and paid, and the week's cart. */
data class DaySummary(
    val day: Long,
    val weekStart: Long,
    val spentCents: Long,
    val savedCents: Long,
    val loansCents: Long,
    val weekSpentCents: Long,
    val weekSavedCents: Long,
    val weekLoansCents: Long,
    val items: List<CartItem>,
    /** The week is over, so its cart is archived. */
    val archived: Boolean,
)

/**
 * Spent = money taken out of the jar for things (loan payments and reversed entries left out:
 * loan payments are shown on their own, and an entry that was reversed never happened).
 * Saved = money put into goals and set-asides. Loans = payments recorded in the repayment ledger.
 */
fun AppData.daySummary(day: Long, now: Long = today()): DaySummary {
    val reversed = reversedTxnIds()
    val spends = txns.filter { it.type == TxnType.OUT && !it.isLedgerEntry && it.id !in reversed }
    val deposits = goals.flatMap { g -> g.history.filter { it.amount > 0 } }
    val pays = activeRepayments()
    val ws = weekStartOf(day)
    val week = ws..(ws + 6)
    fun spent(r: LongRange) = spends.filter { it.epochDay in r }.sumOf { it.amount.cents() }
    fun saved(r: LongRange) = deposits.filter { it.epochDay in r }.sumOf { it.amount.cents() }
    fun loans(r: LongRange) = pays.filter { it.epochDay in r }.sumOf { it.cents }
    return DaySummary(
        day, ws, spent(day..day), saved(day..day), loans(day..day),
        spent(week), saved(week), loans(week), cartWeek(ws), ws < weekStartOf(now),
    )
}

/**
 * Puts [item] in this week's cart. With [spend] it's also logged as a spend from the jar (one
 * entry, linked to the item). Null + a reason when it isn't valid: nothing changes then.
 */
fun AppData.applyAddToCart(item: CartItem, spend: Boolean, category: String, now: Long = today()): Pair<AppData?, String?> {
    if (cart.any { it.id == item.id }) return null to null   // a repeat of the same tap: already in
    if (item.name.isBlank()) return null to "Give it a name."
    if (item.emoji == null && item.photo == null) return null to "Add a photo or pick an emoji."
    val p = item.price
    if (p != null && (p.isNaN() || p < 0)) return null to "The price can't be below zero."
    if (item.epochDay > now) return null to "That day hasn't happened yet."
    if (weekStartOf(item.epochDay) != weekStartOf(now)) return null to "The cart is for this week's buys."
    if (spend && (p == null || p.cents() <= 0)) return null to "Add the price to log it as a spend."
    if (!spend) return copy(cart = cart + item) to null
    val txn = Txn(epochDay = item.epochDay, amount = p!!.cents().pesos(), type = TxnType.OUT, category = category,
        note = item.name.trim(), minute = item.minute)
    return copy(
        cart = cart + item.copy(txnId = txn.id),
        txns = listOf(txn) + txns,
        jar = jar.copy(balance = (jar.balance.cents() - txn.amount.cents()).pesos()),
    ) to null
}

/**
 * Takes an item out of the cart. With [alsoSpend] its spend is deleted too and the money goes back
 * to the jar (only for an ordinary spend that can be deleted).
 */
fun AppData.applyRemoveFromCart(id: String, alsoSpend: Boolean): AppData? {
    val item = cart.find { it.id == id } ?: return null
    val rest = copy(cart = cart.filter { it.id != id })
    if (!alsoSpend) return rest
    val t = txns.find { it.id == item.txnId } ?: return rest
    if (t.isLedgerEntry || t.id in reversedTxnIds()) return rest
    return rest.copy(txns = rest.txns.filter { it.id != t.id }, jar = jar.copy(balance = (jar.balance.cents() + t.amount.cents()).pesos()))
}

// ---------- emoji ----------

/** Emoji to pick from when there's no photo, things people buy most often first. */
val cartEmojis = listOf(
    "🧋", "☕", "🍔", "🍜", "🍗", "🍕", "🍩", "🍰", "🍦", "🥤", "🍫", "🍿",
    "👟", "👕", "👖", "👗", "🧢", "👜", "🎒", "🕶️", "⌚", "💄", "🧴", "🪥",
    "📱", "🎧", "💻", "🎮", "📚", "✏️", "🎁", "🪴", "🕯️", "🧸", "💊", "🛒",
)

private val emojiWords = listOf(
    listOf("milk tea", "milktea", "boba", "tea") to "🧋",
    listOf("coffee", "kape", "latte", "starbucks", "frapp") to "☕",
    listOf("burger", "jollibee", "mcdo", "fries") to "🍔",
    listOf("ramen", "noodle", "pancit", "mami", "lomi") to "🍜",
    listOf("chicken", "manok", "wings") to "🍗",
    listOf("pizza") to "🍕",
    listOf("donut", "doughnut") to "🍩",
    listOf("cake", "bread", "tinapay", "pandesal") to "🍰",
    listOf("ice cream", "sorbetes", "halo") to "🍦",
    listOf("soda", "coke", "juice", "drink") to "🥤",
    listOf("chocolate", "candy", "snack", "chips") to "🍫",
    listOf("rice", "kanin", "ulam", "lunch", "dinner", "meal", "food") to "🍱",
    listOf("shoe", "sneaker", "slipper", "tsinelas") to "👟",
    listOf("shirt", "tshirt", "t-shirt", "top", "damit") to "👕",
    listOf("pants", "jeans", "shorts") to "👖",
    listOf("dress") to "👗",
    listOf("cap", "hat") to "🧢",
    listOf("bag", "tote", "wallet") to "👜",
    listOf("backpack") to "🎒",
    listOf("glasses", "shades") to "🕶️",
    listOf("watch") to "⌚",
    listOf("lipstick", "makeup", "tint", "skincare", "sunscreen", "lotion", "shampoo", "soap") to "🧴",
    listOf("phone", "load", "case", "charger") to "📱",
    listOf("earphone", "headphone", "airpods", "earbuds") to "🎧",
    listOf("laptop", "computer") to "💻",
    listOf("game", "steam", "console") to "🎮",
    listOf("book", "notebook", "school") to "📚",
    listOf("pen", "pencil") to "✏️",
    listOf("gift", "regalo") to "🎁",
    listOf("plant", "flower") to "🪴",
    listOf("candle") to "🕯️",
    listOf("toy", "plush", "labubu", "figure") to "🧸",
    listOf("medicine", "gamot", "vitamin") to "💊",
    listOf("grocery", "groceries", "palengke", "market") to "🛒",
    listOf("fare", "jeep", "bus", "pamasahe", "grab", "taxi") to "🚌",
)

/** A good emoji for [name], or a shopping cart when nothing fits. */
fun suggestEmoji(name: String): String {
    val n = name.lowercase()
    return emojiWords.firstOrNull { (words, _) -> words.any { it in n } }?.second ?: "🛒"
}
