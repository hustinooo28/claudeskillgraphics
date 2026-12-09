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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
 * Add to cart, as a receipt: a photo (its background is cut away on the phone) or an emoji, a
 * name, an optional price and the day. Taking it from the jar logs one spend, saved before the
 * receipt crumples up and drops into the cart.
 */
@Composable
internal fun AddToCartForm(data: AppData) {
    val ui = LocalUi.current
    val ctx = LocalContext.current
    val close = LocalClose.current
    val feel = rememberFeel()
    val scope = rememberCoroutineScope()
    val cur = data.settings.currency
    val now = today()
    val ws = weekStartOf(now)
    val id = rememberSaveable { newId() }
    var name by rememberSaveable { mutableStateOf("") }
    var price by rememberSaveable { mutableStateOf("") }
    var picked by rememberSaveable { mutableStateOf<String?>(null) }
    var photo by rememberSaveable { mutableStateOf<String?>(null) }
    var day by rememberSaveable { mutableLongStateOf(now) }
    var spend by rememberSaveable { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var saved by remember { mutableStateOf(false) }
    val crumple = remember { Animatable(0f) }
    val emoji = picked ?: suggestEmoji(name)
    val p = price.toAmount()
    val week = remember(data.cart) { data.cartWeek(ws) }
    val weekTotal = remember(data) { data.cartTotalCents(week) }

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
            feel.select()
        }
    }

    val preview = CartItem(id = id, name = name.ifBlank { "Item" }, emoji = emoji, photo = photo, price = p.takeIf { it > 0 }, epochDay = day)
    Receipt(crumple = crumple.value, seed = id.hashCode()) {
        ReceiptHeader("BITZ · CART", "Week of ${ws.pretty()} – ${(ws + 6).pretty()}")
        ReceiptRule()
        // The picture: tap to add a photo. The cutout shows with its sticker edge.
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Box(
                Modifier.size(150.dp).clip(RoundedCornerShape(26.dp))
                    .border(1.5.dp, PaperMuted.copy(alpha = 0.5f), RoundedCornerShape(26.dp))
                    .pressable(enabled = !busy, scaleTo = 0.95f) { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                    .semantics { contentDescription = if (photo == null) "Add a photo" else "Change the photo" },
                contentAlignment = Alignment.Center,
            ) {
                when {
                    busy -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(color = Palette.Orange, strokeWidth = 2.5.dp, modifier = Modifier.size(26.dp))
                        Text("CUTTING IT OUT…", style = mono(10).copy(color = PaperMuted), modifier = Modifier.padding(top = 8.dp))
                    }
                    else -> CartSticker(preview, 132.dp)
                }
                if (photo == null && !busy) Icon(Icons.Outlined.AddAPhoto, null, tint = Palette.Burnt,
                    modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp).size(30.dp).clip(CircleShape).background(Paper).padding(5.dp))
            }
            if (photo != null && !busy) Icon(Icons.Outlined.Close, "Remove the photo", tint = PaperInk,
                modifier = Modifier.align(Alignment.TopEnd).size(30.dp).clip(CircleShape).background(PaperMuted.copy(alpha = 0.15f))
                    .pressable { CartPhotos.delete(ctx, photo); photo = null }.padding(5.dp))
        }
        Text(if (photo == null) "TAP FOR A PHOTO · OR PICK ONE" else "BACKGROUND REMOVED ON YOUR PHONE",
            style = mono(10).copy(color = PaperMuted, textAlign = TextAlign.Center), modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
        if (photo == null) Row(
            Modifier.fillMaxWidth().padding(top = 8.dp).horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            val suggested = suggestEmoji(name)
            (listOf(suggested) + cartEmojis.filter { it != suggested }).forEach { e ->
                val on = e == emoji
                Text(e, fontSize = 24.sp, modifier = Modifier.size(42.dp).clip(RoundedCornerShape(12.dp))
                    .background(if (on) Palette.Orange.copy(alpha = 0.18f) else Color.Transparent)
                    .then(if (on) Modifier.border(1.5.dp, Palette.Orange, RoundedCornerShape(12.dp)) else Modifier)
                    .pressable(scaleTo = 0.85f, feedback = { it.select() }) { picked = e }
                    .wrapContentSize(Alignment.Center))
            }
        }
        ReceiptRule()
        ReceiptInput("Item", name, { name = it.take(40) }, "What did you buy?")
        ReceiptInput("Price", price, { v -> price = v.filter { it.isDigit() || it == '.' }.take(10) }, "0.00", prefix = cur, number = true)
        // The day: this week, up to today.
        Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            for (k in 0..6) {
                val d = ws + k
                val ok = d <= now
                val on = d == day
                Box(
                    Modifier.weight(1f).height(34.dp).clip(RoundedCornerShape(10.dp))
                        .background(if (on) PaperInk else Color.Transparent)
                        .border(1.dp, PaperMuted.copy(alpha = if (ok) 0.6f else 0.2f), RoundedCornerShape(10.dp))
                        .pressable(enabled = ok, scaleTo = 0.9f, feedback = { it.select() }) { day = d }
                        .semantics { contentDescription = java.time.LocalDate.ofEpochDay(d).dayOfWeek.toString().lowercase() + if (d == now) ", today" else "" },
                    contentAlignment = Alignment.Center,
                ) { Text("MTWTFSS"[k].toString(), style = mono(12, on).copy(color = if (on) Paper else if (ok) PaperInk else PaperMuted.copy(alpha = 0.4f))) }
            }
        }
        ReceiptRule()
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("TAKE IT FROM MY JAR", style = mono(13, true))
                Text(if (spend) "Logged as one spend: ${data.jar.name}" else "Just a picture: no money moves",
                    style = mono(11).copy(color = PaperMuted), maxLines = 2)
            }
            Switch(spend, { spend = it; feel.select() }, colors = SwitchDefaults.colors(
                checkedTrackColor = Palette.Orange, checkedThumbColor = Color.White, uncheckedTrackColor = PaperMuted.copy(alpha = 0.2f),
                uncheckedBorderColor = PaperMuted.copy(alpha = 0.5f), uncheckedThumbColor = PaperMuted))
        }
        Spacer(Modifier.height(8.dp))
        val pc = p.cents()
        ReceiptLine(name.ifBlank { "Item" }, if (pc > 0) pesos(pc, cur) else "—")
        ReceiptLine("Cart this week", pesos(weekTotal + pc.coerceAtLeast(0), cur))
        if (spend) {
            val after = data.jar.balance.cents() - pc.coerceAtLeast(0)
            ReceiptLine("Jar after", pesos(after, cur), bold = true, color = if (after < 0) Palette.Burnt else PaperInk)
            if (pc <= 0) Text("Add the price to take it from your jar.", style = mono(11).copy(color = Palette.Burnt), modifier = Modifier.padding(top = 4.dp))
            else if (after < 0) Text("That's more than what's in your jar.", style = mono(11).copy(color = Palette.Burnt), modifier = Modifier.padding(top = 4.dp))
        }
        ReceiptRule()
        Text("THANK YOU FOR BUYING ON PURPOSE", style = mono(10).copy(color = PaperMuted, textAlign = TextAlign.Center), modifier = Modifier.fillMaxWidth())
        Barcode(id, Modifier.padding(top = 8.dp))
    }
    Spacer(Modifier.height(18.dp))
    SubmitButton(
        "Add to cart", enabled = name.isNotBlank() && !busy && (!spend || p > 0), sound = Feel.Kind.COIN,
        onDone = {
            scope.launch {
                // The receipt balls up and is tossed into the cart.
                if (Motion.entrance) crumple.animateTo(1f, tween(520, easing = FastOutSlowInEasing))
                CartUi.added++
                close()
            }
        },
    ) {
        val item = CartItem(id = id, name = name.trim(), emoji = emoji, photo = photo, price = p.takeIf { it > 0 }, epochDay = day,
            minute = if (day == now) java.time.LocalTime.now().let { it.hour * 60 + it.minute } else null)
        Repo.addToCart(item, spend).also { if (it == null) saved = true }
    }
}

@Composable
private fun ReceiptInput(label: String, value: String, onChange: (String) -> Unit, hint: String, prefix: String? = null, number: Boolean = false) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label.uppercase(), style = mono(13, true), modifier = Modifier.width(64.dp))
        if (prefix != null) Text(prefix, style = mono(15).copy(color = PaperMuted))
        BasicTextField(
            value, onChange, singleLine = true, textStyle = mono(15),
            keyboardOptions = if (number) KeyboardOptions(keyboardType = KeyboardType.Decimal) else KeyboardOptions.Default,
            cursorBrush = SolidColor(Palette.Orange),
            modifier = Modifier.weight(1f).semantics { contentDescription = label },
            decorationBox = { inner ->
                Box(Modifier.fillMaxWidth().drawBehind {
                    drawLine(PaperMuted.copy(alpha = 0.5f), Offset(0f, size.height + 4.dp.toPx()), Offset(size.width, size.height + 4.dp.toPx()), 1.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx())))
                }) {
                    if (value.isEmpty()) Text(hint, style = mono(15).copy(color = PaperMuted.copy(alpha = 0.55f)))
                    inner()
                }
            },
        )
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

/** Today's check-in, with the same rules as before: today's list first, then this week's loan payment. */
@Composable
private fun TodayStreakAction(data: AppData, feel: FeelHandle, ui: app.bitz.Ui, close: () -> Unit) {
    val now = today()
    val week = remember(data) { data.planWeek(now) }
    val pending = week != null && week.isDue(now) && !week.jarShort
    when {
        Streaks.doneToday(data) -> Text("Today counts ✓", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
            textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        Streaks.restDay(data, now) -> Text("No allowance today. Your streak rests.", style = MaterialTheme.typography.bodyMedium, color = extra.muted,
            textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        pending -> {
            Text("Pay this week's ${money(week!!.left, data.settings.currency, false)} to your loans first.", style = MaterialTheme.typography.bodyMedium,
                color = extra.warn, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(10.dp))
            PrimaryButton("Go to this week's payment", Modifier.fillMaxWidth()) { close(); ui.go(Route.Debts) }
        }
        Streaks.canCheckIn(data, now) -> PrimaryButton("All done today. Keep my streak", Modifier.fillMaxWidth()) {
            if (Repo.checkIn()) { feel.coin(); ui.toast("All done. Streak kept!"); close() } else feel.error()
        }
        else -> {
            Text("Check off today's \"Did you do these?\" first.", style = MaterialTheme.typography.bodyMedium, color = extra.muted,
                textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(10.dp))
            GhostButton("Show me today's list", Modifier.fillMaxWidth()) { close(); ui.go(Route.Home) }
        }
    }
}
