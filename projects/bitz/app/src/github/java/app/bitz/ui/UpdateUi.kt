package app.bitz.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.bitz.update.Updater
import kotlinx.coroutines.launch

/**
 * Home banner: shows only when there's an update, while it downloads and installs, or if it failed.
 * Tap Update and Bitz does the rest; Android only asks to confirm.
 */
@Composable
fun UpdateBanner(modifier: Modifier = Modifier) {
    val state by Updater.state.collectAsState()
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val (title, sub, action) = when (val s = state) {
        is Updater.State.Available -> Triple("Bitz ${s.release.version} is ready", "Updates inside the app. Your data stays.", "Update")
        is Updater.State.Downloading -> Triple("Downloading Bitz ${s.release.version}…",
            if (s.progress >= 0) "${(s.progress * 100).toInt()}%" else "Almost there", null)
        is Updater.State.Installing -> Triple("Installing Bitz ${s.release.version}", "Tap Update on Android's screen to finish.", null)
        is Updater.State.NeedsPermission -> Triple("One step first", "Allow Bitz to install its updates, then come back and tap Update.", "Allow")
        is Updater.State.Failed -> if (s.release != null) Triple("The update didn't finish", s.message, "Try again") else return
        else -> return
    }
    fun go() {
        when (val s = state) {
            is Updater.State.Available -> scope.launch { Updater.install(ctx, s.release) }
            is Updater.State.NeedsPermission -> Updater.openInstallPermission(ctx)
            is Updater.State.Failed -> s.release?.let { r -> scope.launch { Updater.install(ctx, r) } }
            else -> {}
        }
    }
    // Back from the "install unknown apps" setting with it on: carry on by itself.
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(owner, state) {
        val o = androidx.lifecycle.LifecycleEventObserver { _, e ->
            val s = state
            if (e == androidx.lifecycle.Lifecycle.Event.ON_RESUME && s is Updater.State.NeedsPermission &&
                ctx.packageManager.canRequestPackageInstalls()) scope.launch { Updater.install(ctx, s.release) }
        }
        owner.lifecycle.addObserver(o)
        onDispose { owner.lifecycle.removeObserver(o) }
    }
    BCard(modifier.padding(top = 12.dp), color = extra.tint, onClick = if (action != null) ::go else null) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(Icons.Outlined.SystemUpdate, MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(sub, style = MaterialTheme.typography.bodySmall, color = extra.muted)
            }
            if (action != null) Text(action, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }
        (state as? Updater.State.Downloading)?.let { d ->
            Spacer(Modifier.height(10.dp))
            Bar(if (d.progress >= 0) d.progress else 0.5f, height = 6.dp)
        }
    }
}

/** Settings section: automatic checks toggle + manual check. */
@Composable
fun UpdateSettings(auto: Boolean, onAuto: (Boolean) -> Unit) {
    val state by Updater.state.collectAsState()
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val version = remember { Updater.currentVersion(ctx) }
    BCard {
        ToggleRow("Check for updates", "Asks GitHub about once a day whether a newer Bitz is out. Sends nothing about you.", auto, onChange = onAuto)
        Hairline()
        val status = when (val s = state) {
            Updater.State.Checking -> "Checking…"
            Updater.State.UpToDate -> "You have the latest version"
            is Updater.State.Available -> "Bitz ${s.release.version} is available. Tap to update."
            is Updater.State.Downloading -> "Downloading Bitz ${s.release.version}…"
            is Updater.State.Installing -> "Installing: confirm on Android's screen"
            is Updater.State.NeedsPermission -> "Allow Bitz to install updates, then tap again"
            is Updater.State.Failed -> s.message
            Updater.State.Idle -> "Tap to check now"
        }
        ListRow("Bitz $version", status, leading = { IconBadge(Icons.Outlined.SystemUpdate) }) {
            when (val s = state) {
                is Updater.State.Available -> scope.launch { Updater.install(ctx, s.release) }
                is Updater.State.NeedsPermission -> Updater.openInstallPermission(ctx)
                is Updater.State.Failed -> if (s.release != null) scope.launch { Updater.install(ctx, s.release) } else scope.launch { Updater.check(ctx, manual = true) }
                Updater.State.Checking, is Updater.State.Downloading, is Updater.State.Installing -> {}
                else -> scope.launch { Updater.check(ctx, manual = true) }
            }
        }
        Hairline()
        (state as? Updater.State.Failed)?.release?.let { r ->
            Hairline()
            ListRow("Download in the browser instead", "If updating inside Bitz keeps failing") { Updater.openDownload(ctx, r) }
        }
        Hairline()
        ListRow("Release notes", "github.com/${Updater.REPO}/releases") { Updater.openReleasesPage(ctx) }
    }
}
