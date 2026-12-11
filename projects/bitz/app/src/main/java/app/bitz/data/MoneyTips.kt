package app.bitz.data

import kotlin.random.Random

/**
 * Short, general money tips for the morning reminder. They are habits, not figures about the user,
 * and none of them names a provider's rules. One a day, in a shuffled order that goes through the
 * whole list before any tip comes back.
 */
object MoneyTips {
    val all: List<String> = listOf(
        "Pay yourself first: move a little to savings on payday, before the spending starts.",
        "Wait a day before buying anything you didn't plan. If you still want it tomorrow, then decide.",
        "Small spends add up: ₱50 a day is about ₱1,500 a month.",
        "Before using pay-later, look at the total you'll pay, not just each installment.",
        "An emergency fund turns a surprise, like a broken phone, into an expense instead of a loan.",
        "Bring baon or a tumbler today. Skipped small buys are the easiest savings.",
        "Check what's due this week before you spend on wants.",
        "Save the loose change from today's spending. Coins make a jar.",
        "Cancel subscriptions you haven't used in a month.",
        "Shop with a list, and stick to it.",
        "Compare prices per piece or per gram, not per pack.",
        "Paying off loans? Put extra on the one with the highest interest and keep the rest on time.",
        "Never share your MPIN or OTP with anyone, even someone who says they're from your bank or e-wallet.",
        "Got a bonus or a raise? Save part of it before your spending catches up.",
        "A sale is only a deal if you needed the thing anyway.",
        "Split big goals into weekly amounts. Small steps are easier to keep.",
        "Write down every peso for a week. Most people find a leak they didn't know about.",
        "Keep savings where you don't see them every day, so they're less tempting to spend.",
        "Cook one more meal at home this week than last week.",
        "Before borrowing, ask: can I pay this back from income I'm sure of?",
        "Add your income the day it arrives so your plan stays right.",
        "Plan your treats. A budgeted treat beats a guilty one.",
        "Unplug chargers and appliances you're not using to trim the electric bill.",
        "If an offer promises to double your money fast, it's very likely a scam.",
        "Group errands into one trip to save on fare.",
        "Pay bills before the due date so late fees never eat your money.",
        "Try one no-spend day this week.",
        "Paid off a loan? Keep sending that same amount to savings.",
        "Borrowing from a friend is still a loan. Agree on when you'll pay it back.",
        "Write down why you're saving. A clear reason makes it easier to say no.",
        "Check your jar before you shop, not after.",
        "Spend on quality for things you use every day; go cheaper on things you rarely use.",
        "Celebrate small wins. Every ₱20 saved is progress.",
        "If tapping to pay makes it too easy to overspend, use cash for wants.",
        "Set aside a little each month for yearly costs like school fees and birthdays.",
        "Don't leave small leftovers in your wallet: move them to a goal.",
        "Before upgrading your phone, ask if the one you have still does the job.",
        "Check the fees before sending money or cashing out. Small fees add up.",
        "Save a little even in tight weeks. The habit matters more than the amount.",
        "Look back at last week's spending for two minutes. Patterns are easier to fix than single buys.",
    )

    // Fixed seed: the order is the same on every phone and every run, so tests can check it.
    private val order: List<Int> = all.indices.shuffled(Random(2026))

    /** The tip for [epochDay]. Consecutive days never repeat a tip until the whole list has been shown. */
    fun forDay(epochDay: Long): String = all[order[Math.floorMod(epochDay, all.size.toLong()).toInt()]]
}
