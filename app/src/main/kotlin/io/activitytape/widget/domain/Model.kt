package io.activitytape.widget.domain

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** All day boundaries in Punctum are Indian Standard Time, regardless of the phone's own zone. */
object Ist {
    val ZONE: ZoneId = ZoneId.of("Asia/Kolkata")
    fun day(epochMs: Long): LocalDate = Instant.ofEpochMilli(epochMs).atZone(ZONE).toLocalDate()
    fun hour(epochMs: Long): Int = Instant.ofEpochMilli(epochMs).atZone(ZONE).hour
    fun minuteOfDay(epochMs: Long): Int = Instant.ofEpochMilli(epochMs).atZone(ZONE).let { it.hour * 60 + it.minute }
    fun startOf(day: LocalDate): Long = day.atStartOfDay(ZONE).toInstant().toEpochMilli()
    fun today(nowMs: Long = System.currentTimeMillis()): LocalDate = day(nowMs)
}

/** One tape column has 8 tracks; track t covers the IST hours [3t, 3t+3). A day is a byte. */
const val TRACKS = 8
fun trackOf(hour: Int): Int = (hour / 3).coerceIn(0, TRACKS - 1)

/**
 * One authored commit on a repository's default branch, as indexed by GitHub commit search.
 * It is identified by repository + SHA and bucketed by its author date in IST.
 */
data class Commit(val sha: String, val repo: String, val message: String, val url: String, val epochMs: Long) {
    val day: LocalDate = Ist.day(epochMs)
    val hour: Int = Ist.hour(epochMs)
    val shortRepo: String get() = repo.substringAfter('/')
    val key: String get() = "${repo.lowercase()}@$sha"
}

data class RepoMeta(val fullName: String, val language: String, val description: String, val pushedMs: Long, val stars: Int)

/** -1 means "unknown" (the search API declined or was rate limited); never shown as zero. */
data class Pulls(val open: Int, val merged30: Int)

data class LearningItem(
    val kind: String, val title: String, val difficulty: String, val category: String,
    val url: String, val solvedMs: Long,
)

data class Learning(val repo: String, val generatedMs: Long, val items: List<LearningItem>)

data class Snapshot(
    val login: String,
    val fetchedMs: Long,
    /** Unique commits, newest first. */
    val commits: List<Commit>,
    /** First IST day of the verified interval: every day from here to [coverageEnd] is fully retrieved. */
    val coverageStart: LocalDate,
    val pulls: Pulls?,
    val repos: List<RepoMeta>,
    val learning: Learning?,
    /** True when the latest sync could not retrieve all of the recent window it asked for. */
    val partial: Boolean,
    val reposFetchedMs: Long = 0,
    val learningStale: Boolean = false,
    /** Last IST day of the verified interval. Earlier than [coverageStart] when nothing is verified. */
    val coverageEnd: LocalDate = Ist.day(fetchedMs),
    /** A day too busy to retrieve completely. History is not extended past it. */
    val historyFloor: LocalDate? = null,
    /** Unverified days with rows actually returned, distinct from disconnected cache islands. */
    val sampledDays: Set<LocalDate> = emptySet(),
    val pullsStale: Boolean = false,
) {
    /** Days after [coverageEnd], and before [coverageStart], are unknown, not quiet. */
    fun verified(d: LocalDate) = !d.isBefore(coverageStart) && !d.isAfter(coverageEnd)

    fun learningFor(owner: String, name: String) = learning?.takeIf {
        name.isNotBlank() && it.repo.equals("$owner/$name", true)
    }

    /** The same snapshot without commits from repositories the user has chosen to hide. */
    fun without(hidden: Set<String>): Snapshot = if (hidden.isEmpty()) this else copy(commits = commits.filter { it.repo.lowercase() !in hidden })

    companion object {
        fun empty(login: String, today: LocalDate) =
            Snapshot(login, 0L, emptyList(), today, null, emptyList(), null, false)
    }
}

/** Also validate links from snapshots written by older versions. */
fun safeLink(value: String, learning: Boolean = false): Boolean = runCatching {
    val uri = java.net.URI(value)
    val host = uri.host?.lowercase()
    uri.scheme == "https" && uri.rawUserInfo == null && uri.port == -1 &&
        (if (learning) host in setOf("deep-ml.com", "www.deep-ml.com", "github.com") else host == "github.com")
}.getOrDefault(false)
