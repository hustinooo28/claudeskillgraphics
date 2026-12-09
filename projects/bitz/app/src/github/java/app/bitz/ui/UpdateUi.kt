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

/** Home banner: shows only when an update is available, downloading, ready or failed. */
@Composable
fun UpdateBanner(modifier: Modifier = Modifier) {
    val state by Updater.state.collectAsState()
    val ctx = LocalContext.current
    val (title, sub, action) = when (val s = state) {
        is Updater.State.Available -> Triple("Bitz ${s.release.version} is ready", "Tap to download it, then open the file to update.", "Update")
        else -> return
    }
    BCard(modifier.padding(top = 12.dp), color = extra.tint, onClick = {
        (state as? Updater.State.Available)?.let { Updater.openDownload(ctx, it.release) }
    }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(Icons.Outlined.SystemUpdate, MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(sub, style = MaterialTheme.typography.bodySmall, color = extra.muted)
            }
            if (action != null) Text(action, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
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
            is Updater.State.Available -> "Bitz ${s.release.version} is available"
            is Updater.State.Failed -> s.message
            Updater.State.Idle -> "Tap to check now"
        }
        ListRow("Bitz $version", status, leading = { IconBadge(Icons.Outlined.SystemUpdate) }) {
            when (val s = state) {
                is Updater.State.Available -> Updater.openDownload(ctx, s.release)
                Updater.State.Checking -> {}
                else -> scope.launch { Updater.check(ctx, manual = true) }
            }
        }
        Hairline()
        ListRow("Release notes", "github.com/${Updater.REPO}/releases") { Updater.openReleasesPage(ctx) }
    }
}
