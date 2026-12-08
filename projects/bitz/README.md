# Bitz

**Pay, save and manage your fundz — bit by bit.**

Bitz is a private, on-device budget planner for Android. It tracks your wallets, plans how to pay off loans and pay-later dues, keeps you saving toward goals, and picks up updates from GCash, GoTyme, Shopee and TikTok without ever asking for your passwords.

<p>
<img src="screenshots/01-home.png" width="200">
<img src="screenshots/01b-quick-add.png" width="200">
<img src="screenshots/03-pay-plans.png" width="200">
<img src="screenshots/06-goals.png" width="200">
</p>
<p>
<img src="screenshots/05-payoff-plan.png" width="200">
<img src="screenshots/07-wallets.png" width="200">
<img src="screenshots/02-home-dark.png" width="200">
<img src="screenshots/09-settings.png" width="200">
</p>
<p>
<img src="screenshots/11-widget-safe-to-spend.png" width="300">
<img src="screenshots/13-widget-goal.png" width="150">
<img src="screenshots/14-widget-goal-wide.png" width="300">
</p>

## Install

**[Download Bitz (bitz.apk)](https://github.com/hustinooo28/claudeskillgraphics/raw/claude/inspiring-lovelace-ryimcq/projects/bitz/release/bitz.apk)**. It runs on Android 8.0 or newer.

SHA-256: `e0ff8aeba70f99051de20cb1b4ddd13bd7f9abf77d9116d1f3c8176cc0329b34` · signing certificate SHA-256: `d3c1753ad9b4bb0e61b2c0bff7ed7bf64f1bfed4104cf003c2ca0ef730631d5e`

1. Open the link on your phone and download `bitz.apk`.
2. Open the file. If Android asks, allow your browser or Files app to "install unknown apps".
3. On first launch, pick the wallets you use and enter today's balances.

Bitz needs no other app, no account and no server. Everything runs on the phone.

## Updates

Bitz updates itself from GitHub. It reads `release/latest.json` in this repo (on `main` and on the development branch) and any [GitHub Releases](https://github.com/hustinooo28/claudeskillgraphics/releases) tagged `bitz-v*`, then takes the newest version.

1. About once a day, Bitz asks GitHub whether a newer `bitz-v*` release exists. It sends nothing about you, and you can switch this off in **Settings → Updates**.
2. When there is one, a banner appears on Home. Tap it to download.
3. Bitz checks that the file matches its published SHA-256 and is signed with the same key as your installed copy, then hands it to Android's installer.
4. The first time, Android asks you to allow Bitz to install apps.

Your data stays in place across updates.

**Publishing an update (no CI needed):** build a signed APK, replace `release/bitz.apk`, and bump `version` and `sha256` in `release/latest.json`.

**Publishing an update with CI:**

1. Bump `versionCode` and `versionName` in `app/build.gradle.kts` and commit.
2. Push a tag such as `bitz-v1.0.1`.
3. The [Bitz release workflow](../../.github/workflows/bitz-release.yml) builds, signs and publishes `bitz.apk` with its `.sha256`.
4. It signs with the release key stored in three repository secrets (`BITZ_KEYSTORE_B64`, `BITZ_KEYSTORE_PASSWORD`, `BITZ_KEY_PASSWORD`). Every update must use this same key, so keep an offline backup of the keystore. It is never committed to this public repo.

## What it does

- **Home:** one "safe to spend" number (cash on hand minus dues and goal savings until month end), on hand / you owe / saved, the next three dues and your latest entries.
- **Pay plans:**
  - Loans, pay-later (SPayLater, GGives, TikTok PayLater…) and bills.
  - Payment schedules for flat-monthly and amortized interest, plus fees, with the real yearly rate.
  - An **avalanche/snowball payoff plan** with a debt-free date.
- **Goals:**
  - Savings goals with milestones (25/50/75/100%), an on-track/behind pace check, a weekly saving streak and a daily nudge.
  - Ready challenges: emergency fund, 52-week, ₱100 a day, travel, new phone.
- **Wallets:** cash, e-wallets, banks and credit lines; transfers between them; Shopee/TikTok orders and COD money to set aside.
- **Widgets:** "Safe to spend" (with the next dues and a quick **+ Add**) and "Savings goal". Both hide amounts when app lock is on.
- **Reminders:** a daily heads-up before bills, installments and COD deliveries.

## "Linking" GCash, GoTyme, Shopee and TikTok — what's really possible

None of these four offers an official API that a personal app can use to read your balance, orders or pay-later dues. Bitz will never ask for your MPIN, OTP or passwords, never logs in for you, and never scrapes screens.

What Bitz does instead:

- **Share a message to Bitz.** Long-press a GCash, GoTyme, Shopee, TikTok or bank receipt or reminder, then tap Share → Bitz. Or copy it and tap **Paste a message** in Wallets or the Inbox.
- Bitz reads the amount and due date **on your phone**. Messages about OTPs, PINs, logins or new devices are **dropped before anything is parsed**.
- The result lands in an **Inbox** for you to confirm. Nothing changes your balances until you tap it.
- Bitz has **no notification access, no SMS access and no accessibility service**. It only sees a message when you hand it over.

The full reasoning, and what to verify with each company and with BSP's Open Finance framework, is in [docs/PRIVACY_SECURITY.md](docs/PRIVACY_SECURITY.md).

## Permissions

| Permission | Why |
|---|---|
| `INTERNET` | Only to read `release/latest.json` from GitHub over HTTPS for the update check. Sends nothing about you. |
| `POST_NOTIFICATIONS` | Due-date reminders. Android asks you first. |
| `USE_BIOMETRIC` / `USE_FINGERPRINT` | Optional app lock. Added by AndroidX Biometric. |
| `RECEIVE_BOOT_COMPLETED`, `WAKE_LOCK`, `ACCESS_NETWORK_STATE` | Added by WorkManager so reminders survive a restart. All are "normal" permissions with no prompt. |

Removed in 1.0.2: the notification listener (`BIND_NOTIFICATION_LISTENER_SERVICE`), `REQUEST_INSTALL_PACKAGES`, `FOREGROUND_SERVICE`, the FileProvider, and the query that could list every installed app (now limited to six wallet and shop apps).

## Privacy and security

- **Your data never leaves the phone** except through an export you make yourself. The only network code is the update check (`update/Updater.kt`), which talks to GitHub over HTTPS and sends nothing about you.
- Data is encrypted at rest with AES-256-GCM, using a key in the Android Keystore. Cloud backup and device transfer are disabled.
- Optional app lock (fingerprint, face or screen lock) with auto-lock. Balances are hidden in the app switcher, and screenshot blocking is optional.
- Captures auto-delete after 30 days. A local security log records unlocks, exports, restores and erasures. "Erase all data" also destroys the key.
- No ads, analytics or trackers.

See [docs/PRIVACY_SECURITY.md](docs/PRIVACY_SECURITY.md) for the feature table with priorities, the MVP checklist, the top 5 risks, and the Philippine compliance notes (RA 10173, NPC circulars).

## Design

- **Color:** orange and white. The brand gradient (#F16001 → #E85002 → #C10801) is always paired with white. Greys are only for secondary text.
- **Type:** [Inter](https://rsms.me/inter/), the open-source counterpart to Apple's San Francisco.
  - Inter Display is used for large titles and amounts, with tabular figures so numbers don't jiggle while they count.
  - SF itself is licensed for Apple platforms only, so it can't ship in an Android app.
- **Layout:** calm and flat, with no 3D and no glass.
  - Each screen has one big title, one gradient hero with at most two pill actions, and short lists with neutral badges.
  - The tab bar is a floating dark pill whose active tab expands to show its label. The **+** button beside it morphs into the quick-add panel.
- **Motion:**
  - Spring physics throughout, with push/pop page transitions.
  - Button morphs (pill → check), a sliding segmented control and count-up amounts.
  - The app requests the display's highest refresh rate, so it runs at 120 Hz where supported.
- **Feedback:** haptics, plus a coin sound for each money moment: paying a due, logging income, saving to a goal, reaching a milestone, hiding amounts. Taps stay very quiet. Sounds and haptics each have a switch in Settings. Sources are in [licenses/SOUNDS.md](licenses/SOUNDS.md).

## Build

Requires JDK 17 and the Android SDK (API 35).

```sh
./gradlew assembleRelease          # app/build/outputs/apk/release/app-release.apk
./gradlew testDebugUnitTest        # parser tests + screenshots (Robolectric/Roborazzi) into screenshots/
```

To sign with your own key, create a git-ignored `keystore.properties` next to `settings.gradle.kts`:

```properties
storeFile=/path/to/bitz.jks
storePassword=…
keyAlias=bitz
keyPassword=…
```

Never commit the keystore. This repo is public.

Stack: Kotlin, Jetpack Compose (Material 3), Glance widgets, WorkManager, AndroidX Biometric, kotlinx.serialization. Font license: [licenses/Inter-OFL.txt](licenses/Inter-OFL.txt).
