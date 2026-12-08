package app.bitz.ui

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.graphics.Color
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.LifecycleEventObserver
import app.bitz.LocalUi
import app.bitz.R
import app.bitz.Route
import app.bitz.data.*
import app.bitz.link.Sources

/** Re-reads whether notification access is granted each time the screen resumes. */
@Composable
fun rememberCaptureAllowed(): Boolean {
    val ctx = LocalContext.current
    var allowed by remember { mutableStateOf(Sources.captureAllowed(ctx)) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) allowed = Sources.captureAllowed(ctx) }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }
    return allowed
}

@Composable
fun WalletsScreen(data: AppData) {
    val ui = LocalUi.current
    val ctx = LocalContext.current
    val cur = data.settings.currency
    val allowed = rememberCaptureAllowed()
    val feel = rememberFeel()
    var consentFor by remember { mutableStateOf<String?>(null) }
    var unlinkFor by remember { mutableStateOf<String?>(null) }
    consentFor?.let { key -> ConsentDialog(key, onAgree = { Repo.link(key); feel.success(); consentFor = null }, onCancel = { consentFor = null }) }
    unlinkFor?.let { key ->
        AlertDialog(
            onDismissRequest = { unlinkFor = null },
            title = { Text("Unlink ${Sources.name(key)}?") },
            text = { Text("Bitz will stop reading ${Sources.name(key)} notifications and delete everything it captured from it. " +
                "Entries you already confirmed (expenses, pay plans, orders) stay — delete them yourself if you want.") },
            confirmButton = { TextButton(onClick = { Repo.unlink(key); feel.close(); unlinkFor = null }) { Text("Unlink & delete", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { unlinkFor = null }) { Text("Keep") } },
            shape = RoundedCornerShape(28.dp),
        )
    }
    Page {
        item {
            ScreenTitle("Wallets", "Your money, and the apps it lives in.", actions = {
                RoundIcon(Icons.Outlined.SwapHoriz, "Move money", ink = false) { ui.sheet(Sheet.Transfer) }
                RoundIcon(Icons.Outlined.Add, "Add account", ink = false) { ui.sheet(Sheet.EditAccount()) }
            })
        }
        item {
            HeroCard {
                Eyebrow("Total on hand")
                Text(money(data.cashOnHand(), cur), style = MaterialTheme.typography.displayMedium)
                val credit = data.accounts.filter { it.kind == AccountKind.CREDIT }
                if (credit.isNotEmpty()) Text("Plus ${money(credit.sumOf { it.balance }, cur, false)} available credit — not counted",
                    style = MaterialTheme.typography.bodySmall, color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.85f))
            }
        }
        item { SectionHeader("Accounts", "Add") { ui.sheet(Sheet.EditAccount()) } }
        if (data.accounts.isEmpty()) item { EmptyNote("No accounts yet", "Add Cash, GCash, GoTyme… with their current balances.", "Add account") { ui.sheet(Sheet.EditAccount()) } }
        else item {
            ListCard {
                data.accounts.forEachIndexed { i, a ->
                    if (i > 0) Hairline(56.dp)
                    ListRow(
                        a.name,
                        a.kind.label + (if (a.kind == AccountKind.CREDIT && a.creditLimit > 0) " · limit ${money(a.creditLimit, cur, false)}" else ""),
                        money(a.balance, cur),
                        trailingSub = if (a.kind == AccountKind.CREDIT) "available" else null,
                        leading = { SourceBadge(a.source, fallback = a.name) },
                    ) { ui.sheet(Sheet.EditAccount(a)) }
                }
            }
            Text("Tip: tap an account to correct its balance after checking the app.", style = MaterialTheme.typography.bodySmall,
                color = extra.muted, modifier = Modifier.padding(top = 8.dp))
        }

        item { SectionHeader("Linked apps") }
        item {
            BCard(color = if (allowed) MaterialTheme.colorScheme.surfaceContainer else extra.tint) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconBadge(if (allowed) Icons.Outlined.Link else Icons.Outlined.LinkOff, if (allowed) extra.positive else MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(if (allowed) "Auto-capture is on" else "Turn on auto-capture", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Bitz reads money notifications from apps you link — on this phone only — and suggests entries for you to confirm. " +
                                "It never asks for your MPIN, OTP or password.",
                            style = MaterialTheme.typography.bodySmall, color = extra.muted, modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                if (allowed) GhostButton("Manage access") { Sources.openCaptureSettings(ctx) }
                else PrimaryButton("Allow notification access") { Sources.openCaptureSettings(ctx) }
            }
        }
        item {
            Spacer(Modifier.height(10.dp))
            ListCard {
                Sources.all.forEachIndexed { i, src ->
                    if (i > 0) Hairline(56.dp)
                    val on = src.key in data.settings.captureSources
                    Row(Modifier.padding(vertical = 8.dp, horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        SourceBadge(src.key)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(src.name, style = MaterialTheme.typography.titleSmall)
                            Text(
                                if (on) "Linked ${data.settings.consents[src.key]?.let { ago(it) } ?: ""} · last update ${data.lastCapture[src.key]?.let { ago(it) } ?: "none yet"}"
                                else src.what,
                                style = MaterialTheme.typography.bodySmall, color = extra.muted,
                            )
                            if (src.packageHints.isNotEmpty()) Text("Open app", style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(top = 4.dp).pressable { Sources.open(ctx, src) })
                        }
                        Switch(
                            checked = on,
                            onCheckedChange = { v -> feel.select(); if (v) consentFor = src.key else unlinkFor = src.key },
                            colors = SwitchDefaults.colors(checkedTrackColor = MaterialTheme.colorScheme.primary, checkedThumbColor = Color.White),
                        )
                    }
                }
            }
            Text("Each app is linked separately, only after you agree. Unlinking deletes everything captured from it.",
                style = MaterialTheme.typography.bodySmall, color = extra.muted, modifier = Modifier.padding(top = 8.dp))
        }
        item {
            SectionHeader("More")
            ListCard {
                ListRow("Inbox", "${data.inbox.size} captured item(s) to review", leading = { IconBadge(Icons.Outlined.Inbox) }) { ui.go(Route.Inbox) }
                Hairline()
                ListRow("Orders", "${data.orders.count { it.status != OrderStatus.DELIVERED }} on the way", leading = { IconBadge(Icons.Outlined.LocalShipping) }) { ui.go(Route.Orders) }
                Hairline()
                ListRow("Settings & backup", "Reminders, theme, export", leading = { IconBadge(Icons.Outlined.Settings) }) { ui.go(Route.Settings) }
            }
        }
    }
}

@Composable
fun InboxScreen(data: AppData) {
    val ui = LocalUi.current
    val ctx = LocalContext.current
    val cur = data.settings.currency
    val allowed = rememberCaptureAllowed()
    Page {
        item {
            ScreenTitle("Inbox", "Picked up from your linked apps. Confirm what's right.", onBack = ui.back, actions = {
                if (data.inbox.isNotEmpty()) TextButton(onClick = { Repo.clearInbox() }) { Text("Clear all") }
            })
        }
        if (!allowed) item {
            EmptyNote("Auto-capture is off", "Allow notification access so Bitz can catch GCash, GoTyme, Shopee and TikTok updates.",
                "Allow access") { Sources.openCaptureSettings(ctx) }
            Spacer(Modifier.height(12.dp))
        }
        if (data.inbox.isEmpty() && allowed) item {
            EmptyNote("All caught up", "New money notifications from your linked apps will show up here.")
        }
        items(data.inbox, key = { it.id }) { c ->
            BCard(Modifier.padding(bottom = 10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SourceBadge(c.source)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(Sources.name(c.source), style = MaterialTheme.typography.titleSmall)
                        Text(java.time.Instant.ofEpochMilli(c.postedAt).atZone(java.time.ZoneId.systemDefault()).toLocalDate().toEpochDay().relative(),
                            style = MaterialTheme.typography.bodySmall, color = extra.muted)
                    }
                    Pill(c.kind.label)
                }
                Text(c.text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 10.dp))
                if (c.amount != null || c.dueEpochDay != null) Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    c.amount?.let { Pill(money(it, cur), extra.positive) }
                    c.dueEpochDay?.let { Pill("Due ${it.pretty()}", extra.negative) }
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    val a = c.amount ?: 0.0
                    val snippet = c.text.take(40)
                    when (c.kind) {
                        CaptureKind.INCOME -> TextButton(onClick = { ui.sheet(Sheet.AddTxn(TxnType.IN, a, snippet, c.source, c.id)) }) { Text("Log income") }
                        CaptureKind.EXPENSE -> TextButton(onClick = { ui.sheet(Sheet.AddTxn(TxnType.OUT, a, snippet, c.source, c.id)) }) { Text("Log expense") }
                        CaptureKind.DUE -> {
                            TextButton(onClick = {
                                ui.sheet(Sheet.EditDebt(name = "${Sources.name(c.source)} due", amount = a, due = c.dueEpochDay,
                                    source = c.source, kind = DebtKind.BNPL, captureId = c.id))
                            }) { Text("Add pay plan") }
                            TextButton(onClick = { ui.sheet(Sheet.EditBill(name = "${Sources.name(c.source)} bill", amount = a, due = c.dueEpochDay, source = c.source, captureId = c.id)) }) { Text("Add bill") }
                        }
                        CaptureKind.ORDER -> TextButton(onClick = { ui.sheet(Sheet.EditOrder(item = snippet, amount = a, eta = c.dueEpochDay, source = c.source, captureId = c.id)) }) { Text("Track order") }
                        CaptureKind.OTHER -> TextButton(onClick = { ui.sheet(Sheet.AddTxn(TxnType.OUT, a, snippet, c.source, c.id)) }) { Text("Log it") }
                    }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = { Repo.dismissCapture(c.id) }) { Text("Dismiss", color = extra.muted) }
                }
            }
        }
    }
}

@Composable
fun OrdersScreen(data: AppData) {
    val ui = LocalUi.current
    val cur = data.settings.currency
    val pending = data.orders.filter { it.status != OrderStatus.DELIVERED }.sortedBy { it.etaEpochDay ?: Long.MAX_VALUE }
    val done = data.orders.filter { it.status == OrderStatus.DELIVERED }
    Page {
        item {
            ScreenTitle("Orders", "Shopee, TikTok Shop & more", onBack = ui.back, actions = {
                RoundIcon(Icons.Outlined.Add, "Add order", ink = false) { ui.sheet(Sheet.EditOrder()) }
            })
        }
        item {
            val cod = pending.filter { it.pay == OrderPay.COD }.sumOf { it.amount }
            HeroCard {
                Eyebrow("Cash needed for COD")
                Text(money(cod, cur), style = MaterialTheme.typography.displaySmall)
                Text("${pending.size} order(s) on the way", style = MaterialTheme.typography.bodySmall,
                    color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.85f))
            }
        }
        item { SectionHeader("On the way") }
        if (pending.isEmpty()) item { Text("No pending orders.", color = extra.muted, style = MaterialTheme.typography.bodyMedium) }
        items(pending, key = { it.id }) { o ->
            BCard(Modifier.padding(bottom = 10.dp), onClick = { ui.sheet(Sheet.EditOrder(o)) }) {
                ListRow(o.item, "${Sources.name(o.source)} · ${o.status.label}${o.etaEpochDay?.let { " · ETA ${it.relative()}" } ?: ""}",
                    money(o.amount, cur), o.pay.label, leading = { SourceBadge(o.source) })
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (o.status == OrderStatus.TO_SHIP) GhostButton("Shipped") { Repo.upsertOrder(o.copy(status = OrderStatus.SHIPPED)) }
                    PrimaryButton("Received") {
                        ui.sheet(Sheet.Pay(DueItem(DueKind.ORDER, o.id, o.item, o.pay.label, o.amount, o.etaEpochDay ?: today(), o.source)))
                    }
                }
            }
        }
        if (done.isNotEmpty()) {
            item { SectionHeader("Received") }
            items(done.take(30), key = { it.id }) { o ->
                ListRow(o.item, Sources.name(o.source), money(o.amount, cur), leading = { SourceBadge(o.source) }) { ui.sheet(Sheet.EditOrder(o)) }
            }
        }
    }
}

fun ago(millis: Long): String {
    val m = (System.currentTimeMillis() - millis) / 60_000
    return when {
        m < 1 -> "just now"; m < 60 -> "${m}m ago"; m < 1440 -> "${m / 60}h ago"; else -> "${m / 1440}d ago"
    }
}

/** Separate, explicit consent per source and purpose — shown before any linking. */
@Composable
fun ConsentDialog(key: String, onAgree: () -> Unit, onCancel: () -> Unit) {
    val name = Sources.name(key)
    AlertDialog(
        onDismissRequest = onCancel,
        shape = RoundedCornerShape(28.dp),
        title = { Text("Link $name?") },
        text = {
            Column {
                Text("Purpose: suggest expenses, income, bills, pay-later dues and orders for you to confirm.", style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(10.dp))
                Text("Bitz reads", style = MaterialTheme.typography.titleSmall)
                Text("• Notifications from the $name app (and texts that mention $name)", style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(8.dp))
                Text("Bitz keeps", style = MaterialTheme.typography.titleSmall)
                Text("• Amount, date, type (in / out / due / order) and a short snippet with long numbers masked\n• For 30 days, then deleted automatically",
                    style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(8.dp))
                Text("Bitz never", style = MaterialTheme.typography.titleSmall)
                Text("• Reads OTPs, MPINs, passwords or login alerts\n• Asks for your $name login\n• Sends anything off your phone — Bitz has no internet access",
                    style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(8.dp))
                Text("You can unlink anytime in Wallets. Unlinking deletes what was captured.", style = MaterialTheme.typography.bodySmall, color = extra.muted)
            }
        },
        confirmButton = { TextButton(onClick = onAgree) { Text("I agree, link $name") } },
        dismissButton = { TextButton(onClick = onCancel) { Text("Not now") } },
    )
}

@Composable
fun SettingsScreen(data: AppData) {
    val ui = LocalUi.current
    val ctx = LocalContext.current
    val feel = rememberFeel()
    val s = data.settings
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
            if (text != null && Repo.importJson(text)) { feel.success(); Toast.makeText(ctx, "Backup restored", Toast.LENGTH_SHORT).show() }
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
        title = { Text("Security log") },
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
            FieldLabel("Theme")
            Segmented(listOf(0, 1, 2), s.theme, { listOf("System", "Light", "Dark")[it] }) { v -> Repo.settings { it.copy(theme = v) } }
            FieldLabel("Currency symbol")
            ChoiceRow(listOf("₱", "PHP ", "$", "€", "¥"), s.currency, { it.trim() }) { v -> Repo.settings { it.copy(currency = v) } }
            Spacer(Modifier.height(16.dp))
            BCard {
                ToggleRow("Sound effects", "Soft taps, pops and a coin clink when you pay or save.", s.sounds) { v -> Repo.settings { it.copy(sounds = v) } }
                Hairline()
                ToggleRow("Haptics", "Gentle vibration feedback on taps and toggles.", s.haptics) { v -> Repo.settings { it.copy(haptics = v) } }
                Hairline()
                ToggleRow("Payment reminders", "A daily heads-up for bills, installments and COD orders.", s.remindersOn) { v -> Repo.settings { it.copy(remindersOn = v) } }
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
            SectionHeader("Privacy & security")
            val canLock = remember { AppLock.available(ctx) }
            BCard {
                ToggleRow(
                    "App lock", if (canLock) "Fingerprint, face or screen lock to open Bitz." else "Set a screen lock on your phone first.",
                    s.appLock, enabled = canLock,
                ) { v ->
                    val act = ctx as androidx.fragment.app.FragmentActivity
                    AppLock.prompt(act, if (v) "Turn on app lock" else "Turn off app lock") {
                        Repo.settings { it.copy(appLock = v) }; Repo.log(if (v) "App lock on" else "App lock off"); feel.success()
                    }
                }
                if (s.appLock) {
                    FieldLabel("Lock again after")
                    ChoiceRow(listOf(0, 30, 60, 300), s.lockAfterSec, { if (it == 0) "Immediately" else if (it < 60) "${it}s" else "${it / 60} min" }) { v ->
                        Repo.settings { it.copy(lockAfterSec = v) }
                    }
                    Spacer(Modifier.height(8.dp))
                }
                Hairline()
                ToggleRow("Block screenshots", "Stops screenshots and screen recording of Bitz.", s.blockScreenshots) { v ->
                    Repo.settings { it.copy(blockScreenshots = v) }
                }
                Hairline()
                ListRow("Security log", "${data.audit.size} events · unlocks, links, exports", leading = { IconBadge(Icons.Outlined.Shield) }) { showLog = true }
                Hairline()
                ListRow("How Bitz handles your data", "English & Filipino", leading = { IconBadge(Icons.Outlined.Policy) }) { showPrivacy = true }
            }
            Text("Data is encrypted on this phone with a hardware-backed key. Bitz has no internet permission, no ads and no analytics.",
                style = MaterialTheme.typography.bodySmall, color = extra.muted, modifier = Modifier.padding(top = 8.dp))
        }
        item {
            SectionHeader("Backup")
            Text("Phone backups are turned off for Bitz because your data is encrypted with a key that never leaves this phone. Export a copy before changing phones.",
                style = MaterialTheme.typography.bodySmall, color = extra.muted)
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                InkButton("Export", Modifier.weight(1f)) { exportWarn = true }
                GhostButton("Restore", Modifier.weight(1f)) { importer.launch(arrayOf("application/json", "text/plain", "*/*")) }
            }
        }
        item {
            SectionHeader("About")
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(painterResource(R.drawable.bitz_coin), null, Modifier.size(48.dp))
                Spacer(Modifier.width(12.dp))
                Column {
                    Text("Bitz 1.0", style = MaterialTheme.typography.titleMedium)
                    Text("Pay, save and manage your fundz — bit by bit.", style = MaterialTheme.typography.bodySmall, color = extra.muted)
                }
            }
            Spacer(Modifier.height(16.dp))
            var confirm by remember { mutableStateOf(false) }
            Text(
                if (confirm) "Tap again to erase everything" else "Erase all data",
                style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.error,
                modifier = Modifier.pressable(feedback = { if (confirm) it.error() else it.tap() }) { if (confirm) Repo.eraseAll() else confirm = true }.padding(8.dp),
            )
            Text("Deletes all data and the encryption key from this phone. It can't be undone.", style = MaterialTheme.typography.bodySmall, color = extra.muted)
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
                    "Everything stays on your phone. Bitz has no internet permission, no account, no ads and no analytics.",
                    "Your data is encrypted with a key kept in your phone's secure hardware.",
                    "Bitz never asks for your GCash MPIN, OTPs or your Shopee / TikTok password, and never logs in for you.",
                    "Linking is optional and separate per app. Bitz only reads notifications from apps you linked, and ignores OTPs and login alerts.",
                    "From each notification it keeps only the amount, date, type and a short snippet with long numbers masked — for 30 days.",
                    "Unlinking deletes what was captured. \"Erase all data\" deletes everything, including the key.",
                    "You can export your data anytime (Settings → Export).",
                ) else listOf(
                    "Nasa phone mo lang ang lahat. Walang internet permission ang Bitz, walang account, walang ads at walang analytics.",
                    "Naka-encrypt ang data mo gamit ang key na nasa secure hardware ng phone mo.",
                    "Hindi kailanman hihingin ng Bitz ang GCash MPIN, OTP, o password mo sa Shopee / TikTok, at hindi ito magla-login para sa iyo.",
                    "Opsyonal ang pag-link at hiwalay para sa bawat app. Notifications lang ng mga app na ni-link mo ang binabasa, at hindi pinapansin ang OTP at login alerts.",
                    "Halaga, petsa, uri at maikling snippet lang (naka-mask ang mahahabang numero) ang itinatago — sa loob ng 30 araw.",
                    "Kapag in-unlink mo ang isang app, buburahin ang nakuha mula rito. Ang \"Erase all data\" ay binubura ang lahat, pati ang key.",
                    "Puwede mong i-export ang data mo kahit kailan (Settings → Export).",
                )
                lines.forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(bottom = 8.dp)) }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text(if (fil) "Sige" else "Got it") } },
    )
}
