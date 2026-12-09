package app.bitz.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.ui.semantics.stateDescription
import kotlinx.coroutines.launch
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.foundation.border
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.material3.*
import androidx.compose.runtime.*
import kotlinx.coroutines.flow.first
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.bitz.data.Labels
import app.bitz.data.money
import app.bitz.data.pretty
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

val extra: Extra @Composable get() = LocalExtra.current

/** True inside a [HeroCard], so secondary text switches to white. */
val LocalOnHero = compositionLocalOf { false }

// ---------- motion ----------

/** iOS-like springs: quick, slightly bouncy, never sluggish. */
object Motion {
    /** Staggered entrance animations; tests turn this off to capture the settled layout. */
    var entrance = true
    fun <T> soft() = spring<T>(dampingRatio = 0.82f, stiffness = 420f)
    fun <T> bouncy() = spring<T>(dampingRatio = 0.62f, stiffness = 520f)
    fun <T> snappy() = spring<T>(dampingRatio = 0.9f, stiffness = 900f)
}

/** Press-to-shrink with a spring release, no ripple, plus a tap sound/haptic. */
fun Modifier.pressable(
    enabled: Boolean = true,
    scaleTo: Float = 0.96f,
    feedback: (FeelHandle) -> Unit = { it.tap() },
    onClick: () -> Unit,
): Modifier = composed {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val s by animateFloatAsState(if (pressed && enabled) scaleTo else 1f, Motion.bouncy(), label = "press")
    val feel = rememberFeel()
    this
        .graphicsLayer { scaleX = s; scaleY = s }
        .clickable(interactionSource = src, indication = null, enabled = enabled) { feedback(feel); onClick() }
}

fun Modifier.clickableNoRipple(onClick: () -> Unit): Modifier = composed {
    clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
}

/** Staggered fade-and-rise entrance for list content. */
fun Modifier.rise(index: Int = 0): Modifier = if (!Motion.entrance) this else composed {
    val p = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        snapshotFlow { app.bitz.Launch.ready }.first { it }
        delay((index.coerceAtMost(8) * 40L))
        p.animateTo(1f, spring(dampingRatio = 0.85f, stiffness = 260f))
    }
    graphicsLayer {
        alpha = p.value
        translationY = (1f - p.value) * 36.dp.toPx()
    }
}

/** Animated money: counts smoothly from the previous value to the new one. */
@Composable
fun MoneyText(value: Double, cur: String, style: TextStyle, color: Color = Color.Unspecified, decimals: Boolean = true, modifier: Modifier = Modifier) {
    var from by remember { mutableStateOf(if (Motion.entrance) 0.0 else value) }
    var to by remember { mutableStateOf(value) }
    val p = remember { Animatable(0f) }
    LaunchedEffect(value) {
        from += (to - from) * p.value
        to = value
        p.snapTo(0f)
        p.animateTo(1f, tween(650, easing = FastOutSlowInEasing))
    }
    Text(money(from + (to - from) * p.value, cur, decimals), style = style, color = color, modifier = modifier, maxLines = 1)
}

// ---------- surfaces ----------

/**
 * Soft depth: cards float a little above the page, the way layers stack in real life.
 * A wide, faint shadow (tinted orange under brand cards). Off in dark mode, where shadows don't read.
 */
@Composable
fun Modifier.lift(shape: androidx.compose.ui.graphics.Shape, elevation: Dp = 10.dp, glow: Color = Color.Black): Modifier {
    if (elevation <= 0.dp || MaterialTheme.colorScheme.background.luminance() < 0.5f) return this
    val strong = glow != Color.Black
    return this.shadow(elevation, shape, clip = false,
        ambientColor = glow.copy(alpha = if (strong) 0.25f else 0.05f), spotColor = glow.copy(alpha = if (strong) 0.45f else 0.14f))
}

@Composable
fun BCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    color: Color = MaterialTheme.colorScheme.surfaceContainer,
    brush: Brush? = null,
    radius: Dp = 26.dp,
    padding: Dp = 18.dp,
    lift: Dp = 10.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(radius)
    Column(
        modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.pressable(scaleTo = 0.97f, onClick = onClick) else Modifier)
            .lift(shape, lift, glow = if (brush != null) Palette.Orange else Color.Black)
            .clip(shape)
            .then(if (brush != null) Modifier.background(brush) else Modifier.background(color))
            .padding(padding),
        content = content,
    )
}

@Composable
fun HeroCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) =
    BCard(modifier, brush = Palette.Gradient, radius = 32.dp, padding = 22.dp) {
        CompositionLocalProvider(LocalContentColor provides Color.White, LocalOnHero provides true) { content() }
    }

@Composable
fun RoundIcon(icon: ImageVector, desc: String?, ink: Boolean = false, size: Dp = 44.dp, onClick: () -> Unit) {
    Box(
        Modifier.size(size).pressable(scaleTo = 0.88f, onClick = onClick).lift(CircleShape, 6.dp).clip(CircleShape)
            .background(if (ink) extra.ink else MaterialTheme.colorScheme.surfaceContainer),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, desc, tint = if (ink) extra.onInk else MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(20.dp)) }
}

@Composable
fun ScreenTitle(title: String, subtitle: String? = null, onBack: (() -> Unit)? = null, actions: @Composable RowScope.() -> Unit = {}) {
    Column(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            if (onBack != null) RoundIcon(Icons.AutoMirrored.Outlined.ArrowBack, "Back", onClick = onBack)
            Spacer(Modifier.weight(1f))
            actions()
        }
        Text(title, style = MaterialTheme.typography.headlineLarge, modifier = Modifier.padding(top = 16.dp).rise())
        if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = extra.muted,
            modifier = Modifier.padding(top = 4.dp).rise(1))
    }
}

/** The same two icons, in the same place, at the top right of every tab: ask Bitzy, then settings. */
@Composable
fun TabActions() {
    val ui = app.bitz.LocalUi.current
    AskBitzyButton { ui.go(app.bitz.Route.Bitzy) }
    RoundIcon(Icons.Outlined.Settings, "Settings") { ui.go(app.bitz.Route.Settings) }
}

/** "Ask Bitzy": the assistant, named, so it isn't a mystery sparkle. */
@Composable
fun AskBitzyButton(onClick: () -> Unit) {
    Row(
        Modifier.height(44.dp).pressable(scaleTo = 0.92f, onClick = onClick).lift(CircleShape, 6.dp).clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainer).padding(start = 12.dp, end = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.AutoAwesome, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
        Text("Ask Bitzy", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(start = 6.dp))
    }
}

@Composable
fun SectionHeader(title: String, action: String? = null, onAction: () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(top = 28.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
        if (action != null) Text(
            action, style = MaterialTheme.typography.bodyMedium, color = extra.muted,
            modifier = Modifier.pressable(onClick = onAction).padding(vertical = 4.dp, horizontal = 2.dp),
        )
    }
}

@Composable
fun Eyebrow(text: String, modifier: Modifier = Modifier, color: Color = if (LocalOnHero.current) Color.White.copy(alpha = 0.8f) else extra.muted) =
    Text(text, style = MaterialTheme.typography.bodySmall, color = color, modifier = modifier)

@Composable
fun Bar(progress: Float, color: Color = MaterialTheme.colorScheme.primary, modifier: Modifier = Modifier, height: Dp = 8.dp,
        track: Color = if (LocalOnHero.current) Color.White.copy(alpha = 0.25f) else extra.panel) {
    val p = remember { Animatable(if (Motion.entrance) 0f else progress.coerceIn(0f, 1f)) }
    LaunchedEffect(progress) { p.animateTo(progress.coerceIn(0f, 1f), Motion.soft()) }
    Box(modifier.fillMaxWidth().height(height).clip(CircleShape).background(track)) {
        Box(Modifier.fillMaxWidth(p.value.coerceIn(0f, 1f)).fillMaxHeight().clip(CircleShape).background(color))
    }
}

/** Round monogram (first letter) on a soft panel. Used for loans, bills and entries. */
@Composable
fun Monogram(text: String, size: Dp = 42.dp) {
    Box(Modifier.size(size).clip(CircleShape).background(extra.panel), contentAlignment = Alignment.Center) {
        Text(text.trim().take(1).uppercase().ifBlank { "•" }, style = MaterialTheme.typography.titleSmall)
    }
}

/** A small tag such as "School" or "Family". */
@Composable
fun LabelChip(label: String, modifier: Modifier = Modifier) {
    if (label.isBlank()) return
    Text(
        label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, maxLines = 1,
        modifier = modifier.clip(CircleShape).background(extra.tint).padding(horizontal = 8.dp, vertical = 3.dp),
    )
}

/** Choose a label from the presets or type your own. */
@Composable
fun LabelPicker(selected: String, onSelect: (String) -> Unit) {
    FieldLabel("Label")
    val options = (listOf("") + Labels.presets + listOfNotNull(selected.takeIf { it.isNotBlank() && it !in Labels.presets }))
    ChoiceRow(options, selected, { it.ifBlank { "None" } }) { onSelect(it) }
    Spacer(Modifier.height(8.dp))
    Field(if (selected in Labels.presets) "" else selected, { onSelect(it.take(20)) }, "Or your own label")
}

@Composable
fun IconBadge(icon: ImageVector, tint: Color = MaterialTheme.colorScheme.onSurface, size: Dp = 42.dp) {
    Box(Modifier.size(size).clip(CircleShape).background(extra.panel), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(size * 0.5f))
    }
}

/** Square action tile (like a quick-action grid). [light] = white-on-orange for the hero card. */
@Composable
fun ActionTile(label: String, icon: ImageVector, modifier: Modifier = Modifier, light: Boolean = false, onClick: () -> Unit) {
    Column(modifier.pressable(scaleTo = 0.9f, onClick = onClick), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(56.dp).clip(RoundedCornerShape(18.dp))
                .background(if (light) Color.White else extra.ink),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, label, tint = if (light) MaterialTheme.colorScheme.primary else extra.onInk, modifier = Modifier.size(22.dp)) }
        Text(label, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            color = if (light) Color.White else MaterialTheme.colorScheme.onSurface, modifier = Modifier.padding(top = 8.dp), maxLines = 1)
    }
}

@Composable
fun ListRow(
    title: String,
    subtitle: String? = null,
    trailing: String? = null,
    trailingSub: String? = null,
    trailingColor: Color = MaterialTheme.colorScheme.onSurface,
    leading: @Composable (() -> Unit)? = null,
    onClick: (() -> Unit)? = null,
) {
    Row(
        Modifier.fillMaxWidth()
            .then(if (onClick != null) Modifier.pressable(scaleTo = 0.98f, onClick = onClick) else Modifier)
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leading != null) { leading(); Spacer(Modifier.width(14.dp)) }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = extra.muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        if (trailing != null) Column(horizontalAlignment = Alignment.End, modifier = Modifier.padding(start = 8.dp)) {
            Text(trailing, style = MaterialTheme.typography.titleSmall, color = trailingColor)
            if (trailingSub != null) Text(trailingSub, style = MaterialTheme.typography.bodySmall, color = extra.muted)
        }
    }
}

/** Divider; [inset] lines it up with the row text (iOS-style inset separators). */
@Composable
fun Hairline(inset: Dp = 0.dp) = HorizontalDivider(Modifier.padding(start = inset), color = extra.hairline, thickness = 1.dp)

/** Card for stacked rows: one consistent 16dp inset. */
@Composable
fun ListCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) =
    BCard(modifier, padding = 0.dp) { Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), content = content) }

/** Square tile in panel grey: icon over label (secondary "add" actions). */
@Composable
fun AddTile(label: String, icon: ImageVector, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Column(
        modifier.pressable(scaleTo = 0.94f, onClick = onClick).lift(RoundedCornerShape(22.dp), 6.dp).clip(RoundedCornerShape(22.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer).padding(vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
        Text(label, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 6.dp), maxLines = 1)
    }
}

@Composable
fun EmptyNote(title: String, body: String, action: String? = null, onAction: () -> Unit = {}) {
    BCard(color = extra.panel, modifier = Modifier.rise(2)) {
        Text(title, style = MaterialTheme.typography.titleLarge)
        Text(body, style = MaterialTheme.typography.bodyMedium, color = extra.muted, modifier = Modifier.padding(top = 6.dp))
        if (action != null) {
            Spacer(Modifier.height(14.dp))
            InkButton(action, onClick = onAction)
        }
    }
}

// ---------- buttons ----------

/**
 * A button that can't be pressed yet. In light mode a pale tint of its colour; in dark mode a quiet
 * grey, because a see-through orange on black turns a muddy brown.
 */
@Composable
fun disabledFill(bg: Color): Color =
    if (MaterialTheme.colorScheme.background.luminance() < 0.5f) Palette.Coal2 else bg.copy(alpha = 0.35f)

@Composable
private fun PillButton(text: String, bg: Color, fg: Color, modifier: Modifier, enabled: Boolean, onClick: () -> Unit) {
    val c by animateColorAsState(if (enabled) bg else disabledFill(bg), label = "btn")
    Box(
        modifier.heightIn(min = 54.dp).pressable(enabled = enabled, scaleTo = 0.94f, onClick = onClick)
            .lift(CircleShape, if (!enabled) 0.dp else if (bg == MaterialTheme.colorScheme.primary) 12.dp else 6.dp,
                glow = if (bg == MaterialTheme.colorScheme.primary) Palette.Orange else Color.Black)
            .clip(CircleShape)
            .then(if (enabled && bg == MaterialTheme.colorScheme.primary) Modifier.background(Palette.Gradient) else Modifier.background(c))
            .padding(horizontal = 22.dp, vertical = 15.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, style = MaterialTheme.typography.labelLarge, color = fg, maxLines = 1) }
}

@Composable
fun PrimaryButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) =
    PillButton(text, MaterialTheme.colorScheme.primary, Color.White, modifier, enabled, onClick)

@Composable
fun InkButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) =
    PillButton(text, extra.ink, extra.onInk, modifier, enabled, onClick)

/** White pill for use on the orange hero gradient. */
@Composable
fun HeroButton(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) =
    PillButton(text, Color.White, Color.Black, modifier, true, onClick)

@Composable
fun GhostButton(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) =
    PillButton(text, extra.panel, MaterialTheme.colorScheme.onSurface, modifier, true, onClick)

/**
 * The "save" button: a pill that morphs into a round check mark on success,
 * plays [sound], then calls [onDone].
 */
@Composable
fun MorphButton(
    text: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    sound: Feel.Kind = Feel.Kind.SELECT,
    onDone: () -> Unit,
    action: () -> Unit,
) {
    var done by remember { mutableStateOf(false) }
    val feel = rememberFeel()
    BoxWithConstraints(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val full = maxWidth
        val w by animateDpAsState(if (done) 56.dp else full, Motion.bouncy(), label = "morphW")
        val bg by animateColorAsState(
            if (enabled || done) MaterialTheme.colorScheme.primary else disabledFill(MaterialTheme.colorScheme.primary),
            tween(220), label = "morphC",
        )
        Box(
            Modifier.width(w).height(56.dp)
                .pressable(enabled = enabled && !done, scaleTo = 0.95f, feedback = {}) {
                    action(); done = true; feel.play(sound)
                }
                .lift(CircleShape, if (enabled || done) 12.dp else 0.dp, glow = Palette.Orange)
                .clip(CircleShape).then(if (enabled || done) Modifier.background(Palette.Gradient) else Modifier.background(bg)),
            contentAlignment = Alignment.Center,
        ) {
            AnimatedContent(done, transitionSpec = {
                (scaleIn(Motion.bouncy(), initialScale = 0.4f) + fadeIn(tween(120))) togetherWith fadeOut(tween(90))
            }, label = "morphContent") { d ->
                if (d) Icon(Icons.Outlined.Check, "Done", tint = Color.White, modifier = Modifier.size(26.dp))
                else Text(text, style = MaterialTheme.typography.labelLarge, color = Color.White, maxLines = 1)
            }
        }
    }
    LaunchedEffect(done) { if (done) { delay(560); onDone() } }
}

/**
 * The button for money operations. While the operation is checked and saved it shows a spinner and
 * can't be tapped again; the check appears only once it's saved. If it's rejected or can't be saved,
 * the reason shows under it and nothing looks done: never a false success.
 * [run] returns null when saved, or the reason it wasn't.
 */
@Composable
fun SubmitButton(
    text: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    sound: Feel.Kind = Feel.Kind.COIN,
    onDone: () -> Unit,
    run: () -> String?,
) {
    // 0 ready, 1 saving, 2 saved
    var state by remember { mutableIntStateOf(0) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val feel = rememberFeel()
    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            val full = maxWidth
            val w by animateDpAsState(if (state == 2) 56.dp else full, Motion.bouncy(), label = "submitW")
            val on = enabled || state != 0
            Box(
                Modifier.width(w).height(56.dp)
                    .pressable(enabled = enabled && state == 0, scaleTo = 0.95f, feedback = {}) {
                        state = 1; error = null
                        scope.launch {
                            val e = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching(run).getOrElse { "Something went wrong, so nothing was recorded. Try again." } }
                            if (e == null) { state = 2; feel.play(sound) } else { state = 0; error = e; feel.error() }
                        }
                    }
                    .lift(CircleShape, if (on) 12.dp else 0.dp, glow = Palette.Orange)
                    .clip(CircleShape).then(if (on) Modifier.background(Palette.Gradient) else Modifier.background(disabledFill(MaterialTheme.colorScheme.primary)))
                    .semantics { stateDescription = when (state) { 1 -> "Saving"; 2 -> "Saved"; else -> "" } },
                contentAlignment = Alignment.Center,
            ) {
                AnimatedContent(state, transitionSpec = {
                    (scaleIn(Motion.bouncy(), initialScale = 0.4f) + fadeIn(tween(120))) togetherWith fadeOut(tween(90))
                }, label = "submitContent") { st ->
                    when (st) {
                        1 -> CircularProgressIndicator(color = Color.White, strokeWidth = 2.5.dp, modifier = Modifier.size(22.dp))
                        2 -> Icon(Icons.Outlined.Check, "Saved", tint = Color.White, modifier = Modifier.size(26.dp))
                        else -> Text(text, style = MaterialTheme.typography.labelLarge, color = Color.White, maxLines = 1)
                    }
                }
            }
        }
        error?.let { ErrorNote(it, Modifier.padding(top = 10.dp)) }
    }
    LaunchedEffect(state) { if (state == 2) { delay(560); onDone() } }
}

/** A clear error: icon + words, in the warning colour. */
@Composable
fun ErrorNote(text: String, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(extra.negative.copy(alpha = 0.1f)).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Outlined.ErrorOutline, null, tint = extra.negative, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(text, style = MaterialTheme.typography.bodySmall, color = extra.negative)
    }
}

@Composable
fun Pill(text: String, color: Color = MaterialTheme.colorScheme.primary) {
    Text(
        text, style = MaterialTheme.typography.labelSmall, color = color,
        modifier = Modifier.clip(CircleShape).background(color.copy(alpha = 0.13f)).padding(horizontal = 9.dp, vertical = 4.dp),
    )
}

// ---------- selection ----------

/** Pill segmented control with a sliding ink thumb (2–4 options). */
@Composable
fun <T> Segmented(options: List<T>, selected: T, label: (T) -> String, modifier: Modifier = Modifier, onSelect: (T) -> Unit) {
    val feel = rememberFeel()
    val idx = options.indexOf(selected).coerceAtLeast(0)
    BoxWithConstraints(modifier.fillMaxWidth().height(50.dp).clip(CircleShape).background(extra.panel).padding(4.dp)) {
        val segW = maxWidth / options.size
        val x by animateDpAsState(segW * idx, Motion.bouncy(), label = "segX")
        Box(Modifier.offset(x = x).width(segW).fillMaxHeight().clip(CircleShape).background(MaterialTheme.colorScheme.primary))
        Row(Modifier.fillMaxSize()) {
            options.forEachIndexed { i, o ->
                val c by animateColorAsState(if (i == idx) extra.onInk else MaterialTheme.colorScheme.onSurface, tween(180), label = "segC")
                Box(Modifier.weight(1f).fillMaxHeight().clickableNoRipple { if (i != idx) { feel.select(); onSelect(o) } },
                    contentAlignment = Alignment.Center) {
                    Text(label(o), style = MaterialTheme.typography.labelLarge, color = c, maxLines = 1)
                }
            }
        }
    }
}

/** Scrollable pill chips; the selected one fills with ink. */
@Composable
fun <T> ChoiceRow(options: List<T>, selected: T?, label: (T) -> String, onSelect: (T) -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { o ->
            val on = o == selected
            val bg by animateColorAsState(if (on) extra.ink else extra.panel, tween(200), label = "chipBg")
            val fg by animateColorAsState(if (on) extra.onInk else MaterialTheme.colorScheme.onSurface, tween(200), label = "chipFg")
            Text(
                label(o), style = MaterialTheme.typography.labelLarge, color = fg,
                modifier = Modifier.pressable(scaleTo = 0.92f, feedback = { it.select() }) { onSelect(o) }
                    .clip(CircleShape).background(bg).padding(horizontal = 16.dp, vertical = 10.dp),
            )
        }
    }
}

// ---------- inputs ----------

/**
 * The amount as the hero of a money form: big, centred, with the currency in front. Tap to type.
 * Under it one short line that says what will happen (or what's wrong).
 */
@Composable
fun BigAmount(value: String, onChange: (String) -> Unit, cur: String, note: String, warn: Boolean = false, label: String = "How much?") {
    val style = MaterialTheme.typography.displayMedium.copy(textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        color = MaterialTheme.colorScheme.onSurface)
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = extra.muted)
        androidx.compose.foundation.text.BasicTextField(
            value = value, onValueChange = { v -> onChange(v.filter { it.isDigit() || it == '.' }.take(12)) },
            singleLine = true, textStyle = style,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            cursorBrush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.primary),
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = label },
            decorationBox = { inner ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    Text(cur, style = style.copy(color = extra.muted, fontSize = style.fontSize * 0.6f))
                    Spacer(Modifier.width(4.dp))
                    Box(Modifier.width(IntrinsicSize.Min), contentAlignment = Alignment.Center) {
                        if (value.isEmpty()) Text("0", style = style.copy(color = extra.muted.copy(alpha = 0.5f)))
                        inner()
                    }
                }
            },
        )
        Text(note, style = MaterialTheme.typography.bodyMedium, color = if (warn) extra.negative else extra.muted,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}

/** One-tap picks that wrap onto a second line instead of hiding off screen. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun <T> PickChips(options: List<T>, label: (T) -> String, onPick: (T) -> Unit) {
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { o ->
            Text(
                label(o), style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.pressable(scaleTo = 0.92f, feedback = { it.select() }) { onPick(o) }
                    .lift(CircleShape, 4.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainer)
                    .padding(horizontal = 14.dp, vertical = 9.dp),
            )
        }
    }
}

/** Folded details as small chips ("Salary", "Today", "Note"): you see the defaults, one tap opens them. */
@Composable
fun DetailChips(items: List<Pair<ImageVector, String>>, open: Boolean, onToggle: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 14.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        items.forEach { (icon, text) ->
            Row(
                Modifier.pressable(scaleTo = 0.94f, onClick = onToggle).clip(CircleShape)
                    .border(1.dp, extra.hairline, CircleShape).padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(icon, null, Modifier.size(15.dp), tint = extra.muted)
                Spacer(Modifier.width(6.dp))
                Text(text, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface, maxLines = 1)
            }
        }
        Icon(Icons.Outlined.ExpandMore, if (open) "Hide details" else "Show details", tint = extra.muted,
            modifier = Modifier.pressable(onClick = onToggle).graphicsLayer { rotationZ = if (open) 180f else 0f })
    }
}

@Composable
fun Field(
    value: String, onChange: (String) -> Unit, label: String,
    modifier: Modifier = Modifier, number: Boolean = false, prefix: String? = null, supporting: String? = null,
    singleLine: Boolean = true,
) {
    TextField(
        value = value, onValueChange = { v -> onChange(if (number) v.filter { it.isDigit() || it == '.' } else v) },
        label = { Text(label) }, modifier = modifier.fillMaxWidth(), singleLine = singleLine,
        prefix = prefix?.let { { Text(it) } },
        supportingText = supporting?.let { { Text(it) } },
        keyboardOptions = if (number) KeyboardOptions(keyboardType = KeyboardType.Decimal) else KeyboardOptions.Default,
        shape = RoundedCornerShape(18.dp),
        colors = TextFieldDefaults.colors(
            focusedContainerColor = extra.panel, unfocusedContainerColor = extra.panel, disabledContainerColor = extra.panel,
            focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent, disabledIndicatorColor = Color.Transparent,
            focusedLabelColor = MaterialTheme.colorScheme.primary, cursorColor = MaterialTheme.colorScheme.primary,
        ),
    )
}

@Composable
fun FieldLabel(text: String) =
    Text(text, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold), color = extra.muted,
        modifier = Modifier.padding(top = 16.dp, bottom = 8.dp))

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DateField(label: String, epochDay: Long?, onPick: (Long?) -> Unit, allowClear: Boolean = false) {
    var open by remember { mutableStateOf(false) }
    val feel = rememberFeel()
    FieldLabel(label)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            Modifier.pressable(feedback = { it.pop() }) { open = true }.clip(CircleShape).background(extra.panel)
                .padding(horizontal = 16.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Outlined.CalendarToday, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(8.dp))
            Text(epochDay?.pretty() ?: "Pick a date", style = MaterialTheme.typography.labelLarge)
        }
        if (allowClear && epochDay != null) Text("Clear", style = MaterialTheme.typography.labelLarge, color = extra.muted,
            modifier = Modifier.pressable { onPick(null) }.padding(8.dp))
    }
    if (open) {
        val state = rememberDatePickerState(initialSelectedDateMillis = (epochDay ?: LocalDate.now().toEpochDay()) * 86_400_000L)
        DatePickerDialog(
            onDismissRequest = { open = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { onPick(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate().toEpochDay()) }
                    feel.select(); open = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { open = false }) { Text("Cancel") } },
        ) { DatePicker(state = state) }
    }
}

fun String.toAmount(): Double = this.replace(",", "").toDoubleOrNull() ?: 0.0
fun Double.plain(): String = if (this == 0.0) "" else if (this % 1.0 == 0.0) this.toLong().toString() else "%.2f".format(this)
