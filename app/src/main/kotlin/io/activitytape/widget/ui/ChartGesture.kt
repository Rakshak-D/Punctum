package io.activitytape.widget.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollDispatcher
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.unit.Velocity
import kotlinx.coroutines.launch
import kotlin.math.abs

@Composable
internal fun Modifier.chartInput(
    vararg keys: Any?,
    input: suspend PointerInputScope.(NestedScrollDispatcher) -> Unit,
): Modifier {
    val dispatcher = remember { NestedScrollDispatcher() }
    val connection = remember { object : NestedScrollConnection {} }
    return nestedScroll(connection, dispatcher).pointerInput(dispatcher, *keys) { input(dispatcher) }
}

/**
 * Ordinary vertical gestures and touches outside the data stay with the list and pager.
 * Once a scrub has consumed a move, Compose has cancelled the list's original drag.
 * If the stroke turns, explicitly feed the remaining motion to the scrolling ancestors.
 */
internal suspend fun PointerInputScope.readChart(
    dispatcher: NestedScrollDispatcher,
    accepts: (Offset) -> Boolean,
    onFinish: (completed: Boolean) -> Unit = {},
    onRead: (position: Offset, tap: Boolean) -> Unit,
) = awaitEachGesture {
    val down = awaitFirstDown()
    if (!accepts(down.position)) return@awaitEachGesture
    val slop = viewConfiguration.touchSlop
    var captured = false
    var reading = false
    var completed = false
    var travel = Offset.Zero
    var velocity: VelocityTracker? = null
    try {
        while (true) {
            val change = awaitPointerEvent().changes.singleOrNull() ?: break
            if (change.id != down.id || change.isConsumed) break
            val released = change.changedToUp()
            val move = change.positionChange()
            travel += move
            val x = abs(travel.x)
            val y = abs(travel.y)
            if (!captured) {
                if (y >= slop && y >= x) break
                if (x < slop) {
                    if (released && accepts(change.position)) {
                        change.consume()
                        onRead(change.position, true)
                    }
                    if (!change.pressed) break
                    continue
                }
                captured = true
            }
            change.consume()
            // Reserve an ambiguous diagonal without selecting. A deliberate change of
            // axis also works after an extended horizontal scrub.
            val horizontal = x >= 1.6f * y
            val turning = if (reading) abs(move.y) > 2 * abs(move.x) else !horizontal
            if (velocity == null && (y >= x || (y >= 2 * slop && turning))) {
                if (reading) { reading = false; onFinish(false) }
                velocity = VelocityTracker().apply { addPosition(change.previousUptimeMillis, travel - move) }
            }
            val tracker = velocity
            if (tracker != null) {
                tracker.addPosition(change.uptimeMillis, travel)
                val dy = Offset(0f, move.y)
                val pre = dispatcher.dispatchPreScroll(dy, NestedScrollSource.UserInput)
                dispatcher.dispatchPostScroll(Offset.Zero, dy - pre, NestedScrollSource.UserInput)
                if (released) {
                    val speed = tracker.calculateVelocity().y
                    val limit = viewConfiguration.maximumFlingVelocity
                    val fling = Velocity(0f, speed.coerceIn(-limit, limit))
                    dispatcher.coroutineScope.launch {
                        dispatcher.dispatchPostFling(Velocity.Zero, fling - dispatcher.dispatchPreFling(fling))
                    }
                }
            } else if (reading || horizontal) {
                reading = true
                onRead(change.position, false)
                completed = released
            }
            if (!change.pressed) break
        }
    } finally {
        if (reading) onFinish(completed)
    }
}
