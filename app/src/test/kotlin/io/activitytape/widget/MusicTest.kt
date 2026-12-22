package io.activitytape.widget

import io.activitytape.widget.domain.*
import io.activitytape.widget.sound.Comb
import io.activitytape.widget.sound.Tine
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sqrt

class MusicTest {
    private val rate = 44_100

    /** How much of [hertz] there is in a stretch of sound (Goertzel). */
    private fun power(w: FloatArray, hertz: Float, from: Int, n: Int): Double {
        val k = 2 * cos(2 * PI * hertz / rate); var a = 0.0; var b = 0.0
        for (i in from until from + n) { val c = w[i] + k * a - b; b = a; a = c }
        return sqrt(a * a + b * b - k * a * b) / n
    }

    @Test fun aTineRingsAtItsPitchWithTheOvertonesOfAClampedBar() {
        for (f in listOf(138.6f, 277.18f, 415.8f, 554.4f)) {
            val w = Tine.wave(f, rate); val n = 8820
            val fundamental = power(w, f, 0, n)
            for (other in listOf(1.5f, 3f, 4.5f)) assertTrue("$f against $other", fundamental > 8 * power(w, f * other, 0, n))
            val early = power(w, f * 6.267f, 0, 4410); val late = power(w, f * 6.267f, 22050, 4410)
            assertTrue("the tink is there at first", early > fundamental * 0.02); assertTrue("and soon gone", late < early * 0.05)
        }
    }

    @Test fun aTineStartsAndEndsInSilenceAndDiesAway() {
        val w = Tine.wave(Watch.SA, rate)
        assertEquals(0f, w.first(), 1e-4f); assertEquals(0f, w.last(), 1e-3f)
        fun loud(from: Int) = (from until from + 2205).maxOf { abs(w[it]) }
        assertTrue(loud(200) > 0.7f); assertTrue(loud(rate) < loud(200) * 0.3f); assertTrue(w.none { it.isNaN() || abs(it) > 1.6f })
        assertTrue("short tines stop sooner", Tine.wave(880f, rate).size < Tine.wave(220f, rate).size)
    }

    @Test fun aCrowdedMinuteNeverClips() {
        val comb = Comb(rate); repeat(60) { comb.pluck(Watch.SA * (1 + it % 8) / 4f, 1f) }
        val out = ShortArray(512); var peak = 0; var blocks = 0
        while (comb.ringing && blocks < 2000) { comb.fill(out, 512); peak = maxOf(peak, out.maxOf { abs(it.toInt()) }); blocks++ }
        assertTrue("peak $peak", peak in 10_000..30_000); assertFalse("it does fall silent", comb.ringing)
        comb.fill(out, 512); assertTrue(out.all { it.toInt() == 0 })
    }

    @Test fun aPluckCanBeSetForLaterInTheBlock() {
        val comb = Comb(rate); comb.pluck(440f, 1f, delay = 300); val out = ShortArray(512); comb.fill(out, 512)
        assertTrue(out.take(300).all { it.toInt() == 0 }); assertTrue(out.drop(330).any { abs(it.toInt()) > 500 })
    }

    @Test fun eachWatchClimbsItsOwnScaleFromSa() {
        assertEquals(TRACKS, Watch.entries.size)
        for (w in Watch.entries) {
            assertEquals(Watch.SA, Watch.pitch(w.ordinal * WATCH_MINUTES), 0.01f)
            var last = 0f
            for (m in 0 until WATCH_MINUTES) { val f = Watch.pitch(w.ordinal * WATCH_MINUTES + m); assertTrue(f >= last); last = f; assertTrue("${w.raga} reaches $f", f in 277f..800f) }
            assertEquals(w, Watch.of(w.ordinal * WATCH_MINUTES + 179)); assertEquals(w.ordinal, trackOf(w.from))
        }
        assertEquals("21–24", Watch.NIGHT.hours); assertEquals((0..7).toList(), (0 until WATCH_MINUTES).map(Watch::tine).distinct())
    }

    @Test fun aDayPlaysEveryCommitInOrderWithItsGapsFolded() {
        val minutes = listOf(1430, 10, 11, 12, 600, 610, 1420)
        val s = Scores.day(minutes, drone = false)
        assertEquals(minutes.sorted().map(Watch::pitch), s.notes.map { it.hertz })
        val gaps = s.notes.zipWithNext { a, b -> b.atMs - a.atMs }
        assertTrue(gaps.all { it in Scores.BEAT..6 * Scores.BEAT }); assertTrue("a long rest is longer than a short one", gaps[2] > gaps[3])
        assertTrue(s.lengthMs > s.notes.last().atMs)
        // At each note the disc is exactly where that commit is, and it never runs backwards.
        for ((n, m) in s.notes.zip(minutes.sorted())) assertEquals(m.toFloat(), Scores.at(s, n.atMs).minute, 0.01f)
        var last = -1f; for (ms in 0..s.lengthMs step 20) { val m = Scores.at(s, ms).minute; assertTrue(m >= last && m <= DAY_MINUTES); last = m }
    }

    @Test fun theDiscComesToRestWhereTheDayHasGotTo() {
        assertEquals(800f, Scores.at(Scores.day(listOf(500, 700), until = 800f), 60_000).minute, 0.01f)
        assertEquals(0, Scores.day(emptyList()).notes.size); assertEquals(0, Scores.day(emptyList()).lengthMs)
        assertTrue("a drone is under it, and quieter", Scores.day(listOf(500)).notes.count { it.gain < 0.2f } >= 2)
    }

    @Test fun aVeryBusyDayStillEnds() { val s = Scores.day(List(400) { it * 3 }); assertTrue("${s.lengthMs}", s.lengthMs < 120_000) }

    @Test fun manyDaysKeepAPulseAndAQuietDayIsARest() {
        val s = Scores.days(listOf(listOf(100, 101, 900), emptyList(), listOf(500)), perDayMs = 800)
        assertEquals(listOf(0, 800, 1600), s.beats.map { it.atMs }); assertEquals(1, Scores.at(s, 1200).day)
        assertTrue(s.notes.none { it.atMs in 800..1599 }); assertEquals("two commits on one tine pluck it once", 2, s.notes.count { it.atMs < 800 && it.gain > 0.2f })
        val crowded = Scores.days(listOf(List(300) { it * 4 }, emptyList()), 760); assertTrue(crowded.notes.all { it.atMs < 760 })
    }
}
