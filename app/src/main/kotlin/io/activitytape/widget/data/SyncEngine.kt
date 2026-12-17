package io.activitytape.widget.data

import io.activitytape.widget.data.GitHub.Window.Status
import io.activitytape.widget.domain.*
import java.time.LocalDate

/**
 * Turns the previous snapshot plus a few well-budgeted GitHub calls into a new snapshot.
 *
 * Search allows 10 requests a minute and 1000 results a query. What a snapshot may claim is one verified interval,
 * [Snapshot.coverageStart]..[Snapshot.coverageEnd]: every day in it is fully retrieved, so a day inside with no commits
 * really was quiet. Everything else is unknown. A sync therefore
 *  1. re-fetches the recent window, which replaces what was there (rewritten history disappears) and extends the
 *     interval forward to today. If the phone was offline long enough to leave a gap the new window cannot reach, the
 *     interval restarts at the window instead of vouching for days nobody looked at;
 *  2. deepens history one chunk at a time towards [TARGET_DAYS]. Results arrive newest first, so even a chunk too busy
 *     to finish still verifies its newer days, and every attempt moves the interval back;
 *  3. only then spends requests on pull-request counts, keeping the previous ones when none are left.
 */
object SyncEngine {
    const val FIRST_DAYS = 30
    const val TARGET_DAYS = 180
    const val CHUNK_DAYS = 14
    const val BUDGET = 8
    const val MAX_KEEP_DAYS = 400
    const val REPO_REFRESH_MS = 6 * 3_600_000L
    private const val OVERLAP_DAYS = 3L
    private const val RECENT_PAGES = 5
    private const val BACKFILL_PAGES = 6

    fun needsBackfill(s: Snapshot?, today: LocalDate): Boolean = s != null && needsBackfill(s.coverageStart, s.historyFloor, today)

    private fun needsBackfill(start: LocalDate, floor: LocalDate?, today: LocalDate): Boolean =
        start.isAfter(today.minusDays((TARGET_DAYS - 1).toLong())) && (floor == null || start.isAfter(floor.plusDays(1)))

    fun sync(prior: Snapshot?, login: String, nowMs: Long, gh: GitHub, learningRepo: String): Snapshot {
        val today = Ist.today(nowMs)
        val base = prior?.takeIf { it.login.equals(login, true) && it.fetchedMs > 0 }
        fun left() = BUDGET - gh.searchCount

        var start = base?.coverageStart ?: today
        var end = base?.coverageEnd ?: today.minusDays(1)
        val hadCoverage = base != null && !end.isBefore(start)

        // ---- 1. the recent window
        val from = if (hadCoverage) maxOf(start, end.minusDays(OVERLAP_DAYS)).let { if (it.isAfter(today)) today else it } else today.minusDays((FIRST_DAYS - 1).toLong())
        val recent = gh.commitsBetween(login, from, today, minOf(RECENT_PAGES, left()))
        val verified = recent.verifiedFrom
        val merged = splice(base?.commits.orEmpty(), recent.commits, verified?.let { it..today })
        if (verified != null) {
            if (hadCoverage && !verified.isAfter(end.plusDays(1))) { start = minOf(start, verified); end = today }
            else { start = verified; end = today }
        }
        val partial = !recent.complete

        // ---- 2. one chunk of older history
        var floor = base?.historyFloor
        var commits = merged
        if (base != null && recent.status != Status.UNCERTAIN && needsBackfill(start, floor, today) && !end.isBefore(start) && left() >= 2) {
            val to = start.minusDays(1)
            val target = today.minusDays((TARGET_DAYS - 1).toLong())
            val chunkFrom = maxOf(target, to.minusDays((CHUNK_DAYS - 1).toLong()))
            val w = try { gh.commitsBetween(login, chunkFrom, to, minOf(BACKFILL_PAGES, left()), maxWaitMs = 5_000) } catch (e: SyncException) { null }
            if (w != null) {
                val v = w.verifiedFrom
                if (v != null) { commits = splice(commits, w.commits, v..to); start = v }
                // Not even the newest day of the chunk fits in one sync: it can never be retrieved completely.
                else if (w.status == Status.TRUNCATED) floor = to
            }
        }

        // ---- 3. the rest
        var pulls: Pulls? = base?.pulls
        if (left() >= 2) gh.pulls(login, today)?.let { pulls = it }

        val oldest = today.minusDays((MAX_KEEP_DAYS - 1).toLong())
        val kept = commits.filter { it.day >= oldest }.sortedByDescending { it.epochMs }
        if (start.isBefore(oldest)) start = oldest

        val refreshed = if (base == null || nowMs - base.reposFetchedMs >= REPO_REFRESH_MS) gh.repos(login) else null
        val progress = gh.learning(login, learningRepo)
        val learning = progress ?: base?.learningFor(login, learningRepo)
        return Snapshot(login, nowMs, kept, start, pulls, refreshed ?: base?.repos.orEmpty(), learning, partial,
            if (refreshed != null) nowMs else base?.reposFetchedMs ?: 0, progress == null && learning != null, end, floor)
    }

    /**
     * [fetched] wins inside the verified range, so a commit that disappeared there is dropped. Outside it, what was already
     * stored is kept and anything extra that arrived is added: those are lower bounds, never replacements.
     */
    private fun splice(stored: List<Commit>, fetched: List<Commit>, verified: ClosedRange<LocalDate>?): List<Commit> {
        val out = LinkedHashMap<String, Commit>()
        if (verified != null) fetched.forEach { if (it.day in verified) out[it.key] = it }
        stored.forEach { if (verified == null || it.day !in verified) out.putIfAbsent(it.key, it) }
        fetched.forEach { out.putIfAbsent(it.key, it) }
        return out.values.toList()
    }
}
