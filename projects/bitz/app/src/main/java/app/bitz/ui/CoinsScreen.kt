package app.bitz.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.bitz.LocalUi
import app.bitz.data.*
import app.bitz.jar.CoinArt
import app.bitz.jar.CoinFace
import app.bitz.jar.CoinStore
import kotlinx.coroutines.launch

private const val PREVIEW = "coins-preview"

/** Coin playground + up to three photo coins. */
@Composable
fun CoinsScreen(data: AppData) {
    val ui = LocalUi.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val feel = rememberFeel()
    val s = data.settings
    val slots = s.coinSlots.let { l -> List(3) { l.getOrNull(it) ?: CoinSlot() } }
    val faces = rememberCoinFaces(s)
    var picking by remember { mutableIntStateOf(-1) }
    var busy by remember { mutableStateOf(false) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        val slot = picking
        if (uri == null || slot !in 0..2) return@rememberLauncherForActivityResult
        busy = true
        scope.launch {
            val old = slots[slot].file
            val name = CoinStore.import(ctx, uri, slot)
            busy = false
            if (name == null) { feel.error(); ui.toast("Couldn't read that image. Try another one."); return@launch }
            if (old != null && old != name) CoinStore.delete(ctx, old)
            Repo.setCoinSlot(slot, CoinSlot(name, on = true))
            feel.coin()
            JarSims.get(PREVIEW).drop(3)
        }
    }
    // Start the playground with a handful of coins (they drop in on first visit).
    LaunchedEffect(Unit) { val sim = JarSims.get(PREVIEW); if (sim.count == 0) sim.drop(10) }
    fun pick(i: Int) {
        picking = i
        picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }

    Page {
        item { ScreenTitle("Coins", "Make your jar yours", onBack = ui.back) }
        item {
            BCard(padding = 18.dp) {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    CoinJar(PREVIEW, fill = null, lid = data.jar.lid, faces = faces,
                        modifier = Modifier.fillMaxWidth(0.62f).aspectRatio(0.8f), coinsAcross = 6f,
                        description = "Coin playground. Tilt your phone, shake it, or tap the jar.")
                }
                Spacer(Modifier.height(18.dp))
                PrimaryButton("Drop a coin", Modifier.fillMaxWidth()) { feel.coin(); JarSims.get(PREVIEW).drop() }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GhostButton("Shake", Modifier.weight(1f)) { feel.tap(); JarSims.get(PREVIEW).kick(1f) }
                    GhostButton("Empty", Modifier.weight(1f)) { feel.close(); JarSims.get(PREVIEW).target(0) }
                }
            }
        }
        item { StreakCard(data, Modifier.padding(top = 16.dp)) }
        item {
            SectionHeader("From one coin to cash")
            MoneyJourney(data)
            Text("Every day you log something (or check in with nothing spent), your streak grows: coins first, then peso bills, then a bundle of cash.",
                style = MaterialTheme.typography.bodySmall, color = extra.muted, modifier = Modifier.padding(top = 8.dp))
        }
        item {
            SectionHeader("Your coins")
            Text("Climb the ranks to earn new coins. Tap one you've earned to put it in your jar or take it out.",
                style = MaterialTheme.typography.bodySmall, color = extra.muted, modifier = Modifier.padding(bottom = 10.dp))
            val symbol = s.currency.trim().take(1).ifBlank { "₱" }
            val tiles = listOf(Triple("gold", 0, "Classic")) + Ranks.coinOrder.map { Triple(it, Ranks.medalForCoin(it) ?: 0, CoinArt.design(it).name) }
            tiles.chunked(4).forEach { row ->
                Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { (id, medal, name) ->
                        val earned = id == "gold" || id in s.unlocked
                        val on = if (id == "gold") s.defaultCoin else id in s.designsOn
                        DesignTile(CoinFace.Design(id, symbol), name, earned, on, Ranks.medals[medal].name, Modifier.weight(1f)) {
                            if (!earned) { feel.error(); ui.toast("Reach ${Ranks.medals[medal].name} to earn the ${name.lowercase()}."); return@DesignTile }
                            feel.select()
                            if (id == "gold") Repo.settings { it.copy(defaultCoin = !on) } else Repo.setDesign(id, !on)
                            if (!on) JarSims.get(PREVIEW).drop(2)
                        }
                    }
                    repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
        item {
            SectionHeader("Photo coins")
            Text("Up to 3. Any photo works: Bitz crops it to a circle and shrinks it to a small file on your phone. Photo coins aren't included in backups.",
                style = MaterialTheme.typography.bodySmall, color = extra.muted, modifier = Modifier.padding(bottom = 10.dp))
            ListCard {
                slots.forEachIndexed { i, slot ->
                    if (i > 0) Hairline(70.dp)
                    PhotoSlot(i, slot, busy && picking == i,
                        onPick = { pick(i) },
                        onToggle = { on -> Repo.setCoinSlot(i, slot.copy(on = on)) },
                        onRemove = {
                            CoinStore.delete(ctx, slot.file)
                            Repo.setCoinSlot(i, CoinSlot())
                            feel.close()
                        })
                }
            }
        }
    }
}

@Composable
private fun PhotoSlot(i: Int, slot: CoinSlot, loading: Boolean, onPick: () -> Unit, onToggle: (Boolean) -> Unit, onRemove: () -> Unit) {
    val ctx = LocalContext.current
    val bmp = remember(slot.file) { slot.file?.let { CoinStore.load(ctx, it) } }
    Row(Modifier.fillMaxWidth().pressable(scaleTo = 0.98f, onClick = onPick).padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        if (bmp != null) CoinThumb(CoinFace.Photo(slot.file!!, bmp))
        else Box(Modifier.size(56.dp).clip(CircleShape).border(1.5.dp, extra.hairline, CircleShape), contentAlignment = Alignment.Center) {
            if (loading) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
            else Icon(Icons.Outlined.AddPhotoAlternate, null, tint = extra.muted)
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text("Slot ${i + 1}", style = MaterialTheme.typography.titleSmall)
            if (bmp != null) Row {
                Text("Replace", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.pressable(onClick = onPick).padding(vertical = 4.dp))
                Spacer(Modifier.width(16.dp))
                Text("Remove", style = MaterialTheme.typography.labelMedium, color = extra.muted,
                    modifier = Modifier.pressable(onClick = onRemove).padding(vertical = 4.dp))
            } else Text(if (loading) "Making your coin…" else "Tap to pick a photo", style = MaterialTheme.typography.bodySmall, color = extra.muted)
        }
        if (bmp != null) Switch(slot.on, onToggle, colors = SwitchDefaults.colors(checkedTrackColor = MaterialTheme.colorScheme.primary))
    }
}

/** A coin as it appears in the jar, turned a little so you see its rim. */
@Composable
private fun CoinThumb(face: CoinFace, size: androidx.compose.ui.unit.Dp = 56.dp) {
    Coin3D(face, Modifier.size(size), flipDeg = 28f, axisDeg = -14f)
}

@Composable
private fun DesignTile(face: CoinFace, name: String, earned: Boolean, on: Boolean, needs: String, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier.clip(androidx.compose.foundation.shape.RoundedCornerShape(20.dp))
            .background(if (on && earned) extra.tint else MaterialTheme.colorScheme.surface)
            .border(1.5.dp, if (on && earned) MaterialTheme.colorScheme.primary else androidx.compose.ui.graphics.Color.Transparent,
                androidx.compose.foundation.shape.RoundedCornerShape(20.dp))
            .pressable(scaleTo = 0.94f, onClick = onClick).padding(vertical = 12.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(52.dp), contentAlignment = Alignment.Center) {
            Box(Modifier.matchParentSize().graphicsLayer { alpha = if (earned) 1f else 0.28f }) {
                Coin3D(face, Modifier.fillMaxSize(), flipDeg = 26f, axisDeg = -14f)
            }
            if (!earned) Icon(Icons.Outlined.Lock, "Locked", tint = extra.muted, modifier = Modifier.size(20.dp))
        }
        Text(name, style = MaterialTheme.typography.labelMedium, maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
        Text(if (!earned) needs else if (on) "In jar" else "Off", style = MaterialTheme.typography.labelSmall,
            color = if (on && earned) MaterialTheme.colorScheme.primary else extra.muted)
    }
}
