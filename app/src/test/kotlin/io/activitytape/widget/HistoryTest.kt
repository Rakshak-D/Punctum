package io.activitytape.widget

import io.activitytape.widget.data.*
import io.activitytape.widget.domain.*
import org.junit.Assert.*
import org.junit.Test

class HistoryTest {
    private val today = Fx.today
    private val now = Fx.at(today, 20)
    private fun sync(fake: Http, prior: Snapshot? = null) =
        SyncEngine.sync(prior, "me", now, GitHub(fake), "")

    @Test fun truncatedEdgeSurvivesRestartAndFiltering() {
        val edge = today.minusDays(1)
        val fake = FakeGitHub(MutableList(450) { Fx.commit(today) }.apply {
            repeat(100) { add(Fx.commit(edge)) }
        })
        val s = SnapshotJson.decode(SnapshotJson.encode(sync(fake)))
        val a = Activity(s, today)
        assertEquals("450", a.countLabel(today))
        assertEquals("50+", a.countLabel(edge))
        assertFalse(a.covers(2))
        assertEquals("—", Activity(s.without(setOf("me/alpha")), today).countLabel(edge))
    }

    @Test fun truncatedOverlapCannotInheritAnExactCount() {
        val edge = today.minusDays(1)
        val fake = FakeGitHub(mutableListOf(Fx.commit(edge)))
        val first = sync(fake)
        assertTrue(first.verified(edge))
        repeat(450) { fake.server += Fx.commit(today) }
        repeat(400) { fake.server += Fx.commit(edge) }
        val second = sync(fake, first)
        assertTrue(second.verified(today))
        assertFalse(second.verified(edge))
        assertTrue(Activity(second, today).countLabel(edge).endsWith("+"))
    }

    @Test fun uncertainSameDayCannotCertifyZeroOrAnExactCount() {
        val fake = FakeGitHub(mutableListOf())
        val first = sync(fake)
        val uncertain = Http { url ->
            val r = fake.get(url)
            r.copy(body = r.body.replace("false", "true"))
        }
        val second = sync(uncertain, first)
        assertEquals("—", Activity(second, today).countLabel(today))
        assertTrue(second.verified(today.minusDays(1)))
        fake.server += Fx.commit(today)
        val third = sync(uncertain, second)
        assertEquals("1+", Activity(third, today).countLabel(today))
        fake.server.clear()
        assertEquals("0", Activity(sync(fake, third), today).countLabel(today))
    }

    @Test fun evenAnOverflowingBackfillDayKeepsItsRetrievedCommits() {
        val edge = today.minusDays(30)
        val fake = FakeGitHub(MutableList(850) { Fx.commit(edge) })
        val s = sync(fake, sync(fake))
        assertEquals(edge, s.historyFloor)
        assertEquals("600+", Activity(s, today).countLabel(edge))
    }

    @Test fun outsideRowsAndShortPagesCannotProveQuietDays() {
        val fake = FakeGitHub(mutableListOf(Fx.commit(today)))
        for (edit in listOf<(String) -> String>(
            { it.replace(today.toString(), today.minusDays(1).toString()) },
            { it.replace("\"total_count\":1", "\"total_count\":2") },
        )) {
            val gh = GitHub(Http { url -> fake.get(url).let { it.copy(body = edit(it.body)) } })
            assertEquals(GitHub.Window.Status.UNCERTAIN, gh.commitsBetween("me", today, today, 3).status)
        }
    }

    @Test fun aMissingProfileStopsBeforeAQueryCanReturnUnrelatedActivity() {
        val requests = mutableListOf<String>()
        val error = runCatching {
            sync(Http { url ->
                requests += url
                HttpResult(404, "{}", emptyMap())
            })
        }.exceptionOrNull()
        assertEquals(SyncException.Kind.NOT_FOUND, (error as SyncException).kind)
        assertEquals(listOf("https://api.github.com/users/me"), requests)
    }

    @Test fun unrelatedAuthorsAreNeverIndexed() {
        val fake = FakeGitHub(mutableListOf(Fx.commit(today)))
        val bad = Http { url ->
            val r = fake.get(url)
            if (url.contains("search/commits")) r.copy(body = r.body.replace("\"me\"", "\"another\"")) else r
        }
        val s = sync(bad)
        assertTrue(s.commits.isEmpty())
        assertFalse(s.verified(today))
    }

    @Test fun everyHistoricalDateFitsItsSheetAtEveryScale() {
        for (age in 0L..179L) for (length in listOf(30, 60, 90)) {
            val date = today.minusDays(age)
            val end = tapeEnd(today, date, length)
            assertTrue(end <= today)
            assertTrue(date in end.minusDays(length - 1L)..end)
            assertEquals(0L, (today.toEpochDay() - end.toEpochDay()) % length)
        }
    }
}
