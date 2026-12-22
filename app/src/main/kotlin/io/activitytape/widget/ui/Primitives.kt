package io.activitytape.widget.ui

import android.os.SystemClock
import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.semantics.*
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.activitytape.widget.art.Pricks
import io.activitytape.widget.domain.safeLink
import kotlin.math.roundToInt

val Inset = 20.dp

@Composable
fun Txt(text: String, style: TextStyle, modifier: Modifier = Modifier, color: Color = LocalPrint.current.ink, maxLines: Int = Int.MAX_VALUE, align: TextAlign = TextAlign.Unspecified) =
    BasicText(text, modifier, style.copy(color = color, textAlign = align), maxLines = maxLines, overflow = TextOverflow.Ellipsis)

/** Two rings, light and dark, so keyboard focus shows on the sheet and on the disc alike. */
@Composable
internal fun Modifier.focusMark(): Modifier {
    var focused by remember { mutableStateOf(false) }
    val c = LocalPrint.current
    return onFocusChanged { focused = it.isFocused }.then(if (focused) Modifier.border(4.dp, c.sheet, RoundedCornerShape(10.dp)).border(2.dp, c.ink, RoundedCornerShape(10.dp)) else Modifier)
}

/** A page with a sheet laid over it: still drawn, but out of reach of a screen reader and a keyboard until the sheet is lifted. */
fun Modifier.beneath(covered: Boolean): Modifier =
    (if (covered) clearAndSetSemantics { } else this).focusProperties { onEnter = { if (covered) cancelFocusChange() } }.focusGroup()

/** A press sinks a little and never moves its neighbours. */
@Composable
fun Modifier.pressable(enabled: Boolean = true, role: Role? = Role.Button, label: String? = null, action: String? = null, onClick: () -> Unit): Modifier {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val s by animateFloatAsState(if (pressed && !LocalReduceMotion.current) 0.96f else 1f, tween(90), label = "press")
    return scale(s).focusMark()
        .semantics(mergeDescendants = true) { if (role != null) this.role = role; if (label != null) contentDescription = label }
        .clickable(source, null, enabled, onClickLabel = action, onClick = onClick)
}

/** A round control the size of a finger: a glyph alone, always with a spoken name. */
@Composable
fun GlyphButton(glyph: Glyph, label: String, modifier: Modifier = Modifier, color: Color = LocalPrint.current.ink, size: Dp = 22.dp, enabled: Boolean = true, turn: Float = 0f, onClick: () -> Unit) =
    Box(modifier.size(48.dp).pressable(enabled, label = label, onClick = onClick), Alignment.Center) { GlyphArt(glyph, color, Modifier.size(size).alpha(if (enabled) 1f else 0.35f), turn) }

@Composable
fun PillButton(label: String, modifier: Modifier = Modifier, filled: Boolean = true, enabled: Boolean = true, glyph: Glyph? = null, onClick: () -> Unit) {
    val c = LocalPrint.current; val shape = RoundedCornerShape(50)
    val front = (if (filled) c.sheet else c.ink).copy(alpha = if (enabled || filled) 1f else 0.5f)
    Row(
        modifier.heightIn(min = 48.dp).clip(shape)
            .then(if (filled) Modifier.background(c.ink.copy(alpha = if (enabled) 1f else 0.45f)) else Modifier.border(1.6.dp, c.ink.copy(alpha = if (enabled) 0.9f else 0.35f), shape))
            .pressable(enabled, onClick = onClick).padding(horizontal = 18.dp, vertical = 10.dp),
        Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), Alignment.CenterVertically,
    ) {
        if (glyph != null) GlyphArt(glyph, front, Modifier.size(18.dp))
        Txt(label, Type.label(16.sp), color = front, align = TextAlign.Center)
    }
}

/** One of a few choices. The chosen one is printed solid. */
@Composable
fun Choice(label: String, chosen: Boolean, modifier: Modifier = Modifier, detail: String = "", role: Role = Role.RadioButton, onClick: () -> Unit) {
    val c = LocalPrint.current; val shape = RoundedCornerShape(50)
    Row(
        modifier.heightIn(min = 48.dp).semantics { selected = chosen }.clip(shape)
            .then(if (chosen) Modifier.background(c.ink) else Modifier.border(1.6.dp, c.ink.copy(alpha = 0.75f), shape))
            .pressable(role = role, onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp),
        Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), Alignment.CenterVertically,
    ) {
        Txt(label, Type.label(15.sp), color = if (chosen) c.sheet else c.ink, maxLines = 1)
        if (detail.isNotEmpty()) Txt(detail, Type.code(13.sp), color = if (chosen) c.sheet else c.soft, maxLines = 1)
    }
}

/** On or off: a hole that slides along a slot. */
@Composable
fun Switch(checked: Boolean, label: String, onChange: (Boolean) -> Unit) {
    val c = LocalPrint.current
    val t by animateFloatAsState(if (checked) 1f else 0f, if (LocalReduceMotion.current) snap() else spring(0.75f, 500f), label = "switch")
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).semantics(mergeDescendants = true) { toggleableState = ToggleableState(checked); role = Role.Switch }
        .focusMark().clickable(remember { MutableInteractionSource() }, null) { onChange(!checked) }, verticalAlignment = Alignment.CenterVertically) {
        Txt(label, Type.strong(), Modifier.weight(1f))
        Box(Modifier.size(52.dp, 30.dp).drawBehind {
            val r = CornerRadius(size.height / 2)
            drawRoundRect(c.ink.copy(alpha = t), cornerRadius = r)
            val line = 1.8.dp.toPx()
            drawRoundRect(c.ink, Offset(line / 2, line / 2), androidx.compose.ui.geometry.Size(size.width - line, size.height - line), r, Stroke(line))
            drawCircle(androidx.compose.ui.graphics.lerp(c.ink, c.sheet, t), size.height * 0.29f, Offset(size.height / 2 + (size.width - size.height) * t, size.height / 2))
        })
    }
}

// Compose 1.13 deprecates the value-based text field; moving to TextFieldState changes input handling, so it is its own change.
@Suppress("DEPRECATION")
@Composable
fun Field(value: String, onChange: (String) -> Unit, hint: String, modifier: Modifier = Modifier, valid: Boolean = true, prose: Boolean = false, onDone: () -> Unit = {}) {
    val c = LocalPrint.current; val style = if (prose) Type.strong() else Type.code(18.sp)
    BasicTextField(
        value, onChange, modifier.semantics { contentDescription = hint }, singleLine = true, textStyle = style.copy(color = c.ink), cursorBrush = SolidColor(c.ink),
        keyboardOptions = KeyboardOptions(capitalization = if (prose) KeyboardCapitalization.Sentences else KeyboardCapitalization.None, imeAction = ImeAction.Done, autoCorrectEnabled = prose),
        keyboardActions = KeyboardActions(onDone = { onDone() }),
        decorationBox = { inner ->
            Box(Modifier.fillMaxWidth().heightIn(min = 50.dp).drawBehind { drawLine(c.ink, Offset(0f, size.height), Offset(size.width, size.height), (if (valid) 1.6.dp else 3.dp).toPx()) }, Alignment.CenterStart) {
                if (value.isEmpty()) Txt(hint, style, color = c.soft)
                inner()
            }
        },
    )
}

/** A mark for one commit of the day: a ring, or the punctum itself once the commit is the day's point. */
@Composable
fun PointMark(marked: Boolean, label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val c = LocalPrint.current; val reduce = LocalReduceMotion.current
    val fill = remember { Animatable(if (marked) 1f else 0f) }
    LaunchedEffect(marked) { val to = if (marked) 1f else 0f; if (reduce) fill.snapTo(to) else fill.animateTo(to, if (marked) spring(0.5f, 420f) else tween(140)) }
    Box(modifier.size(48.dp).semantics { selected = marked }.pressable(role = Role.RadioButton, label = label, onClick = onClick), Alignment.Center) {
        Canvas(Modifier.size(24.dp)) { punctum(center, 9.dp.toPx(), fill.value, c.ink, c.spot) }
    }
}

/** The one sign for "this was the point": a solid round of ink with the spot colour at its heart. [fill] runs from an open ring to that. */
fun DrawScope.punctum(at: Offset, r: Float, fill: Float, ink: Color, spot: Color) {
    val line = 1.8.dp.toPx()
    drawCircle(ink, r, at, style = Stroke(line))
    if (fill > 0f) { drawCircle(ink, r * fill.coerceAtMost(1.25f), at); drawCircle(spot, r * 0.46f * fill, at) }
}

/** A number pricked out of its surface. When it changes, the holes walk from the old figure to the new one. */
@Composable
fun PrickedNumber(text: String, height: Dp, modifier: Modifier = Modifier, color: Color = LocalPrint.current.ink, maxWidth: Dp = Dp.Unspecified) {
    val reduce = LocalReduceMotion.current
    val shift = remember { Animatable(1f) }
    // x, y and radius of every hole, centred on the figure, in units of its height
    var from by remember { mutableStateOf(holesOf(text)) }
    var to by remember { mutableStateOf(from) }
    LaunchedEffect(text) {
        val next = holesOf(text)
        if (next.contentEquals(to)) return@LaunchedEffect
        from = blend(from, to, shift.value); to = next
        if (reduce) shift.snapTo(1f) else { shift.snapTo(0f); shift.animateTo(1f, tween(320, easing = FastOutSlowInEasing)) }
    }
    val wide = Pricks.width(text)
    val h = if (maxWidth != Dp.Unspecified && height * wide > maxWidth) maxWidth / wide else height
    Canvas(modifier.size(h * wide, h).clearAndSetSemantics { }) {
        val now = if (shift.value >= 1f) to else blend(from, to, shift.value)
        for (i in now.indices step 3) drawCircle(color, now[i + 2] * size.height, Offset(center.x + now[i] * size.height, now[i + 1] * size.height))
    }
}

private fun holesOf(text: String): FloatArray {
    val half = Pricks.width(text) / 2; val p = Pricks.text(text)
    return FloatArray(p.size * 3) { i -> val q = p[i / 3]; when (i % 3) { 0 -> q.x - half; 1 -> q.y; else -> q.r } }
}

/** Pairs the holes of two figures in stroke order. The spare holes of the longer one double up on their neighbours and part. */
internal fun blend(a: FloatArray, b: FloatArray, t: Float): FloatArray {
    val n = a.size / 3; val m = b.size / 3; val k = maxOf(n, m)
    if (n == 0 || m == 0) return if (t < 0.5f) a else b
    return FloatArray(k * 3) { i ->
        val h = i / 3; val c = i % 3
        val x = a[(h * n / k) * 3 + c]; val y = b[(h * m / k) * 3 + c]
        x + (y - x) * t
    }
}

/** A light tap in the fingertip, no more than one every [gapMs]. */
@Composable
fun rememberTick(gapMs: Long = 45): () -> Unit {
    val view = LocalView.current; val on = LocalHaptics.current
    return remember(view, on, gapMs) {
        var last = 0L
        { val now = SystemClock.uptimeMillis(); if (on && now - last >= gapMs) { last = now; view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK) } }
    }
}

/** A firmer one, for a hole being punched. */
@Composable
fun rememberPunch(): () -> Unit {
    val view = LocalView.current; val on = LocalHaptics.current
    return remember(view, on) { { if (on) view.performHapticFeedback(if (android.os.Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.VIRTUAL_KEY) } }
}

internal fun UriHandler.openExternal(url: String, learning: Boolean = false) {
    if (!safeLink(url, learning)) return
    try { openUri(url) } catch (_: IllegalArgumentException) { /* Some managed devices have no browser. */ }
}

internal fun Float.px() = roundToInt()
internal val Round = CircleShape
