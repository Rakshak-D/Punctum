package io.activitytape.widget

import io.activitytape.widget.data.*
import io.activitytape.widget.domain.*
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.net.URLDecoder
import java.time.Instant
import java.time.LocalDate

/** A tiny GitHub: serves commit search with paging and date ranges, like the real endpoint. */
class FakeGitHub(val server: MutableList<Commit>, var remaining: Int = 10) : Http {
    val requests = ArrayList<String>()
    var failWith: Int? = null
    override fun get(url: String): HttpResult {
        requests += url
        failWith?.let { return HttpResult(it, "{}", mapOf("x-ratelimit-remaining" to "0", "x-ratelimit-reset" to ((System.currentTimeMillis() / 1000) + 3600).toString())) }
        val q = URLDecoder.decode(url.substringAfter("q=").substringBefore('&'), "UTF-8")
        return when {
            url.endsWith("/users/me") -> HttpResult(200, """{"login":"me"}""", emptyMap())
            url.contains("/search/commits") -> {
                // The app asks for exact IST day bounds; anything else would fetch neighbouring days and must fail loudly here.
                val r = Regex("author-date:(\\d{4}-\\d{2}-\\d{2})T00:00:00\\+05:30\\.\\.(\\d{4}-\\d{2}-\\d{2})T23:59:59\\+05:30").find(q)!!
                val from = LocalDate.parse(r.groupValues[1]); val to = LocalDate.parse(r.groupValues[2])
                val hits = server.filter { Ist.day(it.epochMs) in from..to }.sortedByDescending { it.epochMs }
                val page = Regex("[&?]page=(\\d+)").find(url)!!.groupValues[1].toInt()
                // Like the real endpoint: the true total is reported, but only the newest 1000 can be paged through.
                val items = JSONArray(); hits.take(1000).drop((page - 1) * 100).take(100).forEach {
                    items.put(JSONObject().put("author", JSONObject().put("login", "me")).put("sha", it.sha).put("html_url", it.url)
                        .put("commit", JSONObject().put("message", it.message + "\n\nbody").put("author", JSONObject().put("date", Instant.ofEpochMilli(it.epochMs).toString())))
                        .put("repository", JSONObject().put("full_name", it.repo)))
                }
                remaining--
                HttpResult(200, JSONObject().put("total_count", hits.size).put("incomplete_results", false).put("items", items).toString(), mapOf("x-ratelimit-remaining" to remaining.toString(), "x-ratelimit-reset" to "0"))
            }
            url.contains("/search/issues") -> HttpResult(200, """{"total_count":3,"incomplete_results":false,"items":[]}""", emptyMap())
            url.contains("/repos?") -> HttpResult(200, """[{"full_name":"me/alpha","language":"Kotlin","description":null,"pushed_at":"2026-12-15T10:00:00Z","stargazers_count":2,"fork":false}]""", emptyMap())
            url.contains("progress.json") -> HttpResult(404, "", emptyMap())
            else -> HttpResult(500, "", emptyMap())
        }
    }
}

class DataTest {
    private val t = Fx.today
    private val now = Fx.at(t, 21)

    @Test fun parsesUtcAndOffsetTimestamps() {
        fun body(date: String) = """{"total_count":1,"incomplete_results":false,"items":[{"sha":"abc","html_url":"https://github.com/o/r/commit/abc","commit":{"message":"Fix it\n\nlong body","author":{"date":"$date"}},"repository":{"full_name":"o/r"}}]}"""
        val a = GitHubParse.commitPage(body("2026-12-14T18:30:00.000Z")).commits.single()
        val b = GitHubParse.commitPage(body("2026-12-15T00:00:00+05:30")).commits.single()
        assertEquals(a.epochMs, b.epochMs); assertEquals(t, a.day); assertEquals("Fix it", a.message)
    }

    @Test fun skipsMalformedItemsInsteadOfFailing() {
        val p = GitHubParse.commitPage("""{"total_count":2,"items":[{"sha":"x"},{"sha":"y","html_url":"u","commit":{"message":"m","author":{"date":"2026-12-15T01:00:00Z"}},"repository":{"full_name":"o/r"}}]}""")
        assertEquals(1, p.commits.size); assertEquals(2, p.rawCount)
    }

    @Test fun parsesDeepMlProgress() {
        val l = GitHubParse.learning("me/deep-ml", """{"generated_at":"2026-12-15T16:49:31.581Z","items":{"a:1":{"kind":"math","title":"Vector","difficulty":"easy","category":"Linear Algebra","url":"https://www.deep-ml.com/x","first_solved_at":"2026-12-10T20:19:05.267Z"},"bad":{"kind":"x"}}}""")
        assertEquals(1, l.items.size); assertEquals("Vector", l.items[0].title)
    }

    @Test fun snapshotRoundTrips() {
        val s = Snapshot("me", 123, listOf(Fx.commit(t, 10)), t.minusDays(9), Pulls(1, 2), listOf(RepoMeta("me/a", "Go", "d", 5, 1)),
            Learning("me/deep-ml", 7, listOf(LearningItem("k", "t", "easy", "c", "https://u", 9))), true)
        val back = SnapshotJson.decode(SnapshotJson.encode(s))
        assertEquals(s, back)
    }

    private fun server(vararg perDay: Pair<Int, Int>) = perDay.flatMap { (ago, n) -> List(n) { Fx.commit(t.minusDays(ago.toLong()), 10 + it % 10, m = (it * 7) % 60) } }.toMutableList()

    @Test fun firstSyncFetchesThirtyDaysAndPagesThroughResults() {
        val srv = server(0 to 5, 3 to 150, 25 to 40, 40 to 99)
        val fake = FakeGitHub(srv)
        val s = SyncEngine.sync(null, "me", now, GitHub(fake), "deep-ml")
        assertEquals(195, s.commits.size)               // the day-40 commits are outside the first window
        assertEquals(t.minusDays(29), s.coverageStart)
        assertFalse(s.partial)
        assertEquals(3, s.pulls?.open)
        assertEquals("Kotlin", s.repos.single().language)
        assertTrue(s.commits.zipWithNext().all { it.first.epochMs >= it.second.epochMs })
    }

    @Test fun incrementalSyncReplacesTheRecentWindowSoRewrittenHistoryDisappears() {
        val srv = server(0 to 4, 1 to 3, 10 to 2)
        val first = SyncEngine.sync(null, "me", Fx.at(t, 9), GitHub(FakeGitHub(srv)), "")
        assertEquals(9, first.commits.size)
        val removed = srv.first { it.day == t.minusDays(1) }; srv.remove(removed)   // force-push dropped one commit
        srv += Fx.commit(t, 20)                                                     // and a new one arrived
        val second = SyncEngine.sync(first, "me", now, GitHub(FakeGitHub(srv)), "")
        assertEquals(9, second.commits.size)
        assertFalse(second.commits.any { it.key == removed.key })
        assertEquals(5, Activity(second, t).count(t))
    }

    @Test fun backfillDeepensHistoryOneChunkAtATime() {
        val srv = server(0 to 2, 35 to 4, 38 to 6)
        val first = SyncEngine.sync(null, "me", Fx.at(t, 9), GitHub(FakeGitHub(srv)), "")
        assertEquals(t.minusDays(29), first.coverageStart)
        val second = SyncEngine.sync(first, "me", now, GitHub(FakeGitHub(srv)), "")
        assertEquals(t.minusDays(43), second.coverageStart)
        assertEquals(12, second.commits.size)
        assertTrue(SyncEngine.needsBackfill(second, t))
    }

    @Test fun rateLimitedSyncKeepsPriorDataAndReportsIt() {
        val first = SyncEngine.sync(null, "me", Fx.at(t, 9), GitHub(FakeGitHub(server(0 to 3))), "")
        val fake = FakeGitHub(server(0 to 3)).also { it.failWith = 403 }
        val e = runCatching { SyncEngine.sync(first, "me", now, GitHub(fake), "") }.exceptionOrNull()
        assertTrue(e is SyncException); assertEquals(SyncException.Kind.RATE_LIMITED, (e as SyncException).kind)
    }

    @Test fun offlineIsReportedAsOffline() {
        val gh = GitHub(Http { throw java.net.UnknownHostException() })
        val e = runCatching { SyncEngine.sync(null, "me", now, gh, "") }.exceptionOrNull() as SyncException
        assertEquals(SyncException.Kind.OFFLINE, e.kind)
    }

    @Test fun differentAccountNeverReusesPriorHistory() {
        val prior = Fx.snap(listOf(Fx.commit(t.minusDays(100))), t.minusDays(120))
        val s = SyncEngine.sync(prior.copy(login = "someone-else"), "me", now, GitHub(FakeGitHub(server(0 to 1))), "")
        assertEquals(t.minusDays(29), s.coverageStart); assertEquals(1, s.commits.size)
    }

    @Test fun loginValidation() {
        assertTrue(Settings.validLogin("Rakshak-D")); assertFalse(Settings.validLogin("-bad")); assertFalse(Settings.validLogin("a--b")); assertFalse(Settings.validLogin("x y"))
    }
}
