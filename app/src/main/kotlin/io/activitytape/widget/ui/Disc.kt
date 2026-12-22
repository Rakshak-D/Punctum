package io.activitytape.widget.ui

import android.os.SystemClock
import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.animateDecay
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.activitytape.widget.art.Rosette
import io.activitytape.widget.domain.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.*

/** One commit as a hole: its minute and what identifies it. */
class Hole(val minute: Float, val key: String, val point: Boolean)

fun holes(day: Day, point: Point?): List<Hole> = day.commits.map { Hole(Ist.minuteOfDay(it.epochMs).toFloat(), it.key, it.key == point?.key) }.sortedBy { it.point }

/** How long the ring from a struck hole spreads, in milliseconds. */
private const val RING = 420L

/** Everything on the disc but the number. [under] is the minute at the comb; [until] is where the day has got to. */
internal fun DrawScope.disc(r: Rosette, c: Print, holes: List<Hole>, under: Float, until: Float, unread: Boolean, struck: List<Pair<String, Long>>, hours: List<TextLayoutResult>, comb: Float = 1f) {
    drawCircle(c.body, r.radius, Offset(r.cx, r.cy))
    // Fifteen minutes is a punctum: a quarter hour already spent is pricked, one still to come is not there yet.
    val fine = max(0.9.dp.toPx(), r.radius * 0.0062f)
    for (q in Rosette.QUARTERS) if (q <= until && !unread) drawCircle(c.lit.copy(alpha = 0.42f), fine, Offset(r.x(q, under), r.y(q, under)))
    if (unread) drawCircle(c.lit.copy(alpha = 0.5f), (r.inner + r.outer) / 2, Offset(r.cx, r.cy), style = Stroke(1.4.dp.toPx(), pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 6.dp.toPx()))))
    // Hours stand upright however the disc is turned, in the gap between the end of one arm and the start of the next.
    val at = r.inner + (r.outer - r.inner) * 0.60f
    hours.forEachIndexed { i, text ->
        val a = r.angle(i * WATCH_MINUTES - under); val x = at * sin(a).toFloat(); val y = -at * cos(a).toFloat()
        // An hour passing behind the comb steps out of its way.
        val clear = if (y > 0 || comb == 0f) 1f else ((abs(x - r.radius * 0.04f) / r.radius - 0.085f) / 0.04f).coerceIn(0f, 1f)
        if (clear > 0f) drawText(text, c.lit.copy(alpha = 0.72f * clear), Offset(r.cx + x - text.size.width / 2f, r.cy + y - text.size.height / 2f))
    }
    val now = SystemClock.uptimeMillis()
    for (h in holes) {
        val p = Offset(r.x(h.minute, under), r.y(h.minute, under))
        val hit = struck.lastOrNull { it.first == h.key }?.let { (now - it.second).toFloat() / RING }?.takeIf { it in 0f..1f }
        if (hit != null) drawCircle(c.lit.copy(alpha = (1 - hit) * 0.9f), r.hole * (1.2f + 2.6f * hit), p, style = Stroke(1.6.dp.toPx() * (1 - hit) + 0.5f))
        val size = r.hole * (1f + 0.5f * (hit?.let { sin((1 - it) * PI.toFloat() / 2) } ?: 0f))
        if (h.point) { drawCircle(c.body, size * 1.95f, p); drawCircle(c.spot, size * 1.95f, p, style = Stroke(1.6.dp.toPx())); drawCircle(c.spot, size * 1.18f, p) }
        else { drawCircle(c.body, size + 1.1.dp.toPx(), p); drawCircle(c.lit, size, p) } // a sliver of the disc is left between neighbours, so that each can be counted
    }
    if (comb > 0f) comb(r, c, struck, holes, now, comb)
}

/** Eight steel teeth, one to a note, over the top of the disc: long ones low, short ones high. One that was just plucked still shakes. */
private fun DrawScope.comb(r: Rosette, c: Print, struck: List<Pair<String, Long>>, holes: List<Hole>, now: Long, alpha: Float) {
    val top = r.cy - r.outer; val end = r.cy - r.inner
    fun base(y: Float) = r.cx + r.radius * (0.066f + 0.090f * (y - top) / (end - top))
    val ink = c.lit.copy(alpha = 0.62f * alpha); val w = 1.5.dp.toPx()
    drawLine(ink, Offset(base(top), top), Offset(base(end), end), 2.6.dp.toPx(), StrokeCap.Round)
    for (t in 0 until TINES) {
        val y = r.cy - r.reach((t + 0.5f) * WATCH_MINUTES / TINES)
        val ago = struck.lastOrNull { s -> holes.firstOrNull { it.key == s.first }?.let { Watch.tine(it.minute.toInt()) == t } == true }?.let { now - it.second }
        val bend = if (ago != null && ago in 0..RING) (sin(ago / 14.0) * exp(-ago / 120.0)).toFloat() * r.hole * 0.9f else 0f
        drawLine(if (bend != 0f) c.lit else ink, Offset(base(y), y), Offset(r.cx + r.hole * 0.35f, y + bend), w, StrokeCap.Round)
    }
}

@Composable
internal fun rememberHours(measurer: TextMeasurer = rememberTextMeasurer()): List<TextLayoutResult> {
    val density = androidx.compose.ui.platform.LocalDensity.current
    // Hours are part of the instrument's face, so they grow a little with the font size and then stop.
    val size = (12f * density.fontScale.coerceAtMost(1.3f) / density.fontScale).sp
    return remember(measurer, density) { List(8) { measurer.measure("%02d".format(it * 3), Type.code(size)) } }
}

/**
 * The day as a disc that can be turned by its edge. A stroke that goes round turns it; a stroke towards or away from the
 * middle is left alone, so the page still scrolls under the thumb.
 */
@Composable
fun Disc(
    day: Day, point: Point?, dial: Dial, today: java.time.LocalDate, now: Float, known: Boolean, count: String, modifier: Modifier = Modifier,
    onTurn: (Float) -> Unit, onHold: () -> Unit, onRelease: () -> Unit, onHub: () -> Unit, onStep: (Int) -> Unit, onSeek: (Commit) -> Unit,
) {
    val c = LocalPrint.current
    val holes = remember(day, point) { holes(day, point) }
    val hours = rememberHours()
    val scope = rememberCoroutineScope()
    val turn by rememberUpdatedState(onTurn); val hold by rememberUpdatedState(onHold); val release by rememberUpdatedState(onRelease)
    // A struck hole keeps the picture alive until its ring has gone.
    var frame by remember { mutableLongStateOf(0L) }
    LaunchedEffect(dial.struck.lastOrNull()) {
        val last = dial.struck.lastOrNull() ?: return@LaunchedEffect
        while (SystemClock.uptimeMillis() - last.second <= RING) withFrameMillis { frame = it }
        frame = 0
    }
    val order = remember(day) { day.commits.sortedBy { it.epochMs } }
    val said = spokenCount(count)
    BoxWithConstraints(modifier.aspectRatio(1f), Alignment.Center) {
        val side = maxWidth
        Canvas(Modifier.fillMaxSize()
            .semantics {
                contentDescription = "The day as a disc. ${if (day.date == today) "Today" else day.date.format(LONG)}: $said."
                val under = nearest(day, dial.under(today, now))
                stateDescription = if (dial.resting || under == null) said else "${clock(under.epochMs)}, ${under.shortRepo}: ${under.message}"
                customActions = buildList {
                    add(CustomAccessibilityAction("Previous day") { onStep(-1); true })
                    if (dial.date(today) < today) add(CustomAccessibilityAction("Next day") { onStep(1); true })
                    val i = order.indexOf(under)
                    order.getOrNull(if (dial.resting) 0 else i + 1)?.let { add(CustomAccessibilityAction("Next commit") { onSeek(it); true }) }
                    if (!dial.resting) order.getOrNull(i - 1)?.let { add(CustomAccessibilityAction("Previous commit") { onSeek(it); true }) }
                }
            }
            .pointerInput(Unit) {
                var fling: Job? = null
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val r = Rosette(size.width / 2f, size.height / 2f, size.width / 2f)
                    if (!r.onDisc(down.position.x, down.position.y) || r.onHub(down.position.x, down.position.y)) return@awaitEachGesture
                    fling?.cancel(); hold()
                    var held = false; var travel = Offset.Zero; var speed = 0f; var last = down.uptimeMillis
                    while (true) {
                        val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                        if (change.isConsumed) break
                        val from = change.position - change.positionChange()
                        travel += change.positionChange()
                        if (!held && travel.getDistance() >= viewConfiguration.touchSlop * 0.95f) {
                            val out = down.position - Offset(r.cx, r.cy)
                            val radial = abs(travel.x * out.x + travel.y * out.y); val around = abs(travel.x * out.y - travel.y * out.x)
                            if (around < radial) break
                            held = true
                        }
                        if (held) {
                            val minutes = r.turned(from.x, from.y, change.position.x, change.position.y)
                            val dt = (change.uptimeMillis - last).coerceAtLeast(1)
                            speed = speed * 0.6f + minutes / dt * 1000f * 0.4f; last = change.uptimeMillis
                            change.consume(); turn(minutes)
                        }
                        if (change.changedToUp() || !change.pressed) break
                    }
                    if (held) fling = scope.throwDisc(if (SystemClock.uptimeMillis() - last > 90) 0f else speed, { turn(it) }, { release() })
                }
            }) {
            frame
            val r = Rosette(size.width / 2, size.height / 2, size.width / 2)
            disc(r, c, holes, dial.under(today, now), if (day.date == today) now else DAY_MINUTES.toFloat(), !known && day.count == 0, dial.struck, hours)
        }
        Box(Modifier.fillMaxSize(0.42f).pressable(enabled = day.count > 0, label = if (dial.playing) "Stop" else "Play the day. $said.", onClick = onHub), Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                PrickedNumber(count, side * 0.19f, color = c.lit, maxWidth = side * 0.36f)
                Spacer(Modifier.height(side * 0.022f))
                Txt(if (count == "1") "commit" else "commits", Type.label(15.sp), color = c.lit, maxLines = 1)
            }
        }
    }
}

/** A let-go disc runs on and slows, as a thing with weight does. */
private fun CoroutineScope.throwDisc(speed: Float, turn: (Float) -> Unit, end: () -> Unit): Job = launch {
    if (abs(speed) > 60f) {
        var last = 0f
        AnimationState(0f, speed.coerceIn(-4200f, 4200f)).animateDecay(exponentialDecay(frictionMultiplier = 1.3f, absVelocityThreshold = 12f)) { turn(value - last); last = value }
    }
    end()
}

internal val CLOCK: java.time.format.DateTimeFormatter = java.time.format.DateTimeFormatter.ofPattern("HH:mm", java.util.Locale.ENGLISH).withZone(Ist.ZONE)
internal fun clock(ms: Long): String = CLOCK.format(java.time.Instant.ofEpochMilli(ms))

/** The disc with nothing behind it: for the welcome page, and for the wait before the first reading. */
@Composable
internal fun IdleDisc(holes: List<Hole>, modifier: Modifier = Modifier, moving: Boolean = true, until: Float = DAY_MINUTES.toFloat(), unread: Boolean = false) {
    val c = LocalPrint.current; val hours = rememberHours(); val reduce = LocalReduceMotion.current
    var under by remember { mutableFloatStateOf(0f) }
    if (moving && !reduce) LaunchedEffect(Unit) { var last = withFrameMillis { it }; while (true) withFrameMillis { under = (under + (it - last) * 0.022f) % DAY_MINUTES; last = it } }
    Canvas(modifier.aspectRatio(1f).clearAndSetSemantics { }) {
        val r = Rosette(size.width / 2, size.height / 2, size.width / 2)
        disc(r, c, holes, under, until, unread, emptyList(), hours)
    }
}
