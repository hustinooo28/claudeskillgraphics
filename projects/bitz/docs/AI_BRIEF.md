# Brief for another AI: suggest what Bitz should do next

Copy everything below the line into another AI assistant.

---

You are a senior product designer and personal-finance expert. Help me decide what to build next for my Android app, **Bitz**. Read the whole brief before you answer.

## What Bitz is

Bitz is a budgeting app for people in the Philippines: students on an allowance, young employees, freelancers and gig workers. Many of them juggle "pay later" plans (SPayLater, GGives, Home Credit), small loans and money owed to family.

The idea: **your money is a glass jar.** You add money when it comes in and take it out when you spend. The coins fall and tumble with real physics, and you can tilt the phone to move them. Goals have their own small jars. Everything is typed in by hand. Bitz does not connect to GCash, banks or shops (there's no official read-only API for that, and we refuse to scrape or ask for passwords).

It's native Kotlin + Jetpack Compose (minSdk 26), about 3 MB, offline-first. Data is encrypted on the phone with AES-256-GCM via the Android Keystore. There's no account, no server, no ads, no analytics. The only network call is an update check against a JSON file on GitHub.

## Where we are (version 1.7.0)

**1.7.0:**
- **Home hero:** small jar on the left (palette button → Coins screen); on the right the jar name (pencil → EditJar sheet for name, lid and "full"), balance, "% of ₱full", `SafeLine(start = true)` and `StreakPanel`. "N to pay or save" sits under it.
- **Streak stages "from one coin to cash"** (`Streaks.stages` / `stage()` / `nextStage()` in data/Streaks.kt; `MoneyStageArt`, `StreakPanel`, `MoneyJourney` in ui/Streak.kt): 1 coin, 3 coins, 5 stack, 7 ₱20, 14 ₱50, 21 ₱100, 30 ₱500, 60 ₱1,000, 100 cash bundle.
- **Simpler Add funds** (TxnForm): "How much?" + one row of picks; from / note / date / repeat under a "More" disclosure. The payday split (PutToWork) opens as a short Bitzy suggestion with Do it / Change / Not now; Change shows the full editor.
- **Bitzy actions** (`Bitzy.change`): `SetJar` (capacity: absolute, "bigger"/"smaller", "by 5k"; rename; lid), `SetPref` (dark/light, recap, reminders, alerts, streak and payday notifications, sounds, haptics, screenshots), Open("coins"), income statements. Always a confirm button or "yes"; nothing changes on its own.
- **Notifications** (reminders/Reminders.kt): due heads-up with "I paid …" action; `MorningWorker` on payday morning (not for daily/school-day income) with "Add ₱X"; `StreakWorker` at 19:30 only with a streak and nothing logged. Actions run in the `NotifAction` receiver. `MorningWorker` sends at most one notification each morning: payday, else savings due, else the everyday morning reminder (`morningNote`, channel `morning`); each carries `MoneyTips.forDay` when `Settings.morningOn`. Daily workers catch failures and always book the next run; the 12-hour `DueWorker` re-arms the daily chains with KEEP. Switches: `Settings.paydayOn`, `streakNudgeOn`, `savingsNudgeOn`, `morningOn`.
- **Widgets with quick actions** (widget/Widgets.kt): jar widget + Add / − Spend; goal widget + Save (opens `save:<goalId>`); new `QuickWidget` with + Add, − Spend, one-tap usual spends (`QuickSpendAction`, refused above the jar balance), "Nothing spent ✓" (`CheckInAction`), Bitzy; taller sizes add the next check-off with ✓ (`CheckOffAction` → `Repo.checkOff`). Static app shortcuts in res/xml/shortcuts.xml. `Repo.saveNow()` saves synchronously for these callbacks.

- **Streak rule** (data/Streaks.kt): `activeDays` = days with a check-off (txn ref `loan:`/`bill:`, a goal deposit) or a check-in. `Repo.checkIn()` only works when nothing `isForToday` is left in `checkOffs()`. Non-allowance days are skipped (`counts`/`restDay`). Home shows `StreakCalendar` (month of dots); the Coins screen keeps `StreakCard`.
- **Allowance days** (`Income.days`, `allowanceDays()`, `perWeek()`, `Profile.mainIncome()`, `AppData.allowanceDays()`): `nextIncome` jumps to the next allowance day; `PayEvery` is now a data class with `allowance(days)`; goals in `checkOffs` become "today's part" on allowance days only (key `goal:id:day:N`). `WeekdayPicker` in `IncomeEditor`. Bitzy's `StatedIncome.days`.
- **Depth:** `Modifier.lift()` soft shadows on BCard, ListCard, RoundIcon and buttons (off in dark mode); primary buttons use `Palette.Gradient`; light background is #F3F2F0. The Home hero uses a custom `Layout` so the jar tile gets the measured height of the right column.

**1.6.0:**
- **Repayment plan per income rhythm** (`PayEvery` in data/PayPlan.kt): the plan is stored weekly but shown and typed per day / school day / week / payday / month, matching the main income. **Income only** or **Jar now + income** (`jarForLoans` = jar − bills due before the next income − daily needs until then; `payNowFrom` picks the earliest installments that fit). When income can't keep every due date the optimizer suggests the most that fits (at least 10% of income), never the impossible minimum, and says so. `PayPlan.useJar` makes `activePaySim` start the fund with that jar money.
- **Bitzy ANALYZE**: reads income stated in the question ("80 pesos daily, 5 days a week") and a stated balance; compares income-only vs jar plans; numbered steps; `Action.UseIncomeAndPlan` saves the stated income (only if the profile has at most one income) and the plan. Follow-ups via `prev` topic: why / what about N months / use my jar / income only / no; "yes" runs the last suggested action. Each `Reply` carries a `Mood`.
- **BitzyCharacter** (ui/BitzyCharacter.kt): Canvas-drawn coin with moods IDLE, LISTENING, THINKING, HAPPY, CELEBRATE, WORRIED, CONFUSED; still under reduced motion and as list avatars.
- **Tutorial** (ui/Tutorial.kt) on first launch (`Settings.tutorialSeen`), images in res/drawable-nodpi/tour_*.webp made from screenshots/.
- Check-up only on the Plan tab; "tilt your phone" hints removed; Home "Coming up" hidden when empty.
- **Google Play on hold** (paid developer account). Only the GitHub APK is built and released; the `play` flavor stays in the code, dormant.

**1.5.0:** two builds of the same app: a GitHub version (self-updates from GitHub) and a Play Store version (no self-updater, no internet permission, optional one-time "Support Bitz" purchase through Play Billing that unlocks nothing). See docs/PLAY_STORE.md.


**New in 1.4.0** (the rest of this section describes what 1.3.x already had):
- **Safe to spend** under the balance: jar − payments due before the next income (late ones included) − what's left of essential budgets for those days − this week's goal and set-aside amounts. Expected income is never counted; estimated paydays are labelled; stale records trigger a warning. Home, Plan, Analysis, the widget, the check-up and Bitzy all use this one number.
- **Payday split** after Add funds: "Your money is here." with payments (due soon ticked, later ones reserved), essentials, editable goal/set-aside amounts and what stays available. "Confirm allocation" records it.
- **Quick capture:** ₱10/20/50/100, frequent spends, "Same as last", most-used categories first, "Save and add another".
- **Set aside** for irregular costs (padala, fees, medicine, birthdays), with "Use it".
- **Loans tab:** left to pay, repaid, next payment, debt-free date, Record payment; "Pay extra?" preview that never invents interest savings.
- **Bitzy** answers delayed allowance, padala, skip saving, what to cut, small purchases, extra loan payments, "before the 15th" and next month.
- Optional evening recap, on-device stats in Settings. Since 1.8.0 the app opens straight to Home (no launch coin toss).


**The main flow:** open the app → add funds → pay and save. Right after "Add to jar", the same sheet shows what's due and this week's goal amounts, already ticked (as much as the jar covers, payments first). "Pay and save ₱X" does them all in one tap; "Not now" keeps the money in the jar.

**Home**
- Two stacks: a swipeable stage (the coin jar, then this week's cart) and a card stack below it (My jar card, the streak calendar, This week's allocation), flicked left/right.
- **Weekly cart** (data/Cart.kt, cart/CartSim.kt, cart/Cutout.kt, cart/CartPhotos.kt, ui/Cart.kt, ui/CartSheets.kt): `AppData.cart: List<CartItem>`. `applyAddToCart` validates (name, photo or emoji, price ≥ 0, a day this week up to today) and, with "Take it from my jar", creates one OUT Txn linked by `txnId` and lowers the jar in centavos; a repeated id is a no-op. `applyRemoveFromCart` can delete that spend (only an ordinary, unreversed one) and refund the jar. Tag prices come from the linked spend (`priceCents`). Items from earlier weeks are archived (derived from the week, never mutated). Background removal is on-device (border k-means in Lab + flood fill + cleanup + sanity checks; falls back to the rounded photo). Emoji use the system font (Apple's artwork can't be bundled).
- **Add to cart** (two steps): a plain sheet with picture (upload or emoji strip + searchable `emojiLibrary`), name, price (BigDecimal, ≤ 2 decimals; a number typed at the end of the name is used when the price is empty, via `parseCartEntry`), day and jar chips → **Next** shows the receipt with the sticker → **Add to cart** saves (`Repo.addToCart`) and crumples. Nothing is saved before the confirm.
- **Bitzy engine** (assistant/Engine.kt): `parse` (period, asks, cart strength, goal/debt/item named via `mention` with one-typo tolerance) → `rank` (skills CART, CART_ITEM, STREAK, GOAL, LOAN) → answer only if score ≥ 1.4 and 0.3 ahead, else the older rules in Bitzy.kt run. Amount + doing word is never the engine's; "did I pay X" stays with the ledger rules. Topic `ENGINE_CART:<period>` keeps follow-ups on the cart. `closest()` feeds the "did you mean" chips.
- Calendar day tap → `Sheet.Day`: `daySummary()` gives spent (OUT, not ledger, not reversed), saved (positive goal deposits) and loans (active repayments) for the day and its week, plus the week's cart. Today's sheet holds the streak check-in.
- **"To do today"**: late items, bills and installment shortfalls due within 3 days, this week's loan payment from the plan's pay day ("Required for streak"), and goal amounts on each goal's pay day. Loan payments go through the repayment ledger (validated, saved, then shown); undoing one records a reversal after a confirmation.
- **Your Debt Progress** and **Your Savings Goals** (plain cards with orange accents, under the jar, the jar card and the streak calendar): principal repaid vs principal of open loans, next installment, weekly repayment status, estimated debt-free date; saved vs target of non-archived savings goals, next contribution, closest to done, top three goals. Both are computed by `debtSummary()` and `goalSummary()`, the same functions the Loans and Goals tabs use.
- A one-time "Get started" checklist, bills due later (only when there are some), and recent entries. Since 1.6.0 the check-up lives only on the Plan tab. (In 1.4.0 the week/month summary moved to the Your money screen and Safe to spend sits under the balance.)

**Plan tab**
- This week's plan: what to save, what to pay, spend per day.
- The full check-up: ranked insights such as late payments, "you may run short before payday", a budget at 80%, spending 25% above last week, an emergency-fund suggestion and goals falling behind. Each has one action button.

**Goals tab**
- Each goal is a jar. Adding a goal is a 4-step guide (what for, how much, how fast, make it yours).
- The "how fast" step suggests an easy, steady or fastest pace from what's really free after living costs, bills and loan payments. When a loan is expensive, it suggests the easy pace until the loan is done, then moves that money to the goal.

**Loans**
- Adding a loan is a guide with one question per step and tap-to-pick answers.
- The **repayment plan** turns all loans into one weekly amount. You choose "when do you want to be loan-free?" (Comfortable / 3 months / 6 months / 1 year). It pays the most expensive loan first, keeps within income minus living costs, bills and a 5% cushion, and warns when a due date is at risk. It never raises itself silently.
- **Weekly direct repayment** (since 1.8.0): on the plan's pay day the weekly amount leaves the jar once and is credited to real installments, earliest due first, through a repayment ledger (`AppData.repayments`). Statuses: pending, partly paid, paid, paused (jar too short), missed (after 2 grace days). Lender-confirmed payments and Bitz-tracked contributions are kept apart.

**Activity and analysis**
- Search, filters, and entries that repeat weekly or monthly (a repeating expense becomes a bill, repeating income becomes pay).
- Budgets per category, daily, weekly or monthly, with rollover and a limit suggested from past spending.
- A "Your money" screen with:
  - a forecast chart to payday
  - this week or month against the same days last time, by category
  - habits
  - "things that repeat" (subscriptions not yet added as bills)
  - unusual spending

**Bitzy, the assistant**
- Rules-based and on-device. Not a language model, so every number is computed, never guessed.
- It understands English, Filipino and Taglish and corrects small typos.
- It logs entries ("spent 85 on jeep").
- It answers questions such as:
  - "how much can I spend this week?"
  - "how much did I spend today?"
  - "why am I running out of money?"
  - "will my money last until payday?"
  - "how much should I save every month?"
  - "can I afford a ₱2,000 pair of shoes?"
  - "is there something I should pay?"
  - "did I repay something?"
  - "I paid SPayLater"
  - "how much do I owe?"
  - "how much have I saved?"
  - "plan my loans in 6 months"
- Its answers can carry one button ("Yes, I paid it", "Save it", "Use this plan"). Nothing changes until the user taps it.

**Also in the app**
- Money alerts: local notifications, at most one a day, can be turned off.
- Due-date reminders.
- Home-screen widgets.
- Streaks that unlock coin designs.
- Photo coins.

## Rules any suggestion must follow

1. **Three taps or fewer** for common actions.
2. **No unnecessary typing.** Use suggestions, defaults and automation.
3. **One screen, one purpose.** Don't crowd screens.
4. **Show what matters.** Actionable information beats decorative charts.
5. **Never make users guess.** Every button, icon, notification and error says what it does.
6. **Simple beats feature-heavy.** An app people keep using beats a clever one they abandon. If a suggestion adds complexity, say what it replaces or removes.
7. **Security and privacy:**
   - Never ask for or store GCash MPINs, OTPs or Shopee/TikTok passwords.
   - No screen scraping, no logging in on the user's behalf, no reading notifications or SMS.
   - Use only official partner APIs or read-only OAuth, if one ever exists.
   - No selling or sharing data. Analytics only if opt-in and anonymised.
   - Never send identifiable financial data to an outside AI service without explicit consent.
   - No API keys or secrets inside the APK.
8. **Stay realistic.** Don't invent APIs, partnerships or legal requirements. When you're unsure, say so and tell me what to verify.
9. **No receipt scanner for now.**

## What I want from you

1. **The 5 most useful features to add next**, ranked by how much they'd help a typical user stick to a budget and get out of debt. For each, give:
   - The problem it solves, in one sentence, from the user's point of view.
   - How it works, in the fewest taps, with the exact words on screen.
   - Where it lives (which screen), and what it replaces or simplifies so the app doesn't get heavier.
   - How to build it on-device in Kotlin/Compose with the data we already have: jar, entries, goals with deposit history, loans with installment schedules, bills, budgets and the income profile.
   - Effort: small, medium or large.
   - What would tell us it works (a usage signal we could measure on the phone, opt-in only).
2. **3 things to remove, merge or hide**, if you think any part of the app works against the rules above.
3. **10 more questions Bitzy should understand.** For each: the exact phrasing (include Taglish), the answer it should give from the data, and the one button it should offer.
4. **The single biggest risk** that would make users stop using Bitz after two weeks, and how to prevent it.

Be specific to the Philippines: allowance and payday cycles (15th/30th), pay-later culture, sari-sari spending, load and data, padala and family obligations. Answer in plain English with short sentences. No hype.


## 1.10.0: from the first user tests

See USER_TESTING_AUDIT.md. In short:
- Plain words everywhere: Money you can still spend (Can still spend), Add expense, Add money,
  Debt left to pay, Where your money goes, To do today.
- Labelled tabs (Home, Week, Goals, Loans), an "Add" label on +, and an "Ask Bitzy" button.
  A one-time walkthrough (Coach.kt, `Settings.tipsSeen`).
- Home: the coin jar and cart stage stays on top (it's what Bitz is). Under it come the money card,
  Spending money this week plus the next payment (`WeekMoneyCard`), Debt left to pay (remaining and %
  paid, from the ledger), Savings, To do today, and the Streak / Where your money goes stack.
  All of it comes from `homeOverview()` (data/Overview.kt), which only reads existing functions.
- Money entries (data/Entries.kt) go through `Repo.commit`: validated, written, then shown. Amounts
  are in centavos, ids are deduplicated, edits are atomic, bill payments are keyed to their due date.
- A check-off asks first, showing what it takes and what's left in the jar.
- Notification text comes from data/Notices.kt (`dueNotice`, `savingsNotice`, `inQuietHours`), and the
  workers only send it. Quiet hours are 9 pm to 8 am. The permission is asked at the end of setup, after
  an explainer. Settings shows a banner when notifications are off.
- New app icon (the coin face). `bitz_logo` is the brand mark; `bitz_coin` is still the jar's coin.

## 1.11.0: one thing at a time

Testers said Bitz felt "like a multiple-choice test". 1.11 gives each task a clear path.
- Recording money (ui/Record.kt) has three steps. First "How much?" on Bitz's own keypad, so the
  phone keyboard never covers the form (`keypadInput`, `groupedAmount`). Then "What was it for?" as a
  grid of icons: tap one and the form moves on. Last, "Check and save": a receipt where each line can
  be changed. Usual entries ("Same as last", repeated spends, income sources) jump straight to the
  receipt. Editing an entry opens on the receipt. Saving is unchanged: validated, then persisted, then
  shown (`Repo.addTxn` / `editTxn`).
- The + menu asks "What happened?". It has two big buttons, "Expense" and "Add money" (1.17 names), and a quiet
  "More" row underneath (Save, To cart, Loan, Bill).
- Home's setup checklist shows one step at a time ("Next up · step 2 of 5") and lists every step on
  a tap. Things to do come before status: Next up, then To do today, then the week's money, debt and
  savings cards.
- The streak moved to Home's top-left corner as an animated flame that grows with the streak
  (`Flames`: ember, spark, flame, blaze, bonfire, then blue, purple and sun flames). Tapping it opens
  the streak archive (`StreakScreen`, Route.Streak). That screen has the big flame, today's check-in
  and every month as a calendar of day cards, like a stories archive. Each card shows that day's
  cart picture or what was spent (`streakArchive()`, data/StreakArchive.kt, read from the records).
  Tapping a day opens its receipt, which covers that day and that week. The old streak calendar card
  is gone.

## 1.12.0: updates inside the app, a new streak screen, your own loan amount

- In-app updates (GitHub build only: `app/src/github`). Bitz downloads the APK to its cache with
  progress. It checks the published SHA-256 and checks that the APK is Bitz, is newer and is signed
  with the installed app's key. Then it installs through `PackageInstaller`, and Android shows its
  own confirm screen (`InstallResult`). The GitHub manifest adds `REQUEST_INSTALL_PACKAGES`; the
  Play build doesn't have it. Nothing about the user is sent.
- The streak screen leads with one big animated flame, the day count in large type, this week as a
  row of days (kept days next to each other join into one pill with ticks: `streakWeek`, `keptRuns`)
  and one line of encouragement. The month archive of day cards is below it.
- The repayment plan has "Choose my amount" with the keypad. Gentle, Balanced and Fastest are
  quick picks, and you see the loan-free date (or missed due dates) as you type. An amount above
  what Bitz thinks your income carries gets a warning but can still be saved: the user decides.

## 1.18: every day counts, a calculator, the morphing tabs again

- **Streaks count every day, weekends included.** On a day without allowance there is no saving goal:
  opening Bitz keeps the day (`Streaks.openedApp`, called from `MainActivity.onResume` through
  `Repo.openedToday`). Allowance days keep their usual goal. The new rule starts the first time 1.18
  opens (`Settings.everyDaySince`), so days off before that still rest and no streak breaks on upgrade.
  Weekly or monthly pay already counted every day and is unchanged.
- **Streak screen:** the month calendar is hidden until you tap the week row (tap again to close).
- **Bottom bar:** back to the morphing tabs: icons only, and the open tab grows into a pill with its name.
- **Calculator in the + menu:** add up a receipt or split a bill. Exact decimals (`data/Calc.kt`,
  BigDecimal, never floating point; ÷ 0 says so). It shows the sum as you type it and what it comes
  to. "Record ₱X as an expense" opens the usual expense form with the amount filled in; the
  calculator itself never saves anything.

## 1.17: fewer taps, clearer words

- **1.17.1, charts and the plan card:** the money-flow bar has one part per kind in a fixed order
  (`MoneyFlow.byKind`: Spending, Savings, Loans, Left over), each with its own colour on every screen
  (`kindColor`: brand orange, teal, violet; checked for colour-blind separation in light and dark).
  Left over is the empty part of the bar with a ring in the legend, never a second white. Home's
  Analytics card is a plain card so the colours read. The Analytics tab's top card keeps the total,
  one comparison line and the bar; its stats row, "Includes … loans" and "Nothing to compare" lines
  are gone (the "Where it went" list has the detail, with bars in the same colours). The repayment
  plan card shows the amount, done-by date, jar amount today and progress; per-day amounts, what's
  left to live on and the next due date open under "Details".
- **Two taps to log a spend.** A new expense saves the moment its category is picked
  (`TxnForm` → `saveNow`): `Repo.addTxn` validates and persists it first, then the sheet closes and
  a toast says "Saved ₱X for Food" with **Undo** (`Ui.toastUndo`), which deletes that same entry
  (`Repo.deleteTxn`). "Add a note or a date first" under the grid keeps the receipt step. Money in,
  edits and "Save and add another" still use the receipt.
- **Every tab is labelled**: icon plus name on all four tabs, the open one in an orange pill.
- The + menu uses the jar card's words: "Expense" (I spent something) and "Add money" (I got money).
- Home's streak dot only means something to act on: a streak that ends tonight, or a new medal.
  A brand-new user (0 days) gets no dot; the streak screen says how to start one.
- Onboarding: the name step's button is "Continue" with a small "Skip"; the amount step explains
  that Continue needs an amount and offers "I'll add it later".
- Repayment plan, your own amount: a shortfall is amber advice ("Raise to ₱X to pay every due date
  on time"), not a red error, and the preset chips wrap instead of scrolling off the edge.
- Shorter lines that used to be cut off: savings to-do ("₱X to go"), the Loans "Next" row (name and
  when on the left, amount on the right), Bitzy's suggestions (wrapped, three at most).
- This week: "Coming in (expected)" is one line; tap it for the breakdown and "Change income".
- Activity rows without a time say "Expense" or "Money in", so every row has two lines.
- No pep-talk subtitles: the Goals motivation line, the "Tap ✓" line under To do today, "Kaya mo 'yan" and similar endings on toasts and
  milestones, and the tagline under Coins, Budgets and Repayment plan are gone.
- Screenshot tests at 150% text size (Home, nav, Loans) and a day-one Home.

## 1.15: ranks and rewards

- **Points** (`data/Ranks.kt`) for money habits, each earned once under a key in `Settings.points`:
  a streak day 10 (`d:<day>`), saving to a goal that day 5 (`s:`), paying the loan plan's week 30
  (`w:`), reaching a savings goal 100 (`g:<id>`, goals of ₱100 or more), paying off a loan 150
  (`l:<id>`), finishing Get started 50, and streak milestones (3 days 20 … 100 days 700, `m:`).
  Deleting a record later doesn't take points back. Points are a game only: they never touch the
  jar, totals or any money figure. `Ranks.apply` runs after `Streaks.apply` and `Setup.apply` in
  `Repo.update`, `commit` and on load.
- **Ten medals**, climbed in order (`Ranks.reached`): Copper I–III, Violet I–III, Gold I–III, Legend.
  Each needs its points and a condition (streak length, or goals/loans finished). The best medal is
  kept (`Settings.rank`); a new one is celebrated once on the streak screen (`rankSeen`). The first
  time ranks are worked out for an existing user, the medal from past records counts as seen.
- **Rewards come from ranks** (`Ranks.rewards`), replacing streak-day coin unlocks: every medal from
  II unlocks a coin design or a jar look. Legend unlocks the Bitz coin. (1.15.0 had a glass piggy bank
  shape; 1.15.1 removed it as too complex. `Repo.json` has `coerceInputValues`, so data naming
  `PIGGY` loads as the classic jar.) Coins already earned stay earned; jar looks already in use stay unlocked
  (`keptShapes`). Locked looks and coins show the medal that opens them.
- **One path, one place**: Home's streak pill shows the flame, the day count and your medal. The
  streak screen goes flame → week → "Today counts · +15 points" → medal card (points, next medal,
  its condition and reward) → rewards strip → month archive. The Coins screen card points to the
  next medal's reward. `RanksSheet` lists all ten medals and how points are earned.
- **"Get started" stays finished**: a step done once stays done (`Settings.guideDone`,
  `data/Setup.kt`), and once every step is done the card is closed for good. Deleting the only
  expense, the goal or the loan no longer brings it back.

## 1.14.1: where your money went, an early forecast, a fair first week, clearer plan card

- **Where it went** (Analytics, and the bar on Home's Analytics card) now shows savings and loan
  payments next to each thing you spent on, as shares (`moneyFlow`, built on `compareWeeks/Months`
  and `summary`, sums in centavos). Shares are of the money recorded coming in when it covers
  everything that went out (with "Left over" for the rest), otherwise of everything that went out:
  never of income that wasn't recorded.
- **The jar forecast shows from the first days.** It used to wait for a week of records, so new users
  never saw it. With less than a week it uses the days so far (`earlyDailySpending`) and says so
  ("An early estimate from 2 days of records"); Bitzy says so too. Nothing recorded: still none.
- **A plan's first week only asks for the allowance days left** (`planDueCents`): start on Thursday
  with a school-day allowance and the first Friday asks 2/5 of the amount, rounded up to the peso;
  every later week is the full amount. Weekly, monthly or no income: unchanged. New plans start the
  day they're saved (`setPayPlan`); existing plans keep their start.
- **Plan card**: the next due date and amount ("Next due Feb 5 (₱500). Paying weekly gets it ready
  early."), and this week's smaller amount when it applies. The status chip is short and neutral
  ("✓ Your plan", "Changed, not saved") with the saved amount on a line below: the long orange text
  pushed "Choose my amount" to a zero-wide column that stretched the card. "Pay with what?" and the
  missed-dates note sit on neutral cards. Bars on orange cards use white and cream slices.
- Wording: the weekly plan row reads "About ₱600 expected · ₱360 of it for spending". Expected
  income was never counted as money you have (safe-to-spend only counts the jar).

## 1.14.0: other jars, and five bottles

- **Other jars** (`data/OtherJars.kt`, `AppData.otherJars`) for money you look after that isn't yours:
  a council or org treasury, a class fund, a paluwagan pot. Each has a name, a look, an opening amount
  and its own records (`JarEntry`, IN or OUT). The balance is worked out from the opening amount and
  the entries in whole centavos; it is never stored separately. Out can't be more than it holds. A
  mistake is undone with a correcting record (`reversalOf`), once, never edited away; reversing money
  that came in needs it to still be there. All changes go through `Repo.commit` (validated, saved,
  then shown) with an audit line. Other jars are **kept apart from your money**: not in your jar,
  spending, safe-to-spend, plan or analytics (tested). Recording in one counts as updating your jar
  for the streak.
- **On Home**, swipe past the cart: each other jar has its own page (coins, name, balance, − and +).
  Tap the jar for its records (tap a record to undo it), its look, and delete (asked twice; your own
  jar isn't touched). The last page is a round plus that grows into a squircle card (`SquircleShape`,
  a circle at 0 and smooth-cornered square at 1) where you name the new jar, pick its look and say
  what's already in it. Making one swipes to it.
- **Five bottles** (`ui/JarShapes.kt`, `JarShape`): Soda (round shoulders, sea-green), Milk (wide
  mouth, frosted), Flask (round, long neck, lilac), Tall (slim, grip rings, blue) and Square (flat
  shoulders, thick base, amber). Same coin physics: the body is the bounds, the neck the opening, the
  cap uses the lid colours and tips open on a drop. Your own jar can be a bottle too (Settings, Your
  jar, Shape). The basket design was dropped.

## 1.13.2: a streak that keeps itself, a forecast chart for daily allowances, clearer setup

- **The streak keeps itself.** No more "All done today" (screen, card, widget or notification). A day
  counts by itself once its goal is met (`Streaks.goalMet`, checked in `Streaks.apply` after every
  change; taken back if it's reversed). The goal (`Settings.streakRule`) is **set by Bitz** by default
  (`AUTO`): this week's planned amount for your savings goals, from `weeklyPlan` (not worked out
  again), over the days that count (allowance days, or 7), rounded up to the peso. With no savings
  goal, no income, or a plan over your income, it's "update your jar" (anything added, spent, paid or
  saved). You can pick your own in the streak screen or Settings ("Daily streak goal"). Saved means
  net centavos into savings goals that day; set-asides don't count.
- **Weekly loan payments no longer touch the streak**: no holding the day, no grace days, no pauses.
  Days from before the change keep their old grace and pause excuses (`streakRuleSince`), so no
  existing streak breaks on update. The "Required for streak" tag is gone.
- **Setup contrast and reach.** Answer cards are white with a visible edge (they were the background
  colour), the progress track shows, sub-lines are darker, and the status bar icons follow the app's
  theme (a light app on a dark-mode phone had white icons on white). The name question and its field
  sit in the middle of the space above the keyboard, within thumb reach.

- **Confetti** over any screen the moment today's goal is done (`ui/Confetti.kt`, drawn only, no
  library), with a "Today counts!" note. The streak screen is just the flame, number and week now.
- **Made by**, at the bottom of Settings: the creator's photo, name (Justine Renz Capapas), "4th year
  BSIT student · DSSC-SCEC" and a few words. The GitHub version adds "Support the creator": the
  InstaPay QR (scan with GCash, Maya or a bank app, or share it to save it). Bitz moves no money.
- **The basket thuds**: items landing in this week's cart and "Add to cart" play a soft thud
  (`sfx_thud.wav`, generated) instead of the coin clink.

### The jar forecast chart shows for daily allowances

- "Where your jar is heading" stopped at the next income. With an allowance that comes tomorrow the
  chart had two points: a flat line pinned to the top of the card, so it looked missing. When the next
  income is under 3 days away, Analytics now asks `forecast(now, minDays = 7)`: a week ahead, with each
  expected income added on its day (`incomesBetween`, built on the same per-source `nextIncomeOf` that
  `nextIncome` uses) and the headline "Your jar in a week (date) … with ₱X coming in". Salary users keep
  "by payday". Bitzy's forecast answers are unchanged (still to the next income, no income counted).
- The chart scales to the change itself, so ₱20 off a ₱1,000 jar still reads as a slope; the dashed
  zero line shows only when zero is in range.

## 1.13.1: loan payments count everywhere they should, softer top edge

- **Paying a loan directly counts for the weekly plan.** `planWeekPayments(week)` takes plan payments
  for that week plus installment payments made inside it; `planCarryCents` carries anything paid over
  the weekly amount into the next weeks (never backwards into a missed week). `planWeek`, the Home
  "Next payment", Safe to spend, check-offs and streaks all read the same ledger, so paying ₱500 on the
  loan itself clears "This week's loan payment" with no second entry.
- **Analytics "Spent" includes loan payments.** `compareWeeks/compareMonths(withLoans = true)` add
  "Loan payment" outflows (reversed ones excluded, savings never counted). The card says how much of the
  total went to loans. Budgets, Bitzy and the spending-money figure keep loans out: there they are
  already set aside, so counting them again would subtract them twice.
- **Scrolling fades out at the top** instead of being cut off under the status bar (`Page` masks the
  list's top 40dp once you've scrolled).

## 1.13.0: Analytics tab, a plain onboarding, Bitzy's on-device AI

- Navigation: icon-only tabs; the open one stretches into a pill with its name. The Week tab is now
  **Analytics** (`AnalysisScreen`): spent this week/month vs the same days before, a share bar and a
  per-category list (`Comparison.biggest`, `slices`), money in/saved/paid, the jar forecast, and a row
  into the weekly plan. Only recorded entries; nothing assumed.
- Home: the "Where your money goes" card (which showed the *planned* weekly income) is replaced by an
  Analytics card with what was actually spent. Debt and Savings cards only show once a loan or goal
  exists; "Pay and save from here" keeps its two buttons without the subtitle.
- "₱2,000 coming in" came from the profile: an allowance of ₱400 set as *school days* is ₱400 × 5.
  Income is now asked as "how often" first and "how much each time" second, and every place that
  shows the weekly figure says how it was worked out ("Allowance: ₱400 a day × 5 days").
- This week (`PlanScreen`, opened from Home or Analytics) is one sum: coming in − set aside = to spend,
  then the set-aside list. The check-up, health pill, filter chips and spending card are gone.
- Onboarding: Get started → name → what you do → how often → how much → what you have now →
  reminders (Android 13+), one question per screen, then the tour, then Home.
- Bitzy's AI (optional, `assistant/LocalAi.kt`, `assistant/BitzyAi.kt`): LiteRT-LM 0.20.1 running
  Gemma 4 E2B (Apache 2.0, 2.6 GB, pinned commit + SHA-256) on the phone's CPU. Downloaded only when the
  user asks (Settings → Bitzy's AI, Wi-Fi by default) through Android's DownloadManager, then checked.
  The engine stays the source of every figure and every suggested action; the model only routes
  questions the engine missed, rewords short answers (kept only if the numbers are identical), and
  answers general money questions (kept only if it adds no figures). Answers it shaped are labelled.
  ML Kit's Gemini Nano was not used: it is limited to recent flagship phones and its SDK sends usage
  logs to Google. 64-bit ARM only; 32-bit phones keep the built-in engine. Not yet run on a real phone.
- Kotlin 2.1 → 2.4.20 (LiteRT-LM is built with Kotlin 2.4).
