package io.activitytape.widget

import io.activitytape.widget.domain.*
import io.activitytape.widget.ui.headline
import io.activitytape.widget.ui.story
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant

class DomainTest {
    private val t = Fx.today

    @Test fun istDayBoundary() {
        val lastSecond = Instant.parse("2026-12-14T18:29:59Z").toEpochMilli()
        val firstSecond = Instant.parse("2026-12-14T18:30:00Z").toEpochMilli()
        assertEquals(t.minusDays(1), Ist.day(lastSecond))
        assertEquals(t, Ist.day(firstSecond))
        assertEquals(0, Ist.hour(firstSecond))
    }

    @Test fun tapeTracksAreThreeHourBlocks() {
        assertEquals(0, trackOf(0)); assertEquals(0, trackOf(2)); assertEquals(1, trackOf(3))
        assertEquals(4, trackOf(12)); assertEquals(7, trackOf(23))
        val d = Day(t, listOf(Fx.commit(t, 1), Fx.commit(t, 2), Fx.commit(t, 22)))
        assertEquals(0b1000_0001, d.mask)
        assertEquals(2, d.perTrack[0]); assertEquals(1, d.perTrack[7])
    }

    @Test fun streakCountsConsecutiveDaysAndStaysAliveUntilMidnight() {
        val a = Fx.activity(listOf(1, 2, 3, 5, 6).map { Fx.commit(t.minusDays(it.toLong())) })
        assertEquals(3, a.streak.current)
        assertFalse(a.streak.aliveToday)
        assertEquals(3, a.streak.longest)
        val b = Fx.activity((0..4).map { Fx.commit(t.minusDays(it.toLong())) })
        assertEquals(5, b.streak.current); assertTrue(b.streak.aliveToday)
    }

    @Test fun streakBrokenByAFullQuietDay() {
        val a = Fx.activity(listOf(2, 3, 4).map { Fx.commit(t.minusDays(it.toLong())) })
        assertEquals(0, a.streak.current)
        assertEquals(3, a.streak.longest)
    }

    @Test fun streakReachingTheStartOfHistoryIsMarkedAsAtLeast() {
        val cov = t.minusDays(4)
        val a = Fx.activity((0..4).map { Fx.commit(t.minusDays(it.toLong())) }, cov)
        assertEquals(5, a.streak.current); assertTrue(a.streak.capped)
        assertTrue(story(a), story(a).contains("5+ days in a row"))
    }

    @Test fun weekComparisonNeedsTwoWeeksOfHistory() {
        val cs = (0..6).flatMap { d -> List(3) { Fx.commit(t.minusDays(d.toLong())) } } + (7..13).flatMap { d -> List(2) { Fx.commit(t.minusDays(d.toLong())) } }
        val full = Fx.activity(cs)
        assertEquals(21, full.week.thisWeek); assertEquals(14, full.week.previous); assertEquals(50, full.week.percent)
        val short = Fx.activity(cs, t.minusDays(9))
        assertNull(short.week.previous); assertNull(short.week.percent)
    }

    @Test fun commitsOnSameInstantInDifferentReposAreBothCounted() {
        val a = Fx.activity(listOf(Fx.commit(t, 9, "me/a"), Fx.commit(t, 9, "me/b")))
        assertEquals(2, a.count(t))
        assertEquals(2, a.repos(30).size)
    }

    @Test fun rhythmFindsTheBusiestThreeHourBlock() {
        val cs = (0 until 12).map { Fx.commit(t.minusDays((it % 6).toLong()), 21, m = it) } + (0 until 3).map { Fx.commit(t.minusDays(1), 9, m = it) }
        val r = Fx.activity(cs).rhythm()
        assertEquals(15, r.total)
        assertEquals(7 to 12, r.peakBlock())
        assertEquals("Mostly ${Watch.NIGHT.phrase}", headline(Fx.activity(cs)))
    }

    @Test fun reposAreRankedAndGetLanguageFromMetadata() {
        val cs = List(5) { Fx.commit(t, 10, "me/big") } + List(2) { Fx.commit(t.minusDays(1), 10, "me/small") }
        val snap = Fx.snap(cs, repos = listOf(RepoMeta("me/big", "Kotlin", "", 0, 0)))
        val r = Activity(snap, t).repos(30)
        assertEquals("big", r[0].short); assertEquals("Kotlin", r[0].language); assertEquals(5, r[0].count)
        assertEquals(1, r[0].activeDays); assertEquals("small", r[1].short); assertEquals("", r[1].language)
    }

    @Test fun commitsOutsideHistoryAreIgnoredAndEmptyDaysAreZero() {
        val a = Fx.activity(listOf(Fx.commit(t.minusDays(100)), Fx.commit(t)), t.minusDays(10))
        assertEquals(1, a.total); assertEquals(0, a.count(t.minusDays(3)))
        assertEquals(listOf(0, 0, 1), a.counts(3).toList())
    }

    @Test fun noActivityIsNotACrash() {
        val a = Fx.activity(emptyList())
        assertTrue(a.repos(30).isEmpty()); assertEquals(0, a.rhythm().total); assertEquals(0, a.streak.current); assertNull(a.busiestDay())
    }

    @Test fun learningStats() {
        val items = listOf(
            LearningItem("math", "A", "easy", "Linear Algebra", "https://x", Fx.at(t, 10)),
            LearningItem("problem", "B", "medium", "Linear Algebra", "https://x", Fx.at(t.minusDays(1), 10)),
            LearningItem("problem", "C", "easy", "Statistics", "", Fx.at(t.minusDays(3), 10)),
        )
        val s = LearningStats(Learning("me/deep-ml", 0, items), t)
        assertEquals(3, s.total); assertEquals(2, s.streak); assertEquals(3, s.activeDays)
        assertEquals("Linear Algebra" to 2, s.byCategory.first())
        assertEquals(t.minusDays(3), s.firstSolved)
        assertEquals(listOf(0, 1, 0, 1, 1).takeLast(5), s.lastDays(5).toList())
    }
}
