package io.activitytape.widget.domain

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * The one commit a person chose as the point of a day, with a word on why if they gave one. It is a copy, not a reference:
 * it outlives the cache, the 400 days that are kept, and a history that is rewritten later.
 */
data class Point(val day: LocalDate, val sha: String, val repo: String, val message: String, val url: String, val epochMs: Long, val note: String = "") {
    val key: String get() = "${repo.lowercase()}@$sha"
    val shortRepo: String get() = repo.substringAfter('/')
    companion object { fun of(c: Commit, note: String = "") = Point(c.day, c.sha, c.repo, c.message, c.url, c.epochMs, note) }
}

/** Yesterday, if there was work in it and nobody has said yet what it was for. */
fun leftOpen(a: Activity, points: Map<LocalDate, Point>): LocalDate? = a.today.minusDays(1).takeIf { a.count(it) > 0 && it !in points }

/** The days a person may want to tell someone about. */
enum class Span(val title: String) {
    YESTERDAY("Yesterday"), WEEK("7 days"), MONTH("This month");

    fun range(today: LocalDate): ClosedRange<LocalDate> = when (this) {
        YESTERDAY -> today.minusDays(1)..today.minusDays(1)
        WEEK -> today.minusDays(6)..today
        MONTH -> today.withDayOfMonth(1)..today
    }
}

/** Plain text about a stretch of work, ready to paste into a stand-up, a review or a message. Written only from the commits. */
object Recap {
    private val DAY = DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH)
    private val MONTH = DateTimeFormatter.ofPattern("MMMM", Locale.ENGLISH)
    private const val PER_REPO = 8

    fun text(a: Activity, points: Map<LocalDate, Point>, span: Span): String {
        val range = span.range(a.today)
        val days = generateSequence(range.start) { it.plusDays(1) }.takeWhile { it <= range.endInclusive }.toList()
        val commits = days.flatMap { a.day(it).commits }
        val complete = days.all(a::known)
        val head = when (span) {
            Span.YESTERDAY -> "Yesterday, ${range.start.format(DAY)}"
            Span.WEEK -> "The last 7 days"
            Span.MONTH -> "${range.start.format(MONTH)} so far"
        }
        if (commits.isEmpty()) return if (complete) "$head: no commits." else "$head: not fully read yet."
        val repos = commits.groupBy { it.repo }.entries.sortedWith(compareByDescending<Map.Entry<String, List<Commit>>> { it.value.size }.thenBy { it.key })
        return buildString {
            append(head).append(": ").append(if (complete) "" else "at least ").append(plural(commits.size, "commit")).append(" in ").append(plural(repos.size, "repository", "repositories")).append('.')
            val marked = days.mapNotNull { points[it] }
            if (marked.isNotEmpty()) {
                append("\n\n").append(if (marked.size == 1) "The point:" else "The points:")
                for (p in marked) {
                    append("\n- ").append(p.message.ifEmpty { "(no message)" }).append(" (").append(p.shortRepo)
                    if (span != Span.YESTERDAY) append(", ").append(p.day.format(DAY))
                    append(')')
                    if (p.note.isNotBlank()) append("\n  ").append(p.note.trim())
                }
            }
            for ((repo, list) in repos) {
                append("\n\n").append(repo.substringAfter('/')).append(" (").append(list.size).append(')')
                val lines = lines(list)
                for (line in lines.take(PER_REPO)) append("\n- ").append(line)
                if (lines.size > PER_REPO) append("\n- and ").append(lines.size - PER_REPO).append(" more")
            }
        }
    }

    /** Every point there is, newest first, for keeping somewhere else. */
    fun all(points: Collection<Point>): String = points.sortedByDescending { it.day }.joinToString("\n\n") {
        "${it.day}  ${it.message.ifEmpty { "(no message)" }}\n${if (it.note.isBlank()) "" else "${it.note.trim()}\n"}${it.shortRepo}  ${it.url}"
    }

    /** What was done, oldest first: merges say nothing, and a message repeated ten times is said once with its count. */
    internal fun lines(commits: List<Commit>): List<String> =
        commits.sortedBy { it.epochMs }.map { it.message.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("Merge branch") && !it.startsWith("Merge pull request") && !it.startsWith("Merge remote") }
            .groupingBy { it }.eachCount().map { (m, n) -> if (n > 1) "$m (×$n)" else m }

    private fun plural(n: Int, one: String, many: String = one + "s") = "$n ${if (n == 1) one else many}"
}

/** What the roll is asked to show: everything, one repository, one watch of the day, or whatever has the words in it. */
data class Search(val repo: String? = null, val words: String = "", val watch: Int? = null) {
    private val parts = words.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
    val active: Boolean get() = repo != null || watch != null || parts.isNotEmpty()
    val hasWords: Boolean get() = parts.isNotEmpty()
    fun matches(c: Commit): Boolean = (repo == null || c.repo == repo) && (watch == null || trackOf(c.hour) == watch) &&
        parts.all { c.message.lowercase().contains(it) || c.shortRepo.lowercase().contains(it) }
}

/** One day of the roll, already sorted into the holes that answer the search and those that do not. */
class RollRow(val date: LocalDate, val lit: List<Commit>, val rest: List<Commit>)

object Roll {
    /** Every day from today back to the first, or only the days with an answer when words are being looked for. */
    fun rows(a: Activity, search: Search, source: (LocalDate) -> List<Commit> = { a.day(it).commits }, onlyAnswers: Boolean = search.hasWords): List<RollRow> =
        generateSequence(a.today) { it.minusDays(1) }.takeWhile { it >= a.earliest }.map { d ->
            val (lit, rest) = source(d).partition { !search.active || search.matches(it) }
            RollRow(d, lit, rest)
        }.filter { !onlyAnswers || it.lit.isNotEmpty() }.toList()

    /** Problems solved elsewhere, read onto the same roll as if their topic were a repository. */
    fun solved(l: Learning): List<Commit> = l.items.mapIndexed { i, it -> Commit("$i", "deep-ml/${it.category}", it.title, it.url, it.solvedMs) }
}
