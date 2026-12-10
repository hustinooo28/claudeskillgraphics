package app.bitz.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import app.bitz.LocalUi
import app.bitz.data.*
import kotlinx.coroutines.delay
import kotlin.math.min

/**
 * A shape that is a circle at [morph] 0 and a squircle (a rounded square with smooth, continuous
 * corners) at 1. The corner's curve starts further along each edge and hugs the corner more tightly.
 */
class SquircleShape(private val morph: Float, private val radius: Dp = 36.dp) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val w = size.width; val h = size.height
        val half = min(w, h) / 2f
        val m = morph.coerceIn(0f, 1f)
        val r = min(half, half + (with(density) { radius.toPx() } * 1.35f - half) * m)
        // Control points' distance from the corner, as a share of r: 0.448 draws a circular arc, less is a squircle.
        val c = r * (0.4477f + (0.1f - 0.4477f) * m)
        val p = Path().apply {
            moveTo(r, 0f); lineTo(w - r, 0f)
            cubicTo(w - c, 0f, w, c, w, r); lineTo(w, h - r)
            cubicTo(w, h - c, w - c, h, w - r, h); lineTo(r, h)
            cubicTo(c, h, 0f, h - c, 0f, h - r); lineTo(0f, r)
            cubicTo(0f, c, c, 0f, r, 0f); close()
        }
        return Outline.Generic(p)
    }
}

/** A still drawing of a jar or bottle, empty, for pickers. */
@Composable
fun ShapeIcon(shape: JarShape, lid: LidStyle, modifier: Modifier = Modifier) {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    Canvas(modifier) {
        val w = size.width; val h = size.height
        val spec = bottleSpec(shape)
        if (spec != null) {
            val g = BottleGeom(w, h, spec)
            drawBottleBack(g, dark); drawBottleFront(g, dark, 0f); drawBottleCap(g, lid, 0f)
        } else {
            val g = JarGeom(w, h)
            drawJarBack(g, dark); drawJarFront(g, dark, 0f); drawLid(g, lid, 0f)
        }
    }
}

/** Pick a jar, a bottle or the piggy bank. Looks your medal hasn't unlocked yet show a lock and say which medal opens them. */
@Composable
fun ShapePicker(selected: JarShape, lid: LidStyle, data: AppData, compact: Boolean = false, onPick: (JarShape) -> Unit) {
    val ui = LocalUi.current
    val feel = rememberFeel()
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        JarShape.values().forEach { s ->
            val on = s == selected
            val open = Ranks.shapeUnlocked(data, s)
            val shape = RoundedCornerShape(18.dp)
            Column(
                Modifier.width(if (compact) 56.dp else 66.dp).clip(shape).background(extra.panel)
                    .border(2.dp, if (on) MaterialTheme.colorScheme.primary else Color.Transparent, shape)
                    .pressable(scaleTo = 0.92f, feedback = { if (open) it.select() }) {
                        if (open) onPick(s)
                        else { feel.error(); ui.toast("Reach ${Ranks.medals[Ranks.medalForShape(s)].name} to unlock the ${shapeName(s).lowercase()}.") }
                    }
                    .padding(vertical = if (compact) 6.dp else 8.dp)
                    .semantics { contentDescription = s.label + (if (on) ", selected" else "") + if (open) "" else ", locked" },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    ShapeIcon(s, lid, (if (compact) Modifier.size(26.dp, 36.dp) else Modifier.size(38.dp, 52.dp)).graphicsLayer { alpha = if (open) 1f else 0.35f })
                    if (!open) Icon(Icons.Outlined.Lock, null, tint = extra.muted, modifier = Modifier.size(if (compact) 14.dp else 18.dp))
                }
                Text(s.label, style = if (compact) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(top = if (compact) 2.dp else 4.dp), maxLines = 1)
            }
        }
    }
}

/** Another jar on the Home stage: its coins, name and balance, and quick add / take out. */
@Composable
internal fun OtherJarStage(data: AppData, j: OtherJar) {
    val ui = LocalUi.current
    val cur = data.settings.currency
    val fill = if (j.full > 0) (j.balance / j.full).toFloat().coerceIn(0f, 1f) else 0f
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            CoinJar(
                "other-${j.id}", fill, j.lid, rememberCoinFaces(data.settings),
                Modifier.fillMaxHeight().aspectRatio(0.72f).align(Alignment.Center), coinsAcross = 7f,
                description = "${j.name}: ${money(j.balance, cur)}", shape = j.shape,
                onTap = { ui.sheet(Sheet.ManageJar(j.id)) },
            )
            Box(Modifier.align(Alignment.BottomEnd)) { RoundIcon(Icons.Outlined.Tune, "Records and settings for ${j.name}") { ui.sheet(Sheet.ManageJar(j.id)) } }
        }
        Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 4.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).pressable(scaleTo = 0.97f) { ui.sheet(Sheet.ManageJar(j.id)) }) {
                Text(j.name, style = MaterialTheme.typography.labelLarge, color = extra.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(money(j.balance, cur), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold, maxLines = 1)
            }
            RoundIcon(Icons.Outlined.Remove, "Take money out of ${j.name}") { ui.sheet(Sheet.JarMoney(j.id, TxnType.OUT)) }
            Spacer(Modifier.width(10.dp))
            RoundIcon(Icons.Outlined.Add, "Add money to ${j.name}", ink = true) { ui.sheet(Sheet.JarMoney(j.id, TxnType.IN)) }
        }
    }
}

/**
 * The last page of the stage: a round plus. When you land on it, it grows into a squircle card where
 * you name a new jar, pick its look and say what's already in it.
 */
@Composable
internal fun NewJarStage(data: AppData, active: Boolean, startOpen: Boolean = false, onMade: (String) -> Unit) {
    val ui = LocalUi.current
    val feel = rememberFeel()
    val cur = data.settings.currency
    var open by remember { mutableStateOf(startOpen) }
    LaunchedEffect(active) { if (active) { delay(180); open = true } else if (!startOpen) open = false }
    val m by animateFloatAsState(if (open) 1f else 0f, spring(dampingRatio = 0.8f, stiffness = 240f), label = "newJarMorph")
    var name by remember { mutableStateOf("") }
    var shape by remember { mutableStateOf(if (Ranks.shapeUnlocked(data, JarShape.BOTTLE)) JarShape.BOTTLE else JarShape.JAR) }
    var start by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val small = 92.dp
        val sq = SquircleShape(m)
        Box(
            Modifier.size(lerp(small, maxWidth, m), lerp(small, maxHeight, m))
                .lift(sq, 14.dp, glow = MaterialTheme.colorScheme.primary).clip(sq).background(WarmBrush)
                .then(if (m < 0.05f) Modifier.pressable(scaleTo = 0.9f) { open = true } else Modifier),
        ) {
            Icon(Icons.Outlined.Add, if (m < 0.5f) "Add another jar" else null, tint = Color.White,
                modifier = Modifier.align(Alignment.Center).size(40.dp).graphicsLayer { alpha = (1f - m * 2.5f).coerceIn(0f, 1f); rotationZ = m * 90f })
            if (m > 0.5f) OnWarm {
                Column(
                    Modifier.fillMaxSize().graphicsLayer { alpha = ((m - 0.5f) / 0.5f).coerceIn(0f, 1f) }
                        .verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 14.dp),
                ) {
                    Text("Another jar", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold)
                    Text("For a club or class fund. Kept apart from yours.",
                        style = MaterialTheme.typography.bodySmall, color = extra.muted, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 2.dp, bottom = 10.dp))
                    Field(name, { name = it.take(24); error = null }, "Name")
                    Spacer(Modifier.height(8.dp))
                    ShapePicker(shape, LidStyle.ORANGE, data, compact = true) { shape = it }
                    Spacer(Modifier.height(8.dp))
                    Field(start, { start = it; error = null }, "Already in it", number = true, prefix = cur)
                    error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = extra.warn, modifier = Modifier.padding(top = 6.dp)) }
                    Spacer(Modifier.height(10.dp))
                    PrimaryButton("Make jar", Modifier.fillMaxWidth(), enabled = name.isNotBlank()) {
                        val err = Repo.addOtherJar(name, shape, start.toAmount())
                        if (err != null) { error = err; feel.error() }
                        else {
                            feel.success()
                            val made = Repo.data.value.otherJars.lastOrNull()
                            ui.toast("${made?.name ?: name.trim()} is ready")
                            name = ""; start = ""; error = null
                            made?.let { onMade(it.id) }
                        }
                    }
                }
            }
        }
    }
}

/** Add money to, or take it out of, another jar. Your own jar isn't touched. */
@Composable
internal fun JarMoneyForm(s: Sheet.JarMoney, data: AppData) {
    val ui = LocalUi.current
    val j = data.otherJars.find { it.id == s.jarId } ?: return
    val cur = data.settings.currency
    val out = s.type == TxnType.OUT
    var amount by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    FormTitle(if (out) "Take out of ${j.name}" else "Add to ${j.name}", "It has ${money(j.balance, cur)}. Your own jar isn't touched.")
    Field(amount, { amount = it }, "Amount", number = true, prefix = cur)
    FieldLabel("Quick amounts")
    ChoiceRow(listOf(20.0, 50.0, 100.0, 500.0, 1000.0), amount.toAmount(), { money(it, cur, false) }) { amount = it.plain() }
    Spacer(Modifier.height(12.dp))
    Field(note, { note = it.take(60) }, if (out) "What for? (optional)" else "From who? (optional)")
    val short = out && amount.toAmount().cents() > j.balanceCents()
    if (short) Text("That's more than ${j.name} has.", style = MaterialTheme.typography.bodySmall, color = extra.negative, modifier = Modifier.padding(top = 6.dp))
    FormActions(if (out) "Take out" else "Add", amount.toAmount() > 0 && !short, sound = if (out) Feel.Kind.SELECT else Feel.Kind.SAVE, run = {
        Repo.addJarEntry(j.id, s.type, amount.toAmount(), note) ?: run {
            ui.toast(if (out) "Took ${money(amount.toAmount(), cur)} out of ${j.name}" else "Added ${money(amount.toAmount(), cur)} to ${j.name}")
            null
        }
    })
}

/** Another jar's records (undo a mistake with a correcting record), its look, and delete. */
@Composable
internal fun ManageJarForm(s: Sheet.ManageJar, data: AppData) {
    val ui = LocalUi.current
    val feel = rememberFeel()
    val j = data.otherJars.find { it.id == s.jarId } ?: return
    val cur = data.settings.currency
    var name by remember { mutableStateOf(j.name) }
    var shape by remember { mutableStateOf(j.shape) }
    var lid by remember { mutableStateOf(j.lid) }
    var full by remember { mutableStateOf(j.full.plain()) }
    val (inM, outM) = remember(j) { j.monthFlow() }
    FormTitle(j.name, "${money(j.balance, cur)} now · this month +${money(inM, cur, false)} in, −${money(outM, cur, false)} out")
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        PrimaryButton("Add money", Modifier.weight(1f)) { ui.sheet(Sheet.JarMoney(j.id, TxnType.IN)) }
        GhostButton("Take out", Modifier.weight(1f)) { ui.sheet(Sheet.JarMoney(j.id, TxnType.OUT)) }
    }
    FieldLabel("Records")
    if (j.entries.isEmpty()) {
        Text(if (j.opening > 0) "Started with ${money(j.opening, cur)}. Nothing added or taken out yet." else "Nothing added or taken out yet.",
            style = MaterialTheme.typography.bodyMedium, color = extra.muted)
    } else {
        var all by remember { mutableStateOf(false) }
        var pending by remember { mutableStateOf<String?>(null) }
        val rev = j.reversedIds()
        val shown = if (all) j.entries else j.entries.take(8)
        ListCard {
            shown.forEachIndexed { i, e ->
                if (i > 0) Hairline(56.dp)
                val undone = e.id in rev
                val canUndo = !undone && e.reversalOf == null
                ListRow(
                    e.note.ifBlank { if (e.type == TxnType.IN) "Added" else "Taken out" },
                    e.epochDay.ago().replaceFirstChar { it.uppercase() } + if (undone) " · undone" else "",
                    (if (e.type == TxnType.IN) "+" else "−") + money(e.amount, cur),
                    trailingColor = when { undone -> extra.muted; e.type == TxnType.IN -> extra.positive; else -> MaterialTheme.colorScheme.onSurface },
                    leading = { TxnIcon(e.type) },
                    onClick = if (canUndo) ({ pending = if (pending == e.id) null else e.id }) else null,
                )
                if (pending == e.id) Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), horizontalArrangement = Arrangement.End) {
                    GhostButton("Undo this record") {
                        val err = Repo.reverseJarEntry(j.id, e.id)
                        if (err != null) { feel.error(); ui.toast(err) } else { feel.select(); ui.toast("Undone with a correcting record") }
                        pending = null
                    }
                }
            }
        }
        if (!all && j.entries.size > shown.size) GhostButton("Show all ${j.entries.size}", Modifier.fillMaxWidth().padding(top = 8.dp)) { all = true }
    }
    FieldLabel("Look")
    Field(name, { name = it.take(24) }, "Name")
    Spacer(Modifier.height(10.dp))
    ShapePicker(shape, lid, data) { shape = it }
    FieldLabel(if (shape.isBottle) "Cap" else "Lid")
    ChoiceRow(LidStyle.values().toList(), lid, { it.label }) { lid = it }
    Spacer(Modifier.height(10.dp))
    Field(full, { full = it }, "Full at", number = true, prefix = cur)
    Text("Deleting removes ${j.name} and all its records. Your own jar isn't touched.",
        style = MaterialTheme.typography.bodySmall, color = extra.muted, modifier = Modifier.padding(top = 14.dp))
    FormActions("Save", name.isNotBlank() && full.toAmount() > 0,
        onSave = { Repo.editOtherJar(j.id, name, shape, lid, full.toAmount()) },
        onDelete = { Repo.deleteOtherJar(j.id); ui.toast("${j.name} deleted") })
}
