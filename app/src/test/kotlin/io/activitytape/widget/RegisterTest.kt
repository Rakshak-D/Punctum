package io.activitytape.widget

import io.activitytape.widget.data.*
import io.activitytape.widget.domain.*
import org.junit.Assert.*
import org.junit.Test
import java.nio.file.Files

class RegisterTest {
    private val today = Fx.today
    private val now = Fx.at(today, 22)

    @Test fun spokenCountsDistinguishMissingAndLowerBounds() {
        assertEquals("Commit count unknown", spokenCount("—"))
        assertEquals("0 commits", spokenCount("0"))
        assertEquals("1 commit", spokenCount("1"))
        assertEquals("At least 1 commit", spokenCount("1+"))
        assertEquals("At least 62 commits", spokenCount("62+"))
        assertEquals("1 day", dayCount(1))
        assertEquals("14 days", dayCount(14))
    }

    @Test fun cachedLinksRequireExpectedHttpsAuthority() {
        assertTrue(safeLink("https://github.com/o/r/commit/abc"))
        assertTrue(safeLink("https://www.deep-ml.com/problems/1", learning = true))
        assertFalse(safeLink("https://github.com@other.example/path"))
        assertFalse(safeLink("https://github.com.other.example/path"))
        assertFalse(safeLink("http://github.com/o/r"))
        assertFalse(safeLink("https://other.example/path", learning = true))
    }

    @Test fun olderRunDoesNotExtendCurrentStreak() {
        val a = Fx.activity(listOf(9, 8, 7, 0).map { Fx.commit(today.minusDays(it.toLong())) }, today.minusDays(9))
        assertTrue(a.streak.longestCapped)
        assertFalse(a.streak.capped)
    }

    @Test fun missingDaysAreNotQuiet() {
        val s = Fx.snap(emptyList())
        assertEquals("0", Activity(s, today).countLabel(today))
        assertEquals("—", Activity(s, today.plusDays(1)).countLabel(today.plusDays(1)))
        assertEquals("—", Activity(s, today).countLabel(s.coverageStart.minusDays(1)))
        // A sync that could not reach today verifies nothing from today on, so no comparison is claimed.
        assertNull(Activity(s.copy(coverageEnd = today.minusDays(1)), today).week.previous)
    }

    @Test fun repositoriesOnlyCountCommitsInsideTheirWindow() {
        val recent = Fx.commit(today); val a = Fx.activity(listOf(recent, Fx.commit(today.minusDays(7))))
        assertEquals(1, a.repos(7).single().count)
        assertEquals(2, a.repos(8).single().count)
    }

    @Test fun changingCourseNeverRecyclesOldProgress() {
        val prior = Fx.snap(emptyList()).copy(learning = Learning("me/old", 5, emptyList()))
        fun sync(name: String) = SyncEngine.sync(prior, "me", now, GitHub(FakeGitHub(mutableListOf())), name)
        assertNull(sync("new").learning)
        assertTrue(sync("old").learningStale)
        assertNull(sync("").learning)
    }

    @Test fun metadataHasItsOwnClock() {
        val prior = Fx.snap(emptyList(), repos = listOf(RepoMeta("me/a", "Go", "", 0, 0)))
        val s = SyncEngine.sync(prior, "me", now, GitHub(FakeGitHub(mutableListOf())), "")
        assertEquals(now, s.reposFetchedMs)
        assertEquals("Kotlin", s.repos.single().language)
    }

    @Test fun incompleteFirstPageAndMalformedRowsCannotProveCoverage() {
        val fake = FakeGitHub(MutableList(101) { Fx.commit(today) })
        val gh = GitHub(Http { url ->
            val r = fake.get(url)
            if (url.endsWith("page=1")) r.copy(body = r.body.replace("false", "true")) else r
        })
        assertFalse(gh.commitsBetween("me", today, today, 3).complete)
        val broken = GitHub(Http { HttpResult(200, """{"total_count":2,"items":[{}],"incomplete_results":false}""", emptyMap()) })
        assertFalse(broken.commitsBetween("me", today, today, 1).complete)
    }

    @Test fun retriesAreChargedToTheSameBudget() {
        var calls = 0
        var clock = 0L
        val gh = GitHub(Http { calls++; HttpResult(429, "", mapOf("retry-after" to "1")) }, sleep = { clock += it }, nowMs = { clock })
        repeat(9) {
            assertTrue(runCatching { gh.commitsBetween("me", today, today, 1) }.isFailure)
            clock += 61_000
        }
        assertEquals(SyncEngine.BUDGET, calls)
    }

    @Test fun corruptFileFallsBackAndClearRemovesBothGenerations() {
        val dir = Files.createTempDirectory("punctum").toFile()
        try {
            val store = SnapshotStore(dir)
            val first = Fx.snap(listOf(Fx.commit(today)))
            store.write(first)
            store.write(first.copy(fetchedMs = now))
            dir.resolve("snapshot.json").writeText("{")
            val cold = SnapshotStore(dir)
            assertEquals(first, cold.read("me"))
            assertNull(cold.read("other"))
            cold.clear()
            assertNull(SnapshotStore(dir).read("me"))
        } finally { dir.deleteRecursively() }
    }
}
