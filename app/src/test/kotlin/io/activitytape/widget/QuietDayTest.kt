package io.activitytape.widget

import io.activitytape.widget.data.GitHub
import io.activitytape.widget.data.SyncEngine
import io.activitytape.widget.domain.*
import io.activitytape.widget.widget.PunctumWidget
import org.junit.Assert.*
import org.junit.Test

/** A verified quiet day is not blank space: the widget continues with what came just before it. */
class QuietDayTest {
    private val t = Fx.today
    private fun activity(vararg perDay: Pair<Int, Int>): Activity {
        val commits = perDay.flatMap { (ago, n) -> List(n) { Fx.commit(t.minusDays(ago.toLong()), 9 + it, m = it) } }.toMutableList()
        return Activity(SyncEngine.sync(null, "me", Fx.at(t, 21), GitHub(FakeGitHub(commits)), ""), t)
    }

    @Test fun latestBeforeSkipsQuietDaysAndIsNewestFirst() {
        val a = activity(1 to 2, 4 to 3)
        val got = a.latestBefore(t)
        assertEquals(5, got.size)
        assertTrue(got.zipWithNext().all { (x, y) -> x.epochMs >= y.epochMs })
        assertEquals(t.minusDays(1), got.first().day)
    }

    @Test fun latestBeforeStopsAtTheLimitAndNeverLooksPastCoverage() {
        val a = activity(1 to 12)
        assertEquals(8, a.latestBefore(t).size)
        assertTrue(a.latestBefore(a.first).isEmpty())
    }

    @Test fun onlyAVerifiedEmptyDayIsQuiet() {
        val a = activity(1 to 1)
        assertTrue(a.isQuiet(t))                       // verified, nothing today
        assertFalse(a.isQuiet(t.minusDays(1)))         // has a commit
        assertFalse(a.isQuiet(t.minusDays(90)))        // outside coverage: unknown, not quiet
    }

    @Test fun listForUsesEarlierCommitsOnlyForQuietDays() {
        val a = activity(1 to 2)
        val quiet = PunctumWidget.listFor(a, t)
        assertTrue(quiet.earlier); assertEquals(2, quiet.commits.size)
        val busy = PunctumWidget.listFor(a, t.minusDays(1))
        assertFalse(busy.earlier); assertEquals(2, busy.commits.size)
        assertFalse(PunctumWidget.listFor(a, t.minusDays(90)).earlier)
        assertTrue(PunctumWidget.listFor(null, t).commits.isEmpty())
    }

    @Test fun dayLabelsAreShortAndNeverRepeatTheClock() {
        assertEquals("", whenLabel(t, t))
        assertEquals("Yesterday", whenLabel(t.minusDays(1), t))
        assertTrue(whenLabel(t.minusDays(3), t).matches(Regex("[A-Z][a-z]{2} \\d{1,2}")))
        assertTrue(whenLabel(t.minusDays(12), t).matches(Regex("\\d{1,2} [A-Z][a-z]{2}")))
    }
}

/** A widget must never be left showing a sync that is no longer running. */
class WidgetRedrawTest {
    private val t = Fx.today
    private val noon = Fx.at(t, 12)
    private val midnight = Ist.startOf(t.plusDays(1))

    @Test fun midnightIsTheDefault() = assertEquals(midnight, PunctumWidget.nextRedraw(noon, emptyList(), 0))

    @Test fun aRunningSyncThatIsAssumedDeadForcesARedrawJustAfterItsDeadline() {
        val until = noon + 3 * 60_000L
        assertEquals(until + 1_000L, PunctumWidget.nextRedraw(noon, emptyList(), until))
    }

    @Test fun aFinishedSyncOrOneThatEndsAfterMidnightDoesNotMoveIt() {
        assertEquals(midnight, PunctumWidget.nextRedraw(noon, emptyList(), noon - 1))
        assertEquals(midnight, PunctumWidget.nextRedraw(noon, emptyList(), midnight + 60_000L))
    }

    @Test fun theEarliestDeadlineWins() {
        val selection = noon + 20 * 60_000L; val sync = noon + 60_000L
        assertEquals(sync + 1_000L, PunctumWidget.nextRedraw(noon, listOf(selection), sync))
        assertEquals(selection, PunctumWidget.nextRedraw(noon, listOf(selection, noon - 5), 0))
    }
}
