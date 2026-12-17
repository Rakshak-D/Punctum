package io.activitytape.widget.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.CacheDrawScope
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.text.BasicText
import android.view.HapticFeedbackConstants
import kotlin.math.*

/** Two hairlines stay visible on the reverse masthead, the paper and filled controls. */
@Composable
internal fun Modifier.focusMark(): Modifier {
    var focused by remember { mutableStateOf(false) }
    val target = onFocusChanged { focused = it.isFocused }
    if (!focused) return target
    val c = LocalColors.current
    return target.border(4.dp, c.paper).border(2.dp, c.ink)
}

/** Press feedback that never changes layout. */
@Composable
fun Modifier.pressable(enabled: Boolean = true, role: Role? = Role.Button, label: String? = null, onClick: () -> Unit): Modifier {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val reduce = LocalReduceMotion.current
    val s by animateFloatAsState(if (pressed && !reduce) 0.97f else 1f, tween(90), label = "press")
    return this
        .scale(s).focusMark()
        .semantics(mergeDescendants = true) { if (role != null) this.role = role; if (label != null) contentDescription = label }
        .clickable(interactionSource = src, indication = null, enabled = enabled, onClick = onClick)
}

/** Draws [count] holes using the shared hole language: radius grows with how many commits it stands for. */
fun holeRadius(unit: Float, n: Int): Float = unit * (0.27f + 0.2f * min(1f, (n - 1).coerceAtLeast(0) / 3f))

/** Paper with real holes, rendered once into a bitmap. The holes are transparent, so whatever is behind shows through. */
fun androidx.compose.ui.draw.CacheDrawScope.paperWithHoles(paper: Color, rim: Color = Color.Unspecified, holes: DrawScope.() -> Unit): ImageBitmap {
    val bmp = ImageBitmap(size.width.roundToInt().coerceAtLeast(1), size.height.roundToInt().coerceAtLeast(1))
    val canvas = Canvas(bmp)
    val before = rimColour.get()
    rimColour.set(rim)
    try {
        androidx.compose.ui.graphics.drawscope.CanvasDrawScope().draw(this, layoutDirection, canvas, size) {
            drawRect(paper)
            holes()
        }
    } finally { rimColour.set(before) }
    return bmp
}

private val rimColour = ThreadLocal<Color>().also { it.set(Color.Unspecified) }

/**
 * Cuts a real hole. A fine ink rim just outside the cut keeps it legible when the light behind the paper happens to be close
 * to the paper's own tone, and gives the edge the thickness of cut stock.
 */
fun DrawScope.punch(center: Offset, r: Float) {
    drawCircle(Color.Black, r, center, blendMode = BlendMode.Clear)
    val rim = rimColour.get() ?: Color.Unspecified
    if (rim != Color.Unspecified) drawCircle(rim, r + 0.5f * density, center, style = Stroke(1f * density))
}

@Composable
fun Caps(text: String, modifier: Modifier = Modifier, color: Color = LocalColors.current.soft, size: androidx.compose.ui.unit.TextUnit = androidx.compose.ui.unit.TextUnit.Unspecified, maxLines: Int = 1) {
    BasicText(text.uppercase(), modifier, Type.caps().let { if (size != androidx.compose.ui.unit.TextUnit.Unspecified) it.copy(fontSize = androidx.compose.ui.unit.TextUnit(maxOf(size.value, 10f), androidx.compose.ui.unit.TextUnitType.Sp)) else it }.copy(color = color), maxLines = maxLines, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
}

@Composable
fun Txt(text: String, style: TextStyle, modifier: Modifier = Modifier, color: Color = LocalColors.current.ink, maxLines: Int = Int.MAX_VALUE, textAlign: androidx.compose.ui.text.style.TextAlign? = null) {
    BasicText(text, modifier, style.copy(color = color, textAlign = textAlign ?: androidx.compose.ui.text.style.TextAlign.Unspecified), maxLines = maxLines, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
}

/** A button that looks like a punched label: filled accent, mono caps, 48dp tall. */
@Composable
fun PunchButton(label: String, modifier: Modifier = Modifier, filled: Boolean = true, enabled: Boolean = true, onClick: () -> Unit) {
    val c = LocalColors.current
    val shape = RoundedCornerShape(50)
    Box(
        modifier.heightIn(min = 48.dp).clip(shape)
            .then(if (filled) Modifier.background(c.accent) else Modifier.border(1.5.dp, c.ink.copy(alpha = 0.55f), shape))
            .pressable(enabled = enabled, onClick = onClick).padding(horizontal = 18.dp),
        contentAlignment = Alignment.Center,
    ) { Caps(label, color = if (!enabled) c.soft else if (filled) c.paper else c.ink, size = androidx.compose.ui.unit.TextUnit.Unspecified) }
}

/** An on/off control drawn as a punched slot with a moving hole. */
@Composable
fun PunchToggle(checked: Boolean, label: String, onChange: (Boolean) -> Unit) {
    val c = LocalColors.current
    val reduce = LocalReduceMotion.current
    val t by animateFloatAsState(if (checked) 1f else 0f, if (reduce) snap() else spring(dampingRatio = 0.75f, stiffness = 500f), label = "toggle")
    Box(
        Modifier.size(width = 56.dp, height = 48.dp).semantics { toggleableState = androidx.compose.ui.state.ToggleableState(checked); role = Role.Switch; contentDescription = label + if (checked) ", on" else ", off" }
            .focusMark().clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onChange(!checked) },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(width = 48.dp, height = 28.dp).drawBehind {
            drawRoundRect(lerp(c.faint, c.accent, t), cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height / 2))
            val r = size.height * 0.30f
            val x = size.height / 2 + (size.width - size.height) * t
            drawCircle(c.paper, r, Offset(x, size.height / 2))
        })
    }
}

/** Selectable chip row item used for segmented choices (theme, sync interval, range). */
@Composable
fun Choice(label: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val c = LocalColors.current
    val shape = RoundedCornerShape(28.dp)
    Box(
        modifier.heightIn(min = 48.dp).semantics { this.selected = selected }.clip(shape)
            .background(if (selected) c.ink else Color.Transparent)
            .pressable(role = Role.RadioButton, label = label + if (selected) ", selected" else "", onClick = onClick)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) { Caps(label, color = if (selected) c.paper else c.ink) }
}

@Composable
fun rememberTick(): () -> Unit {
    val view = LocalView.current; val on = LocalHaptics.current
    return remember(view, on) {
        var last = 0L
        val tick: () -> Unit = {
            val now = android.os.SystemClock.uptimeMillis()
            if (on && now - last >= 45) {
                last = now
                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            }
        }
        tick
    }
}

/** A circle that slowly punches in and out; the loading mark. Static when the user asked for reduced motion. */
@Composable
fun PunchingDots(modifier: Modifier = Modifier, count: Int = 8) {
    val c = LocalColors.current; val reduce = LocalReduceMotion.current
    val t = if (reduce) 0.6f else rememberInfiniteTransition(label = "dots").animateFloat(0f, 1f, infiniteRepeatable(tween(1600, easing = LinearEasing)), label = "t").value
    Canvas(modifier.height(18.dp)) {
        val gap = size.width / count
        for (i in 0 until count) {
            val phase = ((t * count - i) % count + count) % count
            val k = (1f - (phase / count)).coerceIn(0f, 1f)
            drawCircle(c.ink.copy(alpha = 0.18f + 0.6f * k * k), gap * (0.12f + 0.12f * k), Offset(gap * (i + 0.5f), size.height / 2))
        }
    }
}

internal fun androidx.compose.ui.platform.UriHandler.openExternal(url: String, learning: Boolean = false) {
    if (!io.activitytape.widget.domain.safeLink(url, learning)) return
    try { openUri(url) } catch (_: IllegalArgumentException) {
        // Some managed devices have no browser.
    }
}

val Inset = 24.dp

/**
 * Paper with real holes, as a background layer. Put it first in a Box and size it with matchParentSize(); the parent must
 * not paint paper of its own, or the holes would show paper instead of the backdrop. [build] draws into the paper
 * (holes via [punch], ink via normal drawing); [overlay] is redrawn every frame on top (selection rings and so on).
 */
@Composable
fun PaperLayer(modifier: Modifier = Modifier, build: DrawScope.() -> Unit = {}, overlay: (DrawScope.() -> Unit)? = null) {
    val c = LocalColors.current
    androidx.compose.foundation.layout.Spacer(modifier.drawWithCache {
        val bmp = paperWithHoles(c.paper, c.ink.copy(alpha = if (c.dark) 0.5f else 0.34f), build)
        onDrawWithContent { drawImage(bmp); overlay?.invoke(this) }
    })
}

/** Plain paper strip with side padding, for text between punched layers. */
@Composable
fun TextBlock(modifier: Modifier = Modifier, top: androidx.compose.ui.unit.Dp = 0.dp, bottom: androidx.compose.ui.unit.Dp = 0.dp, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth().background(LocalColors.current.paper).padding(horizontal = Inset).padding(top = top, bottom = bottom), content = content)
}
