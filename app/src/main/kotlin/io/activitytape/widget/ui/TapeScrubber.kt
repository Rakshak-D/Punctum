package io.activitytape.widget.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.focusable
import androidx.compose.ui.input.key.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.activitytape.widget.domain.*
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.*

private val MONTH = DateTimeFormatter.ofPattern("MMM", Locale.ENGLISH)
private val LONG = DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.ENGLISH)

/**
 * The punched tape. One column per day, eight tracks per column (3 hours each).
 *
 * Performance contract: the paper-with-holes bitmap is built once per (data, size, colours). Dragging only changes
 * [liveIndex], which is read exclusively inside the draw phase, so scrubbing never recomposes anything.
 */
@Composable
fun TapeScrubber(
    activity: Activity,
    days: Int,
    selected: LocalDate,
    end: LocalDate,
    onScrub: (LocalDate) -> Unit,
    onSettle: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 156.dp,
    arrival: Int = 0,
) {
    val c = LocalColors.current
    val measurer = rememberTextMeasurer()
    val tick = rememberTick()
    val reduce = LocalReduceMotion.current
    val cols = days
    val start = end.minusDays(cols - 1L)
    val settle by rememberUpdatedState(onSettle)
    val scrub by rememberUpdatedState(onScrub)
    val haptic by rememberUpdatedState(tick)
    fun indexOf(d: LocalDate) = (d.toEpochDay() - start.toEpochDay()).toInt().coerceIn(0, cols - 1)

    var liveIndex by remember(cols, end) { mutableIntStateOf(indexOf(selected)) }
    var scrubbing by remember { mutableStateOf(false) }
    LaunchedEffect(selected, cols, end) { if (!scrubbing) liveIndex = indexOf(selected) }

    // Arrival pulse: an expanding ring around the newest hole when fresh commits show up.
    val pulse = remember { Animatable(1f) }
    LaunchedEffect(arrival) { if (arrival > 0 && !reduce) { pulse.snapTo(0f); pulse.animateTo(1f, tween(1400, easing = FastOutSlowInEasing)) } }

    // Where the pawls are, in columns. While a finger is on the tape they are exactly under it.
    val pawlAt = remember(cols, end) { Animatable(indexOf(selected).toFloat()) }
    LaunchedEffect(liveIndex, scrubbing, reduce) {
        if (scrubbing || reduce) pawlAt.snapTo(liveIndex.toFloat()) else pawlAt.animateTo(liveIndex.toFloat(), spring(dampingRatio = 0.72f, stiffness = 900f))
    }

    val latest = activity.latest
    val desc = "Commit tape, $cols days ending ${end.format(LONG)}. Selected ${selected.format(LONG)}: ${spokenCount(activity.countLabel(selected))}. Swipe sideways to change day."


    // Rebuilt only when what it draws changes. A modifier that is a fresh lambda on every recomposition throws away the
    // cached tape bitmap each time a day settles.
    val artwork = remember(activity, cols, c, start) {
        Modifier.drawWithCache {
            val side = 36.dp.toPx(); val top = 14.dp.toPx(); val axis = max(26.dp.toPx(), 9.sp.toPx() * 1.5f + 8.dp.toPx())
            val tapeW = size.width - side - 20.dp.toPx(); val tapeH = size.height - top - axis
            val colW = tapeW / cols; val rowH = tapeH / TRACKS; val unit = min(colW, rowH)
            fun cx(i: Int) = side + colW * (i + 0.5f)
            fun cy(t: Int) = top + rowH * (t + 0.5f)
            val labelStyle = Type.caps().copy(color = c.soft, fontSize = 9.sp)
            val ticks = mutableListOf<Pair<Float, androidx.compose.ui.text.TextLayoutResult>>()
            val bitmap = paperWithHoles(c.paper) {
                for (i in 0 until cols) {
                    val d = activity.day(start.plusDays(i.toLong()))
                    for (t in 0 until TRACKS) {
                        val n = d.perTrack[t]
                        if (n > 0) punch(Offset(cx(i), cy(t)), holeRadius(unit, n))
                        else drawCircle(c.ink.copy(alpha = 0.16f), max(0.8.dp.toPx(), unit * 0.07f), Offset(cx(i), cy(t)))
                    }
                    punch(Offset(cx(i), top + rowH * 4f), unit * 0.12f)
                }
                for (track in 0 until TRACKS step 2) {
                    val stamp = measurer.measure("%02d".format(Locale.ENGLISH, track * 3), labelStyle)
                    drawText(stamp, topLeft = Offset((side - stamp.size.width) / 2, cy(track) - stamp.size.height / 2))
                }
                // month ticks
                var lastX = -1e9f
                for (i in 0 until cols) {
                    val d = start.plusDays(i.toLong())
                    if (d.dayOfMonth == 1 || i == 0) {
                        val x = side + colW * i
                        val layout = measurer.measure(if (d.dayOfMonth == 1) d.format(MONTH).uppercase() else "${d.dayOfMonth} ${d.format(MONTH).uppercase()}", labelStyle)
                        if (x - lastX > 56.dp.toPx() && x + layout.size.width < size.width - side - 40.dp.toPx()) { ticks += x to layout; lastX = x }
                    }
                }
            }
            val ringStroke = Stroke(1.6.dp.toPx())
            val newestAt = latest?.let { l -> (l.day.toEpochDay() - start.toEpochDay()).toInt().takeIf { it in 0 until cols }?.let { it to trackOf(l.hour) } }
            onDrawWithContent {
                if (c.dark) drawRect(c.ink)
                drawImage(bitmap)
                val i = liveIndex.coerceIn(0, cols - 1)
                // The column being read: every hole in it lights, and the pawls close on it. They glide when the day changes by
                // itself, and follow the finger exactly while scrubbing.
                val d = activity.day(start.plusDays(i.toLong()))
                for (t in 0 until TRACKS) {
                    val n = d.perTrack[t]
                    with(Reader) { lit(Offset(cx(i), cy(t)), if (n > 0) holeRadius(unit, n) else max(1.3.dp.toPx(), unit * 0.13f), c.accent) }
                }
                drawCircle(c.accent, unit * 0.2f, Offset(cx(i), top + rowH * 4f))
                val px = side + colW * (pawlAt.value + 0.5f)
                with(Reader) { pawls(px, top, top + tapeH, c.accent, 5.dp) }
                val label = start.plusDays(i.toLong()).let { it.dayOfMonth.toString() }
                val tl = measurer.measure(label, Type.caps().copy(color = c.accent, fontSize = 9.sp))
                val x = (cx(i) - tl.size.width / 2f).coerceIn(side, (size.width - 20.dp.toPx() - tl.size.width).coerceAtLeast(side))
                val y = top + tapeH + 6.dp.toPx()
                for ((left, text) in ticks) {
                    if (left + text.size.width + 8.dp.toPx() < x || left > x + tl.size.width + 8.dp.toPx())
                        drawText(text, topLeft = Offset(left, y))
                }
                drawText(tl, topLeft = Offset(x, y))
                newestAt?.let { (ci, t) ->
                    val p = pulse.value
                    drawCircle(c.accent, unit * (0.64f + 1.6f * p), Offset(cx(ci), cy(t)), alpha = if (p < 1f) (1f - p) * 0.9f else 0.0f, style = Stroke(1.4.dp.toPx()))
                    if (System.currentTimeMillis() - latest.epochMs in 0 until 3 * 3_600_000L) drawCircle(c.accent, unit * 0.64f, Offset(cx(ci), cy(t)), style = Stroke(1.2.dp.toPx()))
                }
            }
        }
    }

    androidx.compose.foundation.layout.Box(
        modifier.fillMaxWidth().height(height + if (androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.3f) 10.dp else 0.dp)
            .semantics {
                contentDescription = desc
                customActions = listOf(
                    CustomAccessibilityAction("Previous day") { if (selected > activity.today.minusDays(179)) { settle(selected.minusDays(1)); true } else false },
                    CustomAccessibilityAction("Next day") { if (selected < activity.today) { settle(selected.plusDays(1)); true } else false },
                )
            }
            .onKeyEvent { e ->
                val step = when (e.key) {
                    Key.DirectionLeft -> -1L
                    Key.DirectionRight -> 1L
                    else -> return@onKeyEvent false
                }
                if (e.type == KeyEventType.KeyDown) {
                    val next = selected.plusDays(step)
                    if (next in activity.today.minusDays(179)..activity.today) settle(next)
                }
                true
            }.focusMark().focusable()
            .pointerInput(cols, end) {
                val side = 36.dp.toPx()
                fun dayAt(x: Float): Int = (((x - side) / (size.width - side - 20.dp.toPx())) * cols).toInt().coerceIn(0, cols - 1)
                fun move(x: Float) { val i = dayAt(x); if (i != liveIndex) { liveIndex = i; haptic(); scrub(start.plusDays(i.toLong())) } }
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val slop = awaitHorizontalTouchSlopOrCancellation(down.id) { change, _ -> change.consume() }
                    if (slop != null) {
                        scrubbing = true; move(slop.position.x)
                        horizontalDrag(slop.id) { move(it.position.x); it.consume() }
                        scrubbing = false; settle(start.plusDays(liveIndex.toLong()))
                    } else {
                        val up = currentEvent.changes.firstOrNull { it.id == down.id && it.changedToUp() }
                        if (up != null) { move(up.position.x); settle(start.plusDays(dayAt(up.position.x).toLong())) }
                    }
                }
            }
            .then(artwork),
    ) {}
}
