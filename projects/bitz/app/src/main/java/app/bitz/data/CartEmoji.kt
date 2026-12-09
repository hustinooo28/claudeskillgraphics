package app.bitz.data

/*
 * The cart's emoji library: grouped so it's easy to browse, with search words (English and Filipino)
 * so typing "milk tea", "tsinelas" or "grab" finds the right picture. Only emoji that ship with
 * Android 11 and up, so none show as empty boxes.
 */

data class CartEmoji(val emoji: String, val words: List<String>)

data class EmojiGroup(val name: String, val items: List<CartEmoji>)

private fun e(emoji: String, vararg words: String) = CartEmoji(emoji, words.toList())

val emojiLibrary: List<EmojiGroup> = listOf(
    EmojiGroup("Food", listOf(
        e("🍔", "burger", "jollibee", "mcdo", "mcdonalds", "fast food"),
        e("🍟", "fries", "french fries"),
        e("🍕", "pizza"),
        e("🌭", "hotdog", "hot dog", "sausage"),
        e("🍗", "chicken", "manok", "wings", "chickenjoy", "fried chicken"),
        e("🍖", "meat", "bbq", "barbecue", "liempo", "inasal"),
        e("🥩", "steak", "beef", "karne", "pork", "baboy"),
        e("🍱", "bento", "meal", "lunch", "dinner", "ulam", "food", "baon", "packed lunch"),
        e("🍚", "rice", "kanin", "bigas", "rice meal", "unli rice"),
        e("🍛", "curry", "silog", "tapsilog", "longsilog", "adobo"),
        e("🍜", "ramen", "noodle", "noodles", "pancit", "mami", "lomi", "batchoy", "instant noodles"),
        e("🍝", "pasta", "spaghetti", "carbonara"),
        e("🍲", "soup", "sabaw", "sinigang", "nilaga", "bulalo", "tinola", "hotpot"),
        e("🥘", "kare kare", "paella", "stew"),
        e("🍣", "sushi", "japanese", "maki"),
        e("🍤", "shrimp", "hipon", "tempura", "seafood"),
        e("🐟", "fish", "isda", "bangus", "tilapia"),
        e("🥟", "dumpling", "siomai", "siopao", "dimsum", "dim sum", "gyoza"),
        e("🌮", "taco", "tacos", "mexican"),
        e("🌯", "burrito", "wrap", "shawarma"),
        e("🥪", "sandwich", "sandwhich", "clubhouse"),
        e("🥗", "salad", "healthy", "gulay", "vegetables"),
        e("🍳", "egg", "itlog", "breakfast", "almusal"),
        e("🥞", "pancake", "pancakes", "waffle"),
        e("🍞", "bread", "tinapay", "pandesal", "loaf", "toast"),
        e("🥐", "croissant", "pastry", "bakery"),
        e("🍰", "cake", "slice", "cheesecake"),
        e("🎂", "birthday cake", "birthday"),
        e("🧁", "cupcake", "muffin"),
        e("🍩", "donut", "doughnut", "krispy"),
        e("🍪", "cookie", "cookies", "biscuit"),
        e("🍫", "chocolate", "tsokolate"),
        e("🍬", "candy", "kendi", "sweets"),
        e("🍿", "popcorn", "movie snack"),
        e("🥨", "pretzel", "snack", "chips", "junk food", "chichirya"),
        e("🍦", "ice cream", "sorbetes", "soft serve", "sundae"),
        e("🍧", "halo halo", "halo-halo", "shaved ice", "mais con yelo"),
        e("🍨", "gelato", "dessert"),
        e("🍎", "apple", "fruit", "prutas"),
        e("🍌", "banana", "saging", "banana cue", "turon"),
        e("🥭", "mango", "mangga"),
        e("🍉", "watermelon", "pakwan"),
        e("🍓", "strawberry"),
        e("🍇", "grapes", "ubas"),
        e("🥥", "coconut", "buko"),
        e("🥑", "avocado"),
        e("🌽", "corn", "mais"),
        e("🥔", "potato", "patatas"),
        e("🧅", "onion", "sibuyas"),
        e("🥫", "canned", "sardinas", "corned beef", "can"),
        e("🛒", "grocery", "groceries", "supermarket", "palengke", "market"),
    )),
    EmojiGroup("Drinks", listOf(
        e("🧋", "milk tea", "milktea", "boba", "bubble tea", "tea"),
        e("☕", "coffee", "kape", "latte", "starbucks", "americano", "cappuccino", "espresso"),
        e("🍵", "matcha", "green tea", "hot tea"),
        e("🥤", "soda", "coke", "softdrinks", "soft drink", "frappe", "frapp", "shake", "slurpee"),
        e("🧃", "juice", "juice box", "zesto"),
        e("🥛", "milk", "gatas"),
        e("💧", "water", "tubig", "mineral water", "bottled water"),
        e("🍺", "beer", "serbesa", "san mig", "red horse"),
        e("🍷", "wine", "alak"),
        e("🍹", "cocktail", "drinks", "inuman"),
        e("🧊", "ice", "yelo"),
        e("⚡", "energy drink", "cobra", "sting", "gatorade"),
    )),
    EmojiGroup("Clothes", listOf(
        e("👕", "shirt", "tshirt", "t-shirt", "top", "damit", "clothes", "uniform"),
        e("👔", "polo", "office", "dress shirt", "barong"),
        e("👚", "blouse", "crop top"),
        e("🧥", "jacket", "hoodie", "coat", "sweater"),
        e("👖", "pants", "jeans", "slacks", "pantalon"),
        e("🩳", "shorts"),
        e("👗", "dress", "bestida"),
        e("👙", "swimsuit", "bikini", "swimwear"),
        e("🩲", "underwear", "brief", "panty"),
        e("🧦", "socks", "medyas"),
        e("👟", "shoes", "shoe", "sneakers", "rubber shoes", "nike", "adidas"),
        e("👠", "heels", "takong"),
        e("👡", "sandals", "sandal"),
        e("🩴", "slippers", "tsinelas", "flip flops", "havaianas"),
        e("👢", "boots"),
        e("🧢", "cap", "hat", "sumbrero"),
        e("👒", "sun hat"),
        e("🧣", "scarf"),
        e("🧤", "gloves"),
        e("👜", "bag", "handbag", "tote", "shoulder bag"),
        e("👛", "wallet", "coin purse", "pitaka"),
        e("🎒", "backpack", "school bag", "bag pack"),
        e("🕶️", "sunglasses", "shades"),
        e("👓", "glasses", "eyeglasses", "salamin"),
        e("⌚", "watch", "relo", "smartwatch"),
        e("💍", "ring", "singsing", "jewelry"),
        e("📿", "necklace", "bracelet", "rosary"),
        e("🎀", "ribbon", "hair clip", "ponytail", "hair tie"),
        e("☂️", "umbrella", "payong"),
    )),
    EmojiGroup("Beauty", listOf(
        e("💄", "lipstick", "makeup", "make up", "tint", "lip tint", "lip balm"),
        e("💅", "nails", "nail polish", "manicure", "pedicure", "mani pedi"),
        e("🧴", "lotion", "skincare", "skin care", "sunscreen", "moisturizer", "serum", "toner", "shampoo", "conditioner", "body wash"),
        e("🧼", "soap", "sabon", "safeguard"),
        e("🪥", "toothbrush", "toothpaste", "colgate"),
        e("🪒", "razor", "shaver", "shave"),
        e("💇", "haircut", "salon", "gupit", "barber", "rebond", "hair color"),
        e("🌸", "perfume", "cologne", "pabango", "scent"),
        e("🧽", "sponge", "makeup sponge"),
        e("🪞", "mirror", "salamin sa mukha"),
        e("🧻", "tissue", "toilet paper"),
    )),
    EmojiGroup("Tech", listOf(
        e("📱", "phone", "cellphone", "iphone", "android", "samsung", "case", "phone case"),
        e("📶", "load", "data", "promo", "regular load", "globe", "smart", "dito", "tnt"),
        e("🔌", "charger", "cable", "adapter", "usb"),
        e("🔋", "battery", "powerbank", "power bank"),
        e("🎧", "earphones", "headphones", "airpods", "earbuds", "headset"),
        e("💻", "laptop", "computer", "macbook"),
        e("🖥️", "monitor", "desktop", "pc"),
        e("⌨️", "keyboard"),
        e("🖱️", "mouse"),
        e("🖨️", "printer", "print", "printing", "photocopy", "xerox"),
        e("📷", "camera"),
        e("🎮", "game", "games", "gaming", "console", "ps5", "switch", "steam"),
        e("💎", "diamonds", "mobile legends", "ml", "top up", "topup", "in game"),
        e("📺", "tv", "television"),
        e("🔊", "speaker", "bluetooth speaker"),
        e("💾", "storage", "sd card", "flash drive", "usb drive"),
        e("💡", "bulb", "light", "ilaw", "led"),
        e("📡", "wifi", "internet", "pocket wifi", "router"),
        e("🎬", "netflix", "subscription", "streaming", "disney", "youtube premium"),
        e("🎵", "spotify", "music"),
    )),
    EmojiGroup("Home", listOf(
        e("🏠", "rent", "upa", "house", "bahay", "dorm", "boarding house", "bedspace"),
        e("🛏️", "bed", "kama", "mattress", "foam", "pillow", "unan", "bedsheet"),
        e("🛋️", "sofa", "couch", "furniture"),
        e("🪑", "chair", "upuan"),
        e("🍳", "pan", "kawali", "cooking"),
        e("🍽️", "plates", "plato", "utensils", "kubyertos"),
        e("🧹", "broom", "walis", "cleaning"),
        e("🧺", "laundry", "labada", "basket", "detergent", "fabcon"),
        e("🪣", "bucket", "timba", "pail"),
        e("🧯", "fire extinguisher"),
        e("🪴", "plant", "halaman", "pot"),
        e("🌷", "flowers", "bulaklak", "bouquet"),
        e("🕯️", "candle", "kandila"),
        e("🖼️", "frame", "poster", "decor"),
        e("🔑", "keys", "susi", "lock"),
        e("🧰", "tools", "hardware", "repair", "toolbox"),
        e("🔩", "screw", "pako", "nails hardware"),
        e("🛁", "bath", "bathroom"),
        e("🚿", "shower", "water bill"),
        e("⚡", "electricity", "kuryente", "meralco"),
        e("🔥", "gas", "lpg", "tangke"),
        e("🧊", "fridge", "ref", "refrigerator"),
        e("🌀", "electric fan", "fan", "bentilador", "aircon"),
    )),
    EmojiGroup("Health", listOf(
        e("💊", "medicine", "gamot", "vitamins", "biogesic", "paracetamol", "pills", "pharmacy", "botika"),
        e("🩹", "bandage", "band aid", "first aid"),
        e("😷", "mask", "face mask", "facemask"),
        e("🩺", "doctor", "checkup", "check-up", "clinic", "consultation"),
        e("🦷", "dentist", "dental", "braces"),
        e("🏥", "hospital", "ospital"),
        e("🧪", "lab", "laboratory", "test", "blood test"),
        e("💉", "vaccine", "bakuna", "shot"),
        e("👁️", "eye check", "optical"),
        e("🏋️", "gym", "fitness", "workout", "membership"),
        e("🧘", "yoga", "pilates"),
        e("🩸", "pads", "napkin", "sanitary"),
        e("🍼", "baby", "formula", "diapers", "diaper"),
    )),
    EmojiGroup("Going out", listOf(
        e("🚌", "bus", "fare", "pamasahe", "commute"),
        e("🚙", "jeep", "jeepney", "jeepney fare"),
        e("🛺", "tricycle", "trike", "pedicab"),
        e("🚕", "taxi", "grab", "grab car", "angkas", "joyride", "move it", "ride"),
        e("🏍️", "motor", "motorcycle", "habal habal"),
        e("🚆", "train", "mrt", "lrt", "beep card", "beep"),
        e("⛽", "gas", "gasoline", "fuel", "petrol", "diesel"),
        e("🅿️", "parking"),
        e("🛣️", "toll", "rfid", "easytrip", "autosweep"),
        e("✈️", "flight", "plane", "airfare", "ticket", "travel"),
        e("⛴️", "ferry", "boat", "bangka"),
        e("🏨", "hotel", "airbnb", "staycation", "resort"),
        e("🎟️", "ticket", "tickets", "concert", "event"),
        e("🎬", "movie", "cinema", "sine"),
        e("🎤", "karaoke", "videoke"),
        e("🎳", "bowling", "arcade", "timezone"),
        e("🏖️", "beach", "dagat", "swimming"),
        e("⛺", "camping", "hiking"),
        e("📦", "shipping", "delivery", "parcel", "lazada", "shopee", "tiktok shop", "order"),
        e("🛵", "food delivery", "foodpanda", "grabfood", "delivery fee"),
    )),
    EmojiGroup("School & work", listOf(
        e("📚", "books", "book", "libro", "textbook"),
        e("📓", "notebook", "kwaderno"),
        e("✏️", "pencil", "lapis", "pen", "ballpen", "school supplies"),
        e("🖍️", "crayons", "art supplies", "markers"),
        e("📐", "ruler", "math"),
        e("✂️", "scissors", "gunting"),
        e("📎", "paper clip", "office supplies"),
        e("📄", "paper", "bond paper", "documents", "papel"),
        e("🎓", "tuition", "school fees", "graduation", "matrikula"),
        e("🏫", "school", "eskwela", "project", "contribution", "ambag"),
        e("💼", "work", "trabaho", "office"),
        e("🪪", "id", "id lace", "license", "nbi", "permit"),
    )),
    EmojiGroup("Fun & gifts", listOf(
        e("🎁", "gift", "regalo", "present", "pasalubong"),
        e("🎉", "party", "handaan", "celebration"),
        e("🎈", "balloons", "decorations"),
        e("🧸", "toy", "laruan", "stuffed toy", "plushie"),
        e("🪀", "yoyo", "fidget"),
        e("🧩", "puzzle", "lego", "blocks"),
        e("🎲", "board game", "dice", "cards"),
        e("🎨", "art", "paint", "canvas"),
        e("🎸", "guitar", "instrument"),
        e("📸", "photobooth", "photo", "pictures"),
        e("🏀", "basketball", "sports", "ball"),
        e("⚽", "football", "soccer"),
        e("🏸", "badminton", "shuttlecock", "racket"),
        e("🏐", "volleyball"),
        e("🎣", "fishing"),
        e("🎫", "raffle", "lotto", "lottery"),
        e("💐", "bouquet", "valentines", "anniversary"),
        e("💌", "card", "greeting card", "letter"),
        e("🪅", "pinata", "kids party"),
    )),
    EmojiGroup("Pets", listOf(
        e("🐶", "dog", "aso", "puppy", "dog food"),
        e("🐱", "cat", "pusa", "kitten", "cat food", "cat litter"),
        e("🐟", "aquarium", "fish food"),
        e("🐦", "bird", "ibon"),
        e("🦴", "pet treats", "bone", "pet food"),
        e("🐾", "vet", "pet", "grooming", "beterinaryo"),
    )),
    EmojiGroup("Bills & money", listOf(
        e("🧾", "bill", "bills", "receipt", "resibo", "utility"),
        e("💳", "credit card", "card", "installment", "hulugan", "paylater", "pay later", "spaylater", "ggives"),
        e("🏦", "bank", "bangko", "loan", "utang"),
        e("💸", "fee", "fees", "charge", "penalty", "multa"),
        e("🪙", "coins", "barya", "change"),
        e("🙏", "donation", "church", "simbahan", "tithe", "offering", "abuloy"),
        e("👪", "family", "pamilya", "padala", "remittance", "allowance"),
        e("🛡️", "insurance", "sss", "philhealth", "pag-ibig", "pagibig"),
    )),
)

/** Every emoji once, in library order. */
val allCartEmojis: List<String> = emojiLibrary.flatMap { g -> g.items.map { it.emoji } }.distinct()

/** The quick row under the picture: popular picks. */
val cartEmojis = listOf(
    "🧋", "☕", "🍔", "🍜", "🍗", "🍕", "🍩", "🍰", "🍦", "🥤", "🍫", "🍿",
    "👟", "👕", "👖", "👗", "🧢", "👜", "🎒", "🕶️", "⌚", "💄", "🧴", "🪥",
    "📱", "🎧", "💻", "🎮", "📚", "✏️", "🎁", "🪴", "🕯️", "🧸", "💊", "🛒",
)

private fun norm(s: String) = s.lowercase().replace(Regex("[^a-z0-9ñ ]+"), " ").replace(Regex("\\s+"), " ").trim()

/**
 * Scores how well [word] matches [query]: a whole-word match beats a match inside a word, and longer
 * matches beat shorter ones ("milk tea" over "tea"). 0 means no match.
 */
private fun score(query: String, word: String): Int {
    val q = " $query "
    val w = norm(word)
    if (w.isEmpty()) return 0
    return when {
        " $w " in q -> 100 + w.length * 2
        w.length >= 3 && w in query -> 40 + w.length
        else -> 0
    }
}

/** The best emoji for what the user typed, or the cart when nothing fits. */
fun suggestEmoji(name: String): String {
    val q = norm(name)
    if (q.isEmpty()) return "🛒"
    var best = "🛒"; var top = 0
    for (g in emojiLibrary) for (item in g.items) for (w in item.words) {
        val s = score(q, w)
        if (s > top) { top = s; best = item.emoji }
    }
    return best
}

/** Searches the library: emoji whose words start with or contain what was typed. Empty query: everything. */
fun searchEmoji(query: String): List<String> {
    val q = norm(query)
    if (q.isEmpty()) return allCartEmojis
    return emojiLibrary.flatMap { it.items }
        .mapNotNull { item ->
            val s = item.words.maxOf { w ->
                val nw = norm(w)
                when { nw == q -> 3; nw.startsWith(q) || nw.split(' ').any { it.startsWith(q) } -> 2; q.length >= 3 && q in nw -> 1; else -> 0 }
            }
            if (s > 0) item.emoji to s else null
        }
        .sortedByDescending { it.second }
        .map { it.first }.distinct()
}

/**
 * Splits a one-line cart entry into the item and its price: "milk tea 120", "₱1,250 rubber shoes",
 * "load 50.00". The price is the last plain number (or the first, when it leads); anything else is
 * the name. Returns a null price when there isn't one. Commas are thousands separators.
 */
fun parseCartEntry(text: String): Pair<String, java.math.BigDecimal?> {
    val t = text.trim()
    if (t.isEmpty()) return "" to null
    val num = Regex("""(?i)(?<![\p{L}\d.,])(?:₱|php|p(?=\d))?\s*(\d{1,3}(?:,\d{3})+|\d+)(?:\.(\d{1,2}))?(?:\s*(?:php|pesos?))?(?![\p{L}\d-])""")
    val all = num.findAll(t).toList()
    if (all.isEmpty()) return t to null
    // "120 milk tea" or "milk tea 120"; with several numbers ("iphone 15 case 300") the last is the price.
    val m = all.last()
    val whole = m.groupValues[1].replace(",", "")
    val frac = m.groupValues[2]
    val price = java.math.BigDecimal(if (frac.isEmpty()) whole else "$whole.$frac")
    val name = (t.substring(0, m.range.first) + " " + t.substring(m.range.last + 1)).replace(Regex("\\s+"), " ").trim()
        .trim(',', '-', '·', ':', '@').trim()
    return name to price.takeIf { it.signum() > 0 }
}
