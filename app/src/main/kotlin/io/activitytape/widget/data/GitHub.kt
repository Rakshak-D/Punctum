package io.activitytape.widget.data

import io.activitytape.widget.domain.*
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InterruptedIOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.format.DateTimeParseException

data class HttpResult(val status: Int, val body: String, val headers: Map<String, String>)

fun interface Http { @Throws(IOException::class) fun get(url: String): HttpResult }

/** Read-only, unauthenticated HTTPS. Never follows redirects and never sends credentials. */
class UrlConnectionHttp(private val cancelled: () -> Boolean = { false }) : Http {
    override fun get(url: String): HttpResult {
        require(url.startsWith("https://api.github.com/") || url.startsWith("https://raw.githubusercontent.com/")) { "Unexpected host" }
        if (cancelled()) throw InterruptedIOException("Cancelled")
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 12_000; c.readTimeout = 15_000; c.instanceFollowRedirects = false
            c.setRequestProperty("Accept", "application/vnd.github+json")
            c.setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
            c.setRequestProperty("User-Agent", "Punctum-Android")
            val code = c.responseCode
            val stream = if (code in 200..299) c.inputStream else c.errorStream
            val out = ByteArrayOutputStream()
            stream?.use { s ->
                val buf = ByteArray(8192); var n: Int
                while (s.read(buf).also { n = it } != -1) {
                    if (cancelled()) throw InterruptedIOException("Cancelled")
                    out.write(buf, 0, n)
                    if (out.size() > 12_000_000) throw IOException("Response too large")
                }
            }
            val headers = c.headerFields.filterKeys { it != null }.mapKeys { it.key.lowercase() }.mapValues { it.value.firstOrNull().orEmpty() }
            return HttpResult(code, out.toString("UTF-8"), headers)
        } finally { c.disconnect() }
    }
}

class SyncException(message: String, val kind: Kind) : IOException(message) {
    enum class Kind { OFFLINE, RATE_LIMITED, NOT_FOUND, SERVER, INVALID }
}

/** Pure parsers, separated from transport so they can be unit-tested against recorded payloads. */
object GitHubParse {
    private val REPOSITORY = Regex("[A-Za-z0-9-]{1,100}/[A-Za-z0-9_.-]{1,100}")
    class CommitPage(val total: Int, val incomplete: Boolean, val commits: List<Commit>, val rawCount: Int)

    fun commitPage(body: String, login: String? = null): CommitPage {
        val o = JSONObject(body)
        val items = o.getJSONArray("items")
        val list = ArrayList<Commit>(items.length())
        for (i in 0 until items.length()) {
            try {
                val item = items.getJSONObject(i)
                if (login != null && !login.equals(item.optJSONObject("author")?.optString("login"), true)) continue
                val commit = item.getJSONObject("commit")
                val at = OffsetDateTime.parse(commit.getJSONObject("author").getString("date")).toInstant().toEpochMilli()
                val msg = commit.optString("message", "").lineSequence().firstOrNull().orEmpty().trim().let { if (it.length > 200) it.take(200) + "…" else it }
                val sha = item.getString("sha")
                val repo = item.getJSONObject("repository").getString("full_name")
                val url = item.getString("html_url")
                if (sha.isBlank() || sha.length > 64 || !repo.matches(REPOSITORY) || (login != null && !safeLink(url))) continue
                list += Commit(sha, repo, msg, url, at)
            } catch (_: JSONException) { } catch (_: DateTimeParseException) { } catch (_: ArithmeticException) { }
        }
        val total = o.opt("total_count") as? Int ?: throw JSONException("Missing count")
        return CommitPage(total, o.opt("incomplete_results") != false, list, items.length())
    }

    fun repos(body: String): List<RepoMeta> {
        val a = JSONArray(body); val out = ArrayList<RepoMeta>()
        for (i in 0 until a.length()) {
            val r = a.optJSONObject(i) ?: continue
            if (r.optBoolean("fork")) continue
            out += RepoMeta(r.optString("full_name"), r.optString("language").let { if (it == "null") "" else it }, r.optString("description").let { if (it == "null") "" else it },
                runCatching { OffsetDateTime.parse(r.optString("pushed_at")).toInstant().toEpochMilli() }.getOrDefault(0L), r.optInt("stargazers_count"))
        }
        return out
    }

    fun totalCount(body: String, incompleteIsUnknown: Boolean = true): Int {
        val o = JSONObject(body)
        return if (incompleteIsUnknown && o.opt("incomplete_results") != false) -1 else o.getInt("total_count")
    }

    /** Deep-ML publishes progress.json: {"items": {"kind:id": {kind,title,difficulty,category,url,first_solved_at}}}. */
    fun learning(repo: String, body: String): Learning {
        val o = JSONObject(body)
        val items = o.getJSONObject("items"); val out = ArrayList<LearningItem>()
        require(items.length() <= 20_000)
        val keys = items.keys()
        while (keys.hasNext()) {
            val v = items.optJSONObject(keys.next()) ?: continue
            val at = runCatching { OffsetDateTime.parse(v.getString("first_solved_at")).toInstant().toEpochMilli() }.getOrNull() ?: continue
            val url = v.optString("url")
            out += LearningItem(v.optString("kind", "problem"), v.optString("title", "Untitled"), v.optString("difficulty", "unrated"),
                v.optString("category", "Uncategorised"), if (url.startsWith("https://")) url else "", at)
        }
        require(items.length() == 0 || out.isNotEmpty())
        val gen = runCatching { OffsetDateTime.parse(o.getString("generated_at")).toInstant().toEpochMilli() }.getOrDefault(0L)
        return Learning(repo, gen, out.sortedByDescending { it.solvedMs })
    }
}

class GitHub(private val http: Http, private val sleep: (Long) -> Unit = { Thread.sleep(it) }, private val nowMs: () -> Long = System::currentTimeMillis) {
    /** Search requests left in the current minute, tracked from response headers. */
    var searchRemaining = 10; private set
    /** Search requests actually issued by this client; the sync engine budgets against it. */
    var searchCount = 0; private set
    private var searchResetMs = 0L

    fun requireAccount(login: String) {
        if (!Settings.validLogin(login)) throw SyncException("Invalid GitHub username", SyncException.Kind.INVALID)
        val result = fetch("https://api.github.com/users/$login", false, 0)
        val actual = try { JSONObject(result.body).getString("login") }
            catch (_: JSONException) { throw SyncException("Unexpected GitHub profile", SyncException.Kind.SERVER) }
        if (!actual.equals(login, true)) throw SyncException("GitHub account has changed", SyncException.Kind.INVALID)
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    private fun fetch(path: String, search: Boolean, maxWaitMs: Long): HttpResult {
        if (search && searchCount >= SyncEngine.BUDGET)
            throw SyncException("Search budget exhausted", SyncException.Kind.RATE_LIMITED)
        if (search && searchRemaining <= 0) {
            val wait = searchResetMs - nowMs() + 500
            if (wait > maxWaitMs) throw SyncException("GitHub search limit reached; resumes shortly", SyncException.Kind.RATE_LIMITED)
            if (wait > 0) sleep(wait)
        }
        if (search) searchCount++
        val r = try { http.get(path) } catch (_: java.net.SocketTimeoutException) {
            throw SyncException("GitHub timed out", SyncException.Kind.OFFLINE)
        } catch (e: InterruptedIOException) { throw e } catch (e: IOException) { throw SyncException("No connection to GitHub", SyncException.Kind.OFFLINE) }
        if (search) {
            r.headers["x-ratelimit-remaining"]?.toIntOrNull()?.let { searchRemaining = it }
            r.headers["x-ratelimit-reset"]?.toLongOrNull()?.let { searchResetMs = it * 1000 }
        }
        when {
            r.status in 200..299 -> return r
            r.status == 404 -> throw SyncException("Not found", SyncException.Kind.NOT_FOUND)
            r.status == 403 || r.status == 429 -> {
                val reset = r.headers["x-ratelimit-reset"]?.toLongOrNull()?.times(1000) ?: 0L
                val retry = r.headers["retry-after"]?.toLongOrNull()?.times(1000) ?: (reset - nowMs())
                if (search && retry in 1..maxWaitMs) { sleep(retry + 500); searchRemaining = 10; return fetch(path, search, 0) }
                searchRemaining = 0; searchResetMs = nowMs() + retry.coerceAtLeast(60_000)
                throw SyncException("GitHub rate limit reached", SyncException.Kind.RATE_LIMITED)
            }
            r.status == 422 -> throw SyncException("GitHub could not search that account", SyncException.Kind.INVALID)
            else -> throw SyncException("GitHub returned HTTP ${r.status}", SyncException.Kind.SERVER)
        }
    }

    /**
     * What a commit search established. [verifiedFrom] is the first IST day whose commits are all in [commits]: the
     * requested start when [status] is COMPLETE, one day after the oldest commit received when the results were cut off
     * (they arrive newest first, so everything newer than the cut is present), and null when nothing can be trusted.
     */
    class Window(val commits: List<Commit>, val status: Status, val verifiedFrom: LocalDate?, val total: Int) {
        enum class Status { COMPLETE, TRUNCATED, UNCERTAIN }
        val complete: Boolean get() = status == Status.COMPLETE
    }

    /**
     * Commits authored in the IST days [from]..[to]. The query uses exact IST bounds, so no neighbouring day is fetched
     * and results are never post-filtered into a different window than the one that was counted.
     */
    fun commitsBetween(login: String, from: LocalDate, to: LocalDate, maxPages: Int, maxWaitMs: Long = 20_000): Window {
        val q = enc("author:$login author-date:${from}T00:00:00+05:30..${to}T23:59:59+05:30")
        val acc = LinkedHashMap<String, Commit>(); var total = 0; var seen = 0; var uncertain = false
        var lastTime = Long.MAX_VALUE
        for (page in 1..maxPages) {
            val r = fetch("https://api.github.com/search/commits?q=$q&sort=author-date&order=desc&per_page=100&page=$page", true, maxWaitMs)
            val p = try { GitHubParse.commitPage(r.body, login) } catch (e: JSONException) { throw SyncException("Unexpected GitHub response", SyncException.Kind.SERVER) }
            if (page == 1) total = p.total
            if (p.incomplete || total != p.total || p.commits.size != p.rawCount) uncertain = true
            if (p.rawCount != (total - seen).coerceIn(0, 100) || total < 0) uncertain = true
            for (c in p.commits) {
                if (c.epochMs > lastTime || c.day !in from..to || acc.containsKey(c.key)) uncertain = true
                lastTime = c.epochMs
                if (c.day in from..to) acc.putIfAbsent(c.key, c)
            }
            seen += p.rawCount
            if (p.rawCount < 100 || seen >= minOf(total, 1000) || searchCount >= SyncEngine.BUDGET) break
        }
        val list = acc.values.sortedByDescending { it.epochMs }
        return when {
            uncertain -> Window(list, Window.Status.UNCERTAIN, null, total)
            seen == total && total <= 1000 -> Window(list, Window.Status.COMPLETE, from, total)
            else -> Window(list, Window.Status.TRUNCATED, list.lastOrNull()?.day?.plusDays(1)?.takeIf { !it.isAfter(to) }, total)
        }
    }

    fun pulls(login: String, today: LocalDate): Pulls? = try {
        fun count(q: String) = try { GitHubParse.totalCount(fetch("https://api.github.com/search/issues?q=${enc(q)}&per_page=1", true, 0).body) } catch (e: SyncException) { if (e.kind == SyncException.Kind.RATE_LIMITED) throw e else -1 }
        Pulls(count("author:$login is:pr is:open"), count("author:$login is:pr is:merged merged:>=${today.minusDays(29)}T00:00:00+05:30"))
    } catch (_: SyncException) { null } catch (_: JSONException) { null }

    fun repos(login: String): List<RepoMeta>? = try {
        buildList {
            for (page in 1..3) {
                val r = fetch("https://api.github.com/users/$login/repos?per_page=100&sort=pushed&page=$page", false, 0)
                addAll(GitHubParse.repos(r.body))
                if (r.headers["link"]?.contains("rel=\"next\"") != true) break
            }
        }
    } catch (e: InterruptedIOException) { throw e } catch (_: Exception) { null }

    fun learning(login: String, repo: String): Learning? {
        val name = repo.trim()
        if (name in setOf("", ".", "..") || !name.matches(Regex("[A-Za-z0-9_.-]{1,100}"))) return null
        return try {
            GitHubParse.learning("$login/$name", fetch("https://raw.githubusercontent.com/$login/$name/HEAD/progress.json", false, 0).body)
        } catch (e: InterruptedIOException) { throw e } catch (_: Exception) { null }
    }
}
