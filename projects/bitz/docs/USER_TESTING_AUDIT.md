# User testing audit (Bitz 1.9.3 → 1.10.0)

Preliminary feedback from two testers. Two people don't represent every user, so each change below
fixes something visible in the app itself, not just a preference.

**Main finding.** Both testers needed time to explore before Bitz made sense. Tester 1 said it was
"makalibog" (confusing) when first opened, rated navigation "rarely easy to find", and said Home had
"not enough information". Tester 2 asked for better notifications and reminders. Both liked the
design and expense tracking.

## The 5 biggest usability problems (found in 1.9.3)

| # | Problem | Where | Fix in 1.10.0 |
|---|---------|-------|---------------|
| 1 | Only the open tab had a name. The other tab icons, the + button and Bitzy's sparkle had none. Several actions were hidden gestures (hold +, swipe the card stack). | Bottom bar, Home header | Every tab shows its name (Home, Week, Goals, Loans), and the + button reads "Add". "Ask Bitzy" is a labelled button. The gestures still work, but nothing depends on them. |
| 2 | Home showed the jar picture first. The money facts were under it or inside a swipe stack ("My jar" card). There was no weekly budget left, and upcoming bills appeared only as a chip on the debt card. | Home | The jar and cart stay on top. Right under them: money in the jar (tap the card for what you can still spend), this week's spending money and the next payment (late ones first), debt left to pay, savings, then To do today. |
| 3 | Jargon and mixed words: "Safe to spend", "Take out" / "Add funds", "Did you do these?", "Living", "principal repaid", "This week's plan" vs "Plan". | All screens, Bitzy, widgets | One set of plain words: Money you can still spend, Add expense, Add money, To do today, Debt left to pay, Borrowed amount paid back, Where your money goes, Spending. |
| 4 | Setup asked for notification permission at launch with no explanation. Nothing pointed out where things were after setup. | MainActivity, Welcome | A "Let Bitz remind you" step explains what Bitz sends (Not now is fine) before Android asks. A one-time 4-step walkthrough lights up the money card, Add, the tabs and Ask Bitzy. "Record an expense" was added to Get started. |
| 5 | Reminders said "coming up" for late payments. The 12-hour check could fire at night. There was no savings reminder. The "I paid" button didn't say what it does to the jar. If notifications were off, Settings didn't say so. | reminders/, Settings | Late payments are called late. Nothing is sent between 9 pm and 8 am, and each kind at most once a day. A savings nudge goes out on the day a goal's amount is due. "I paid ₱X" says what it leaves, and is hidden if the jar can't cover it. Settings shows "Notifications are off" with a Turn on button. |

## Bugs vs usability

**Bugs (fixed, with tests in `EntriesTest`)**
- Spends, income, edits, deletes, bill payments and goal moves were saved optimistically: shown
  before they were written, and nothing was validated (zero, negative, future-dated or absurd amounts).
  They now go through `Repo.commit`: validated, then written, then shown. A failed write changes nothing
  and says so.
- The jar balance used floating-point arithmetic for these entries. It now uses centavos.
- A double tap, or pressing a notification button twice, could record the same entry or bill payment
  twice. Entries now have stable ids, bill payments are keyed to their due date, and a repeat is ignored.
- Editing was a delete followed by an add, so a failure in between could lose the entry. It is now one step.

**Usability (not bugs):** problems 1–5 above.

## Money logic traced (unchanged, now in one place for Home)

`homeOverview()` (data/Overview.kt) makes no new calculations. It reads the same functions the
other screens use:

- **Money in your jar:** `jar.balance`, which only moves through recorded entries.
- **Money you can still spend:** `safeToSpend()`. That's the jar minus what's due before the next income,
  minus unspent essential budgets. Expected income isn't counted, and set-asides aren't counted twice.
- **Spending money this week:** `weeklyPlan().free` minus `spentThisWeek()`. Only everyday spending
  counts: loan, bill and savings moves are left out, so nothing is subtracted twice. With no income
  recorded, no budget is shown, rather than an invented one.
- **Debt left to pay / % paid:** `debtSummary().remaining` and `.progress`. These come from the
  installment schedules, which are rebuilt from the repayment ledger (`withLedger`). Only recorded
  payments move them.
- **Savings:** `goalSummary()`, from each goal's saved amount (recorded contributions).
- **Next payment:** `upcoming()` plus this week's repayment-plan payment, earliest (late) first.

## Before money moves

Ticking a To do item opens a dialog: "Pay ₱1,200 for loans? This takes ₱1,200 out of your jar and
leaves ₱11,450." Nothing is recorded until you confirm. The pay and add forms already showed the
jar balance.

## Kept as testers liked it

The look, the coin jar and the weekly cart (still at the top of Home), expense tracking, the weekly plan, streaks, Bitzy and widgets.
Nothing was removed.

## How it was checked

- 339 unit tests pass, including `EntriesTest` (validation, dedupe, atomic edits, bill idempotency,
  goal limits, cents, failed writes, restart) and `OverviewTest` (Home figures match their sources,
  debt moves only with payments, late first, notification wording, quiet hours).
- Screenshots: Home (light, dark, 320 × 640 small phone, brand-new user), the walkthrough, and the
  reminders step.
- Not yet checked: real notification delivery and timing on a phone, and a first run by someone who
  hasn't seen Bitz. Both need a device and a new tester.


## Follow-up in 1.11.0: flow

Feedback after 1.10: "there is no clear sense of flow… it feels like a multiple choice test". The
expense sheet asked everything at once: type, amount, six picks, fourteen categories, details and
two buttons. The phone keyboard also covered half of it. The amount was cut off on the left, and the
switch still said "Take out".

What changed:
- Recording is now three steps: amount on Bitz's own keypad, then what it was for (an icon grid
  that moves on when tapped), then a receipt to check and save. Each step has one question.
- The amount always fits (it shrinks for long numbers, and grouping commas are added).
- The + menu puts the two everyday actions first.
- Home shows the next setup step only, and puts to-dos before status cards.
- The streak is a flame in the corner that opens a month-by-month archive of day cards.
