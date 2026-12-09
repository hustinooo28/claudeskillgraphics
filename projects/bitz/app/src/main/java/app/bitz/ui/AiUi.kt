package app.bitz.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.bitz.assistant.AiModels
import app.bitz.assistant.LocalAi
import app.bitz.data.AppData
import app.bitz.data.Repo
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Settings → Bitzy's AI. Off until the user downloads the model; says what it does, what it costs
 * (size, Wi-Fi) and that nothing leaves the phone. Shows download progress and lets them remove it.
 */
@Composable
fun AiSettings(data: AppData) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val st by LocalAi.state.collectAsState()
    val chosen = data.settings.aiModel
    val m = AiModels.SMART
    // While a download runs (or the file is being checked), look again every second.
    LaunchedEffect(chosen) {
        while (true) {
            LocalAi.refresh(ctx, chosen)
            if (LocalAi.state.value !is LocalAi.State.Downloading && LocalAi.state.value !is LocalAi.State.Checking) break
            delay(1000)
        }
    }
    fun start(mobile: Boolean) {
        Repo.settings { it.copy(aiModel = m.id) }
        LocalAi.download(ctx, m, mobile)
        scope.launch { while (true) { delay(1000); LocalAi.refresh(ctx, m.id); if (LocalAi.state.value !is LocalAi.State.Downloading && LocalAi.state.value !is LocalAi.State.Checking) break } }
    }
    fun remove() { LocalAi.remove(ctx, m); Repo.settings { it.copy(aiModel = null) } }

    BCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(Icons.Outlined.AutoAwesome)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text("Bitzy's AI", style = MaterialTheme.typography.titleSmall)
                Text(
                    when (val s = st) {
                        is LocalAi.State.Ready -> "On · ${s.model.name}"
                        is LocalAi.State.Downloading -> "Downloading…"
                        is LocalAi.State.Checking -> "Checking the file…"
                        else -> "Off"
                    },
                    style = MaterialTheme.typography.bodySmall, color = extra.muted,
                )
            }
        }
        Text(
            "Bitzy understands more ways of asking, answers in Taglish, and explains money basics. It runs on your phone: " +
                "your questions and records are never sent anywhere. Your amounts always come from Bitz itself, never made up by the AI.",
            style = MaterialTheme.typography.bodySmall, color = extra.muted, modifier = Modifier.padding(top = 10.dp),
        )
        Spacer(Modifier.height(12.dp))
        when (val s = st) {
            is LocalAi.State.Unsupported -> Text(s.why, style = MaterialTheme.typography.bodySmall, color = extra.warn)
            is LocalAi.State.Downloading -> {
                Bar(if (s.total > 0) (s.done.toFloat() / s.total) else 0f, MaterialTheme.colorScheme.primary, height = 8.dp)
                Text(
                    "${"%.1f".format(s.done / 1e9)} of ${s.model.sizeLabel}" + if (s.waitingForWifi) " · waiting for Wi-Fi" else "",
                    style = MaterialTheme.typography.bodySmall, color = extra.muted, modifier = Modifier.padding(top = 6.dp),
                )
                TextButton(onClick = ::remove) { Text("Cancel") }
            }
            is LocalAi.State.Checking -> Bar(1f, MaterialTheme.colorScheme.primary, height = 8.dp)
            is LocalAi.State.Ready -> GhostButton("Turn off and delete (frees ${s.model.sizeLabel})", Modifier.fillMaxWidth(), ::remove)
            else -> {
                if (s is LocalAi.State.Failed) Text(s.message, style = MaterialTheme.typography.bodySmall, color = extra.negative,
                    modifier = Modifier.padding(bottom = 8.dp))
                val why = LocalAi.unsupportedReason(ctx, m)
                if (why != null) Text(why, style = MaterialTheme.typography.bodySmall, color = extra.warn)
                else {
                    PrimaryButton("Download on Wi-Fi · ${m.sizeLabel}", Modifier.fillMaxWidth()) { start(false) }
                    TextButton(onClick = { start(true) }, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text("Use mobile data too") }
                    Text("${m.name} by Google (Apache 2.0), downloaded once from Hugging Face. The download is the only time it goes online.",
                        style = MaterialTheme.typography.bodySmall, color = extra.muted)
                }
            }
        }
    }
}
