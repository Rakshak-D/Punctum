package io.activitytape.widget.domain

import java.util.concurrent.ConcurrentHashMap
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.max
import kotlin.math.roundToInt

/** Read the printed count without making a screen reader interpret a dash or trailing plus. */
fun spokenCount(label: String): String {
    if (label == "—") return "Commit count unknown"
    val n = label.removeSuffix("+")
    val count = if (n == "1") "1 commit" else "$n commits"
    return if (label.endsWith("+")) "At least $count" else count
}

fun dayCount(n: Int) = if (n == 1) "1 day" else "$n days"

/** Commits grouped by IST day, plus the track bitmask that drives the punched tape. */
class Day(val date: LocalDate, val commits: List<Commit>) {
    val count: Int get() = commits.size
    /** Bit t set when at least one commit landed in 3-hour block t. */
    val mask: Int = commits.fold(0) { m, c -> m or (1 shl trackOf(c.hour)) }
    /** Commits per track, used for hole size. */
    val perTrack: IntArray = IntArray(TRACKS).also { a -> commits.forEach { a[trackOf(it.hour)]++ } }
}

data class Streak(val current: Int, val aliveToday: Boolean, val longest: Int, val longestEnd: LocalDate?, val capped: Boolean, val longestCapped: Boolean)

/** Rolling seven days versus the seven before. [previous] is null while history does not reach back far enough. */
data class WeekCompare(val thisWeek: Int, val previous: Int?, val percent: Int?)

data class Rhythm(
    val days: Int,
    val hourly: IntArray,
    val weekday: IntArray,            // Monday = 0
    val grid: IntArray,               // weekday * 24 + hour
    val total: Int,
) {
    val peakGrid: Int = grid.maxOrNull() ?: 0
    /** The busiest 3-hour block and its share of all commits. */
    fun peakBlock(): Pair<Int, Int> {
        var best = 0; var bestN = -1
        for (b in 0 until TRACKS) {
            val n = hourly[b * 3] + hourly[b * 3 + 1] + hourly[b * 3 + 2]
            if (n > bestN) { bestN = n; best = b }
        }
        return best to bestN
    }
}

data class RepoStat(val repo: String, val count: Int, val activeDays: Int, val lastMs: Long, val language: String) {
    val short: String get() = repo.substringAfter('/')
}

/** An immutable, indexed view over a [Snapshot]. Built once per snapshot; every query is O(window). */
class Activity(val snapshot: Snapshot, val today: LocalDate) {
    private val days: Map<Long, Day>
    val first: LocalDate = snapshot.coverageStart.coerceIn(today.minusDays(399), today)
    val earliest = minOf(first, snapshot.sampledDays.minOrNull() ?: first).coerceAtLeast(today.minusDays(399))
    val verifiedDays = (ChronoUnit.DAYS.between(first, minOf(today, snapshot.coverageEnd)) + 1).toInt().coerceAtLeast(0)
    val coverageDays: Int = (ChronoUnit.DAYS.between(first, today) + 1).toInt().coerceAtLeast(1)

    init {
        val grouped = snapshot.commits.filter { it.day in earliest..today && (known(it.day) || it.day in snapshot.sampledDays) }.groupBy { it.day.toEpochDay() }
        days = grouped.mapValues { (k, v) -> Day(LocalDate.ofEpochDay(k), v.sortedByDescending { it.epochMs }) }
    }

    private val empties = ConcurrentHashMap<Long, Day>()
    fun day(d: LocalDate): Day = days[d.toEpochDay()] ?: empties.getOrPut(d.toEpochDay()) { Day(d, emptyList()) }
    fun count(d: LocalDate): Int = days[d.toEpochDay()]?.count ?: 0

    /** The newest commits before [d], newest first: what a day with nothing of its own can show instead of a blank. */
    fun latestBefore(d: LocalDate, limit: Int = 8): List<Commit> {
        val out = ArrayList<Commit>()
        var day = d.minusDays(1)
        while (!day.isBefore(first) && out.size < limit) { out += day(day).commits.take(limit - out.size); day = day.minusDays(1) }
        return out
    }

    /** True when [d] is verified and has no commits, so a list for it would otherwise be empty. */
    fun isQuiet(d: LocalDate) = known(d) && count(d) == 0

    /** Counts for the [n] days ending at [end], oldest first. */
    fun counts(n: Int, end: LocalDate = today): IntArray = IntArray(n) { i -> count(end.minusDays((n - 1 - i).toLong())) }
    fun sum(n: Int, end: LocalDate = today): Int = counts(n, end).sum()
    fun activeDays(n: Int, end: LocalDate = today): Int = counts(n, end).count { it > 0 }
    val total: Int by lazy { days.values.sumOf { it.count } }
    /** How many days the roll is long. */
    val rollDays: Int get() = (today.toEpochDay() - earliest.toEpochDay()).toInt() + 1
    /** Every commit that is on a day of the roll. */
    val allCommits: List<Commit> by lazy { days.values.flatMap { it.commits } }

    /** True when every commit of [d] has been retrieved. Otherwise the day is unknown, never quiet. */
    fun known(d: LocalDate) = snapshot.verified(d)
    fun countLabel(d: LocalDate) = when {
        known(d) -> count(d).toString()
        count(d) > 0 -> "${count(d)}+"
        else -> "—"
    }
    fun covers(n: Int, end: LocalDate = today): Boolean = known(end) && !end.minusDays((n - 1).toLong()).isBefore(first)

    val streak: Streak by lazy {
        var run = 0; var longest = 0; var longestEnd: LocalDate? = null; var d = first
        var longestTouchesStart = false; var runStartsAtFirst = false
        while (!d.isAfter(today)) {
            if (count(d) > 0) {
                if (run == 0) runStartsAtFirst = d == first
                run++
                if (run > longest) { longest = run; longestEnd = d; longestTouchesStart = runStartsAtFirst }
            } else run = 0
            d = d.plusDays(1)
        }
        val alive = count(today) > 0
        var anchor = if (alive) today else today.minusDays(1)
        var cur = 0
        while (!anchor.isBefore(first) && count(anchor) > 0) { cur++; anchor = anchor.minusDays(1) }
        val capped = cur > 0 && anchor.isBefore(first)
        Streak(cur, alive, longest, longestEnd, capped, longestTouchesStart)
    }

    val week: WeekCompare by lazy {
        val now = sum(7)
        if (!covers(14)) WeekCompare(now, null, null) else {
            val prev = sum(7, today.minusDays(7))
            WeekCompare(now, prev, if (prev > 0) ((now - prev) * 100.0 / prev).roundToInt() else null)
        }
    }

    fun rhythm(window: Int = 90): Rhythm {
        val n = minOf(window, (today.toEpochDay() - earliest.toEpochDay()).toInt() + 1)
        val hourly = IntArray(24); val weekday = IntArray(7); val grid = IntArray(7 * 24); var total = 0
        for (i in 0 until n) {
            val d = day(today.minusDays(i.toLong()))
            val wd = d.date.dayOfWeek.value - 1
            for (c in d.commits) { hourly[c.hour]++; weekday[wd]++; grid[wd * 24 + c.hour]++; total++ }
        }
        return Rhythm(n, hourly, weekday, grid, total)
    }

    fun repos(window: Int = 30, end: LocalDate = today): List<RepoStat> {
        val by = HashMap<String, MutableList<Commit>>()
        for (i in 0 until window) day(end.minusDays(i.toLong())).commits.forEach { by.getOrPut(it.repo) { ArrayList() }.add(it) }
        val lang = snapshot.repos.associate { it.fullName.lowercase() to it.language }
        return by.map { (repo, cs) ->
            RepoStat(repo, cs.size, cs.map { it.day }.toSet().size, cs.maxOf { it.epochMs }, lang[repo.lowercase()].orEmpty())
        }.sortedWith(compareByDescending<RepoStat> { it.count }.thenBy { it.repo })
    }

    fun busiestDay(window: Int = 30): Day? =
        (0 until minOf(window, coverageDays)).map { day(today.minusDays(it.toLong())) }.filter { it.count > 0 }
            .maxWithOrNull(compareBy<Day> { it.count }.thenBy { it.date })

    val latest: Commit? by lazy { days.values.maxByOrNull { it.date }?.commits?.firstOrNull() }
}

/** Pure statistics over the optional Deep-ML progress file. */
class LearningStats(val learning: Learning, val today: LocalDate) {
    val items = learning.items.sortedByDescending { it.solvedMs }
    val total = items.size
    val byKind: Map<String, Int> = items.groupingBy { it.kind }.eachCount().toSortedMap()
    val byCategory: List<Pair<String, Int>> = items.groupingBy { it.category }.eachCount().toList().sortedWith(compareByDescending<Pair<String, Int>> { it.second }.thenBy { it.first })
    private val perDay: Map<LocalDate, Int> = items.groupingBy { Ist.day(it.solvedMs) }.eachCount()
    fun solvedOn(d: LocalDate) = perDay[d] ?: 0
    fun lastDays(n: Int): IntArray = IntArray(n) { solvedOn(today.minusDays((n - 1 - it).toLong())) }
    val activeDays = perDay.size
    val streak: Int get() { var a = if (solvedOn(today) > 0) today else today.minusDays(1); var n = 0; while (solvedOn(a) > 0) { n++; a = a.minusDays(1) }; return n }
    val firstSolved: LocalDate? = perDay.keys.minOrNull()
    val pace: Double get() { val f = firstSolved ?: return 0.0; return total.toDouble() / max(1L, ChronoUnit.DAYS.between(f, today) + 1) }
}

/** How a commit's day reads next to a clock time: "Yesterday", "Tue 15", "15 Dec". Today has no label, since the time says it. */
fun whenLabel(day: LocalDate, today: LocalDate): String {
    val ago = ChronoUnit.DAYS.between(day, today)
    return when {
        ago <= 0L -> ""
        ago == 1L -> "Yesterday"
        ago < 7L -> "${day.dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.ENGLISH)} ${day.dayOfMonth}"
        else -> "${day.dayOfMonth} ${day.month.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.ENGLISH)}"
    }
}
