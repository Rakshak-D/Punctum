package io.activitytape.widget.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.activitytape.widget.domain.*
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.*

private val MONTH = DateTimeFormatter.ofPattern("MMM", Locale.ENGLISH)
private val LONG = DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.ENGLISH)

/**
 * Where everything sits on the tape, shared by the drawing and the touch handling so a tap always lands on the hole it hits.
 * One column per day; eight tracks of three hours; Mondays are marked at the tape's edges and weekends are printed on a
 * darker stock, so a week reads as a unit without any extra line through the middle of the tape.
 */
internal class TapeGeo(val width: Float, val height: Float, val cols: Int, density: Float, fontScale: Float) {
    val side = 36f * density
    val right = 20f * density
    val top = 16f * density
    val axis = max(30f * density, 9f * density * fontScale * 1.5f + 14f * density)
    val tapeW = width - side - right
    val tapeH = height - top - axis
    val colW = tapeW / cols
    val rowH = tapeH / TRACKS
    val unit = min(colW, rowH)
    fun cx(i: Int) = side + colW * (i + 0.5f)
    fun cy(t: Int) = top + rowH * (t + 0.5f)
    fun colAt(x: Float) = (((x - side) / tapeW) * cols).toInt().coerceIn(0, cols - 1)
    /** The track under [y], or -1 when [y] is outside the tape. */
    fun trackAt(y: Float): Int = if (y < top || y > top + tapeH) -1 else ((y - top) / rowH).toInt().coerceIn(0, TRACKS - 1)
}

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
    height: Dp = 164.dp,
    arrival: Int = 0,
    /** Counts completed syncs; each one sends the reading head once across the tape. */
    pass: Int = 0,
    /** The interval being read on the selected day, or -1. */
    track: Int = -1,
    onTrack: (LocalDate, Int) -> Unit = { _, _ -> },
) {
    val c = LocalColors.current
    val measurer = rememberTextMeasurer()
    val tick = rememberTick()
    val reduce = LocalReduceMotion.current
    val density = androidx.compose.ui.platform.LocalDensity.current
    val cols = days
    val start = end.minusDays(cols - 1L)
    val settle by rememberUpdatedState(onSettle)
    val scrub by rememberUpdatedState(onScrub)
    val pickTrack by rememberUpdatedState(onTrack)
    val haptic by rememberUpdatedState(tick)
    fun indexOf(d: LocalDate) = (d.toEpochDay() - start.toEpochDay()).toInt().coerceIn(0, cols - 1)

    var liveIndex by remember(cols, end) { mutableIntStateOf(indexOf(selected)) }
    var scrubbing by remember { mutableStateOf(false) }
    LaunchedEffect(selected, cols, end) { if (!scrubbing) liveIndex = indexOf(selected) }

    // A fresh commit stamps the tape: a ring spreads from the newest hole.
    val pulse = remember { Animatable(1f) }
    LaunchedEffect(arrival) { if (arrival > 0 && !reduce) { pulse.snapTo(0f); pulse.animateTo(1f, tween(1400, easing = FastOutSlowInEasing)) } }
    // A finished sync sends the reading head once across the tape, so "it just looked again" can be seen.
    val sweep = remember { Animatable(1f) }
    LaunchedEffect(pass) { if (pass > 0 && !reduce) { sweep.snapTo(0f); sweep.animateTo(1f, tween(900, easing = FastOutSlowInEasing)) } }

    // Where the pawls are, in columns. While a finger is on the tape they are exactly under it.
    val pawlAt = remember(cols, end) { Animatable(indexOf(selected).toFloat()) }
    LaunchedEffect(liveIndex, scrubbing, reduce) {
        if (scrubbing || reduce) pawlAt.snapTo(liveIndex.toFloat()) else pawlAt.animateTo(liveIndex.toFloat(), spring(dampingRatio = 0.72f, stiffness = 900f))
    }

    val latest = activity.latest
    val fontScale = density.fontScale
    val desc = "Commit tape, $cols days ending ${end.format(LONG)}. Selected ${selected.format(LONG)}: ${spokenCount(activity.countLabel(selected))}. Swipe sideways to change day."

    // Rebuilt only when what it draws changes. A modifier that is a fresh lambda on every recomposition throws away the
    // cached tape bitmap each time a day settles.
    val artwork = remember(activity, cols, c, start, track) {
        Modifier.drawWithCache {
            val g = TapeGeo(size.width, size.height, cols, density.density, fontScale)
            val labelStyle = Type.caps().copy(color = c.soft, fontSize = 9.sp)
            val weekStyle = Type.caps().copy(color = c.ink.copy(alpha = 0.62f), fontSize = 9.sp)
            val weeks = ArrayList<Pair<Float, TextLayoutResult>>()
            val bitmap = paperWithHoles(c.paper, c.ink.copy(alpha = if (c.dark) 0.5f else 0.34f)) {
                // Weekends are a darker stock. The band ends exactly at a Monday boundary, which is where the week mark sits.
                for (i in 0 until cols) {
                    val d = start.plusDays(i.toLong())
                    if (d.dayOfWeek == DayOfWeek.SATURDAY || d.dayOfWeek == DayOfWeek.SUNDAY)
                        drawRect(c.ink.copy(alpha = if (c.dark) 0.10f else 0.065f), Offset(g.side + g.colW * i, g.top - 7.dp.toPx()), androidx.compose.ui.geometry.Size(g.colW, g.tapeH + 14.dp.toPx()))
                }
                val dash = PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 3.dp.toPx()))
                for (i in 0 until cols) {
                    val date = start.plusDays(i.toLong())
                    val d = activity.day(date)
                    if (!activity.known(date) && d.count == 0) {
                        // Not read, which is not the same as quiet: a dashed strip instead of a column of dimples.
                        drawLine(c.ink.copy(alpha = 0.22f), Offset(g.cx(i), g.top + g.rowH * 0.5f), Offset(g.cx(i), g.top + g.rowH * 7.5f), 1.dp.toPx(), pathEffect = dash)
                        continue
                    }
                    for (t in 0 until TRACKS) {
                        val n = d.perTrack[t]
                        if (n > 0) punch(Offset(g.cx(i), g.cy(t)), holeRadius(g.unit, n))
                        else drawCircle(c.ink.copy(alpha = 0.16f), max(0.8.dp.toPx(), g.unit * 0.07f), Offset(g.cx(i), g.cy(t)))
                    }
                }
                for (track in 0 until TRACKS step 2) {
                    val stamp = measurer.measure("%02d".format(Locale.ENGLISH, track * 3), labelStyle)
                    drawText(stamp, topLeft = Offset((g.side - stamp.size.width) / 2, g.cy(track) - stamp.size.height / 2))
                }
                drawText(measurer.measure("IST", labelStyle.copy(fontSize = 8.sp)), topLeft = Offset(2.dp.toPx(), 1.dp.toPx()))
                // Week marks: a notch in the top and bottom margins at every Monday, and its date under the tape.
                val tickTop = g.top - 8.dp.toPx(); val tickLen = 4.dp.toPx(); val tickBottom = g.top + g.tapeH + 4.dp.toPx()
                var lastRight = -1e9f
                var first = true
                for (i in 0 until cols) {
                    val d = start.plusDays(i.toLong())
                    if (d.dayOfWeek != DayOfWeek.MONDAY) continue
                    val x = g.side + g.colW * i
                    drawLine(c.ink.copy(alpha = 0.4f), Offset(x, tickTop), Offset(x, tickTop + tickLen), 1.dp.toPx())
                    drawLine(c.ink.copy(alpha = 0.4f), Offset(x, tickBottom), Offset(x, tickBottom + tickLen), 1.dp.toPx())
                    val text = if (first || d.dayOfMonth <= 7) "${d.dayOfMonth} ${d.format(MONTH).uppercase()}" else "${d.dayOfMonth}"
                    val layout = measurer.measure(text, weekStyle)
                    if (x > lastRight + 6.dp.toPx() && x + layout.size.width < g.side + g.tapeW - 28.dp.toPx()) { weeks += x to layout; lastRight = x + layout.size.width }
                    first = false
                }
            }
            val newestAt = latest?.let { l -> (l.day.toEpochDay() - start.toEpochDay()).toInt().takeIf { it in 0 until cols }?.let { it to trackOf(l.hour) } }
            val todayLabel = measurer.measure("TODAY", labelStyle.copy(color = c.ink.copy(alpha = 0.62f)))
            val showToday = end == activity.today
            fun DrawScope.fill(i: Int, dim: Boolean) {
                val d = activity.day(start.plusDays(i.toLong()))
                for (t in 0 until TRACKS) {
                    val n = d.perTrack[t]
                    val chosen = track < 0 || t == track
                    val col = if (chosen) c.accent else c.accent.copy(alpha = 0.32f)
                    with(Reader) { lit(Offset(g.cx(i), g.cy(t)), if (n > 0) holeRadius(g.unit, n) * (if (!dim && track == t) 1.14f else 1f) else max(1.3.dp.toPx(), g.unit * 0.13f), col) }
                }
            }
            onDrawWithContent {
                drawImage(bitmap)
                val i = liveIndex.coerceIn(0, cols - 1)
                // The column being read: every hole in it lights, and the pawls close on it. They glide when the day changes by
                // itself, and follow the finger exactly while scrubbing.
                val known = activity.known(start.plusDays(i.toLong())) || activity.day(start.plusDays(i.toLong())).count > 0
                if (known) fill(i, scrubbing)
                val px = g.side + g.colW * (pawlAt.value + 0.5f)
                with(Reader) { pawls(px, g.top, g.top + g.tapeH, c.accent, 5.dp) }
                val label = start.plusDays(i.toLong()).dayOfMonth.toString()
                val tl = measurer.measure(label, Type.caps().copy(color = c.accent, fontSize = 9.sp))
                val x = (g.cx(i) - tl.size.width / 2f).coerceIn(g.side, (size.width - g.right - tl.size.width).coerceAtLeast(g.side))
                val y = g.top + g.tapeH + 10.dp.toPx()
                for ((left, text) in weeks) {
                    if (left + text.size.width + 6.dp.toPx() < x || left > x + tl.size.width + 6.dp.toPx()) drawText(text, topLeft = Offset(left, y))
                }
                val tx = size.width - g.right - todayLabel.size.width
                if (showToday && (tx > x + tl.size.width + 8.dp.toPx() || tx + todayLabel.size.width < x - 8.dp.toPx())) drawText(todayLabel, topLeft = Offset(tx, y))
                drawText(tl, topLeft = Offset(x, y))
                newestAt?.let { (ci, t) ->
                    val p = pulse.value
                    drawCircle(c.accent, g.unit * (0.64f + 1.6f * p), Offset(g.cx(ci), g.cy(t)), alpha = if (p < 1f) (1f - p) * 0.9f else 0.0f, style = Stroke(1.4.dp.toPx()))
                    if (System.currentTimeMillis() - latest.epochMs in 0 until 3 * 3_600_000L) drawCircle(c.accent, g.unit * 0.64f, Offset(g.cx(ci), g.cy(t)), style = Stroke(1.2.dp.toPx()))
                }
                val s = sweep.value
                if (s < 1f) {
                    val sx = g.side + g.tapeW * s
                    drawLine(c.accent.copy(alpha = (1f - s) * 0.85f), Offset(sx, g.top - 4.dp.toPx()), Offset(sx, g.top + g.tapeH + 4.dp.toPx()), 1.6.dp.toPx())
                }
            }
        }
    }

    androidx.compose.foundation.layout.Box(
        modifier.fillMaxWidth().height(height + if (density.fontScale > 1.3f) 10.dp else 0.dp)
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
            .pointerInput(cols, end, activity) {
                val g = TapeGeo(size.width.toFloat(), size.height.toFloat(), cols, density.density, fontScale)
                fun move(x: Float) { val i = g.colAt(x); if (i != liveIndex) { liveIndex = i; haptic(); scrub(start.plusDays(i.toLong())) } }
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val slop = awaitHorizontalTouchSlopOrCancellation(down.id) { change, _ -> change.consume() }
                    if (slop != null) {
                        scrubbing = true; move(slop.position.x)
                        horizontalDrag(slop.id) { move(it.position.x); it.consume() }
                        scrubbing = false; settle(start.plusDays(liveIndex.toLong()))
                    } else {
                        val up = currentEvent.changes.firstOrNull { it.id == down.id && it.changedToUp() }
                        if (up != null) {
                            val day = start.plusDays(g.colAt(up.position.x).toLong())
                            move(up.position.x); settle(day)
                            // Touching a hole reads what it holds: that interval's commits.
                            val t = g.trackAt(up.position.y)
                            pickTrack(day, if (t >= 0 && activity.day(day).perTrack[t] > 0) t else -1)
                        }
                    }
                }
            }
            .then(artwork),
    ) {}
}
