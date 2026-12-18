package io.activitytape.widget.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.changedToUp
import kotlin.math.abs

/**
 * Decide once, in the Main pass before the scrolling ancestors. Never take a vertical
 * drag back from the page. A second pointer or a consumed event cancels the reading.
 */
internal suspend fun PointerInputScope.readChart(
    onFinish: (completed: Boolean) -> Unit = {},
    onRead: (position: Offset, tap: Boolean) -> Unit,
) = awaitEachGesture {
    val down = awaitFirstDown()
    var dragging = false
    var completed = false
    try {
        while (true) {
            val change = awaitPointerEvent().changes.singleOrNull() ?: break
            if (change.id != down.id || change.isConsumed) break
            val delta = change.position - down.position
            if (!dragging && delta.getDistance() > viewConfiguration.touchSlop) {
                if (abs(delta.y) >= abs(delta.x)) break
                dragging = true
            }
            if (change.changedToUp()) {
                change.consume()
                onRead(change.position, !dragging)
                completed = true
                break
            }
            if (!change.pressed) break
            if (dragging) {
                change.consume()
                onRead(change.position, false)
            }
        }
    } finally {
        if (dragging) onFinish(completed)
    }
}
