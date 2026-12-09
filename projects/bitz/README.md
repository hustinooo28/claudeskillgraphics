# Bitz

**Fill your jar, bit by bit.**

Bitz is a private, manual budget planner for Android. Your money lives in a glass jar: add funds and take some out by hand, and coins drop in or fly out. Bitz turns your goals, loans and bills into what to set aside each week, plans how to pay off loans without leaving you short, and rewards streaks with new coins. No account, no bank login, everything on the phone.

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

## Install

Version 1.5.0. **[Download Bitz (bitz.apk)](https://github.com/hustinooo28/claudeskillgraphics/raw/claude/inspiring-lovelace-ryimcq/projects/bitz/release/bitz.apk)**. It runs on Android 8.0 or newer.

SHA-256: `1d311340890f6d97c7a2841a37f5cb5ef3ef75f0976d764939acebc04b28b139` · signing certificate SHA-256: `d3c1753ad9b4bb0e61b2c0bff7ed7bf64f1bfed4104cf003c2ca0ef730631d5e`

1. Open the link on your phone and download `bitz.apk`.
2. Open the file. If Android asks, allow your browser or Files app to "install unknown apps".
3. On first launch, say who you are (student, worker…), add your income, and set how much is in your jar and what "full" means to you.

Bitz needs no other app, no account and no server. Everything runs on the phone.

## Two versions: GitHub and Play Store

The same app is built two ways. The **GitHub version** (`release/bitz.apk`, the download above) updates itself from GitHub. The **Play Store version** (`release/bitz-play.aab`) gets its updates from Google Play, so it has no self-updater and no internet permission at all; Play's rules don't allow an app from Play to install updates from anywhere else. Only the Play version offers the optional one-time **Support Bitz** purchase (Settings → Support Bitz), which unlocks nothing: every feature is free in both. Steps for publishing on Play: [docs/PLAY_STORE.md](docs/PLAY_STORE.md).

## Updates (GitHub version)

Bitz updates itself from GitHub. It reads `release/latest.json` in this repo (on `main` and on the development branch) and any [GitHub Releases](https://github.com/hustinooo28/claudeskillgraphics/releases) tagged `bitz-v*`, then takes the newest version.

1. About once a day, Bitz asks GitHub whether a newer `bitz-v*` release exists. It sends nothing about you, and you can switch this off in **Settings → Updates**.
2. When there is one, a banner appears on Home. Tap it to download.
3. Bitz checks that the file matches its published SHA-256 and is signed with the same key as your installed copy, then hands it to Android's installer.
4. The first time, Android asks you to allow Bitz to install apps.

Your data stays in place across updates.

**Publishing an update (no CI needed):** build a signed APK (`assembleGithubRelease`), replace `release/bitz.apk`, and bump `version` and `sha256` in `release/latest.json`.

**Publishing an update with CI:**

1. Bump `versionCode` and `versionName` in `app/build.gradle.kts` and commit.
2. Push a tag such as `bitz-v1.0.1`.
3. The [Bitz release workflow](../../.github/workflows/bitz-release.yml) builds, signs and publishes `bitz.apk` with its `.sha256`.
4. It signs with the release key stored in three repository secrets (`BITZ_KEYSTORE_B64`, `BITZ_KEYSTORE_PASSWORD`, `BITZ_KEY_PASSWORD`). Every update must use this same key, so keep an offline backup of the keystore. It is never committed to this public repo.

## What it does

- **The jar:** one glass jar for the money you have. You set what "full" is. Adding funds drops coins in, taking some out sends them flying. Tilt the phone and they slide; tap or shake the jar and they rattle, with haptics.
- **Coins with real physics:** every coin is a 3D disc (face, rim and thickness) that can stand, lean or lie flat. They're rigid bodies with mass, spin, friction and a little bounce, settle into a stable pile, and the simulation sleeps when nothing moves to save battery.
- **Your coins:** the gold ₱ coin, coins earned from streaks, and up to three photo coins made from your own pictures (cropped and compressed on the phone).
- **Streaks (Coins screen):** log something, save to a goal or just check in each day. Streaks of 3, 7, 14, 21, 30, 60 and 100 days unlock new coin designs. Streaks and rewards stay on the Coins screen, away from your money screens.
- **This week:** your goals, loans and bills turned into what to set aside this week, what's free to spend per day, and labels to filter by.
- **The main flow: open → add funds → pay and save.** Right after you add money, "Your money is here." shows a suggested split: payments due soon (ticked to pay now), the rest kept reserved, what's kept for essentials, this week's goal and set-aside amounts (change any of them), and what stays available. "Confirm allocation" records it all; "Not now" leaves the money in the jar. Bitz only records what you did: it never pays anyone.
- **"Did you do these?" on Home:** right under Add funds / Take out, Bitz asks about what's due this week and this week's goal amounts ("Did you pay SPayLater? ₱1,000"). Tap ✓ and it moves the money for you: the goal gets it, or the loan or bill is marked paid, and it comes out of your jar. Tap ✓ again to undo; tap the words to change the amount.
- **Check-up on Home:** below "Did you do these?", Bitzy's check-up shows the one thing that matters most right now (a late payment, running short before payday, spending faster than is safe, records not up to date), with one button that does it. The full summary (money in, spent, saved, budget left) is on the Your money screen.
- **Safe to spend:** one number under your balance: your jar minus payments due before your next income (late ones included), what's left of your essential budgets (food, fare…) for those days, and this week's goal and set-aside amounts. Tap it for the full breakdown. Money you're expecting isn't counted until it's in your jar, estimated paydays are labelled, and if you haven't recorded spending for a couple of days it says the number may be high.
- **Quick capture:** ₱10/20/50/100 buttons, your frequent spends ("Jeep 26", "Kape 45") and "Same as last" fill the form in one tap; categories you use most come first; "Save and add another" lets you catch up on missed entries.
- **Set aside:** for costs that don't come every week (padala, school fees, medicine, birthdays, yearly subscriptions). Pick a date and whether it comes back; Safe to spend holds back what's still missing when the date is before your next income. "Use it" records the spend without taking money from the jar twice.
- **Loans companion:** the Loans tab shows what's left, what you've repaid, the next payment, and your debt-free date if you pay on schedule, with one Record payment button. Each loan has a "Pay extra?" preview; interest savings are only shown when they're certain, because lenders' early-payment rules differ.
- **Evening recap (optional, off by default):** around 8 pm, what you recorded today and what's safe to spend.
- **Your stats:** days recorded, entries, payments and saves this month, and how long adding a spend takes, worked out on your phone and never sent anywhere.
- **Your money (analysis):** this week or month against the same days last time, by category; your habits (busiest day, biggest category, small buys that add up); things that repeat that aren't bills yet (one tap turns them into a bill); and spending that stood out.
- **Budgets:** daily, weekly or monthly limits per category, with optional rollover of what's left. Bitz suggests a limit from your recent spending.
- **Activity:** search notes, categories and amounts across all months; filter money in or taken out. An entry can repeat weekly or monthly; a repeating expense becomes a bill and repeating income becomes part of your pay.
- **Money alerts:** at most one a day, only for things that need you (late, running short, a budget used up), and the same alert isn't repeated within 3 days. You can turn them off in Settings.
- **Step-by-step setup:** adding a loan or a goal asks one question at a time with tap-to-pick answers, then shows a review you can tap to change. A Get started checklist on Home shows what to do next.
- **Smart goals:** when you add a goal, Bitzy works out what's free after your living costs, bills and loan payments, and suggests an easy, steady or fastest pace with a finish date. If a loan costs a lot of interest it suggests the easy pace until the loan is paid, then moves that money to the goal.
- **Repayment plan:** pick a weekly budget for your loans (or let Bitzy pick one that finishes by a date you choose), choose "highest interest first" or "smallest first", and see when each loan is done and every week's payments. Bitzy keeps its suggestion within your income minus living costs, bills and a 5% cushion. If even the installments due don't fit in that, it tells you so.
- **Goals:** each goal has its own mini jar, a weekly amount and a target date.
- **Bitzy:** an assistant that runs entirely on your phone. Ask "is there something I should pay?", "how much did I spend today?", "did I repay something?", "I paid SPayLater", "how much do I owe?", "how much have I saved?", "how much can I spend this week?", "why am I running out of money?", "will my money last until payday?", "how much should I save every month?", "can I afford a new phone?" "plan my loans in 6 months", "my allowance is delayed", "can I send padala this month?", "can I skip saving this week?", "which expenses should I reduce?", "are my small purchases adding up?", "what if I pay ₱500 extra on my loan?", "will I have enough before the 15th?" or "what about next month?" in English or Taglish. It records "pamasahe 20", "nagpaload 50" or "tindahan 35" in one line. It shrugs off small typos ("how much fid i spend").
- **Launch coin flip:** heads — "Treat yourself a bitzy today"; tails — "A bitz for this day".
- **Widgets and reminders:** a jar widget (balance and Safe to spend per day), a goal widget, and a heads-up before dues.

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
  - The tab bar is a floating dark pill whose active tab expands to show its label. The **+** button beside it morphs into the quick-add panel.
- **Motion:**
  - Spring physics throughout, with push/pop page transitions.
  - Button morphs (pill → check), a sliding segmented control and count-up amounts.
  - The app requests the display's highest refresh rate, so it runs at 120 Hz where supported.
- **Feedback:** haptics, plus a coin sound for each money moment: adding funds, paying a due, saving to a goal, reaching a milestone, unlocking a coin. Taps stay very quiet. Sounds and haptics each have a switch in Settings. Sources are in [licenses/SOUNDS.md](licenses/SOUNDS.md).

## Build

Requires JDK 17 and the Android SDK (API 35).

```sh
./gradlew assembleGithubRelease    # GitHub version: app/build/outputs/apk/github/release/app-github-release.apk
./gradlew bundlePlayRelease        # Play Store version: app/build/outputs/bundle/playRelease/app-play-release.aab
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
