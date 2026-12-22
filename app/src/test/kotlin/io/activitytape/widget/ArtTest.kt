package io.activitytape.widget

import io.activitytape.widget.art.Pricks
import io.activitytape.widget.art.Rosette
import io.activitytape.widget.art.Stocks
import io.activitytape.widget.domain.DAY_MINUTES
import io.activitytape.widget.domain.WATCH_MINUTES
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.hypot

class ArtTest {
    private fun each(check: (String, io.activitytape.widget.art.Tones) -> Unit) = Stocks.ALL.forEach { s -> listOf(false, true).forEach { check("${s.id} ${if (it) "night" else "day"}", Stocks.tones(s, it)) } }
    private fun reads(name: String, ink: Int, on: Int, least: Double) { val c = Stocks.contrast(ink, on); assertTrue("$name is ${"%.2f".format(c)}", c >= least) }

    @Test fun thereIsOnePaperForEachMonth() {
        assertEquals((1..12).toList(), Stocks.ALL.map { it.month })
        assertEquals(12, Stocks.ALL.map { it.id }.toSet().size)
        assertEquals(12, Stocks.ALL.map { it.paper }.toSet().size)
        for (m in 1..12) { assertEquals(m, Stocks.of(m).month); assertSame(Stocks.of(m), Stocks.pick(Stocks.MONTHLY, m)) }
        assertSame("a chosen stock stays all year", Stocks.fixed("neem"), Stocks.pick("neem", 12))
        assertSame("a palette from an old version means the month's paper", Stocks.of(12), Stocks.pick("ember", 12))
        assertNull(Stocks.pick(Stocks.WALLPAPER, 12))
    }

    @Test fun wordsReadOnEveryPaperByDayAndNight() = each { n, t ->
        reads("$n ink", t.ink, t.sheet, 6.0)
        reads("$n soft ink", Stocks.mix(t.sheet, t.ink, Stocks.soft(t.dark)), t.sheet, 4.5)
        reads("$n roll", Stocks.mix(t.strip, t.hole, Stocks.rolled(t.dark)), t.strip, 4.5)
        reads("$n hub", t.lit, t.body, 4.5)
    }

    @Test fun thePointStandsOutOnTheDisc() = each { n, t -> reads("$n spot", t.spot, t.body, 3.0) }

    @Test fun nightIsDarkerThanItsDay() = Stocks.ALL.forEach { assertTrue(it.id, Stocks.luminance(Stocks.tones(it, true).sheet) < Stocks.luminance(Stocks.tones(it, false).sheet) / 4) }

    @Test fun everyFigureIsMadeOfSeparateHolesInsideItsBox() {
        for (ch in "0123456789+—") {
            val p = Pricks.glyph(ch); val w = Pricks.width(ch.toString())
            assertTrue("$ch has ${p.size} holes", p.size in 5..60)
            for (q in p) assertTrue("$ch hole at ${q.x}, ${q.y}", q.x in -0.02f..w + 0.02f && q.y in -0.02f..1.02f && q.r in 0.02f..0.05f)
            for (i in p.indices) for (j in i + 1 until p.size) { val gap = hypot(p[i].x - p[j].x, p[i].y - p[j].y) - p[i].r - p[j].r; assertTrue("$ch: holes $i and $j overlap by ${-gap}", gap > -0.012f) }
        }
        assertEquals(emptyList<Any>(), Pricks.text(""))
        assertTrue(Pricks.width("12") > Pricks.width("1") + Pricks.width("2"))
    }

    private val r = Rosette(100f, 100f, 100f)

    @Test fun midnightIsAtTheTopAndTheHoursRunClockwise() {
        assertTrue(r.y(0f) < 100f && kotlin.math.abs(r.x(0f) - 100f) < 0.01f)
        assertTrue(r.x(360f) > 100f && kotlin.math.abs(r.y(360f) - 100f) < 0.01f)
        assertTrue(r.y(720f) > 100f); assertTrue(r.x(1080f) < 100f)
        // Turned to noon, noon is what lies under the comb.
        assertTrue(r.y(720f, under = 720f) < 100f && kotlin.math.abs(r.x(720f, under = 720f) - 100f) < 0.01f)
    }

    @Test fun eachWatchClimbsFromTheHubToTheRimAndStaysOnTheDisc() {
        for (m in 0 until DAY_MINUTES) {
            val d = hypot(r.x(m.toFloat()) - 100f, r.y(m.toFloat()) - 100f)
            assertTrue(d - r.hole * 1.95f > 42f && d + r.hole * 1.95f <= 101f)
            if (m % WATCH_MINUTES != 0) assertTrue(r.reach(m.toFloat()) > r.reach(m - 1f))
        }
    }

    @Test fun pullingTheTopToTheLeftMovesTimeForward() {
        assertEquals(360f, r.turned(100f, 0f, 0f, 100f), 0.5f)
        assertEquals(-360f, r.turned(100f, 0f, 200f, 100f), 0.5f)
        // Across the bottom, where the angle wraps, a small stroke stays small.
        assertTrue(kotlin.math.abs(r.turned(95f, 200f, 105f, 200f)) < 30f)
    }
}
