package io.activitytape.widget.domain

import java.util.concurrent.ConcurrentHashMap
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.max
import kotlin.math.roundToInt

/** Fixed-length sheets anchored at today. Changing scale preserves the selected date. */
fun tapeEnd(today: LocalDate, selected: LocalDate, days: Int): LocalDate {
    require(days > 0 && selected <= today)
    val age = today.toEpochDay() - selected.toEpochDay()
    return today.minusDays(age / days * days)
}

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

data class RepoStat(
    val repo: String, val count: Int, val activeDays: Int, val lastMs: Long,
    val perTrack: IntArray, val language: String, val share: Double, val preview: List<Commit>,
) { val short: String get() = repo.substringAfter('/') }

/**
 * One observation. [title] and [body] are the full sentence form (used for accessibility); [figure], [label] and [detail] are the
 * same fact cut for display next to a big number, and [day] is where tapping it should go.
 */
data class Insight(val id: String, val title: String, val body: String, val figure: String = "", val label: String = "", val detail: String = "", val day: LocalDate? = null)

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
    fun masks(n: Int, end: LocalDate = today): IntArray = IntArray(n) { i -> day(end.minusDays((n - 1 - i).toLong())).mask }
    fun sum(n: Int, end: LocalDate = today): Int = counts(n, end).sum()
    fun activeDays(n: Int, end: LocalDate = today): Int = counts(n, end).count { it > 0 }
    val total: Int by lazy { days.values.sumOf { it.count } }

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
        val all = by.values.sumOf { it.size }.coerceAtLeast(1)
        val lang = snapshot.repos.associate { it.fullName.lowercase() to it.language }
        return by.map { (repo, cs) ->
            val t = IntArray(TRACKS); cs.forEach { t[trackOf(it.hour)]++ }
            RepoStat(repo, cs.size, cs.map { it.day }.toSet().size, cs.maxOf { it.epochMs }, t, lang[repo.lowercase()].orEmpty(), cs.size.toDouble() / all, cs.take(4))
        }.sortedWith(compareByDescending<RepoStat> { it.count }.thenBy { it.repo })
    }

    fun busiestDay(window: Int = 30): Day? =
        (0 until minOf(window, coverageDays)).map { day(today.minusDays(it.toLong())) }.filter { it.count > 0 }
            .maxWithOrNull(compareBy<Day> { it.count }.thenBy { it.date })

    val latest: Commit? by lazy { days.values.maxByOrNull { it.date }?.commits?.firstOrNull() }

    /** Plain-language observations, derived purely from the indexed commits. No network, no model. */
    fun insights(): List<Insight> {
        val out = ArrayList<Insight>()
        if (total == 0 || !known(today)) return out
        val s = streak
        if (s.current > 0) out += Insight("streak", "${s.current}-day streak" + if (s.capped) "+" else "",
            (if (s.aliveToday) "Active today. " else "Alive until midnight IST — today has no commit yet. ") +
                "Longest in indexed history: ${s.longest} day${if (s.longest == 1) "" else "s"}" + (if (s.longestCapped) " or more." else "."),
            figure = s.current.toString() + if (s.capped) "+" else "", label = "DAY STREAK", detail = "LONGEST ${s.longest}${if (s.longestCapped) "+" else ""}")
        else out += Insight("streak", "No active streak", "Longest in indexed history: ${s.longest} day${if (s.longest == 1) "" else "s"}${if (s.longestCapped) " or more" else ""}.")

        val w = week
        if (w.previous != null) {
            val body = "${spokenCount(w.thisWeek.toString())} in the last 7 days against ${w.previous} the week before."
            out += when {
                w.percent == null -> Insight("week", "A fresh week", body)
                w.percent > 0 -> Insight("week", "Up ${w.percent}% on last week", body)
                w.percent < 0 -> Insight("week", "Down ${-w.percent}% on last week", body)
                else -> Insight("week", "Level with last week", body)
            }
        }
        val r = rhythm()
        if (r.total >= 10 && covers(r.days)) {
            val (block, n) = r.peakBlock()
            out += Insight("rhythm", "You commit most between ${hh(block * 3)}–${hh(block * 3 + 3)}",
                "${(n * 100.0 / r.total).roundToInt()}% of ${r.total} commits in the last ${dayCount(r.days)}, IST.")
            val weekend = r.weekday[5] + r.weekday[6]
            val wkDays = countWeekdays(r.days, weekend = false); val weDays = countWeekdays(r.days, weekend = true)
            if (wkDays > 0 && weDays > 0 && r.total > 0) {
                val wkAvg = (r.total - weekend).toDouble() / wkDays; val weAvg = weekend.toDouble() / weDays
                if (wkAvg > 0 && weAvg > 0) {
                    val ratio = weAvg / wkAvg
                    if (ratio >= 1.25) out += Insight("weekend", "Weekends are your busy days", "%.1f commits per weekend day against %.1f on weekdays.".format(weAvg, wkAvg),
                        figure = "%.1f".format(weAvg), label = "PER WEEKEND DAY", detail = "%.1f ON WEEKDAYS".format(wkAvg))
                    else if (ratio <= 0.75) out += Insight("weekend", "Weekdays carry the work", "%.1f commits per weekday against %.1f on weekend days.".format(wkAvg, weAvg),
                        figure = "%.1f".format(wkAvg), label = "PER WEEKDAY", detail = "%.1f ON WEEKENDS".format(weAvg))
                }
            }
        }
        busiestDay()?.takeIf { covers(minOf(30, coverageDays)) }?.let { out += Insight("peak", "Peak day: ${it.date.dayOfWeek.name.take(3).cap()} ${it.date.dayOfMonth} ${it.date.month.name.take(3).cap()}",
            "${spokenCount(it.count.toString())} across ${it.commits.map { c -> c.repo }.toSet().size} repositor${if (it.commits.map { c -> c.repo }.toSet().size == 1) "y" else "ies"}.",
            figure = it.count.toString(), label = "PEAK · ${it.date.dayOfWeek.name.take(3)} ${it.date.dayOfMonth} ${it.date.month.name.take(3)}",
            detail = "${it.commits.map { c -> c.repo }.toSet().size} REPOS", day = it.date) }
        val week7 = repos(7)
        if (covers(7) && week7.isNotEmpty() && week7.sumOf { it.count } >= 5) {
            val top = week7.first()
            out += Insight("focus", "${(top.share * 100).roundToInt()}% of the week went into ${top.short}", "${top.count} of ${week7.sumOf { it.count }} commits in the last 7 days.",
                figure = "${(top.share * 100).roundToInt()}%", label = "OF THE WEEK · ${top.short.uppercase()}", detail = "${top.count} OF ${week7.sumOf { it.count }}")
        }
        return out
    }

    private fun countWeekdays(n: Int, weekend: Boolean): Int =
        (0 until n).count { val d = today.minusDays(it.toLong()).dayOfWeek; (d == DayOfWeek.SATURDAY || d == DayOfWeek.SUNDAY) == weekend }
    private fun hh(h: Int) = "%02d:00".format(h % 24).let { if (h == 24) "24:00" else it }
    private fun String.cap() = lowercase().replaceFirstChar { it.uppercase() }
}

/** Pure statistics over the optional Deep-ML progress file. */
class LearningStats(val learning: Learning, val today: LocalDate) {
    val items = learning.items.sortedByDescending { it.solvedMs }
    val total = items.size
    val byKind: Map<String, Int> = items.groupingBy { it.kind }.eachCount().toSortedMap()
    val byDifficulty: Map<String, Int> = items.groupingBy { it.difficulty }.eachCount()
    val byCategory: List<Pair<String, Int>> = items.groupingBy { it.category }.eachCount().toList().sortedWith(compareByDescending<Pair<String, Int>> { it.second }.thenBy { it.first })
    private val perDay: Map<LocalDate, Int> = items.groupingBy { Ist.day(it.solvedMs) }.eachCount()
    fun solvedOn(d: LocalDate) = perDay[d] ?: 0
    fun lastDays(n: Int): IntArray = IntArray(n) { solvedOn(today.minusDays((n - 1 - it).toLong())) }
    val activeDays = perDay.size
    val streak: Int get() { var a = if (solvedOn(today) > 0) today else today.minusDays(1); var n = 0; while (solvedOn(a) > 0) { n++; a = a.minusDays(1) }; return n }
    val firstSolved: LocalDate? = perDay.keys.minOrNull()
    val pace: Double get() { val f = firstSolved ?: return 0.0; return total.toDouble() / max(1L, ChronoUnit.DAYS.between(f, today) + 1) }
}

/** How a commit's day reads next to a clock time: "YDAY", "TUE 15", "15 DEC". Today has no label, since the time says it. */
fun whenLabel(day: LocalDate, today: LocalDate): String {
    val ago = ChronoUnit.DAYS.between(day, today)
    return when {
        ago <= 0L -> ""
        ago == 1L -> "YDAY"
        ago < 7L -> "${day.dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.ENGLISH).uppercase()} ${day.dayOfMonth}"
        else -> "${day.dayOfMonth} ${day.month.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.ENGLISH).uppercase()}"
    }
}
