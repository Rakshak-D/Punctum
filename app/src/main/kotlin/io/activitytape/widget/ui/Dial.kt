package io.activitytape.widget.ui

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import io.activitytape.widget.domain.*
import java.time.LocalDate
import kotlin.math.abs

/**
 * Where the disc has been turned to. Time is one long line of minutes, so turning past midnight simply arrives in the next day.
 * A day at rest shows its whole face: midnight under the comb once it is over, the present moment while it is still going on.
 */
@Stable
class Dial(day: LocalDate? = null, minute: Float = 0f, resting: Boolean = true) {
    /** The date and minute under the comb. A null [day] is today, whatever today is. */
    var day by mutableStateOf(day); private set
    var minute by mutableFloatStateOf(minute); private set
    /** Showing the whole day, rather than a moment someone turned to. */
    var resting by mutableStateOf(resting); private set
    var playing by mutableStateOf(false)
    /** The commit that last passed the comb while turning or playing. */
    var heard by mutableStateOf<Commit?>(null)

    /** Holes that have just been struck, and when, for the ring that spreads from them. */
    val struck = mutableStateListOf<Pair<String, Long>>()

    fun strike(c: Commit) {
        heard = c
        struck += c.key to SystemClock.uptimeMillis()
        while (struck.size > 10) struck.removeAt(0)
    }

    fun date(today: LocalDate): LocalDate = day?.takeIf { it <= today } ?: today
    /** Where [date] comes to rest. */
    fun restOf(date: LocalDate, today: LocalDate, now: Float): Float = if (date == today) now else DAY_MINUTES.toFloat()
    fun under(today: LocalDate, now: Float): Float = if (resting) restOf(date(today), today, now) else minute

    /** Sets the disc down on [date] with its whole day showing. */
    fun rest(date: LocalDate, today: LocalDate) { day = date.takeIf { it < today }; resting = true; heard = null; playing = false }

    fun hold(date: LocalDate, today: LocalDate, at: Float) { day = date.takeIf { it < today }; minute = at; resting = false }

    /** Turns by [by] minutes, stopping at the present and at [first]. Returns the commits that went under the comb. */
    fun turn(by: Float, activity: Activity, first: LocalDate, now: Float): List<Commit> {
        val today = activity.today
        val start = date(today); val from = under(today, now)
        var d = start; var m = from + by
        while (m > DAY_MINUTES && d < today) { m -= DAY_MINUTES; d = d.plusDays(1) }
        while (m <= 0f && d > first) { m += DAY_MINUTES; d = d.minusDays(1) }
        m = m.coerceIn(0f, if (d == today) now else DAY_MINUTES.toFloat())
        hold(d, today, m)
        return passed(activity, start, from, d, m)
    }

    companion object {
        val Saver = listSaver<Dial, Any?>({ listOf(it.day?.toEpochDay(), it.minute, it.resting) }, { Dial((it[0] as Long?)?.let(LocalDate::ofEpochDay), it[1] as Float, it[2] as Boolean) })

        /** Commits between two moments, in the order they were passed. */
        fun passed(a: Activity, d0: LocalDate, m0: Float, d1: LocalDate, m1: Float): List<Commit> {
            fun line(d: LocalDate, m: Float) = (d.toEpochDay() - d0.toEpochDay()) * DAY_MINUTES + m.toDouble()
            val from = line(d0, m0); val to = line(d1, m1)
            if (from == to || abs(to - from) > 2 * DAY_MINUTES) return emptyList()
            val lo = minOf(from, to); val hi = maxOf(from, to)
            val days = generateSequence(minOf(d0, d1)) { it.plusDays(1) }.takeWhile { it <= maxOf(d0, d1) }
            val hit = days.flatMap { d -> a.day(d).commits.asSequence() }.filter { line(it.day, Ist.minuteOfDay(it.epochMs).toFloat()).let { t -> t > lo && t <= hi } }.toList()
            return if (to > from) hit.sortedBy { it.epochMs } else hit.sortedByDescending { it.epochMs }
        }
    }
}

/** The nearest commit to the comb within a quarter of an hour, which is what the disc is taken to be pointing at. */
fun nearest(day: Day, minute: Float): Commit? =
    day.commits.minByOrNull { abs(Ist.minuteOfDay(it.epochMs) - minute) }?.takeIf { abs(Ist.minuteOfDay(it.epochMs) - minute) <= 15f }

/** Runs a value from one end to the other, handing out each step. */
internal suspend fun glide(from: Float, to: Float, ms: Int, easing: Easing = FastOutSlowInEasing, step: (Float) -> Unit) {
    val a = Animatable(from); a.animateTo(to, tween(ms, easing = easing)) { step(value) }
}
