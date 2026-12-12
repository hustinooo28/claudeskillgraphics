package app.bitz.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddAPhoto
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.material.icons.outlined.IosShare
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.bitz.LocalUi
import app.bitz.Route
import app.bitz.cart.CartPhotos
import app.bitz.data.*
import kotlinx.coroutines.launch
import kotlin.random.Random

// ---------- the receipt look ----------

private val Paper = Color(0xFFFFFBF4)
private val PaperInk = Color(0xFF3B2416)
private val PaperMuted = Color(0xFF8A6A55)
private val Mono = FontFamily.Monospace

private fun mono(size: Int, bold: Boolean = false) =
    TextStyle(fontFamily = Mono, fontSize = size.sp, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal, color = PaperInk, letterSpacing = 0.3.sp)

/**
 * Receipt paper: torn zigzag edges top and bottom, faint creases from being crumpled in a pocket,
 * tilted a hair.
 * [crumple] (0..1) balls it up: it squeezes, turns and its folds deepen. When [capture] is given, the
 * receipt is also recorded there (unturned), so it can be shared as a picture.
 */
@Composable
fun Receipt(
    modifier: Modifier = Modifier, crumple: Float = 0f, seed: Int = 3,
    capture: androidx.compose.ui.graphics.layer.GraphicsLayer? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val creases = remember(seed) {
        val r = Random(seed)
        List(14) { FloatArray(4) { r.nextFloat() } }
    }
    Column(
        modifier.fillMaxWidth()
            .graphicsLayer {
                val c = crumple
                rotationZ = -0.8f + 38f * c
                scaleX = 1f - 0.78f * c
                scaleY = 1f - 0.84f * c
                translationY = -size.height * 0.9f * c * c
                alpha = 1f - (c - 0.7f).coerceAtLeast(0f) / 0.3f
            }
            .then(if (capture != null) Modifier.drawWithContent {
                capture.record { this@drawWithContent.drawContent() }
                drawLayer(capture)
            } else Modifier)
            .drawBehind {
                val tooth = 9.dp.toPx(); val depth = 5.dp.toPx()
                val w = size.width; val h = size.height
                val n = (w / tooth).toInt().coerceAtLeast(4)
                val step = w / n
                val p = Path().apply {
                    moveTo(0f, depth)
                    for (i in 0 until n) { lineTo(step * i + step / 2, 0f); lineTo(step * (i + 1), depth) }
                    lineTo(w, h - depth)
                    for (i in n - 1 downTo 0) { lineTo(step * i + step / 2, h); lineTo(step * i, h - depth) }
                    close()
                }
                translate(2.dp.toPx(), 4.dp.toPx()) { drawPath(p, Color(0x22B23A00)) }
                drawPath(p, Paper)
                // Creases: pairs of light and dark lines across the paper, deeper as it's crumpled.
                val k = 0.5f + crumple * 2.5f
                creases.forEach { c ->
                    val a = Offset(c[0] * w, c[1] * h); val b = Offset(c[2] * w, c[3] * h)
                    drawLine(Color(0xFF8A5A3A).copy(alpha = (0.05f * k).coerceAtMost(0.4f)), a, b, 1.2f.dp.toPx())
                    drawLine(Color.White.copy(alpha = 0.7f), a + Offset(0f, 1.2f.dp.toPx()), b + Offset(0f, 1.2f.dp.toPx()), 1f.dp.toPx())
                }
                // A soft fold shadow down one side.
                drawRect(androidx.compose.ui.graphics.Brush.horizontalGradient(
                    0f to Color.Transparent, 0.62f to Color.Transparent, 0.64f to Color(0x0F6B3A1A), 0.8f to Color.Transparent),
                    topLeft = Offset(0f, depth), size = androidx.compose.ui.geometry.Size(w, h - depth * 2))
            }
            .padding(horizontal = 22.dp, vertical = 26.dp),
        content = content,
    )
}

/** A round "Share" pill under a receipt: the receipt goes out as a picture through Android's share sheet. */
@Composable
fun ShareReceiptButton(layer: androidx.compose.ui.graphics.layer.GraphicsLayer, title: String, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val ui = LocalUi.current
    val feel = rememberFeel()
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    Row(
        modifier.clip(CircleShape).border(1.5.dp, MaterialTheme.colorScheme.primary, CircleShape)
            .pressable(enabled = !busy, scaleTo = 0.94f) {
                busy = true
                scope.launch {
                    val ok = runCatching {
                        val img = layer.toImageBitmap().asAndroidBitmap()
                        app.bitz.cart.ShareReceipt.share(ctx, img.copy(android.graphics.Bitmap.Config.ARGB_8888, false), title)
                    }.getOrDefault(false)
                    busy = false
                    if (!ok) { feel.error(); ui.toast("Couldn't make the picture. Try again.") }
                }
            }
            .padding(horizontal = 18.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.IosShare, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(8.dp))
        Text("Share", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
    }
}

/** A dashed rule across the receipt. */
@Composable
fun ReceiptRule(modifier: Modifier = Modifier) = Canvas(modifier.fillMaxWidth().padding(vertical = 10.dp).height(1.dp)) {
    drawLine(PaperMuted.copy(alpha = 0.6f), Offset(0f, 0f), Offset(size.width, 0f), 1.dp.toPx(),
        pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx())))
}

/** ITEM ......... ₱120.00 — the name on the left, dots across, the amount flush right. */
@Composable
fun ReceiptLine(left: String, right: String, bold: Boolean = false, modifier: Modifier = Modifier, color: Color = PaperInk) {
    Row(modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.Bottom) {
        // The name, then dots filling whatever is left, so every amount ends at the right edge.
        BoxWithConstraints(Modifier.weight(1f)) {
            val cap = maxWidth * 0.8f
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                Text(left.uppercase(), style = mono(13, bold).copy(color = color), maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = cap))
                Canvas(Modifier.weight(1f).padding(horizontal = 6.dp).height(10.dp)) {
                    drawLine(PaperMuted.copy(alpha = 0.5f), Offset(0f, size.height - 2f), Offset(size.width, size.height - 2f), 1.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(1.5f.dp.toPx(), 3.dp.toPx())))
                }
            }
        }
        Text(right, style = mono(13, bold).copy(color = color, textAlign = TextAlign.End), maxLines = 1)
    }
}

/** A barcode at the bottom, drawn from [seed] so every receipt's is its own. */
@Composable
fun Barcode(seed: String, modifier: Modifier = Modifier) = Canvas(modifier.fillMaxWidth().height(34.dp).padding(horizontal = 30.dp)) {
    val r = Random(seed.hashCode())
    var x = 0f
    val unit = 1.6f.dp.toPx()
    while (x < size.width) {
        val bw = unit * (1 + r.nextInt(3))
        if (r.nextBoolean()) drawRect(PaperInk, Offset(x, 0f), androidx.compose.ui.geometry.Size(bw, size.height))
        x += bw
    }
}

@Composable
private fun ReceiptHeader(title: String, sub: String) {
    Text(title, style = mono(17, bold = true).copy(letterSpacing = 3.sp, textAlign = TextAlign.Center), modifier = Modifier.fillMaxWidth())
    Text(sub.uppercase(), style = mono(11).copy(color = PaperMuted, textAlign = TextAlign.Center), modifier = Modifier.fillMaxWidth().padding(top = 3.dp))
}

private fun pesos(cents: Long, cur: String) = money(cents.pesos(), cur, true)

// ---------- add to cart ----------

/**
 * Add to cart in two steps. First a plain sheet: the picture (an emoji, or upload a photo whose
 * background is cut away on the phone), what it is, the price, and two chips for the day and
 * whether it comes from the jar. Then the receipt, with the picture on it: nothing is saved until
 * you confirm. Taking it from the jar logs one spend, saved first; then the receipt balls up and
 * drops into the cart.
 */
@Composable
internal fun AddToCartForm(data: AppData, startName: String = "", startPrice: String = "", startReview: Boolean = false) {
    val ui = LocalUi.current
    val ctx = LocalContext.current
    val close = LocalClose.current
    val feel = rememberFeel()
    val scope = rememberCoroutineScope()
    val cur = data.settings.currency
    val now = today()
    val ws = weekStartOf(now)
    val id = rememberSaveable { newId() }
    var nameText by rememberSaveable { mutableStateOf(startName) }
    var priceText by rememberSaveable { mutableStateOf(startPrice) }
    var picked by rememberSaveable { mutableStateOf<String?>(null) }
    var photo by rememberSaveable { mutableStateOf<String?>(null) }
    var day by rememberSaveable { mutableLongStateOf(now) }
    var spend by rememberSaveable { mutableStateOf(true) }
    var library by rememberSaveable { mutableStateOf(false) }
    var days by rememberSaveable { mutableStateOf(false) }
    var review by rememberSaveable { mutableStateOf(startReview) }
    var busy by remember { mutableStateOf(false) }
    var saved by remember { mutableStateOf(false) }
    val crumple = remember { Animatable(0f) }
    // "milk tea 120" typed into the name with no price: the number becomes the price.
    val split = remember(nameText) { parseCartEntry(nameText) }
    val typed = priceText.toBigDecimalOrNull()?.takeIf { it.signum() > 0 && it.scale() <= 2 }
    val price = typed ?: if (priceText.isBlank()) split.second else null
    val name = (if (typed == null && priceText.isBlank() && split.second != null) split.first else nameText).trim()
    val emoji = picked ?: suggestEmoji(name)
    val pc = price?.movePointRight(2)?.toLong() ?: 0L
    val after = data.jar.balance.cents() - pc

    // A picture picked but not kept (the sheet closed without adding): delete it.
    DisposableEffect(Unit) { onDispose { if (!saved) CartPhotos.delete(ctx, photo) } }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        busy = true
        scope.launch {
            val old = photo
            val file = CartPhotos.import(ctx, uri, id + "_" + System.currentTimeMillis())
            busy = false
            if (file == null) { feel.error(); ui.toast("Couldn't read that photo. Try another, or pick an emoji."); return@launch }
            if (old != null && old != file) CartPhotos.delete(ctx, old)
            photo = file
            library = false
            feel.select()
        }
    }
    fun upload() = picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))

    val preview = CartItem(id = id, name = name.ifBlank { "Item" }, emoji = emoji, photo = photo, price = price?.toDouble(), epochDay = day)

    // Step 2: the receipt, picture and all. Confirm to put it in the cart.
    if (review) {
        Receipt(crumple = crumple.value, seed = id.hashCode()) {
            ReceiptHeader("BITZ · CART", java.time.LocalDate.ofEpochDay(day).dayOfWeek.toString().take(3) + " · " + day.pretty())
            ReceiptRule()
            Box(Modifier.fillMaxWidth().padding(vertical = 6.dp), contentAlignment = Alignment.Center) { CartSticker(preview, 120.dp) }
            ReceiptRule()
            ReceiptLine(name.ifBlank { "Item" }, if (pc > 0) pesos(pc, cur) else "—", bold = true)
            if (spend && pc > 0) {
                ReceiptLine("From", data.jar.name)
                ReceiptLine("Jar after", pesos(after, cur), color = if (after < 0) Palette.Burnt else PaperInk)
            }
            Barcode(id, Modifier.padding(top = 12.dp))
        }
        Spacer(Modifier.height(18.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            GhostButton("Edit", Modifier.weight(0.4f)) { review = false }
            SubmitButton(
                "Add to cart", Modifier.weight(0.6f), enabled = !busy, sound = Feel.Kind.THUD,
                onDone = {
                    scope.launch {
                        // The receipt balls up and is tossed into the cart.
                        if (Motion.entrance) crumple.animateTo(1f, tween(520, easing = FastOutSlowInEasing))
                        CartUi.added++
                        close()
                    }
                },
            ) {
                val item = CartItem(id = id, name = name, emoji = emoji, photo = photo, price = price?.toDouble(), epochDay = day,
                    minute = if (day == now) java.time.LocalTime.now().let { it.hour * 60 + it.minute } else null)
                Repo.addToCart(item, spend).also { if (it == null) saved = true }
            }
        }
        return
    }

    // Step 1: the picture, name and price.
    FormTitle("Add to cart")
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(76.dp).clip(RoundedCornerShape(20.dp)).background(extra.panel)
                .pressable(enabled = !busy, scaleTo = 0.92f) { library = !library }
                .semantics { contentDescription = "Change the picture" },
            contentAlignment = Alignment.Center,
        ) {
            if (busy) CircularProgressIndicator(color = MaterialTheme.colorScheme.primary, strokeWidth = 2.5.dp, modifier = Modifier.size(22.dp))
            else CartSticker(preview, 64.dp)
        }
        Spacer(Modifier.width(10.dp))
        // Upload first, then emoji: the best guess for the name leads.
        Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f))
                .pressable(enabled = !busy, scaleTo = 0.85f) { if (photo != null) { CartPhotos.delete(ctx, photo); photo = null } else upload() }
                .semantics { contentDescription = if (photo != null) "Remove the photo" else "Upload a photo" }, contentAlignment = Alignment.Center) {
                Icon(if (photo != null) Icons.Outlined.Close else Icons.Outlined.AddAPhoto, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
            }
            val guess = suggestEmoji(name)
            (listOf(guess) + cartEmojis.filter { it != guess }).take(12).forEach { e ->
                val on = e == emoji && photo == null
                Text(e, fontSize = 24.sp, modifier = Modifier.size(44.dp).clip(RoundedCornerShape(12.dp))
                    .background(if (on) MaterialTheme.colorScheme.primary.copy(alpha = 0.18f) else Color.Transparent)
                    .then(if (on) Modifier.border(1.5.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(12.dp)) else Modifier)
                    .pressable(scaleTo = 0.85f, feedback = { it.select() }) { picked = e; if (photo != null) { CartPhotos.delete(ctx, photo); photo = null } }
                    .wrapContentSize(Alignment.Center))
            }
            Box(Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(extra.panel).pressable(scaleTo = 0.85f) { library = !library }
                .semantics { contentDescription = "All emoji" }, contentAlignment = Alignment.Center) {
                Icon(Icons.Outlined.Search, null, tint = extra.muted, modifier = Modifier.size(20.dp))
            }
        }
    }
    androidx.compose.animation.AnimatedVisibility(library) {
        EmojiLibrary(
            selected = emoji, hasPhoto = photo != null,
            onEmoji = { picked = it; if (photo != null) { CartPhotos.delete(ctx, photo); photo = null }; library = false },
            onPhoto = { upload() },
            onRemovePhoto = { CartPhotos.delete(ctx, photo); photo = null },
        )
    }
    Spacer(Modifier.height(14.dp))
    SmartEntry(nameText, { nameText = it.take(40) })
    Spacer(Modifier.height(10.dp))
    Field(priceText, { priceText = it.take(10) }, "Price", number = true, prefix = cur)
    // Two quiet choices, each one tap: which day, and whether it comes out of the jar.
    Row(Modifier.fillMaxWidth().padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        AppChip(if (day == now) "Today" else java.time.LocalDate.ofEpochDay(day).dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.getDefault()),
            on = days, icon = Icons.Outlined.Event) { days = !days }
        AppChip(if (spend) "From ${data.jar.name}" else "Not from jar", on = spend, icon = if (spend) Icons.Outlined.Check else Icons.Outlined.Close,
            modifier = Modifier.weight(1f, fill = false)) { spend = !spend; feel.select() }
    }
    androidx.compose.animation.AnimatedVisibility(days) {
        Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (k in 0..6) {
                val d = ws + k
                val ok = d <= now
                val on = d == day
                Box(
                    Modifier.weight(1f).height(38.dp).clip(RoundedCornerShape(12.dp))
                        .background(if (on) MaterialTheme.colorScheme.primary else extra.panel)
                        .pressable(enabled = ok, scaleTo = 0.9f, feedback = { it.select() }) { day = d; days = false }
                        .semantics { contentDescription = java.time.LocalDate.ofEpochDay(d).dayOfWeek.toString().lowercase() + if (d == now) ", today" else "" },
                    contentAlignment = Alignment.Center,
                ) {
                    Text("MTWTFSS"[k].toString(), style = MaterialTheme.typography.labelLarge,
                        color = if (on) MaterialTheme.colorScheme.onPrimary else if (ok) MaterialTheme.colorScheme.onSurface else extra.muted.copy(alpha = 0.4f))
                }
            }
        }
    }
    if (spend && priceText.isNotBlank() && typed == null) Text("That price doesn't look right.", style = MaterialTheme.typography.bodySmall,
        color = extra.negative, modifier = Modifier.padding(top = 10.dp))
    else if (spend && after < 0) Text("More than what's in your jar (${pesos(data.jar.balance.cents(), cur)}).", style = MaterialTheme.typography.bodySmall,
        color = extra.negative, modifier = Modifier.padding(top = 10.dp))
    Spacer(Modifier.height(20.dp))
    PrimaryButton("Next", Modifier.fillMaxWidth(), enabled = name.isNotBlank() && !busy && (if (spend) pc > 0 else priceText.isBlank() || typed != null)) {
        feel.select(); library = false; days = false; review = true
    }
}

/** What was bought. Focused when the sheet opens. */
@Composable
private fun SmartEntry(value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier) {
    val focus = remember { androidx.compose.ui.focus.FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    androidx.compose.material3.TextField(
        value = value, onValueChange = onChange, singleLine = true,
        label = { Text("What did you buy?") },
        keyboardOptions = KeyboardOptions(capitalization = androidx.compose.ui.text.input.KeyboardCapitalization.Sentences),
        shape = RoundedCornerShape(18.dp),
        colors = androidx.compose.material3.TextFieldDefaults.colors(
            focusedContainerColor = extra.panel, unfocusedContainerColor = extra.panel,
            focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
            focusedLabelColor = MaterialTheme.colorScheme.primary, cursorColor = MaterialTheme.colorScheme.primary,
        ),
        modifier = modifier.fillMaxWidth().focusRequester(focus).semantics { contentDescription = "What did you buy" },
    )
}

@Composable
private fun AppChip(text: String, on: Boolean, modifier: Modifier = Modifier, icon: androidx.compose.ui.graphics.vector.ImageVector? = null, onClick: () -> Unit) {
    Row(
        modifier.clip(CircleShape).background(if (on) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f) else extra.panel)
            .pressable(scaleTo = 0.93f, feedback = { it.select() }, onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(icon, null, Modifier.padding(end = 6.dp).size(16.dp), tint = if (on) MaterialTheme.colorScheme.primary else extra.muted)
        Text(text, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
            color = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
    }
}

/**
 * Every cart emoji, in groups, with a search box: "tsinelas", "grab", "load". A photo button sits
 * first in the grid.
 */
@Composable
private fun EmojiLibrary(selected: String, hasPhoto: Boolean, onEmoji: (String) -> Unit, onPhoto: () -> Unit, onRemovePhoto: () -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    var group by rememberSaveable { mutableIntStateOf(-1) }
    val shown = remember(query, group) {
        when {
            query.isNotBlank() -> searchEmoji(query)
            group >= 0 -> emojiLibrary[group].items.map { it.emoji }.distinct()
            else -> allCartEmojis
        }
    }
    val primary = MaterialTheme.colorScheme.primary
    Column(Modifier.padding(top = 12.dp).fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(extra.panel).padding(10.dp)) {
        BasicTextField(
            query, { query = it.take(30) }, singleLine = true,
            textStyle = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface), cursorBrush = SolidColor(primary),
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Search emoji" },
            decorationBox = { inner ->
                Row(Modifier.fillMaxWidth().clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainer).padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Search, null, Modifier.size(16.dp), tint = extra.muted)
                    Box(Modifier.padding(start = 8.dp).weight(1f)) {
                        if (query.isEmpty()) Text("Search: shoes, load, grab…", style = MaterialTheme.typography.bodyMedium, color = extra.muted)
                        inner()
                    }
                }
            },
        )
        if (query.isBlank()) Row(Modifier.padding(top = 8.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            AppChip("All", group == -1) { group = -1 }
            emojiLibrary.forEachIndexed { i, g -> AppChip(g.name, group == i) { group = i } }
        }
        androidx.compose.foundation.lazy.grid.LazyVerticalGrid(
            androidx.compose.foundation.lazy.grid.GridCells.Adaptive(44.dp),
            Modifier.padding(top = 8.dp).fillMaxWidth().height(200.dp),
        ) {
            item {
                Box(Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).pressable(scaleTo = 0.85f) { if (hasPhoto) onRemovePhoto() else onPhoto() }
                    .semantics { contentDescription = if (hasPhoto) "Remove the photo" else "Use a photo" }, contentAlignment = Alignment.Center) {
                    Icon(if (hasPhoto) Icons.Outlined.Close else Icons.Outlined.AddAPhoto, null, tint = primary, modifier = Modifier.size(22.dp))
                }
            }
            items(shown.size) { i ->
                val e = shown[i]
                val on = e == selected && !hasPhoto
                Text(e, fontSize = 24.sp, modifier = Modifier.size(44.dp).clip(RoundedCornerShape(12.dp))
                    .background(if (on) primary.copy(alpha = 0.18f) else Color.Transparent)
                    .then(if (on) Modifier.border(1.5.dp, primary, RoundedCornerShape(12.dp)) else Modifier)
                    .pressable(scaleTo = 0.85f, feedback = { it.select() }) { onEmoji(e) }
                    .wrapContentSize(Alignment.Center))
            }
        }
        if (shown.isEmpty()) Text("Nothing for “$query”. Try another word.", style = MaterialTheme.typography.bodySmall, color = extra.muted)
    }
}

// ---------- one item ----------

/** One thing in the cart: its picture, price and day; take it out (and give the money back, if it was a spend). */
@Composable
internal fun CartItemForm(s: Sheet.CartItem, data: AppData) {
    val ctx = LocalContext.current
    val close = LocalClose.current
    val cur = data.settings.currency
    val item = data.cart.find { it.id == s.id }
    if (item == null) {
        FormTitle("Already gone", "This item isn't in the cart any more.")
        GhostButton("Close", Modifier.fillMaxWidth()) { close() }
        return
    }
    val price = data.priceCents(item)
    val txn = item.txnId?.let { id -> data.txns.find { it.id == id } }
    val refundable = txn != null && Repo.canDelete(txn) && txn.id !in data.reversedTxnIds()
    val archived = item.archived()
    val shot = rememberGraphicsLayer()
    Receipt(seed = item.id.hashCode(), capture = shot) {
        ReceiptHeader(item.name.uppercase(), java.time.LocalDate.ofEpochDay(item.epochDay).dayOfWeek.toString().take(3) + " · " + item.epochDay.pretty())
        ReceiptRule()
        ReceiptLine("Price", price?.let { pesos(it, cur) } ?: "—", bold = true)
        ReceiptLine("Paid from", if (txn != null) data.jar.name else "Not logged")
        if (archived) ReceiptLine("Cart", "Archived")
    }
    Box(Modifier.fillMaxWidth().padding(top = 14.dp), contentAlignment = Alignment.Center) { ShareReceiptButton(shot, "Share") }
    Spacer(Modifier.height(18.dp))
    if (archived) {
        Text("This was in an earlier week's cart. It's kept for the calendar.", style = MaterialTheme.typography.bodyMedium, color = extra.muted,
            textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        return
    }
    val done = { CartPhotos.delete(ctx, item.photo); close() }
    if (refundable) {
        SubmitButton("Take out · ${money(txn!!.amount, cur, false)} back to jar", sound = Feel.Kind.COIN, onDone = done) {
            Repo.removeFromCart(item.id, alsoSpend = true)
        }
        Spacer(Modifier.height(10.dp))
        GhostButton("Take out, keep the spend", Modifier.fillMaxWidth()) {
            if (Repo.removeFromCart(item.id, alsoSpend = false) == null) done()
        }
    } else {
        SubmitButton("Take out of cart", sound = Feel.Kind.SELECT, onDone = done) { Repo.removeFromCart(item.id, alsoSpend = false) }
        if (txn != null) Text("Its spend is part of your loan ledger, so it stays.", style = MaterialTheme.typography.bodySmall, color = extra.muted,
            textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
    }
}

// ---------- a day on the calendar ----------

/**
 * A day from the streak calendar, printed as a receipt: what was spent, saved and paid to loans that
 * day and that week, and the week's cart. Today also carries the streak check-in.
 */
@Composable
internal fun DayForm(s: Sheet.Day, data: AppData) {
    val ui = LocalUi.current
    val close = LocalClose.current
    val feel = rememberFeel()
    val cur = data.settings.currency
    val now = today()
    val sum = remember(data, s.day) { data.daySummary(s.day, now) }
    val kept = remember(data) { Streaks.activeDays(data) }.contains(s.day)
    val date = java.time.LocalDate.ofEpochDay(s.day)
    val shot = rememberGraphicsLayer()
    // That week's whole basket, with everything that went in it. Tap an item to see it.
    if (sum.items.isNotEmpty()) {
        Row(Modifier.fillMaxWidth().padding(bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("That week's cart", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Text(pesos(data.cartTotalCents(sum.items), cur), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        }
        CartBasket(data, sum.items, true, Modifier.fillMaxWidth().height(240.dp)) { ui.sheet(Sheet.CartItem(it.id)) }
        Spacer(Modifier.height(16.dp))
    }
    Receipt(seed = s.day.toInt(), capture = shot) {
        ReceiptHeader(
            date.dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.getDefault()).uppercase() + " · " + s.day.pretty().uppercase(),
            "Week of ${sum.weekStart.pretty()} – ${(sum.weekStart + 6).pretty()}" + if (sum.archived) " · archived" else "",
        )
        ReceiptRule()
        Text(if (s.day == now) "TODAY" else "THIS DAY", style = mono(11, true).copy(color = PaperMuted))
        ReceiptLine("Spent", pesos(sum.spentCents, cur))
        ReceiptLine("Saved", pesos(sum.savedCents, cur))
        ReceiptLine("Loans paid", pesos(sum.loansCents, cur))
        ReceiptLine("Streak", if (kept) "KEPT ✓" else if (s.day == now) "NOT YET" else "—", bold = kept)
        Spacer(Modifier.height(8.dp))
        Text("THAT WEEK", style = mono(11, true).copy(color = PaperMuted))
        ReceiptLine("Spent", pesos(sum.weekSpentCents, cur))
        ReceiptLine("Saved", pesos(sum.weekSavedCents, cur))
        ReceiptLine("Loans paid", pesos(sum.weekLoansCents, cur))
        ReceiptRule()
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("CART (${sum.items.size})", style = mono(13, true), modifier = Modifier.weight(1f))
            if (sum.items.isNotEmpty()) Text(pesos(data.cartTotalCents(sum.items), cur), style = mono(13, true))
        }
        if (sum.items.isEmpty()) Text("NOTHING IN THE CART THAT WEEK", style = mono(11).copy(color = PaperMuted), modifier = Modifier.padding(top = 6.dp))
        else {
            Spacer(Modifier.height(4.dp))
            // One line per item, like a till receipt. Tap a line to see the item.
            sum.items.forEach { item ->
                ReceiptLine(item.name, data.priceCents(item)?.let { pesos(it, cur) } ?: "—", bold = item.epochDay == s.day,
                    modifier = Modifier.pressable(scaleTo = 0.97f) { ui.sheet(Sheet.CartItem(item.id)) })
            }
        }
        ReceiptRule()
        Barcode("day${s.day}", Modifier.padding(top = 4.dp))
    }
    Box(Modifier.fillMaxWidth().padding(top = 14.dp), contentAlignment = Alignment.Center) { ShareReceiptButton(shot, "Share my day") }
    Spacer(Modifier.height(18.dp))
    if (s.day == now) TodayStreakAction(data, feel, ui, close)
    if (sum.weekStart == weekStartOf(now)) {
        Spacer(Modifier.height(10.dp))
        GhostButton("Add something to this week's cart", Modifier.fillMaxWidth()) { ui.sheet(Sheet.AddToCart) }
    }
}

/**
 * Today and the streak: it counts by itself once today's goal is met (nothing to tap). Says what's
 * left, and lets you change the goal. Weekly loan payments don't come into it.
 */
@Composable
internal fun TodayStreakAction(data: AppData, feel: FeelHandle, ui: app.bitz.Ui, close: () -> Unit, line: Boolean = true) {
    val now = today()
    val done = Streaks.doneToday(data, now) || Streaks.goalMet(data, now)
    if (line) {
        Text(streakToday(data, now), style = MaterialTheme.typography.bodyMedium,
            color = if (done) MaterialTheme.colorScheme.primary else extra.muted, fontWeight = if (done) FontWeight.Bold else null,
            textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(10.dp))
    }

    GhostButton("Change daily goal", Modifier.fillMaxWidth()) { feel.select(); close(); ui.sheet(Sheet.StreakGoal) }
}

/** One line on today's streak goal: done, resting, or what's left to do. */
fun streakToday(data: AppData, now: Long = today()): String {
    val cur = data.settings.currency
    val target = Streaks.saveTarget(data)
    return when {
        Streaks.doneToday(data, now) || Streaks.goalMet(data, now) -> "Today counts ✓"
        Streaks.restDay(data, now) -> "No allowance today. Your streak rests."
        Streaks.openDay(data, now) -> "Open Bitz today and it counts. No allowance needed."
        target != null -> {
            val saved = Streaks.savedCentsOn(data, now).coerceAtLeast(0) / 100.0
            "Save ${money(target - saved, cur, false)} more to a goal today and it counts by itself" +
                if (saved > 0) " (${money(saved, cur, false)} of ${money(target, cur, false)} so far)." else "."
        }
        else -> "Add, spend or save anything in your jar today and it counts by itself."
    }
}

/** The goal in a few words, for "… to keep your streak". */
fun streakGoalShort(data: AppData): String =
    Streaks.saveTarget(data)?.let { "Save ${money(it, data.settings.currency, false)} today" } ?: "Update your jar today"
