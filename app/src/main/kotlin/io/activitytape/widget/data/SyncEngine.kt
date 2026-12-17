package io.activitytape.widget.data

import io.activitytape.widget.domain.*
import java.time.LocalDate

/**
 * Turns the previous snapshot plus a few well-budgeted GitHub calls into a new snapshot.
 *
 * Search is limited to 10 requests/minute and 1000 results per query, so:
 *  1. the recent window is always re-fetched (it replaces, so rewritten history disappears);
 *  2. older history is back-filled in 14-day chunks, a few requests per sync, until [TARGET_DAYS] are covered;
 *  3. a first sync only fetches 30 days, so the first paint is fast.
 */
object SyncEngine {
    const val FIRST_DAYS = 30
    const val TARGET_DAYS = 180
    const val CHUNK_DAYS = 14
    const val BUDGET = 8
    const val MAX_KEEP_DAYS = 400
    const val REPO_REFRESH_MS = 6 * 3_600_000L

    fun needsBackfill(s: Snapshot?, today: LocalDate): Boolean = s != null && s.coverageStart.isAfter(today.minusDays((TARGET_DAYS - 1).toLong()))

    fun sync(prior: Snapshot?, login: String, nowMs: Long, gh: GitHub, learningRepo: String): Snapshot {
        val today = Ist.today(nowMs)
        val base = prior?.takeIf { it.login.equals(login, true) && it.fetchedMs > 0 }
        fun left() = BUDGET - gh.searchCount
        fun pages(n: Int): Int = minOf(n, left()).coerceAtLeast(1)

        val recentFrom = if (base == null) today.minusDays((FIRST_DAYS - 1).toLong())
        else if (base.partial) maxOf(base.coverageStart, today.minusDays(29))
        else maxOf(base.coverageStart, Ist.day(base.fetchedMs).minusDays(3)).let { if (it.isAfter(today)) today else it }
        val recent = gh.commitsBetween(login, recentFrom, today, pages(6))

        val kept = base?.commits?.filter { it.day < recentFrom }.orEmpty()
        val merged = LinkedHashMap<String, Commit>()
        val priorInWindow = if (recent.complete) emptyList() else base?.commits?.filter { it.day >= recentFrom }.orEmpty()
        (recent.commits + priorInWindow + kept).forEach { merged.putIfAbsent(it.key, it) }
        var coverageStart = base?.coverageStart ?: recentFrom
        val partial = !recent.complete
        if (!recent.complete && base == null) coverageStart = recent.oldestDay ?: today

        var pulls: Pulls? = null
        if (left() >= 2) gh.pulls(login, today)?.let { pulls = it }

        // Back-fill one chunk of older history when the budget allows and this is not the very first paint.
        if (base != null && coverageStart.isAfter(today.minusDays((TARGET_DAYS - 1).toLong())) && left() >= 3 && !partial) {
            val from = maxOf(today.minusDays((TARGET_DAYS - 1).toLong()), coverageStart.minusDays(CHUNK_DAYS.toLong()))
            val to = coverageStart.minusDays(1)
            val w = try { gh.commitsBetween(login, from, to, pages(4), maxWaitMs = 5_000) } catch (e: SyncException) { null }
            if (w != null && w.complete) {
                w.commits.forEach { merged.putIfAbsent(it.key, it) }
                coverageStart = from
            }
        }

        val oldest = today.minusDays((MAX_KEEP_DAYS - 1).toLong())
        val commits = merged.values.filter { it.day >= oldest }.sortedByDescending { it.epochMs }
        if (coverageStart.isBefore(oldest)) coverageStart = oldest

        val refreshed = if (base == null || nowMs - base.reposFetchedMs >= REPO_REFRESH_MS) gh.repos(login) else null
        val progress = gh.learning(login, learningRepo)
        val learning = progress ?: base?.learningFor(login, learningRepo)
        return Snapshot(login, nowMs, commits, coverageStart, pulls, refreshed ?: base?.repos.orEmpty(), learning, partial,
            if (refreshed != null) nowMs else base?.reposFetchedMs ?: 0, progress == null && learning != null)
    }

}
