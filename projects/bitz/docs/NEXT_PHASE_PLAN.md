# Bitz: next development phase — codebase review and plan

Status: built and released in 1.4.0 (steps 0–6). The review below was written against 1.3.2.

The three questions Bitz must answer:

1. **How much money do I actually have?** → the jar (plus money in goal jars).
2. **How much do I owe and need to reserve?** → loans, bills, set-asides due before next income.
3. **How much can I safely spend?** → Safe to spend.

"Did you do these?" stays the centre of the app: it is the to-do list that turns those answers into actions. New features feed it; they don't compete with it.

---

## 1. Current architecture

| Layer | Where | Notes |
|---|---|---|
| Storage | `data/Repo.kt`, `data/Vault.kt` | One `AppData` JSON document, AES-256-GCM with a Keystore key. `Json { ignoreUnknownKeys = true; encodeDefaults = true }`, so **new fields with defaults are migration-safe**. `schema` field + `migrate()` exist. |
| Mutations | `Repo` (`addTxn`, `payInstallment`, `payBill`, `contribute`, `checkOff`/`undoCheckOff`, …) | Single synchronized `update {}`; the jar balance is the source of truth and every money-moving action adjusts it. |
| Domain (pure, testable) | `data/Finance.kt` (schedules, upcoming, goal pace), `Plan.kt` (weekly plan), `PayPlan.kt` (repayment simulation), `GoalAdvice.kt`, `Analysis.kt` (periods, budgets, comparisons, repeats, forecast, next income), `Insights.kt` (ranked check-up), `CheckOffs.kt` | All plain Kotlin extension functions on `AppData` with an injectable `now`. Good: already outside composables and unit-tested (115 JVM tests). |
| Assistant | `assistant/Bitzy.kt` | Rules-based intents, typo fixing, actions confirmed by a tap. |
| UI | Compose, one `MainActivity` with a `Route` back stack, 4 tabs (Jar, This week, Goals, Loans & bills), one `SheetHost` for all forms | Sheets are the main extension point; most features below fit into existing sheets. |
| Background | `reminders/Reminders.kt` (WorkManager: due reminders + one money alert a day) | Reuse for an optional daily recap. |

The architecture fits this phase. There's no need for a database, DI framework or new dependencies.

## 2. What already exists and gets reused

| Need | Already in the code |
|---|---|
| Unpaid dues before a date, overdue included | `AppData.upcoming()`, `Debt.schedule()` (paid flags), `Bill.next()` |
| Next income day (and whether it's an estimate) | `AppData.nextIncome()` → `NextIncome.estimated` |
| Average spending | `recentWeeklySpending()`, `dailySpending()` |
| Budgets per day/week/month with rollover | `Budget`, `budgetStatus()` |
| This period's goal amounts, things to pay | `checkOffs()`; one-tap pay/save + undo: `Repo.checkOff/undoCheckOff` |
| After-deposit allocation | `PutToWork` inside the Add funds sheet (1.3.1) |
| Debt totals, paid amount, simulation, debt-free date | `remaining()`, `paidAmount()`, `simulatePayPlan()`, `activePaySim()`, `PayPlanScreen` |
| Repeating spending detection | `repeatingExpenses()` |
| Small purchases / habits | `habits()` |
| Ranked recommendations | `insights()` + `CheckUp` UI; `Reminders.alert()` already reads the top insight |
| Natural-language entry | `Bitzy.amountIn`, `categoryOf`, `fixTypos` |

## 3. Model changes (all additive, with defaults — old data loads unchanged)

| Model | Change | Why |
|---|---|---|
| `Txn` | `ref: String? = null` (`"bill:<id>"`, `"loan:<id>:<n>"`, `"goal:<id>"`, `"aside:<id>"`) | Link a payment to what it paid. Needed to **avoid double counting** (see risk 1) and for payment history. |
| `Txn` | `minute: Int? = null` | Time of day for "automatic date and time" and the daily recap. |
| `Goal` | `kind: GoalKind = SAVINGS` (`SAVINGS`, `SET_ASIDE`) and `repeat: Repeat = NONE` | "Set aside" reuses goals (own jar, target, date, history, required contribution) instead of a new wallet system. |
| `Settings` | `recapOn = false`, `lastRecap: Long = 0` | Optional daily recap. |
| `AppData` | `stats: LocalStats = LocalStats()` (counters only) | On-device success metrics. Never sent anywhere. |

No change needed for budgets: an "essential" budget is one whose category is in a fixed essential set (Food, Groceries, Transport, Load & data, Rent, Health, Family).

Not doing: **"last-used wallet"**. Wallets were removed in 1.1.0 (one jar). The leftover `Txn.accountId` stays unused.

## 4. Financial calculation risks found

1. **Bills are double-counted in the forecast today.** `payBill()` logs the payment with the bill's category (e.g. "Fun" for Netflix). `dailySpending()` averages it as everyday spending, and `forecast()` also subtracts the next bill → counted twice. Fix: payments carry `ref`, and averages skip any txn with a `ref`. Must be fixed before Safe to spend.
2. **Five different "what can I spend" numbers.** `weeklyPlan().perDay` (income-based), `SummaryCard` "Free / day", Bitzy `today()`/`week()`, insights `week-fast`/`week-over`, and `BudgetLine.perDayLeft`. They can disagree on the same screen. Safe to spend must become the **single source**, and the others must read from it (budgets keep their own per-category number).
3. **Two goal-amount formulas.** `weeklyPlan()` and `checkOffs()` compute a goal's weekly amount differently (the 12-week fallback, Monday-based fixing). Move to one function used by both.
4. **Reserved money.** Goal money already leaves the jar, so it is never spendable twice. "Reserved for payments" must stay **virtual** (computed, never stored), or a recorded reservation plus the computed due would subtract the same payment twice. Set-asides move money like goals do.
5. **Uncertain income.** `nextIncome` guesses dates for MONTHLY/VARIES. Income is never added to available money; it only sets the period end, labeled "about" when estimated. With no income set, use 7 days and say so.
6. **Stale data.** Nothing tracks when spending was last recorded. Forecasts look precise even after days without entries.
7. **Negative and edge cases.** Jar can be < dues; overdue items; dues on the period's last day; income today. Clamp the daily limit at ₱0 and show "₱X short".
8. **Bitzy duplicates domain logic** in places (`spentOn`, its own week start). It should call the same domain functions.

## 5. Proposed screen and navigation changes (no new tabs)

**Home (Jar tab), top to bottom:**
1. Greeting (streak pill removed).
2. Balance, then one **Safe to spend** line replacing "63% full · full at ₱20,000": "Safe to spend ₱3,240 · about ₱460/day until Dec 15". Tap → **breakdown sheet** (new `Sheet.SafeToSpend`, not a screen): Jar balance; Reserved for payments; Set aside for essentials; Set-asides due; Safe to spend; "estimate" labels; the stale-data warning.
3. "6 to pay or save ↓" pill (exists).
4. Jar.
5. Add funds / Take out.
6. **Did you do these?** (unchanged, central).
7. One top recommendation (merged system).
8. Recent.

The Summary card's forecast sentence and "Free / day" go away. The week/month numbers move to "Your money" (Analysis), which already has them.

**Add funds sheet:** `PutToWork` becomes the allocation step ("Your money is here.", rows: Reserve for payments, Put toward goals, Set aside, Keep available). Each row's amount is editable inline. "Confirm allocation" moves money only for goals and set-asides. Payments are recorded as paid only if the user ticks "already paid"; otherwise they stay reserved virtually.

**Take out sheet (Quick capture):** amount presets ₱10/₱20/₱50/₱100, categories sorted by recent use, a row of your most frequent entries ("Jeep ₱13", "Load ₱99") as one-tap templates, "Same as last time", note optional (already), date and time automatic. "Save and add another" handles missed entries.

**Loans tab (not the Plan tab):** I'm challenging this one. Loans already live in the Loans & bills tab with a hero and the repayment plan. Put the Debt Payment Companion there: progress bar (repaid vs remaining), next payment, debt-free date, "Record payment". Extra-payment simulation goes in the existing `PayPlanScreen`. The Plan tab stays "this week".

**Goals tab:** a "Set aside" section (same jar cards, different label and wording) so goals and set-asides sit together without a new tab.

**Kept (owner decision):** the coin-flip launch stays. It was planned for removal, but it is part of Bitz's character.

**Moved:** the streak pill and coin rewards go to the Coins/personalization screen. Streaks never penalize missed days, and spending doesn't count toward them (today any logged entry counts; change it to "recorded or checked in").

**Merged recommendations:** `insights()` becomes the only source. Fold in `Plan.tipFor()` (the Plan tab's tip card) and `Bitzy.insight()` (the chat greeting tip). Home shows the top 1, Plan shows all, alerts send the top urgent one (already does).

## 6. Implementation order (challenging yours slightly)

| Step | What | Why here |
|---|---|---|
| **0. Foundations** (small) | `Txn.ref` + `minute`; payments set `ref`; averages skip `ref` txns; one goal-amount function; `recordingGap()` (days since the last spending entry) | Fixes risks 1, 3 and 6. Every later feature needs correct numbers. |
| **1. Safe-to-Spend Guard** | Domain `safeToSpend(now)` + breakdown sheet + Home line. Rewire the five spend numbers to it. Remove the forecast sentence. Remove the coin flip and move streaks (tiny, same release). | Your #1. It is a consolidation, so Home gets simpler. |
| **2. Quick Capture** | Presets, recent categories, templates, add-another, time; Bitzy parsing ("20 pesos pamasahe", "50 sa tindahan", "nagpaload ko og 99"); incomplete-data warning; optional daily recap | Your #2. Retention depends on it, and Safe to spend is only as good as the entries. |
| **3. Set Aside** (moved up from #5) | `GoalKind.SET_ASIDE` + `repeat`; required contribution; Goals tab section | **Dependency:** the payday split's "Family commitments" and "Set aside" rows, and Safe to spend's "Other commitments", need this model. Building the split first would mean building it twice. |
| **4. Payday & Allowance Split** | Extend `PutToWork` into editable allocation rows | Small once 0–3 exist; mostly UI on existing pieces. |
| **5. Debt Payment Companion** | Loans tab progress + extra-payment preview | Independent; uses existing simulation. Interest savings shown only for amortized loans with known rates; otherwise "Done X weeks sooner (estimate; check your lender's early-payment rules)". |
| **6. Bitzy's 10 questions + merged recommendations** | Each answer calls the domain functions above | Most answers fall out of steps 1–5; doing them last avoids a second rewrite. |

## 7. Complexity and affected files

| Step | Size | Files |
|---|---|---|
| 0 | S | `Models.kt`, `Repo.kt` (payInstallment, payBill, checkOff, contribute), `Analysis.kt`, `Plan.kt`, `CheckOffs.kt`, tests |
| 1 | M | new `data/SafeToSpend.kt`; `Home.kt`, `Sheets.kt` (+ breakdown sheet), `AnalysisScreen.kt` (SummaryCard), `Insights.kt`, `Bitzy.kt`, `Widgets.kt` (jar widget "free per day"), `MainActivity.kt` + delete `LaunchFlip.kt`, `Streak.kt`/`CoinsScreen.kt` |
| 2 | S–M | `Sheets.kt` (TxnForm), new `data/QuickCapture.kt` (templates, recent categories), `Bitzy.kt` (words), `Reminders.kt` (recap), `Settings.kt` |
| 3 | M | `Models.kt`, `GoalAdvice.kt`, `Goals.kt`, `GoalWizard.kt` (a "Set aside" start), `CheckOffs.kt`, `SafeToSpend.kt` |
| 4 | S–M | `CheckOffs.kt` (PutToWork), `Repo.kt` (one atomic "confirm allocation") |
| 5 | M | `Debts.kt`, `PayPlanScreen.kt`, `PayPlan.kt` (extra-payment variant) |
| 6 | M | `Bitzy.kt`, `Insights.kt`, `Plan.kt` (remove tipFor), `CheckUp.kt` |

APK impact: none of this adds dependencies; expect well under +100 KB.

## 8. Testing strategy

- **Domain unit tests (JVM, fixed `now`)** for every calculation, especially the risks:
  - paid items excluded
  - overdue included
  - a bill paid this week isn't also in the spending average
  - essentials budget spending doesn't lower Safe to spend twice
  - goal/set-aside money isn't subtracted again
  - negative jar
  - no income → 7 days, labeled
  - estimated income date labeled
  - due on the period's last day
  - income arriving today
- **Property-style checks:** Safe to spend never exceeds the jar; ticking a check-off never changes Safe to spend by more than its amount (it moves from "reserved" to "spent", net zero); undo restores every number exactly.
- **Migration test:** load a 1.3.2 JSON snapshot (no new fields) and an old 1.0.x snapshot; numbers unchanged.
- **Bitzy phrase tests** for each new question in English, Filipino and Taglish, including "I don't have enough data" answers.
- **Roborazzi screenshots** for Home, the breakdown sheet, quick capture, the allocation step and the Loans hero, reviewed before each release.
- **Offline:** no new network code; the existing update check stays the only call. Run the suite with the network off once.
- **On-device metrics** (local counters, viewable in Settings, never sent): entries per day, median seconds from opening Take out to saving, days with at least one entry (D7/D14), budgets kept, installments paid on or before their due date, goal deposits per week, and forecast error (predicted vs actual jar at payday).

## Recommendation: what to build first

**Step 0 + Safe-to-Spend Guard together, as one release.** Safe to spend is the right first feature, but it is only trustworthy after the bill double-count is fixed and the five competing "spend" numbers are merged into it. It also makes Home simpler: one line replaces the "% full" text, the forecast sentence and the "Free / day" stat. The coin-flip removal and moving streaks off Home are a few lines each and belong in the same release, since they're part of "open straight to what matters".

One decision is needed before coding: **essentials.** I recommend counting as "Set aside for essentials" only what's left in budgets the user set for essential categories (confirmed numbers, and spending in them doesn't lower Safe to spend twice). Without such budgets, the line is hidden, and the daily limit covers food and fares too. The alternative, estimating essentials from past spending, needs no setup but subtracts a guess from real money.
