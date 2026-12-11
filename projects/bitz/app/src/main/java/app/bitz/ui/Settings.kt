package app.bitz.ui

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import app.bitz.LocalUi
import app.bitz.R
import app.bitz.Route
import app.bitz.data.*

@Composable
fun SettingsScreen(data: AppData) {
    val ui = LocalUi.current
    val ctx = LocalContext.current
    val feel = rememberFeel()
    val s = data.settings
    val cur = s.currency
    var exportWarn by remember { mutableStateOf(false) }
    var showLog by remember { mutableStateOf(false) }
    var showPrivacy by remember { mutableStateOf(false) }
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) runCatching {
            ctx.contentResolver.openOutputStream(uri)?.use { it.write(Repo.exportJson().toByteArray()) }
            Repo.log("Exported backup"); feel.success(); ui.toast("Backup saved")
        }.onFailure { feel.error(); ui.toast("Couldn't save backup") }
    }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val text = runCatching { ctx.contentResolver.openInputStream(uri)?.use { it.readBytes().decodeToString() } }.getOrNull()
            if (text != null && Repo.importJson(text)) { JarSims.clear(); feel.success(); Toast.makeText(ctx, "Backup restored", Toast.LENGTH_SHORT).show() }
            else { feel.error(); ui.toast("That file isn't a Bitz backup") }
        }
    }
    if (exportWarn) AlertDialog(
        onDismissRequest = { exportWarn = false }, shape = RoundedCornerShape(28.dp),
        title = { Text("Export an unencrypted copy?") },
        text = { Text("The backup file is readable by anyone who gets it. Save it somewhere private (not a shared folder or chat), and delete old copies.") },
        confirmButton = { TextButton(onClick = { exportWarn = false; exporter.launch("bitz-backup-${today().date()}.json") }) { Text("Export") } },
        dismissButton = { TextButton(onClick = { exportWarn = false }) { Text("Cancel") } },
    )
    if (showLog) AlertDialog(
        onDismissRequest = { showLog = false }, shape = RoundedCornerShape(28.dp),
        title = { Text("Activity log") },
        text = {
            Column(Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState())) {
                if (data.audit.isEmpty()) Text("Nothing yet.", color = extra.muted)
                data.audit.forEach { a ->
                    Text(a.event, style = MaterialTheme.typography.titleSmall)
                    Text(java.text.DateFormat.getDateTimeInstance().format(java.util.Date(a.at)), style = MaterialTheme.typography.bodySmall, color = extra.muted)
                    Spacer(Modifier.height(8.dp))
                }
            }
        },
        confirmButton = { TextButton(onClick = { showLog = false }) { Text("Close") } },
    )
    if (showPrivacy) PrivacySummary { showPrivacy = false }

    Page {
        item { ScreenTitle("Settings", onBack = ui.back) }
        item {
            SectionHeader("You")
            ListCard {
                val p = data.profile
                ListRow(
                    p?.name?.ifBlank { null } ?: p?.kind?.label ?: "Set up your profile",
                    p?.let { "${it.kind.label} · about ${money(it.weeklyIncome(), cur, false)} a week" } ?: "So Bitz can plan your week",
                    leading = { IconBadge(Icons.Outlined.Person) },
                ) { ui.sheet(Sheet.EditProfile) }
                Hairline(56.dp)
                ListRow(data.jar.name, "Full at ${money(data.jar.full, cur, false)} · ${data.jar.lid.label} lid",
                    leading = { IconBadge(Icons.Outlined.Savings) }) { ui.sheet(Sheet.EditJar) }
                Hairline(56.dp)
                val photos = s.coinSlots.count { it.file != null }
                ListRow("Coins", if (photos == 0) "Gold coins · add up to 3 photo coins" else "$photos photo coin${if (photos > 1) "s" else ""}",
                    leading = { IconBadge(Icons.Outlined.MonetizationOn) }) { ui.go(Route.Coins) }
            }
        }
        item {
            SectionHeader("Look & feel")
            Segmented(listOf(0, 1, 2), s.theme, { listOf("System", "Light", "Dark")[it] }) { v -> Repo.settings { it.copy(theme = v) } }
            FieldLabel("Currency symbol")
            ChoiceRow(listOf("₱", "PHP ", "$", "€", "¥"), s.currency, { it.trim() }) { v -> Repo.settings { it.copy(currency = v) } }
            Spacer(Modifier.height(16.dp))
            BCard {
                ToggleRow("Sound effects", "Soft taps, pops and a coin clink when money moves.", s.sounds) { v -> Repo.settings { it.copy(sounds = v) } }
                Hairline()
                ToggleRow("Haptics", "Gentle vibration on taps and toggles.", s.haptics) { v -> Repo.settings { it.copy(haptics = v) } }
                Hairline()
                ToggleRow("Jar clinks", "Coins tap and clink as they hit the glass.", s.jarFeedback) { v -> Repo.settings { it.copy(jarFeedback = v) } }
            }
        }
        item {
            SectionHeader("Reminders")
            NotificationsOffBanner()
            BCard {
                ToggleRow("Morning reminder", "Around 8 am: what today's streak goal is, plus a money tip. One a day.", s.morningOn) { v -> Repo.settings { it.copy(morningOn = v) } }
                ToggleRow("Money alerts", "Bitzy warns you before you overspend a budget or run short before payday.", s.alertsOn) { v -> Repo.settings { it.copy(alertsOn = v) } }
                ToggleRow("Payment reminders", "A heads-up before loans and bills are due.", s.remindersOn) { v -> Repo.settings { it.copy(remindersOn = v) } }
                ToggleRow("Evening recap", "Around 8 pm: what you recorded today and what you can still spend. Off by default.", s.recapOn) { v -> Repo.settings { it.copy(recapOn = v) } }
                ListRow("Daily streak goal", streakGoalShort(data).replace(" today", " each day") + if (data.settings.streakRule == StreakRule.AUTO) " · set by Bitz" else "") { ui.sheet(Sheet.StreakGoal) }
                ToggleRow("Streak nudge", "Around 7:30 pm on a streak day, only if today's goal isn't done yet.", s.streakNudgeOn) { v -> Repo.settings { it.copy(streakNudgeOn = v) } }
                ToggleRow("Savings nudge", "The morning a goal's weekly amount is due: how much, and what it leaves in your jar.", s.savingsNudgeOn) { v -> Repo.settings { it.copy(savingsNudgeOn = v) } }
                ToggleRow("Payday nudge", "The morning your weekly or monthly income is due, one tap adds it to your jar.", s.paydayOn) { v -> Repo.settings { it.copy(paydayOn = v) } }
                Text("Nothing is sent between 9 pm and 8 am, and each kind at most once a day.",
                    style = MaterialTheme.typography.bodySmall, color = extra.muted, modifier = Modifier.padding(vertical = 8.dp))
                if (s.remindersOn) {
                    FieldLabel("Remind me before it's due")
                    ChoiceRow(listOf(1, 2, 3, 5, 7), s.remindDaysBefore, { if (it == 7) "1 week" else "$it day${if (it > 1) "s" else ""}" }) { v ->
                        Repo.settings { it.copy(remindDaysBefore = v) }
                    }
                    Spacer(Modifier.height(8.dp))
                }
            }
        }
        item {
            // Stays on this phone: how recording and planning are going, from the user's own records.
            val mt = remember(data) { data.metrics() }
            SectionHeader("Your stats")
            ListCard {
                ListRow("Days recorded", "Out of the last 30", "${mt.daysRecorded}")
                Hairline()
                ListRow("Entries this month", "Spending and income", "${mt.entriesThisMonth}")
                Hairline()
                ListRow("Paid and saved this month", "Payments recorded · goal deposits", "${mt.paymentsThisMonth} · ${mt.savesThisMonth}")
                if (mt.captureSecs != null) {
                    Hairline()
                    ListRow("Time to add a spend", "Typical, from opening to saving", "${mt.captureSecs}s")
                }
            }
            Text("Worked out on this phone. Never sent anywhere.", style = MaterialTheme.typography.bodySmall, color = extra.muted,
                modifier = Modifier.padding(top = 8.dp))
        }
        item {
            SectionHeader("Bitzy's AI")
            AiSettings(data)
        }
        item {
            SectionHeader("Privacy")
            BCard {
                ToggleRow("Block screenshots", "Stops screenshots and screen recording of Bitz.", s.blockScreenshots) { v ->
                    Repo.settings { it.copy(blockScreenshots = v) }
                }
                Hairline()
                ListRow("Activity log", "${data.audit.size} events · exports, restores, erase", leading = { IconBadge(Icons.Outlined.History) }) { showLog = true }
                Hairline()
                ListRow("How Bitz handles your data", "English & Filipino", leading = { IconBadge(Icons.Outlined.Policy) }) { showPrivacy = true }
                Hairline()
                ListRow("Show the tour again", "A quick look at what Bitz does", leading = { IconBadge(Icons.Outlined.Info) }) {
                    Repo.settings { it.copy(tutorialSeen = false) }
                }
            }
            Text("No account and no sign-in. Your data is encrypted on this phone and never sent anywhere. " +
                (if (app.bitz.BuildConfig.SELF_UPDATE) "Bitz only goes online to check GitHub for updates" else "Bitz doesn't go online") +
                    ", and to download Bitzy's AI if you ask for it.",
                style = MaterialTheme.typography.bodySmall, color = extra.muted, modifier = Modifier.padding(top = 8.dp))
        }
        item {
            SectionHeader("Backup")
            Text("Phone backups are off for Bitz because your data is encrypted with a key that never leaves this phone. Export a copy before changing phones.",
                style = MaterialTheme.typography.bodySmall, color = extra.muted)
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                InkButton("Export", Modifier.weight(1f)) { exportWarn = true }
                GhostButton("Restore", Modifier.weight(1f)) { importer.launch(arrayOf("application/json", "text/plain", "*/*")) }
            }
        }
        if (app.bitz.BuildConfig.SUPPORT_PURCHASE) item {
            SectionHeader("Support Bitz")
            SupportCard(s.supporter)
        }
        // The Play version gets its updates from Google Play.
        if (app.bitz.BuildConfig.SELF_UPDATE) item {
            SectionHeader("Updates")
            UpdateSettings(s.autoUpdate) { v -> Repo.settings { it.copy(autoUpdate = v) } }
        }
        item {
            SectionHeader("About")
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(painterResource(R.drawable.bitz_logo), null, Modifier.size(48.dp))
                Spacer(Modifier.width(12.dp))
                Column {
                    Text("Bitz ${app.bitz.BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.titleMedium)
                    Text("Fill your jar, bit by bit.", style = MaterialTheme.typography.bodySmall, color = extra.muted)
                }
            }
            Spacer(Modifier.height(16.dp))
            var confirm by remember { mutableStateOf(false) }
            Text(
                if (confirm) "Tap again to erase everything" else "Erase all data",
                style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.error,
                modifier = Modifier.pressable(feedback = { if (confirm) it.error() else it.tap() }) {
                    if (confirm) { Repo.eraseAll(); JarSims.clear() } else confirm = true
                }.padding(8.dp),
            )
            Text("Deletes all data, photo coins and the encryption key from this phone. It can't be undone.", style = MaterialTheme.typography.bodySmall, color = extra.muted)
        }
        // Last: who made Bitz, and a way to say thanks.
        item {
            SectionHeader("Made by")
            CreatorCard { ui.sheet(Sheet.Support) }
        }
    }
}

/** The person behind Bitz: photo, name, school and a few words, with a way to support the work. */
@Composable
internal fun CreatorCard(onSupport: () -> Unit) {
    BCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Image(painterResource(R.drawable.creator_photo), "Justine Renz Capapas", Modifier.size(64.dp).clip(CircleShape),
                contentScale = androidx.compose.ui.layout.ContentScale.Crop)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text("Justine Renz Capapas", style = MaterialTheme.typography.titleMedium)
                Text("4th year BSIT student · DSSC-SCEC", style = MaterialTheme.typography.bodySmall, color = extra.muted)
            }
        }
        Text("Hi! I'm Justine. I built Bitz to make tracking allowance, loans and savings simple, private and a little fun: " +
            "no sign-up, no ads, and everything stays on your phone. Thanks for using it!",
            style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 14.dp))
        // The QR is only in the GitHub version; the Play version has its own way to support.
        if (app.bitz.BuildConfig.SELF_UPDATE) {
            Spacer(Modifier.height(14.dp))
            PrimaryButton("Support the creator", Modifier.fillMaxWidth()) { onSupport() }
        }
    }
}

@Composable
fun ToggleRow(title: String, sub: String, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    val feel = rememberFeel()
    Row(Modifier.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(sub, style = MaterialTheme.typography.bodySmall, color = extra.muted)
        }
        Switch(checked, { feel.select(); onChange(it) }, enabled = enabled,
            colors = SwitchDefaults.colors(checkedTrackColor = MaterialTheme.colorScheme.primary, checkedThumbColor = Color.White))
    }
}

@Composable
fun PrivacySummary(onClose: () -> Unit) {
    var fil by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onClose, shape = RoundedCornerShape(28.dp),
        title = { Text(if (fil) "Paano ginagamit ng Bitz ang data mo" else "How Bitz handles your data") },
        text = {
            Column(Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState())) {
                Segmented(listOf(false, true), fil, { if (it) "Filipino" else "English" }) { fil = it }
                Spacer(Modifier.height(12.dp))
                val lines = if (!fil) listOf(
                    "Everything stays on your phone. No account, no sign-in, no ads, no analytics.",
                    "Bitz only goes online to check GitHub for app updates, and sends nothing about you.",
                    "Your data is encrypted with a key kept in your phone's secure hardware.",
                    "Bitzy, the assistant, runs on your phone. What you type to it never leaves the phone.",
                    "Bitzy's AI is optional. If you turn it on, Bitz downloads an open model (Gemma 4 E2B) once from Hugging Face. After that it runs on your phone; your questions and records are never sent anywhere.",
                    "You enter your money yourself. Bitz never asks for a GCash MPIN, OTP or any password, and never reads your messages.",
                    "Photo coins are shrunk and kept in Bitz's private storage. They're not in exported backups.",
                    "\"Erase all data\" deletes everything, including photo coins and the key.",
                ) else listOf(
                    "Nasa phone mo lang ang lahat. Walang account, walang sign-in, walang ads o analytics.",
                    "Nag-o-online lang ang Bitz para tingnan sa GitHub kung may update, at walang ipinapadalang impormasyon tungkol sa iyo.",
                    "Naka-encrypt ang data mo gamit ang key na nasa secure hardware ng phone mo.",
                    "Tumatakbo sa phone mo si Bitzy, ang assistant. Hindi lumalabas ng phone ang tina-type mo sa kanya.",
                    "Optional ang AI ni Bitzy. Kapag binuksan mo ito, isang beses ida-download ng Bitz ang open model (Gemma 4 E2B) mula sa Hugging Face. Pagkatapos, sa phone mo na ito tumatakbo; hindi ipinapadala kahit saan ang mga tanong at record mo.",
                    "Ikaw ang naglalagay ng pera mo. Hindi kailanman hihingin ng Bitz ang GCash MPIN, OTP o kahit anong password, at hindi nito binabasa ang mga mensahe mo.",
                    "Pinaliliit ang photo coins at nasa private storage ng Bitz. Hindi kasama ang mga ito sa backup.",
                    "Ang \"Erase all data\" ay binubura ang lahat, pati photo coins at ang key.",
                )
                lines.forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(bottom = 8.dp)) }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text(if (fil) "Sige" else "Got it") } },
    )
}

/**
 * The optional one-time purchase. It says plainly that nothing is locked, shows Play's own price,
 * and turns into a thank-you once bought (restored automatically on a new phone).
 */
@Composable
private fun SupportCard(supporter: Boolean) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val state by app.bitz.support.Support.state.collectAsState()
    LaunchedEffect(Unit) { app.bitz.support.Support.connect(ctx) }
    BCard {
        if (supporter || state == app.bitz.support.SupportState.Thanks) {
            Text("Thank you for supporting Bitz ♥", style = MaterialTheme.typography.titleSmall)
            Text("It helps keep Bitz free, with no ads and no tracking, for everyone.",
                style = MaterialTheme.typography.bodySmall, color = extra.muted, modifier = Modifier.padding(top = 4.dp))
            return@BCard
        }
        Text("Bitz is free, with no ads and no tracking.", style = MaterialTheme.typography.titleSmall)
        Text("If it helps you, you can support it with a one-time purchase. Nothing is locked: every feature stays free either way.",
            style = MaterialTheme.typography.bodySmall, color = extra.muted, modifier = Modifier.padding(top = 4.dp, bottom = 12.dp))
        when (val st = state) {
            is app.bitz.support.SupportState.Ready -> PrimaryButton("Support Bitz · ${st.price}", Modifier.fillMaxWidth()) {
                ctx.findActivity()?.let { app.bitz.support.Support.buy(it) }
            }
            app.bitz.support.SupportState.Loading -> Text("Checking Google Play…", style = MaterialTheme.typography.bodySmall, color = extra.muted)
            app.bitz.support.SupportState.Pending -> Text("Waiting for your payment to go through. Thank you!", style = MaterialTheme.typography.bodySmall, color = extra.muted)
            is app.bitz.support.SupportState.Failed -> Text(st.message, style = MaterialTheme.typography.bodySmall, color = extra.negative)
            else -> Text("Not available right now. It needs the Google Play Store on this phone.", style = MaterialTheme.typography.bodySmall, color = extra.muted)
        }
    }
}

private tailrec fun android.content.Context.findActivity(): android.app.Activity? = when (this) {
    is android.app.Activity -> this
    is android.content.ContextWrapper -> baseContext.findActivity()
    else -> null
}

/**
 * Shown when Android isn't letting Bitz notify (permission not given, or turned off for the app):
 * the toggles below would do nothing, so say so and offer the one place to fix it.
 */
@Composable
private fun NotificationsOffBanner() {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    var on by remember { mutableStateOf(true) }
    fun check() { on = app.bitz.reminders.Reminders.allowed(ctx) && androidx.core.app.NotificationManagerCompat.from(ctx).areNotificationsEnabled() }
    // Checked again when coming back from the system settings.
    DisposableEffect(owner) {
        val obs = androidx.lifecycle.LifecycleEventObserver { _, e -> if (e == androidx.lifecycle.Lifecycle.Event.ON_RESUME) check() }
        owner.lifecycle.addObserver(obs); check()
        onDispose { owner.lifecycle.removeObserver(obs) }
    }
    if (on) return
    BCard(Modifier.padding(bottom = 12.dp), color = extra.warn.copy(alpha = 0.14f)) {
        Text("Notifications are off", style = MaterialTheme.typography.titleSmall)
        Text("Bitz can't remind you about payments until you turn them on for Bitz in your phone's settings.",
            style = MaterialTheme.typography.bodySmall, color = extra.muted, modifier = Modifier.padding(top = 2.dp))
        Text("Turn on", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(top = 8.dp).pressable {
                ctx.startActivity(android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, ctx.packageName)
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
            }.padding(vertical = 6.dp))
    }
}
