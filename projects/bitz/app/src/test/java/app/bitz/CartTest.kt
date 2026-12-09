package app.bitz

import app.bitz.data.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

/**
 * The weekly cart: an item logged as a spend is one entry and comes out of the jar once, nothing is
 * kept when it isn't valid or the save fails, last week's items are archived, and a calendar day
 * shows that day and week from the same entries everything else uses.
 */
class CartTest {
    private val now = today()
    private val ws = weekStartOf(now)
    private val start = AppData(schema = 3, jar = Jar(balance = 1000.0))
    private val saved = mutableListOf<AppData>()

    @Before fun setUp() { saved.clear(); Repo.writer = { saved += it }; Repo.setForPreview(start) }
    @After fun tearDown() { Repo.writer = null }

    private fun item(name: String = "Milk tea", price: Double? = 120.0, day: Long = now, id: String = newId(), emoji: String? = "🧋") =
        CartItem(id = id, name = name, emoji = emoji, price = price, epochDay = day)

    @Test fun addingAsASpendMakesOneEntryAndLowersTheJarOnce() {
        assertNull(Repo.addToCart(item(id = "x"), spend = true))
        val d = Repo.data.value
        assertEquals(1, d.cart.size)
        val t = d.txns.single()
        assertEquals(t.id, d.cart.single().txnId)
        assertEquals(TxnType.OUT, t.type)
        assertEquals(12000L, t.amount.cents())
        assertEquals("Milk tea", t.note)
        assertEquals(88000L, d.jar.balance.cents())
        assertSame("shown only after it was saved", saved.single(), d)
    }

    @Test fun aRepeatedTapAddsOnce() {
        val i = item(id = "same")
        Repo.addToCart(i, spend = true)
        Repo.addToCart(i, spend = true)
        val d = Repo.data.value
        assertEquals(1, d.cart.size)
        assertEquals(1, d.txns.size)
        assertEquals(88000L, d.jar.balance.cents())
    }

    @Test fun addingWithoutSpendLeavesTheMoneyAlone() {
        assertNull(Repo.addToCart(item(price = null), spend = false))
        val d = Repo.data.value
        assertEquals(1, d.cart.size)
        assertTrue(d.txns.isEmpty())
        assertEquals(100000L, d.jar.balance.cents())
    }

    @Test fun invalidItemsAreRejectedAndNotSaved() {
        assertNotNull(Repo.addToCart(item(name = "  "), spend = false))
        assertNotNull(Repo.addToCart(item(emoji = null), spend = false))
        assertNotNull(Repo.addToCart(item(price = -1.0), spend = false))
        assertNotNull(Repo.addToCart(item(day = now + 1), spend = false))
        assertNotNull(Repo.addToCart(item(day = ws - 1), spend = false))
        assertNotNull(Repo.addToCart(item(price = null), spend = true))
        assertNotNull(Repo.addToCart(item(price = 0.0), spend = true))
        assertTrue(saved.isEmpty())
        assertTrue(Repo.data.value.cart.isEmpty())
    }

    @Test fun aFailedSaveChangesNothing() {
        Repo.writer = { throw java.io.IOException("disk full") }
        assertNotNull(Repo.addToCart(item(), spend = true))
        val d = Repo.data.value
        assertTrue(d.cart.isEmpty())
        assertTrue(d.txns.isEmpty())
        assertEquals(100000L, d.jar.balance.cents())
    }

    @Test fun removingCanGiveTheMoneyBack() {
        Repo.addToCart(item(id = "a"), spend = true)
        assertNull(Repo.removeFromCart("a", alsoSpend = true))
        val d = Repo.data.value
        assertTrue(d.cart.isEmpty())
        assertTrue(d.txns.isEmpty())
        assertEquals(100000L, d.jar.balance.cents())
    }

    @Test fun removingOnlyTheItemKeepsTheSpend() {
        Repo.addToCart(item(id = "a"), spend = true)
        Repo.removeFromCart("a", alsoSpend = false)
        val d = Repo.data.value
        assertTrue(d.cart.isEmpty())
        assertEquals(1, d.txns.size)
        assertEquals(88000L, d.jar.balance.cents())
    }

    @Test fun theTagFollowsTheSpendWhenItWasEdited() {
        Repo.addToCart(item(id = "a"), spend = true)
        val d0 = Repo.data.value
        val t = d0.txns.single()
        val d = d0.copy(txns = listOf(t.copy(amount = 99.5)))
        assertEquals(9950L, d.priceCents(d.cart.single()))
        // The spend deleted: back to the price on the item.
        assertEquals(12000L, d0.copy(txns = emptyList()).priceCents(d0.cart.single()))
        assertNull(AppData().priceCents(item(price = null)))
    }

    @Test fun lastWeeksItemsAreArchived() {
        val old = item(day = ws - 3)
        val cur = item(day = ws)
        val d = start.copy(cart = listOf(old, cur))
        assertTrue(old.archived(now))
        assertFalse(cur.archived(now))
        assertEquals(listOf(cur), d.cartWeek())
        assertEquals(listOf(old), d.cartWeek(weekStartOf(ws - 3)))
        assertEquals(weekStartOf(ws - 3), d.lastArchivedWeek(now))
        assertNull(start.copy(cart = listOf(cur)).lastArchivedWeek(now))
    }

    @Test fun aDayShowsItsSpendsSavingsAndTheWeeksCart() {
        val mon = 20_000L.let { weekStartOf(it) }
        val wed = mon + 2
        val g = Goal(id = "g", name = "Trip", target = 5000.0, saved = 300.0, createdEpochDay = mon - 30,
            history = listOf(Deposit(epochDay = wed, amount = 200.0), Deposit(epochDay = mon, amount = 100.0), Deposit(epochDay = wed, amount = -50.0)))
        val spendWed = Txn(epochDay = wed, amount = 150.0, type = TxnType.OUT, category = "Food")
        val spendMon = Txn(epochDay = mon, amount = 40.0, type = TxnType.OUT, category = "Food")
        val reversedSpend = Txn(id = "r", epochDay = wed, amount = 999.0, type = TxnType.OUT, category = "Food")
        val reversal = Txn(epochDay = wed, amount = 999.0, type = TxnType.IN, category = "Food", reversalOf = "r")
        val bag = CartItem(name = "Tote", emoji = "👜", price = 150.0, epochDay = wed, txnId = spendWed.id)
        val lastWeek = CartItem(name = "Cap", emoji = "🧢", epochDay = mon - 1)
        val d = AppData(schema = 3, goals = listOf(g), txns = listOf(spendWed, spendMon, reversedSpend, reversal), cart = listOf(bag, lastWeek))
        val s = d.daySummary(wed, now = mon + 20)
        assertEquals(15000L, s.spentCents)
        assertEquals(20000L, s.savedCents)
        assertEquals(19000L, s.weekSpentCents)
        assertEquals(30000L, s.weekSavedCents)
        assertEquals(listOf(bag), s.items)
        assertTrue(s.archived)
        assertFalse(d.daySummary(wed, now = wed).archived)
    }

    @Test fun emojiSuggestionsUnderstandEverydayWords() {
        assertEquals("🧋", suggestEmoji("Wintermelon Milk Tea"))
        assertEquals("☕", suggestEmoji("kape sa umaga"))
        assertEquals("👟", suggestEmoji("New sneakers"))
        assertEquals("🛒", suggestEmoji("something else"))
        assertEquals("🩴", suggestEmoji("tsinelas"))
        assertEquals("🚕", suggestEmoji("Grab to SM"))
        assertEquals("📶", suggestEmoji("Globe load"))
    }

    @Test fun theEmojiLibraryIsBigAndSearchable() {
        assertTrue(allCartEmojis.size >= 200)
        assertEquals(allCartEmojis.size, allCartEmojis.toSet().size)
        assertTrue("🩴" in searchEmoji("slip"))
        assertEquals("👟", searchEmoji("shoes").first())
        assertTrue(searchEmoji("zzzz").isEmpty())
    }

    @Test fun oneLineEntriesSplitIntoNameAndPrice() {
        fun p(t: String) = parseCartEntry(t).let { it.first to it.second?.toPlainString() }
        assertEquals("milk tea" to "120", p("milk tea 120"))
        assertEquals("milk tea" to "120", p("120 milk tea"))
        assertEquals("Rubber shoes" to "1250", p("Rubber shoes ₱1,250"))
        assertEquals("load" to "49.50", p("load 49.50"))
        assertEquals("iphone 15 case" to "300", p("iphone 15 case 300"))
        assertEquals("cap" to "150", p("cap 150"))
        assertEquals("cap" to "150", p("cap p150"))
        assertEquals("7-eleven snacks" to "85", p("7-eleven snacks 85"))
        assertEquals("ramen" to null, p("ramen"))
        assertEquals("iphone15" to null, p("iphone15"))
        assertEquals("" to null, p("  "))
        assertEquals("gift" to null, p("gift 0"))
    }
}
