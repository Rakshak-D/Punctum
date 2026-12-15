package io.activitytape.widget

import io.activitytape.widget.domain.*
import java.time.LocalDate
import java.time.LocalTime

object Fx {
    val today: LocalDate = LocalDate.of(2026, 12, 15)
    fun at(day: LocalDate, h: Int, m: Int = 0): Long = day.atTime(LocalTime.of(h, m)).atZone(Ist.ZONE).toInstant().toEpochMilli()
    private var n = 0
    fun commit(day: LocalDate, h: Int = 12, repo: String = "me/alpha", m: Int = 0) =
        Commit("sha${n++}", repo, "work $n", "https://github.com/$repo/commit/sha$n", at(day, h, m))
    fun snap(commits: List<Commit>, coverage: LocalDate = today.minusDays(60), repos: List<RepoMeta> = emptyList()) =
        Snapshot("me", at(today, 20), commits.sortedByDescending { it.epochMs }, coverage, Pulls(2, 5), repos, null, false)
    fun activity(commits: List<Commit>, coverage: LocalDate = today.minusDays(60)) = Activity(snap(commits, coverage), today)
}
