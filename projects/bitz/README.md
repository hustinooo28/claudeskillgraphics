# Bitz

**Fill your jar, bit by bit.**

Bitz is a private, manual budget planner for Android. Your money lives in a glass jar: add funds and take some out by hand, and coins drop in or fly out. Bitz turns your goals, loans and bills into what to set aside each week, plans how to pay off loans without leaving you short, and turns good habits into points: climb ten medals to unlock new coins and bottles. Looking after a club or council fund too? Swipe for another jar (or a bottle) with its own records, kept apart from your money. No account, no bank login, everything on the phone. Bitzy, the built-in assistant, can optionally run an open AI model (Gemma 4 E2B) on the phone itself; your records never leave it.

<p>
<img src="screenshots/01-home.png" width="200">
<img src="screenshots/03-this-week.png" width="200">
<img src="screenshots/05-payment-plan.png" width="200">
<img src="screenshots/06-goals.png" width="200">
</p>
<p>
<img src="screenshots/07-coins.png" width="200">
<img src="screenshots/15-coin-unlocked.png" width="200">
<img src="screenshots/08-bitzy.png" width="200">
<img src="screenshots/02-home-dark.png" width="200">
</p>
<p>
<img src="screenshots/16-coin-designs.png" width="300">
<img src="screenshots/11-widget-jar.png" width="300">
<img src="screenshots/13-widget-goal.png" width="150">
</p>
<p>
<img src="screenshots/45-other-jar.png" width="200">
<img src="screenshots/45c-new-jar.png" width="200">
<img src="screenshots/44-jar-shapes.png" width="400">
</p>

## Install

Version 1.18.0. **[Download Bitz (bitz.apk)](https://github.com/hustinooo28/claudeskillgraphics/raw/claude/inspiring-lovelace-ryimcq/projects/bitz/release/bitz.apk)**. It runs on Android 8.0 or newer.

SHA-256: `97187096874405062d704e3345470e2a4fb1d02f8f1c686ca64d1705d7470296` · signing certificate SHA-256: `d3c1753ad9b4bb0e61b2c0bff7ed7bf64f1bfed4104cf003c2ca0ef730631d5e`

1. Open the link on your phone and download `bitz.apk`.
2. Open the file. If Android asks, allow your browser or Files app to "install unknown apps".
3. On first launch, say who you are (student, worker…), add your income, and set how much is in your jar and what "full" means to you.

Bitz needs no other app, no account and no server. Everything runs on the phone.

## Where to get Bitz

Bitz is shared as an APK here on GitHub (`release/bitz.apk`, the download above), and it updates itself from GitHub. A Google Play version is **on hold**: publishing on Play needs a paid developer account, so Bitz isn't going there for now. The Play build setup is kept in the code (the `play` flavor) in case that changes; see [docs/PLAY_STORE.md](docs/PLAY_STORE.md).

## Updates (GitHub version)

Bitz updates itself from GitHub. It reads `release/latest.json` in this repo (on `main` and on the development branch) and any [GitHub Releases](https://github.com/hustinooo28/claudeskillgraphics/releases) tagged `bitz-v*`, then takes the newest version.

1. About once a day, Bitz asks GitHub whether a newer `bitz-v*` release exists. It sends nothing about you, and you can switch this off in **Settings → Updates**.
2. When there is one, a banner appears on Home. Tap **Update**: Bitz downloads it inside the app (no browser) and shows its progress.
3. Bitz checks that the file matches its published SHA-256 and is signed with the same key as your installed copy, then hands it to Android's installer. You tap Update on Android's screen.
4. The first time, Android asks you to allow Bitz to install apps. Bitz takes you to that switch and carries on when you come back.
5. If updating inside Bitz ever fails, Settings → Updates has "Download in the browser instead".

Your data stays in place across updates.

**Publishing an update (no CI needed):** build a signed APK (`assembleGithubRelease`), replace `release/bitz.apk`, and bump `version` and `sha256` in `release/latest.json`.

**Publishing an update with CI:**

1. Bump `versionCode` and `versionName` in `app/build.gradle.kts` and commit.
2. Push a tag such as `bitz-v1.0.1`.
3. The [Bitz release workflow](../../.github/workflows/bitz-release.yml) builds, signs and publishes `bitz.apk` with its `.sha256`.
4. It signs with the release key stored in three repository secrets (`BITZ_KEYSTORE_B64`, `BITZ_KEYSTORE_PASSWORD`, `BITZ_KEY_PASSWORD`). Every update must use this same key, so keep an offline backup of the keystore. It is never committed to this public repo.

## What it does

- **Home at a glance:** Home opens straight away. At the top, the swipeable stage: the big coin jar, then **this week's cart**, with morphing dots under it. Right under it, in plain words: **Money in your jar** in bold with the Bitz coin beside it (tap the amount to hide it, tap the coin to pick your coins, tap the card for what you can still spend and how it's worked out; if the jar is short for what's due it says so right there), and two wide labelled buttons, **Expense** and **Add money**. Then **Spending money this week** (what's left of the week's budget, with a bar) with the **next payment** (late ones first), **Debt left to pay** (how much is left and the % paid, from recorded payments only), **Savings**, **To do today**, and a stack you flick through: **Streak** and **Where your money goes**. Every figure on Home comes from one place (`homeOverview`), built on the same calculations as the other tabs. One colour throughout: orange.
- **Easy to find your way:** every tab has its name under the icon (Home, Week, Goals, Loans), the + button says **Add**, and Bitzy is an **Ask Bitzy** button. The first time Home opens, a 4-step walkthrough points out the money card, Add, the tabs and Bitzy (tap anywhere to continue, or Skip).
- **The weekly cart:** log what you bought as a picture. Snap or pick a photo and Bitz cuts the background away **on your phone** (nothing is uploaded) to make a sticker; no photo, pick an emoji (drawn by your phone's own emoji font). Adding takes two steps in a plain sheet. First pick the picture (upload a photo, or tap an emoji: the best guess for the name comes first, and the search opens the full library of over 250, searchable in English and Filipino: "tsinelas", "grab", "load"), then type what it is and the price; today and "from my jar" are already set (one tap each to change). **Next** shows the receipt with the picture on it; nothing is saved until you tap **Add to cart**. Taking it from the jar logs one spend, saved first; then the receipt balls up and drops into the cart. The cart is a wire basket seen from above with the same physics as the coin jar: lean the phone and things slide (they slide and slosh, they don't spin), shake it and they jump, tap one and it hops. Hold an item to see it or take it out (and give the money back, if it was a spend). Monday the basket starts empty; last week's items are archived and kept. Money stays in one place: an item logged as a spend points at that one entry, and every total comes from the entries, so nothing is counted twice.
- **Tap a day on the calendar:** a receipt for that day and its week: spent, saved and paid to loans, whether the streak was kept, and that week's cart. Days with something in the cart have a dot. Today's receipt carries the streak check-in. **Share** turns a receipt into a story-sized picture (orange backdrop, "made with Bitz") and opens Android's share sheet for Messenger, Instagram and the rest; the picture is made on your phone and only goes where you send it.
- **Your Debt Progress:** principal left, principal repaid, the share repaid of the principal of loans still open, how many are open, the next installment (only what's still to cover), this week's repayment and its status, and the estimated debt-free date (labelled as an estimate, with its assumption). Tap the bar for each loan, the next installment for its schedule, the card for Loans. With no loans it says so and offers Add a loan.
- **Your Savings Goals:** saved against target across savings goals (archived goals and set-asides aren't counted; money moved from the jar into a goal is counted once), the next weekly contribution and its day, the goal closest to done (an estimate from its weekly amount), and up to three goals (in progress first, soonest deadline first), each with saved, target, what's left and a bar. A finished goal gets a "Reached" badge. More than three shows "View all".
- **The jar:** one glass jar for the money you have. You set what "full" is. Adding funds drops coins in, taking some out sends them flying. Tilt the phone and they slide; tap or shake the jar and they rattle, with haptics.
- **Coins with real physics:** every coin is a 3D disc (face, rim and thickness) that can stand, lean or lie flat. They're rigid bodies with mass, spin, friction and a little bounce, settle into a stable pile, and the simulation sleeps when nothing moves to save battery.
- **Ranks and rewards:** every kept streak day, saving day, weekly loan payment, goal reached and loan paid off earns points (each once; deleting a record later doesn't take them back). Points climb ten medals, from Copper I to Legend, and each medal also asks for a streak or a finished goal. Every medal unlocks something: a coin design or a bottle, and at Legend the Bitz coin. Home's streak pill shows your flame, days and medal; the streak screen shows today's points, your medal, the next one and every reward. Points are only a game: they never change your money.
- **Your coins:** the gold ₱ coin, coins earned with medals, and up to three photo coins made from your own pictures (cropped and compressed on the phone).
- **Streaks count "To do today":** a day counts when you check off what's due (pay a loan or bill, save to a goal). If nothing is left for today, tap today's ring on the calendar. Just logging spending doesn't count. The streak is a GitHub-style grid, one column per week and one row per weekday, as many weeks as fit: kept days are orange, kept loan pay days a deeper orange, paused or grace days an orange outline, and today has a ring (tap it, then "All done today" once everything is done). The Streak label on Home's card stack gets a dot when today still needs you. The repayment pay day's row has a small coin. On that day the streak only counts once the weekly loan payment is actually recorded: until then the streak card gets an orange border and says what to pay. If the jar is too short to pay, the streak pauses instead of breaking; a missed payment gets 2 grace days.
- **Allowance days:** for a daily or school-day allowance, pick which days it comes (say Monday to Friday, or Monday, Wednesday and Friday). Everything follows those days: the next allowance date and Safe to spend (Friday's money has to last until Monday), weekly income, the repayment plan ("₱20 each allowance day"), "To do today" (today's part of each goal, only on allowance days), notifications, and the streak's daily goal (on days without allowance, just opening Bitz keeps your streak; since 1.18 every day counts, weekends included). Tell Bitzy "80 pesos daily, 3 days a week" and it keeps the days too.
- **Streak rewards, from one coin to cash:** your streak grows from one coin, to a few coins, a coin stack, then a ₱20, ₱50, ₱100, ₱500 and ₱1,000 bill, and finally a cash bundle at 100 days. Home shows where you are and how many days to the next one; the Coins screen shows the whole journey and the coin designs your medals unlock.
- **This week:** your goals, loans and bills turned into what to set aside this week, what's free to spend per day, and labels to filter by.
- **The main flow: open → add funds → pay and save.** Adding funds is one big "How much?" with what your jar will be after, picks that wrap instead of hiding off screen (your usual pay, ₱100, ₱500…), and small chips for the details (Salary · Today · Add a note · Once) that open only if you tap them. Right after, Bitzy shows where it would put the money: a bar split into pay, save and what stays, a short list with icons, and **Do it**, **Change** (the full split, every amount editable) or **Not now** (leaves the money in the jar). Bitz only records what you did: it never pays anyone.
- **"To do today" on Home:** only what needs you: anything late, bills and installment shortfalls due within 3 days, this week's loan payment from its pay day (marked "Required for streak"), and a goal's weekly amount on that goal's day. An installment this week's payment will cover isn't asked about twice. Tap ✓, check what it takes from your jar and what's left, confirm, and the money moves: a loan payment is validated and saved to the repayment ledger first and only then shown as done (a spinner, then a check; if it can't be saved, it says why and nothing changes). Undoing a loan payment asks first and records a reversal; it never deletes history.
- **Check-up on the Plan tab:** Bitzy's check-up lists what matters most right now (a late payment, running short before payday, spending faster than is safe, records not up to date), each with one button that does it. Home stays calm: "To do today" and nothing else nagging. "Coming up" only shows when something is actually coming up.
- **First-launch tour:** five swipeable screens from the app itself (jar, "To do today", Safe to spend, the repayment plan, Bitzy). Skip anytime; Settings → Privacy → Show the tour again.
- **Can still spend:** one number under your balance: your jar minus this week's unpaid loan payment, what's still uncovered on installments and bills due before your next income (late ones included), and what's left of your essential budgets (food, fare…) for those days. Each obligation counts once, only what's still unpaid, and nothing is held back virtually. When it doesn't add up it shows "₱X short" with a warning sign instead of a negative number. Tap it for the full breakdown. Money you're expecting isn't counted until it's in your jar, estimated paydays are labelled, and if you haven't recorded spending for a couple of days it says the number may be high.
- **Quick capture:** ₱10/20/50/100 buttons, your frequent spends ("Jeep 26", "Kape 45") and "Same as last" fill the form in one tap; categories you use most come first; "Save and add another" lets you catch up on missed entries.
- **Set aside:** for costs that don't come every week (padala, school fees, medicine, birthdays, yearly subscriptions). Pick a date and whether it comes back; Safe to spend holds back what's still missing when the date is before your next income. "Use it" records the spend without taking money from the jar twice.
- **Loans companion:** the Loans tab shows what's left (principal, interest and fees), the principal repaid, the next payment and one Record payment button. The repayment banner reads "₱1,200 every Friday · Debt-free by …" (an estimate from what you owe today), lets you change the pay day in place, warns if last week's payment was missed, and has a Pay now button for this week. Each loan card has two bars: how much of the next installment is covered (with a "Covered" chip) and how much principal is repaid, and names Bitz-tracked contributions apart from lender-confirmed payments. In the schedule, partly covered installments show what's covered and what's left; tap a covered one once the lender confirms it. Each loan has a "Pay extra?" preview; interest savings are only shown when they're certain, because lenders' early-payment rules differ.
- **Evening recap (optional, off by default):** around 8 pm, what you recorded today and what's safe to spend.
- **Your stats:** days recorded, entries, payments and saves this month, and how long adding a spend takes, worked out on your phone and never sent anywhere.
- **Your money (analysis):** this week or month against the same days last time, by category; your habits (busiest day, biggest category, small buys that add up); things that repeat that aren't bills yet (one tap turns them into a bill); and spending that stood out.
- **Budgets:** daily, weekly or monthly limits per category, with optional rollover of what's left. Bitz suggests a limit from your recent spending.
- **Activity:** search notes, categories and amounts across all months; filter money in or taken out. An entry can repeat weekly or monthly; a repeating expense becomes a bill and repeating income becomes part of your pay.
- **Money alerts:** at most one a day, only for things that need you (late, running short, a budget used up), and the same alert isn't repeated within 3 days. You can turn them off in Settings.
- **Step-by-step setup:** adding a loan or a goal asks one question at a time with tap-to-pick answers, then shows a review you can tap to change. A Get started checklist on Home shows what to do next.
- **Smart goals:** when you add a goal, Bitzy works out what's free after your living costs, bills and loan payments, and suggests an easy, steady or fastest pace with a finish date. If a loan costs a lot of interest it suggests the easy pace until the loan is paid, then moves that money to the goal.
- **Weekly direct repayment:** on the plan's pay day, the week's payment leaves the jar once, is credited straight to real installments (late ones first, then by due date, never more than an installment needs; interest and fees are covered before principal) and is logged as one "Loan payment". Every payment is in a repayment ledger with an id, so a double tap or retry can't record it twice; a reversal is a separate entry. Bitz never pays the lender: it records what you did.
- **Repayment plan that fits your income:** the amount follows how you get paid: ₱80 a school day → "₱20 each school or work day", the 15th and 30th → "each payday", monthly → "a month". Choose **Income only** or **Jar now + income**: with the jar, Bitzy lists the installments to pay right away (late ones first), using only jar money that isn't needed for food, fare and bills before your next income. Bitzy keeps its suggestion within your income minus living costs, bills and a 5% cushion. If your income can't keep every due date, it never asks for an impossible lump sum: it says so, suggests the most that fits, and suggests talking to the lender early.
- **Goals:** each goal has its own mini jar, a weekly amount and a target date.
- **Bitzy, the coin:** an animated character that blinks, bobs and glances around, looks up while it thinks, bounces when things go well, celebrates when you pay or save, frets when money is tight, and tilts its head when it didn't understand. Tap it and it hops. Each answer shows its mood.
- **Bitzy analyzes and plans:** "analyze my finances", "make me a plan", or a what-if with your own numbers: "I have 3185 balance, how should I pay it with 80 pesos daily, 5 days a week?" Bitzy reads your income, spending, jar, late payments and loans, says what it's missing, compares paying from income only with using your jar, and answers with numbered steps and one button that saves the plan (and the income you told it, if it's new). It remembers the conversation: "why?" shows how it worked the numbers out, "what about 1 year?", "use my jar", "income only", "yes" (does the suggested thing) and "no" all work as follow-ups.
- **Bitzy does things for you:** "increase my jar capacity to 20000", "make my jar bigger", "rename my jar to Tuition", "use the wood lid", "turn on dark mode", "turn off the evening recap", "my income is 100 a day". Bitzy shows what it will change and a button to do it (or just say "yes"); nothing changes until you confirm.
- **Bitzy's engine:** before answering, Bitzy works out what you're asking about (the cart, the streak, one of your goals or loans by name, an item you bought), the time it covers (today, this week, last week, this month) and what you want (a total, a count, a list, the biggest, a date). Each skill scores that, and only a clear winner answers; otherwise it says it isn't sure and offers the closest questions. Try "what's the total of my cart this week?", "and last week?", "biggest item in my cart?", "how much was the milk tea?", "how much is left on TikTok?", "how's my phone goal?" or "what's my streak?". All on your phone, from your own numbers.
- **Bitzy questions:** an assistant that runs entirely on your phone. Ask "is there something I should pay?", "how much did I spend today?", "did I repay something?", "I paid SPayLater", "how much do I owe?", "how much have I saved?", "how much can I spend this week?", "why am I running out of money?", "will my money last until payday?", "how much should I save every month?", "can I afford a new phone?" "plan my loans in 6 months", "my allowance is delayed", "can I send padala this month?", "can I skip saving this week?", "which expenses should I reduce?", "are my small purchases adding up?", "what if I pay ₱500 extra on my loan?", "will I have enough before the 15th?" or "what about next month?" in English or Taglish. It records "pamasahe 20", "nagpaload 50" or "tindahan 35" in one line. It shrugs off small typos ("how much fid i spend").
- **Widgets with quick actions:** a jar widget (balance, Safe to spend, + Add and − Spend), a goal widget with a + Save button, and a quick-actions widget: + Add, − Spend, your usual spends as one-tap buttons ("Jeep ₱26" is recorded right from the home screen, only if your jar has it), "All done ✓" for your streak (once nothing's left for today), and Bitzy. Make it taller and it also shows the next "Did you…?" with a ✓ that pays or saves it, like on Home.
- **App shortcuts:** long-press the Bitz icon for Add money, Add expense and Ask Bitzy.
- **Notifications (each has a switch in Settings):** Bitz explains what it sends before Android asks for permission ("Not now" is fine). A heads-up before dues, which says "late" when something is late, with an "I paid ₱X" button that says what it leaves in your jar (no button if the jar can't cover it). Payday morning (weekly, twice a month or monthly pay): "Add ₱X" in one tap. A savings nudge on the day a goal's amount is due. Every other morning around 8 am, a morning reminder with today's streak goal; every morning notification also carries a money tip that changes daily (40 tips, none repeats until all have been shown). Mornings send at most one notification, and the daily reminders keep themselves scheduled even if one run fails. In the evening of a streak day, only if "To do today" isn't done yet. Nothing between 9 pm and 8 am, and at most one of each a day. If notifications are off, Settings says so and offers a Turn on button.

### About size and AI

Bitz is about 3 MB. It doesn't need to be bigger: the coins are drawn in code, and Bitzy is a rules-based assistant written for budgeting, not a downloaded language model. A real on-device language model would add 1–2 GB, and padding the app to 50–150 MB would only slow downloads.

If you want a smarter assistant later, the safe option is a "bring your own key" cloud mode. It would be off by default, ask before sending anything, and send only totals (for example "Food ₱6,200 this month"), never names or raw entries. It isn't built yet.

## Permissions

| Permission | Why |
|---|---|
| `INTERNET` | Only to read `release/latest.json` from GitHub over HTTPS for the update check. Sends nothing about you. |
| `POST_NOTIFICATIONS` | Due-date reminders and money alerts, both created on the phone. Android asks you first. |
| `RECEIVE_BOOT_COMPLETED`, `WAKE_LOCK`, `ACCESS_NETWORK_STATE` | Added by WorkManager so reminders survive a restart. All are "normal" permissions with no prompt. |

Photo coins use Android's photo picker, which needs no storage permission: Bitz only sees the picture you choose.

Removed in 1.1.0: app lock (`USE_BIOMETRIC`), Share → Bitz, the message Inbox, and the query for wallet and shop apps. Bitz no longer reads or links any outside account. Everything is entered by hand.

## Privacy and security

- **Your data never leaves the phone** except through an export you make yourself. The only network code is the update check (`update/Updater.kt`), which talks to GitHub over HTTPS and sends nothing about you.
- Data is encrypted at rest with AES-256-GCM, using a key in the Android Keystore. Cloud backup and device transfer are disabled.
- Photo coins are re-encoded as small WebP files in the app's private storage, so the photo's location and camera details aren't kept. "Erase all data" deletes them along with everything else and destroys the key.
- No logins, no passwords, no bank or e-wallet access. Optional screenshot blocking is in Settings.
- No ads, analytics or trackers.

See [docs/PRIVACY_SECURITY.md](docs/PRIVACY_SECURITY.md) for the design notes and the Philippine compliance notes (RA 10173, NPC circulars).

## Design

- **Color:** orange and white. The brand gradient (#F16001 → #E85002 → #C10801) is always paired with white. Greys are only for secondary text.
- **Type:** [Inter](https://rsms.me/inter/), the open-source counterpart to Apple's San Francisco.
  - Inter Display is used for large titles and amounts, with tabular figures so numbers don't jiggle while they count.
  - SF itself is licensed for Apple platforms only, so it can't ship in an Android app.
- **Layout:** calm and flat. The jar and its coins are the one place with glass and depth.
  - Each screen has one big title, one gradient hero with at most two pill actions, and short lists with neutral badges.
  - The tab bar is a floating dark pill whose active tab expands to show its label. The orange **+** beside it opens Quick add (add money, record an expense, save to a goal, new goal, add a loan or bill, or a calculator for adding up a receipt); hold it to log a spend straight away.
- **Motion:**
  - Spring physics throughout, with push/pop page transitions.
  - Button morphs (pill → check), a sliding segmented control and count-up amounts.
  - The app requests the display's highest refresh rate, so it runs at 120 Hz where supported.
- **Feedback:** haptics, plus a coin sound for each money moment: adding funds, paying a due, saving to a goal, reaching a milestone, unlocking a coin or a medal. Taps stay very quiet. Sounds and haptics each have a switch in Settings. Sources are in [licenses/SOUNDS.md](licenses/SOUNDS.md).

## Build

Requires JDK 17 and the Android SDK (API 35).

```sh
./gradlew assembleGithubRelease    # GitHub version: app/build/outputs/apk/github/release/app-github-release.apk
./gradlew bundlePlayRelease        # Play Store version (on hold): app/build/outputs/bundle/playRelease/app-play-release.aab
./gradlew testGithubDebugUnitTest  # unit tests (plans, physics, Bitzy) + screenshots (Robolectric/Roborazzi) into screenshots/
```

To sign with your own key, create a git-ignored `keystore.properties` next to `settings.gradle.kts`:

```properties
storeFile=/path/to/bitz.jks
storePassword=…
keyAlias=bitz
keyPassword=…
```

Never commit the keystore. This repo is public.

Stack: Kotlin, Jetpack Compose (Material 3), Glance widgets, WorkManager, kotlinx.serialization. Font license: [licenses/Inter-OFL.txt](licenses/Inter-OFL.txt).
