# Bitz — Privacy & Security Design

Bitz is a read-only budget manager for users in the Philippines. It tracks wallets, spending, budgets,
loans / pay-later plans, savings goals and online orders. It never sends money, places orders or posts.

> **Update for v1.1.0.** Bitz is now fully manual. Share → Bitz, the message Inbox and parser, the
> query for wallet and shop apps, and the app lock were all removed. Bitz reads no outside account,
> message or notification: every amount is typed in by the user. The sections below that describe
> share-in, captures, the Inbox (A2–A6, D1, D4, C2) and the app lock (L1–L5b) are kept as history and
> as the analysis behind that decision. What still applies: Keystore encryption at rest, no cloud
> backup, no third-party SDKs, the update check as the only network call, and "Erase all data".
> **Update for v1.2.0.** The new summary, check-up, forecast, spending analysis, budgets and
> money alerts are all computed on the phone from the data the user typed in. Nothing is sent to a
> server or an AI service; Bitzy is rules-based code inside the app. Money alerts are local
> notifications scheduled by WorkManager (at most one a day) and can be turned off in Settings.
> No new permissions were added.
> New in v1.1.0:
> - **Photo coins:** up to three pictures, chosen through the system photo picker (no storage
>   permission). They're decoded small, centre-cropped and re-encoded as WebP in app-private storage,
>   so EXIF data such as location isn't kept. Erase deletes them.
> - **Bitzy and the payment plan** run on the device. No data goes to any AI service. A future cloud
>   mode must follow T3 below: opt-in, the user's own key, and totals only.
> - **Home-screen widgets** show the jar balance. With the app lock gone they no longer hide amounts,
>   so users on shared phones shouldn't add the widget. 🔎 Consider a "hide amounts on widgets" switch.

> **Not legal advice.** This is an engineering and compliance-readiness design. Anything marked
> **⚖ Lawyer** needs confirmation from a Philippine data-privacy / fintech lawyer, and anything marked
> **🔎 Verify** is a fact I could not confirm with certainty and you should check at the source.

---

## 0. The most important finding: there is no official API to "link" these accounts

| Platform | Official third-party access to a *consumer's own* account data? | What exists instead |
|---|---|---|
| **GCash** | **No public API for budgeting apps to read a user's transactions, balance, GLoan/GGives or GCredit.** GCash integrations that exist are for *merchants accepting payments*, not for reading a user's account. 🔎 Verify with GCash partnerships if anything has changed. | In-app transaction history. GCash has offered an in-app request to email your transaction history. 🔎 Verify the current menu path and file format. SMS and push notifications. |
| **Shopee** (incl. SPayLater, ShopeePay) | **No buyer-side API.** The *Shopee Open Platform* is for **sellers and their partners** (shop, product and order management for the seller's own shop). It does not expose a buyer's purchases or SPayLater bill. | In-app order list, push notifications, emails and SPayLater billing screens. A data-subject access request to Shopee under the DPA. |
| **TikTok / TikTok Shop** | **No buyer-side purchase API.** *TikTok for Developers* (Login Kit, Display API) covers profile and video data. *TikTok Shop Partner Center* APIs are for **sellers**. Neither gives a buyer's orders or PayLater dues. 🔎 Verify. | Push notifications and emails. TikTok's "Download your data" tool. 🔎 Verify whether Shop orders are included. |
| **GoTyme Bank** | No public consumer data API known. 🔎 Verify. | In-app history or statements, and notifications. |
| **Open Finance (BSP)** | The BSP's **Open Finance Framework (BSP Circular No. 1122, s. 2021)** sets up consent-based data sharing among participants. Whether, when and how a non-bank budgeting app can join as a data recipient, and whether GCash, Shopee or TikTok participate, is **not something I can confirm**. ⚖ Lawyer + 🔎 Verify with the BSP / Open Finance PH. | This is the only route that could become an official GCash/GoTyme link. Track it. |

**Therefore Bitz v1 uses only these safe channels:**

1. **Manual entry** (always available).
2. **Share-in or paste, one message at a time.** The user shares (Android Share → Bitz) or pastes a receipt or reminder. Bitz parses it on the phone and the user confirms every suggestion. There is no login, no credentials, no scraping and no background reading. (Through v1.0.1 this was a notification listener. It was removed in v1.0.2 because Play Protect blocks sideloaded finance apps that hold notification access. See §5.)
3. **(Planned) File import** of statements or CSVs the user downloads themselves.
4. **(Optional, later) E-receipts by email.** Only via OAuth with a read-only, narrowly-scoped mail permission and explicit consent. This means a backend and a Google security review. Treat it as a separate project.

**Never:** ask for a GCash MPIN or OTP, or a Shopee/TikTok password. Never automate a login, scrape web or app screens, use accessibility services to read other apps, or read SMS inboxes wholesale.

---

## 1. Architecture as built (v1.0)

- **Local-only data.** There are no accounts, no server and no cloud. The one network use is the opt-out update check (`update/Updater.kt`): it reads `release/latest.json` from this repo over HTTPS and sends no user data. If a newer version exists, Bitz opens the APK link in the browser, and the user installs it like the first time. Android refuses an update not signed with the same key. Bitz holds no `REQUEST_INSTALL_PACKAGES` permission. The `INTERNET` permission exists only for this, so user data never leaves the phone through Bitz.
- **Storage:** one data file, encrypted with **AES-256-GCM**. The key is generated in and never leaves the **Android Keystore** (hardware-backed on most devices). See `data/Vault.kt`.
- **Message share-in:** `link/Capture.kt` (`ShareIn`) handles text the user shares to `MainActivity` (`ACTION_SEND`, `text/plain`) or pastes. Input is capped at 2,000 characters, screened by `Parser.isSensitive()`, redacted, and stored as an Inbox suggestion. There is no listener service, no SMS permission and no accessibility service.
- **Backup restore** (`Repo.importJson`) checks the file before use: size cap, finite and bounded numbers, string and list limits, nesting depth, and inbox snippets re-screened and re-redacted.
- **No third-party SDKs** for analytics, ads, crash reporting or attribution. Dependencies are AndroidX, Jetpack Compose, kotlinx.serialization and AndroidX Biometric only.

Items in the table below marked **Server** only apply if you later add cloud sync, a web dashboard, email import or Open Finance. They are written so you're ready when that happens.

---

## 2. Feature table

Priority: **M** = Must-have (launch blocker) · **S** = Should-have · **N** = Nice-to-have
Status: ✅ built in v1.0 · 🟡 partial · ⏳ to do · 🖥 only needed with a server

### 2.1 How accounts are connected

| # | Feature | Why | How (Bitz) | Pri | Status |
|---|---|---|---|---|---|
| A1 | Never collect MPIN, OTP or passwords; no scraping and no login on the user's behalf | Credential handling makes you a takeover vector and breaches platform terms | No credential fields exist anywhere. The only network code is the HTTPS update check. The in-app copy states it plainly. | M | ✅ |
| A2 | OTP / credential-message blocker | A user may share or paste an OTP message by mistake | `Parser.isSensitive()` drops anything matching OTP, one-time, verification code, MPIN, PIN, password, login, new device, "do not share" or "huwag ibigay", **before** any parsing or storage | M | ✅ |
| A3 | Allowlist of sources | Limit what's processed to money apps | Package-name hints (gcash, gotyme, shopee, tiktok, maya, lazada). SMS apps only when the text names a linked source. Everything else is ignored in memory. | M | ✅ |
| A4 | User-initiated only | Consent must be specific | Bitz sees a message only when the user shares or pastes it. No background reading of any kind. | M | ✅ |
| A5 | Human-in-the-loop | Parsing can be wrong. Nothing should change money records silently. | Captures land in an **Inbox**. The user taps "Log expense", "Add pay plan" or similar, which opens a pre-filled form they confirm. | M | ✅ |
| A6 | Statement / CSV import | Gives users without notifications a reliable path | A Storage Access Framework file picker, parsed on the device, with a preview before import. Formats must be confirmed per provider. | S | ⏳ |
| A7 | E-receipt import from email | Covers orders from Shopee, Lazada and TikTok | Gmail API OAuth with the narrowest read scope plus a label or query filter. Needs a backend or on-device OAuth, and a Google restricted-scope security assessment. 🔎 Verify Google's current requirements. | N | 🖥 ⏳ |
| A8 | Official links via Open Finance | The only "real" link route for e-wallets and banks | Monitor BSP Open Finance. Apply as a participant if eligible. ⚖ Lawyer | N | ⏳ |
| A9 | No brand logos or "official" look | Users must not think Bitz is GCash, Shopee or TikTok. Also avoids trademark issues. | Neutral monogram tiles. Names are used only to describe compatibility. | M | ✅ |

### 2.2 Least data and retention

| # | Feature | Why | How | Pri | Status |
|---|---|---|---|---|---|
| D1 | Keep only budgeting fields | Data minimisation (DPA proportionality principle) | From a notification Bitz keeps only: source, amount, date, kind and due date, plus a ≤220-character snippet for the user to recognise it | M | ✅ |
| D2 | Mask identifiers | Snippets may contain account, phone or reference numbers | Digit runs of 6 or more become `•••123` before storage (`Parser.redact`). **Improve:** also mask names and card-style groups like `1234 5678 …`. | M | 🟡 |
| D3 | No contacts, addresses, chats or locations | Not needed for budgeting | No permissions are requested for them. Chat apps aren't in the allowlist. | M | ✅ |
| D4 | Automatic deletion | Storage limitation | Captured notifications: **30 days**. Security log: **90 days**. Both are applied on save and on every app start. User-entered records are kept until the user deletes them. | M | ✅ |
| D5 | Retention schedule published | Transparency | This table and the in-app summary | S | ✅ |

**Retention schedule**

| Data | Where | Kept for | Deleted by |
|---|---|---|---|
| Captured notification (inbox) | Phone, encrypted | 30 days, or until confirmed or dismissed | Auto, unlink, erase |
| Transactions, budgets, debts, bills, goals, orders (user-confirmed) | Phone, encrypted | Until the user deletes them | User, erase |
| Consent records (source + timestamp) | Phone, encrypted | While linked | Unlink, erase |
| Security log | Phone, encrypted | 90 days, max 300 events | Auto, erase |
| Exported backup | Wherever the user saves it | User-controlled | User |

### 2.3 User consent and control

| # | Feature | Why | How | Pri | Status |
|---|---|---|---|---|---|
| C1 | Consent per message | Consent must be freely given, specific and informed (DPA §3(b)) | Each share or paste is a deliberate act, and each suggestion needs a tap to confirm. The Wallets card explains what is read and kept. | M | ✅ |
| C2 | Delete per source anytime | Right to erasure | Wallets → Clear removes every Inbox item from that source | M | ✅ |
| C3 | Export (portability) | Right to data portability (DPA §18) | Settings → Export: full JSON. A warning explains the file is unencrypted. | M | ✅ |
| C4 | Real deletion | Right to erasure | "Erase all data" deletes the file, the temp file **and the Keystore key** (crypto-shredding) | M | ✅ |
| C5 | Password-protected export | A plaintext backup is the weakest point | Encrypt the export with a user passphrase (Argon2id/PBKDF2 → AES-GCM) | S | ⏳ |
| C6 | No selling or sharing; analytics opt-in and anonymised | Trust, DPA | No analytics SDK at all. If you add one later: opt-in, aggregate, no amounts or merchant text. | M | ✅ |

### 2.4 Protecting the data

| # | Feature | Why | How | Pri | Status |
|---|---|---|---|---|---|
| P1 | Encryption at rest | Lost or rooted phone, forensic extraction | AES-256-GCM, Keystore key, atomic write via temp file | M | ✅ |
| P2 | No cloud / device-transfer backup of encrypted data | A backup would leak data or be undecryptable | `allowBackup=false`, `dataExtractionRules` exclude everything | M | ✅ |
| P3 | Encryption in transit (TLS 1.2+) | Required once anything talks to a server | `networkSecurityConfig` with `cleartextTrafficPermitted=false`. TLS 1.2+ (prefer 1.3) at the server. Consider certificate pinning with a backup pin. | M | 🖥 |
| P4 | Tokens in Keystore (device) and a KMS / key vault (server) | OAuth tokens are bearer credentials | Device: Keystore-wrapped. Server: cloud KMS / Vault, envelope encryption, no tokens in logs. | M | 🖥 |
| P5 | Per-user isolation | One user must never see another's data | Tenant ID on every row plus database row-level security, authorisation checks in every handler, and automated IDOR tests | M | 🖥 |
| P6 | Encrypted backups (server) | Backups are often the breach | KMS-encrypted snapshots, restricted IAM, tested restores | M | 🖥 |
| P7 | Rooted / tampered device warning | Keystore protection weakens on rooted devices | Play Integrity API (needs network, so it's server-only) or a local heuristic warning | N | ⏳ |

### 2.5 Signing in to the app

| # | Feature | Why | How | Pri | Status |
|---|---|---|---|---|---|
| L1 | Biometric / device-credential lock | Shared or borrowed phones are common | AndroidX `BiometricPrompt`. Strong biometrics or device PIN/pattern on Android 11+, weak biometrics or device credential below. Turning it on or off needs authentication. | M | ✅ |
| L2 | Auto-lock after idle | Unattended unlocked phone | Re-locks after 0/30/60/300 s in the background (user choice, default 60 s) | M | ✅ |
| L3 | Hide balances in the app switcher | Shoulder-surfing via recents | Android 13+: `setRecentsScreenshotEnabled(false)` always. Android 8–12: `FLAG_SECURE` when app lock is on. | M | ✅ |
| L4 | Optional screenshot blocking | Screen-recording malware, accidental shares | `FLAG_SECURE` toggle | S | ✅ |
| L5 | "Hide amounts" quick toggle | Privacy in public | Eye button on the Home hero card | N | ✅ |
| L5b | Home-screen widgets respect app lock | Widgets show money on the home screen, outside the lock | When app lock is on, both widgets hide amounts ("Unlock Bitz to view"). Widgets read the same encrypted store and need no extra permission; tapping one opens the app, which still asks for unlock. | M | ✅ |
| L6 | Two-factor sign-in and new-device detection | Account takeover of the cloud account | Only relevant with accounts: passkeys or TOTP, plus device binding and an alert email on new devices | M | 🖥 |

### 2.6 Monitoring and response

| # | Feature | Why | How | Pri | Status |
|---|---|---|---|---|---|
| R1 | Audit log | Lets the user (and you) see sensitive actions | Local log of unlocks, lock on/off, link and unlink with consent, export, restore. Shown in Settings → Security log. Kept 90 days. | M | ✅ |
| R2 | Suspicious-activity alerts | Detect misuse | Server: unusual logins, mass exports, token use from new IPs. Device: notify the user when lock is turned off or after an export. | S | 🟡 / 🖥 |
| R3 | Incident response plan with 72-hour NPC notice | Required by NPC Circular 16-03 for qualifying breaches | See §5. Have a runbook, a contact tree, templates (NPC and users, in English + Filipino) and a breach register. | M | ⏳ (doc) |
| R4 | Vulnerability disclosure contact | Researchers need a way to reach you | `security@` mailbox plus `SECURITY.md` | S | ⏳ |

### 2.7 Philippine compliance

| # | Item | What to do | Pri | Status |
|---|---|---|---|---|
| G1 | **Data Privacy Act (RA 10173) + IRR**: transparency, legitimate purpose, proportionality | Consent per purpose, minimal fields, published retention | M | ✅ design |
| G2 | **Lawful basis** | Consent for notification capture. Performance of a service for user-entered data. ⚖ Lawyer: whether any of this is *sensitive* personal information. Bank deposit data is confidential under RA 1405 (Bank Secrecy). Whether that makes it SPI under DPA §3(l)(4) is a legal question. | M | ⚖ |
| G3 | **Data subject rights** (be informed, access, object, erasure/blocking, rectification, portability, damages, complaint) | In-app export, edit, erase and unlink cover most of these. Publish how to exercise each one and who to contact. | M | 🟡 |
| G4 | **Data Protection Officer** | Designate a DPO (the IRR requires every PIC to). Even a solo developer should name one and publish the contact. | M | ⏳ |
| G5 | **NPC registration** | NPC Circular 2022-04 sets thresholds (e.g. headcount, number of data subjects, sensitive information, risk). 🔎 Verify against the current circular. ⚖ Lawyer: with *no server and no data reaching you*, you may not be "processing" users' data at all, but confirm this. | M | ⚖ |
| G6 | **Privacy Impact Assessment** | Run a PIA (NPC guidance on PIAs) before launch, and again before any server, email or Open Finance feature | M | ⏳ |
| G7 | **Breach management** (NPC Circular 16-03) | 72-hour notification to the NPC and affected data subjects when the criteria are met. Keep a breach register even for non-notifiable incidents. | M | ⏳ |
| G8 | **BSP rules** | A read-only, offline budgeting app is *likely* not a BSP-supervised entity or an operator of a payment system (RA 11127). ⚖ Lawyer to confirm. Also confirm whether RA 11765 (Financial Consumer Protection) or SEC rules touch "advice" features such as the payoff planner. Open Finance participation has its own requirements. | S | ⚖ |
| G9 | **Platform terms** (GCash, Shopee, TikTok) | Their terms typically forbid scraping, automated access and sharing credentials, and Bitz does none of these. ⚖ Lawyer: confirm that reading the user's *own device notifications* isn't restricted, and that using the brand **names** to describe compatibility is acceptable (no logos). | M | ⚖ |
| G10 | **Google Play** | Prominent in-app disclosure before a sensitive permission (done via the consent dialog). Complete the Data safety form ("no data collected or shared" is accurate for v1; 🔎 confirm Google's definitions). Financial features declaration. 🔎 Verify whether Play now requires any declaration for `NotificationListenerService`. | M | ⏳ |
| G11 | **Age** | Shopee/TikTok/GCash have their own age rules. State that Bitz is for 18+ or get guardian consent. ⚖ Lawyer. | S | ⏳ |

### 2.8 Third parties and the AI features

| # | Feature | Why | How | Pri | Status |
|---|---|---|---|---|---|
| T1 | SDK and vendor vetting | SDKs are the #1 silent leak | Allowlist dependencies and review each one's data collection. v1 has **no** tracking, ads or analytics SDKs. Re-check the merged manifest permissions every release. | M | ✅ |
| T2 | Categorisation on the device | Keep financial data off third-party AI | v1 categorises by user choice plus rules. Any future ML should be an on-device model (e.g. TFLite / ML Kit on-device). | M | ✅ |
| T3 | Cloud AI only with consent and pseudonymisation | Prompts can leak identifiable financial data | If ever used: a separate opt-in, remove names, numbers and merchants not needed, send aggregates ("Food ₱6,200 this month") not raw rows, use a no-training/zero-retention contract, and record the processor in your DPA documents | M (if built) | n/a |

### 2.9 Transparency

| # | Feature | Why | How | Pri | Status |
|---|---|---|---|---|---|
| X1 | Plain-language policy in English and Filipino | DPA transparency, and real understanding | In-app summary in both languages (Settings → How Bitz handles your data). **To do:** a full public privacy policy page in both languages. | M | 🟡 |
| X2 | "What each link gives" with last sync time | Users should see what's connected | Wallets → Linked apps shows linked-since, last update, what's read, and unlink | M | ✅ |

---

## 3. Minimum-viable security checklist (first release)

- [x] No credential fields; no login automation; no scraping; no accessibility-service reading
- [x] OTP / PIN / login notifications dropped before parsing (`Parser.isSensitive`)
- [x] Per-source consent, default off; unlink deletes that source's captured data
- [x] Every capture needs user confirmation before it touches balances
- [x] Data encrypted at rest (AES-256-GCM, Android Keystore key)
- [x] Cloud backup and device transfer disabled; export shows an "unencrypted" warning
- [x] App lock (biometric / device credential), auto-lock, app-switcher hiding, optional `FLAG_SECURE`
- [x] `INTERNET` used only by the GitHub update check (no user data sent; can be switched off); no analytics / ads / crash SDKs
- [x] Updates: HTTPS only, cleartext disabled, SHA-256 check, same-signer check before install
- [x] 30-day auto-deletion of captures; "Erase all data" destroys the key
- [x] Local security log
- [ ] Name a DPO and publish a contact address
- [ ] Run and keep a written PIA
- [ ] Publish the full privacy policy (EN + FIL) and link it in the Play listing
- [ ] Play Console: Data safety form, financial features declaration, prominent disclosure screenshots
- [x] Widgets hide amounts while app lock is on
- [x] Unit tests for the sensitive-message filter and amount/date parser (`ParserTest`)
- [ ] Add real, anonymised notification samples to the parser tests
- [x] Release signing key generated, kept out of git; CI signs from repository secrets
- [ ] Keep an offline backup of the release keystore (losing it means users must reinstall to update)
- [ ] Lawyer review of items marked ⚖

---

## 4. Top 5 risks specific to GCash, Shopee and TikTok

1. **A user shares or pastes the wrong message (an OTP, a chat).**
   Since v1.0.2 Bitz has no notification access, so it only sees what the user hands it.
   *Reduce it:* drop OTP, PIN and login text first; never log message content; keep only extracted fields and a masked snippet; delete after 30 days. Add regression tests with real OTP formats from GCash, banks and Shopee.

2. **Phishing and fake "link your GCash" flows.**
   Users learn to "connect GCash" and become easier to scam by look-alike apps or pages asking for an MPIN or OTP.
   *Reduce it:* Bitz never shows a login or OTP screen, so say it loudly in onboarding ("Bitz will never ask for your MPIN or OTP"); don't use partner logos or colours; publish an official download link only.

3. **Unofficial integration → ToS, trademark and breakage risk.**
   There's no API, so formats can change any day. Terms may restrict automated access, and brand use may draw complaints.
   *Reduce it:* stay with user-device notifications, user-downloaded files and manual entry; neutral monograms instead of logos; make the parser tolerant and fail safe (unparsed notifications simply aren't suggested); get a ToS review (⚖); track BSP Open Finance as the long-term official route.

4. **Lost, stolen or shared phone, and exported backups.**
   *Reduce it:* Keystore encryption, app lock and auto-lock, recents hiding, no cloud backup, crypto-shred on erase. **Next:** passphrase-encrypted exports, and a reminder to delete old export files.

5. **Misread amounts or due dates → missed SPayLater / GLoan payments and late fees.**
   Pay-later add-on rates also hide the true cost.
   *Reduce it:* the user must confirm, and the original snippet is shown next to the extracted amount and date; reminders N days before every due date; show the real yearly rate for add-on loans (`approxApr`); the planner warns that early payoff may not reduce add-on interest; never auto-mark anything as paid.

---

## 5. Incident response (outline)

1. **Detect & contain:** revoke keys and tokens (server), pull or patch the release, preserve logs.
2. **Assess within 24h:** what data, how many people, sensitive or not, could it enable identity fraud, real risk of serious harm.
3. **Notify within 72h of knowledge** when NPC Circular 16-03 criteria are met: the **NPC** and the **affected users** (English + Filipino; what happened, what data, what you're doing, what they should do, DPO contact). If notifications must be delayed or are exempt, document why.
4. **Remediate & review:** root cause, fixes, update the PIA and this document, and record it in the breach register.

> With v1's local-only design, a "breach" most likely means a vulnerable release (e.g. a parser bug storing OTPs) rather than a server leak. Treat a shipped data-handling bug as a potential incident and run the same process.

---

## 6. Assumptions and things to confirm

**Assumptions I made**
- v1 is Android-only, local-only, with no user accounts. iOS can't read other apps' notifications, so an iOS version would rely on manual entry, file import or email.
- You (the publisher) never receive user data, so the user's phone is the only place it's processed.
- Users are 18+.

**Confirm (🔎 facts)**
- That GCash, Shopee, TikTok Shop and GoTyme still have **no** consumer-data APIs for third parties. Ask their partnership teams directly.
- GCash's current in-app transaction-history export (menu path, file format, password).
- Whether TikTok's "Download your data" includes Shop orders; whether Shopee offers any order export.
- The current NPC registration thresholds and consent guidance (NPC Circular 2022-04; any later consent circular).
- Google Play's current policy on `NotificationListenerService`, the Data safety definitions and the financial features declaration.
- BSP Open Finance status and eligibility for non-bank data recipients.

**Ask a lawyer (⚖)**
- Whether e-wallet, bank and BNPL data counts as *sensitive* personal information (DPA §3(l), RA 1405 interplay).
- Whether a local-only app with no data reaching you still needs NPC registration, a DPO and a PIA (good practice says do them anyway).
- Whether GCash, Shopee and TikTok terms allow reading a user's own notifications and naming their products for compatibility.
- Whether the payoff planner or "safe to spend" figures could count as regulated financial advice (BSP, SEC, RA 11765).
- Requirements if you later add a server, email import or Open Finance (cross-border transfer, processor agreements, outsourcing rules).

---

## 5. Play Protect block (v1.0.1) — cause and fix

**What happened.** Installing the sideloaded v1.0.1 APK showed "App blocked to protect your device… This app can request access to sensitive data".

**Cause.** Google Play Protect's *enhanced fraud protection* blocks internet-sideloaded apps that declare high-risk permissions, a check Google has run in the Philippines since 2024. Google names `RECEIVE_SMS`, `READ_SMS`, `BIND_NOTIFICATION_LISTENER_SERVICE` and `BIND_ACCESSIBILITY_SERVICE`. v1.0.1 declared a `NotificationListenerService` (`BIND_NOTIFICATION_LISTENER_SERVICE`) plus `REQUEST_INSTALL_PACKAGES`. 🔎 Verify Google's current list and countries in its Play Protect help pages, since it changes.

**Fix in v1.0.2** (no protection disabled, no feature removed without a replacement):

| Removed | Replaced by |
|---|---|
| Notification listener service | Share → Bitz (`ACTION_SEND` text/plain) and "Paste a message" |
| `REQUEST_INSTALL_PACKAGES` and FileProvider | The update opens the APK link in the browser |
| `FOREGROUND_SERVICE` (from WorkManager, unused) | Removed with `tools:node="remove"` |
| Launcher query (could list every installed app) | `<queries>` with six named packages |
| Release build falling back to the debug key | No fallback. Unsigned without `keystore.properties` |

**If the warning persists.** A first-time sideloaded app from an unknown developer can still get a softer "unrecognised app" prompt with **Install anyway**. That is a reputation check, not a block. Do not disable Play Protect. The legitimate routes are:
- Distribute through Google Play (internal testing track), which gives the app a verified developer identity.
- If a correctly built version is flagged, submit an appeal through Google's Play Protect appeals form for developers. 🔎 Find the current form in the Play Protect help centre and Play Console Help.
- Google is rolling out Android developer verification for sideloaded apps. 🔎 Check whether and when it applies to your region and register the signing key if needed.



## Added in 1.4.0

- **Your stats** (Settings) and capture timing are worked out from your records on the phone and stored inside the same encrypted file. They are never sent anywhere.
- **Evening recap** is off by default. When on, it's a local notification built on the phone; nothing leaves the device.
- **Bitz records, it doesn't pay.** Recording a payment or an allocation changes only your own records. Bitz never moves real money.

## Play Store version (1.5.0)

- The Play version has **no internet permission**. It never checks GitHub; Google Play installs updates.
- The optional **Support Bitz** purchase goes through Google Play Billing. Bitz never sees card, GCash or other payment details; Google Play only tells the app whether the purchase was made, and Bitz stores a single "supporter" flag in its encrypted file. Nothing in the app is locked behind it.
