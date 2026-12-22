package io.activitytape.widget.art

import io.activitytape.widget.domain.DAY_MINUTES
import io.activitytape.widget.domain.WATCH_MINUTES
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * A day on the disc. The angle is the time, clockwise with midnight at the top. The distance from the centre is the note:
 * each three-hour watch climbs one scale, so it starts near the hub and ends near the rim, and a full day draws eight arms.
 */
class Rosette(val cx: Float, val cy: Float, val radius: Float) {
    val inner = radius * 0.50f
    val outer = radius * 0.94f
    val hole = radius * 0.034f

    fun angle(minute: Float): Double = minute / DAY_MINUTES.toDouble() * 2 * PI
    fun reach(minute: Float): Float { val f = (minute % WATCH_MINUTES) / WATCH_MINUTES; return inner + (outer - inner) * (0.05f + 0.88f * f) }

    /** Where [minute] sits when the disc has been turned so that [under] is at the top, beneath the comb. */
    fun x(minute: Float, under: Float = 0f): Float = cx + reach(minute) * sin(angle(minute - under)).toFloat()
    fun y(minute: Float, under: Float = 0f): Float = cy - reach(minute) * cos(angle(minute - under)).toFloat()

    fun onDisc(x: Float, y: Float) = hypot(x - cx, y - cy) <= radius
    fun onHub(x: Float, y: Float) = hypot(x - cx, y - cy) < radius * 0.42f

    /** The minutes the disc moves through when a finger goes from one place to another. Pulling the top leftwards moves time forward. */
    fun turned(x0: Float, y0: Float, x1: Float, y1: Float): Float {
        var d = atan2((y1 - cy).toDouble(), (x1 - cx).toDouble()) - atan2((y0 - cy).toDouble(), (x0 - cx).toDouble())
        if (d > PI) d -= 2 * PI
        if (d < -PI) d += 2 * PI
        return (-d / (2 * PI) * DAY_MINUTES).toFloat()
    }

    companion object {
        /** The quarter hours, which the Middle Ages called puncta. Twelve to a watch. */
        val QUARTERS: List<Float> = List(DAY_MINUTES / 15) { it * 15f + 7.5f }
    }
}
