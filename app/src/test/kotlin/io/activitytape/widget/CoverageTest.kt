package io.activitytape.widget

import io.activitytape.widget.data.*
import io.activitytape.widget.domain.*
import io.activitytape.widget.work.SyncPolicy
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

/** What a snapshot may claim to know: confirmed zero, unknown, partly retrieved and completely retrieved days. */
class CoverageTest {
    private val t = Fx.today
    private val now = Fx.at(t, 21)

    private fun server(vararg perDay: Pair<Int, Int>) = perDay.flatMap { (ago, n) -> List(n) { Fx.commit(t.minusDays(ago.toLong()), 8 + it % 14, m = (it * 7) % 60) } }.toMutableList()
    private fun denseServer(days: Int, perDay: Int) = server(*(0 until days).map { it to perDay }.toTypedArray())

    @Test fun aCompleteWindowVerifiesQuietDaysAsZero() {
        val s = SyncEngine.sync(null, "me", now, GitHub(FakeGitHub(server(0 to 2, 5 to 3))), "")
        val a = Activity(s, t)
        assertEquals("0", a.countLabel(t.minusDays(2)))
        assertEquals("3", a.countLabel(t.minusDays(5)))
        assertEquals("—", a.countLabel(t.minusDays(40)))
    }

    @Test fun queriesUseExactIstBounds() {
        val fake = FakeGitHub(server(0 to 1))
        SyncEngine.sync(null, "me", now, GitHub(fake), "")
        val q = java.net.URLDecoder.decode(fake.requests.first { it.contains("/search/commits") }, "UTF-8")
        assertTrue(q, q.contains("author-date:${t.minusDays(29)}T00:00:00+05:30..${t}T23:59:59+05:30"))
    }

    @Test fun lateEveningAndEarlyMorningStayOnTheirOwnIstDays() {
        val late = Commit("a", "me/alpha", "late", "https://github.com/me/alpha/commit/a", Fx.at(t.minusDays(1), 23, 59))
        val early = Commit("b", "me/alpha", "early", "https://github.com/me/alpha/commit/b", Fx.at(t, 0, 1))
        val a = Activity(SyncEngine.sync(null, "me", now, GitHub(FakeGitHub(mutableListOf(late, early))), ""), t)
        assertEquals(1, a.count(t.minusDays(1))); assertEquals(1, a.count(t))
    }

    @Test fun anOfflineGapTooBigToCloseIsNeverPresentedAsQuiet() {
        // 60 days of 30 commits a day. Offline since day 40, so the recent window now spans 44 days: 1,320 commits, more than search returns.
        val srv = denseServer(60, 30)
        val old = Snapshot("me", Fx.at(t.minusDays(40), 20), srv.filter { it.day <= t.minusDays(40) && it.day >= t.minusDays(59) }.sortedByDescending { it.epochMs },
            t.minusDays(59), Pulls(1, 1), emptyList(), null, false)
        val s = SyncEngine.sync(old, "me", now, GitHub(FakeGitHub(srv)), "")
        val a = Activity(s, t)
        assertTrue("the days between the old and the new interval must stay unknown", s.coverageStart.isAfter(old.coverageEnd.plusDays(1)))
        assertTrue(a.known(t) && a.known(s.coverageStart))
        assertFalse(a.known(old.coverageEnd.plusDays(1)))
        assertFalse(a.known(t.minusDays(41)))
        assertEquals("—", a.countLabel(t.minusDays(41)))
        assertTrue(s.partial)
    }

    @Test fun aGapTheWindowCanReachIsClosed() {
        val srv = server(0 to 3, 20 to 4, 45 to 5, 50 to 2)
        val old = SyncEngine.sync(null, "me", Fx.at(t.minusDays(35), 9), GitHub(FakeGitHub(srv.filter { it.day <= t.minusDays(35) }.toMutableList())), "")
        val s = SyncEngine.sync(old, "me", now, GitHub(FakeGitHub(srv)), "")
        assertTrue(!s.coverageStart.isAfter(old.coverageStart))
        assertEquals(t, s.coverageEnd)
        assertEquals(14, s.commits.size)
        val a = Activity(s, t)
        assertEquals("4", a.countLabel(t.minusDays(20)))
        assertEquals("0", a.countLabel(t.minusDays(30)))    // inside the gap the phone could not see, and now confirmed quiet
    }

    @Test fun anUncertainRecentWindowKeepsOlderKnowledgeButNotToday() {
        val srv = server(0 to 3, 1 to 2)
        val first = SyncEngine.sync(null, "me", Fx.at(t.minusDays(1), 9), GitHub(FakeGitHub(srv.filter { it.day < t }.toMutableList())), "")
        val fake = FakeGitHub(srv)
        val flaky = GitHub(Http { url -> val r = fake.get(url); if (url.contains("/search/commits")) r.copy(body = r.body.replace("\"incomplete_results\":false", "\"incomplete_results\":true")) else r })
        val s = SyncEngine.sync(first, "me", now, flaky, "")
        val a = Activity(s, t)
        assertTrue(s.partial)
        assertEquals(first.coverageEnd, s.coverageEnd)
        assertFalse(a.known(t))
        assertEquals("3+", a.countLabel(t))          // what arrived is a lower bound
        assertTrue(a.known(t.minusDays(2)))
    }

    @Test fun aTruncatedFirstWindowVerifiesOnlyItsNewerDays() {
        val srv = denseServer(30, 60)                 // 1,800 commits; five pages return the newest 500
        val s = SyncEngine.sync(null, "me", now, GitHub(FakeGitHub(srv)), "")
        val a = Activity(s, t)
        assertTrue(s.partial)
        assertTrue(a.known(t)); assertFalse(a.known(t.minusDays(29)))
        // The oldest day received is cut part way through, so it is not claimed.
        val oldestReceived = s.commits.minOf { it.day }
        assertEquals(oldestReceived.plusDays(1), s.coverageStart)
        assertFalse(a.known(oldestReceived))
    }

    @Test fun backfillKeepsProgressingOnAHighActivityAccount() {
        val srv = denseServer(200, 45)                // 28 days of this overflow one search, and 14-day chunks hold 630
        var snap: Snapshot? = null
        val starts = ArrayList<LocalDate>()
        repeat(25) { i ->
            val fake = FakeGitHub(srv)
            snap = SyncEngine.sync(snap, "me", Fx.at(t, 9, i), GitHub(fake), "")
            assertTrue("sync $i issued ${fake.requests.count { it.contains("/search/") }} searches", fake.requests.count { it.contains("/search/") } <= SyncEngine.BUDGET)
            starts += snap!!.coverageStart
        }
        assertTrue(starts.zipWithNext().all { (a, b) -> !b.isAfter(a) })
        assertTrue("coverage reached only ${starts.last()}", !starts.last().isAfter(t.minusDays(SyncEngine.TARGET_DAYS - 1L)))
        assertFalse(SyncEngine.needsBackfill(snap, t))
        // Whatever it kept is exact inside the verified interval.
        val a = Activity(snap!!, t)
        assertEquals(45, a.count(t.minusDays(100)))
    }

    @Test fun aDayTooBusyForOneSyncStopsBackfillInsteadOfRepeatingIt() {
        val srv = server(0 to 2, 41 to 900, 60 to 4)
        var snap: Snapshot? = null
        var syncs = 0
        while (syncs == 0 || (SyncEngine.needsBackfill(snap, t) && syncs < 30)) {
            snap = SyncEngine.sync(snap, "me", Fx.at(t, 9, syncs), GitHub(FakeGitHub(srv)), ""); syncs++
        }
        assertTrue("backfill never settled ($syncs syncs)", syncs < 30)
        assertEquals(t.minusDays(41), snap!!.historyFloor)
        assertEquals(t.minusDays(40), snap.coverageStart)
        assertFalse(Activity(snap, t).known(t.minusDays(41)))
    }

    @Test fun pullCountsSurviveASyncThatCannotAskForThem() {
        val prior = Fx.snap(listOf(Fx.commit(t)), t.minusDays(30))
        val fake = FakeGitHub(mutableListOf(Fx.commit(t)))
        val gh = GitHub(Http { url -> if (url.contains("/search/issues")) HttpResult(403, "{}", mapOf("x-ratelimit-remaining" to "0")) else fake.get(url) })
        val s = SyncEngine.sync(prior, "me", now, gh, "")
        assertEquals(Pulls(2, 5), s.pulls)
    }

    @Test fun snapshotsWrittenBeforeVerifiedIntervalsKeepTheirMeaning() {
        val s = Fx.snap(listOf(Fx.commit(t)))
        fun legacy(partial: Boolean) = org.json.JSONObject(SnapshotJson.encode(s.copy(partial = partial))).apply { remove("end"); remove("floor") }.toString()
        assertEquals(Ist.day(s.fetchedMs), SnapshotJson.decode(legacy(false)).coverageEnd)
        assertEquals(s.coverageStart.minusDays(1), SnapshotJson.decode(legacy(true)).coverageEnd)
        val withFloor = s.copy(historyFloor = t.minusDays(70))
        assertEquals(withFloor, SnapshotJson.decode(SnapshotJson.encode(withFloor)))
    }

    @Test fun manualModeOnlyAnswersToPeople() {
        assertFalse(SyncPolicy.allows(0, "me", userAsked = false))
        assertTrue(SyncPolicy.allows(0, "me", userAsked = true))
        assertTrue(SyncPolicy.allows(2, "me", userAsked = false))
        assertFalse(SyncPolicy.allows(2, "", userAsked = true))
    }
}
