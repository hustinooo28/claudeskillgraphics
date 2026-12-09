# Putting Bitz on Google Play

> **On hold (since 1.6.0).** Publishing on Play needs a paid Google Play developer account, so Bitz ships only as the GitHub APK for now. The `play` flavor, the Billing "Support Bitz" code and this checklist stay in the repo so it can be picked up again; no Play bundle is built or released.

Bitz has two versions built from the same code:

| | GitHub version (`bitz.apk`) | Play version (`bitz-play.aab`) |
|---|---|---|
| Where people get it | `release/bitz.apk` on GitHub | Google Play Store |
| Updates | Bitz checks GitHub and offers the new APK | Google Play updates it |
| Internet permission | Yes, only for the update check | **No**: the Play version never goes online |
| "Support Bitz" purchase | Not offered (purchases only work in apps installed from Play) | Optional one-time purchase |
| Features | All | All (nothing is locked) |

Build commands (from `projects/bitz`, with `keystore.properties` in place):

```bash
./gradlew assembleGithubRelease
```

```bash
./gradlew bundlePlayRelease
```

Outputs: `app/build/outputs/apk/github/release/app-github-release.apk` and `app/build/outputs/bundle/playRelease/app-play-release.aab`. (While on hold, no bundle is kept in `release/`; build it with `./gradlew bundlePlayRelease`.)

## Why the Play version has no self-updater

Google Play's Device and Network Abuse policy says an app distributed on Play may not update itself by any method other than Play's own update mechanism, and may not download executable code (such as an APK) from anywhere else. The GitHub updater does exactly that (it downloads the new APK from GitHub), so it's left out of the Play version entirely: not just switched off, the code isn't in the bundle. Play users get updates through the Play Store instead, automatically.

## Checklist

### 1. Developer account
- Create a Google Play developer account at play.google.com/console (one-time US$25 fee, identity verification).
- **New personal accounts must run a closed test before going public**: at the time of writing, at least 12 testers opted in for 14 days in a row. Check the exact numbers in Play Console, as Google has changed them before.

### 2. Signing (decide once, it can't be undone)
Play re-signs apps with an "app signing key". You upload with your own "upload key".
- **Recommended: give Play your existing Bitz key as the app signing key** (Play Console offers "Use a key from a Java keystore" when you create the app). Then the GitHub and Play versions have the same signature, and someone can move from one to the other without uninstalling.
- If you let Google generate a new key instead, GitHub installs and Play installs can't update each other: people switching would have to export a backup, uninstall, install from Play and restore.
- Never commit the keystore or `keystore.properties` (the repo is public). They're already git-ignored.

### 3. Create the app and upload
- Create app → name "Bitz", default language English, App, Free.
- Testing → Closed testing → create a track, upload the bundle from `./gradlew bundlePlayRelease`, add your testers' Gmail addresses, and share the opt-in link with them.
- Each new upload needs a higher `versionCode` (in `app/build.gradle.kts`).

### 4. Forms Play asks for (suggested answers; you're responsible for them being true)
- **Privacy policy URL:** a public page with `docs/PRIVACY_SECURITY.md`, for example the GitHub link to that file.
- **Ads:** No, the app doesn't contain ads.
- **App access:** All functionality is available without special access (no login).
- **Content rating:** fill in the questionnaire honestly (no violence, no gambling, no user-generated content shared with others).
- **Target audience:** don't include ages under 13, so the app stays out of the Families programme. Many finance apps choose 18+.
- **Data safety:**
  - Data collected: none. Data shared: none. Everything stays on the phone, encrypted. Play counts data as "collected" only when it leaves the device.
  - Bitz doesn't receive payment details for the Support purchase; Google Play handles payment and only tells Bitz "purchased" or "not".
  - Users can erase all their data in Settings → Erase all data.
- **Financial features declaration:** Bitz is a budgeting and money-tracking app. It doesn't lend money, doesn't arrange loans, doesn't move or hold money, and doesn't connect to bank or e-wallet accounts. Pick the budgeting / money-management option and none of the lending or payment options.
- **Government apps, news, health:** not applicable.

### 5. The "Support Bitz" product
- Set up a payments profile (Play Console → Settings → Payments profile) so you can sell anything. Google pays you to the bank account in that profile; check there which Philippine banks or e-wallets can receive payouts.
- Monetize → Products → One-time products → create:
  - Product ID: `support_bitz` (must match `Support.PRODUCT_ID` in the code)
  - Name: Support Bitz
  - Description: A one-time thank-you that helps keep Bitz free, with no ads and no tracking. Nothing is locked.
  - Price: for example ₱49. Play shows buyers the price in their own currency.
- Buyers pay through Google Play, with whatever methods Play offers in their country (in the Philippines that can include GCash). Payment never goes directly to your own GCash: Play's rules require Play Billing for purchases inside apps from Play, and Google keeps a service fee (15% for most small developers; check Play Console for your rate).
- **To test without being charged:** Play Console → Settings → License testing → add your testers' Gmail addresses. Their purchases are test purchases.
- In the app it's in Settings → Support Bitz. It shows Play's price, says nothing is locked, and turns into a thank-you once bought (restored automatically after reinstalling).

### 6. Store listing
- Short description (80 characters), for example: "Budget, pay and save with one honest number: what's safe to spend."
- Full description: the "What it does" section of the README is a good start.
- App icon 512×512: `icon-512.png`. A feature graphic 1024×500 still needs making.
- Phone screenshots: the `screenshots/` folder (for example 01-home, 27-safe-to-spend, 23-home-check-offs, 30-payday-split, 29-goals-set-aside, 31-bitzy-everyday-questions).

### 7. Go to production
After the closed test has run long enough, apply for production access in Play Console, answer its questions about the test, then roll out.

## Things to check yourself
- The current closed-testing requirement and Billing Library version requirement (Play Console shows warnings if the library is too old; Bitz uses 8.3.0).
- Your service-fee rate and payout options for the Philippines.
- That your Data safety and Financial features answers match the app you upload.
