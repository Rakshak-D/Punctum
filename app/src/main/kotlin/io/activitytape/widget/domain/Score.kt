package io.activitytape.widget.domain

/** A note to be plucked [atMs] after the music starts. */
class Note(val atMs: Int, val hertz: Float, val gain: Float)

/** The comb is over [minute] of [day] at [atMs]. The disc turns evenly from one beat to the next. */
class Beat(val atMs: Int, val day: Int, val minute: Float)

class Score(val notes: List<Note>, val beats: List<Beat>, val lengthMs: Int)

/**
 * Turns commits into something that can be played. The order and the notes are exactly the commits'. The gaps are kept in
 * proportion but folded: close commits run together, and an empty afternoon becomes a rest rather than a minute of silence.
 */
object Scores {
    const val BEAT = 190

    /** Beats to wait across a gap of [minutes]. */
    fun rest(minutes: Int): Int = when { minutes <= 4 -> 1; minutes <= 12 -> 1; minutes <= 30 -> 2; minutes <= 75 -> 3; minutes <= 180 -> 4; else -> 6 }

    /** One day, from just before its first commit until [until], where the disc comes to rest. */
    fun day(minutes: List<Int>, until: Float = DAY_MINUTES.toFloat(), drone: Boolean = true): Score {
        val m = minutes.sorted()
        if (m.isEmpty()) return Score(emptyList(), emptyList(), 0)
        val notes = ArrayList<Note>(); val beats = ArrayList<Beat>()
        var t = 3 * BEAT
        beats += Beat(0, 0, (m.first() - 45f).coerceAtLeast(0f))
        m.forEachIndexed { i, minute ->
            if (i > 0) t += rest(minute - m[i - 1]) * BEAT
            beats += Beat(t, 0, minute.toFloat())
            // The first note after a rest leans a little, as a phrase does.
            val opens = i == 0 || rest(minute - m[i - 1]) >= 3
            notes += Note(t, Watch.pitch(minute), if (opens) 1f else 0.78f)
        }
        val end = t + 5 * BEAT
        beats += Beat(end, 0, maxOf(until, m.last().toFloat()))
        if (drone) {
            var at = 0
            // Four slow strokes, tanpura fashion: the answer, high Sa twice, and low Sa.
            while (at < end) {
                val watch = Watch.of(beats.last { it.atMs <= at }.minute.toInt().coerceAtMost(DAY_MINUTES - 1))
                listOf(watch.drone / 2, 1f, 1f, 0.5f).forEachIndexed { i, ratio -> val s = at + i * 4 * BEAT; if (s < end) notes += Note(s, Watch.SA * ratio, 0.16f) }
                at += 16 * BEAT
            }
        }
        return Score(notes.sortedBy { it.atMs }, beats, end + 1400)
    }

    /** Many days, one after another. Each takes the same time, so a month has a pulse and a quiet day is a rest in it. */
    fun days(days: List<List<Int>>, perDayMs: Int = 4 * BEAT): Score {
        val notes = ArrayList<Note>(); val beats = ArrayList<Beat>()
        days.forEachIndexed { i, minutes ->
            val start = i * perDayMs
            beats += Beat(start, i, 0f)
            // A row holds more commits than a beat can. Pluck each tine once and strum them in the order of the day.
            val tines = minutes.sorted().distinctBy { it / WATCH_MINUTES * TINES + Watch.tine(it) }
            val step = minOf(BEAT / 2, (perDayMs * 3 / 4) / tines.size.coerceAtLeast(1))
            tines.forEachIndexed { k, m -> notes += Note(start + k * step, Watch.pitch(m), if (k == 0) 0.9f else 0.6f) }
            if (i % 4 == 0) notes += Note(start, Watch.SA / 2, 0.16f)
        }
        val end = days.size * perDayMs
        return Score(notes.sortedBy { it.atMs }, beats, if (days.isEmpty()) 0 else end + 1200)
    }

    /** Where the comb is [ms] into [score]: a day index and a minute. */
    fun at(score: Score, ms: Int): Beat {
        val b = score.beats
        val i = b.indexOfLast { it.atMs <= ms }.coerceAtLeast(0)
        val next = b.getOrNull(i + 1) ?: return b[i]
        if (next.day != b[i].day) return b[i]
        val t = (ms - b[i].atMs).toFloat() / (next.atMs - b[i].atMs).coerceAtLeast(1)
        return Beat(ms, b[i].day, b[i].minute + (next.minute - b[i].minute) * t)
    }
}
