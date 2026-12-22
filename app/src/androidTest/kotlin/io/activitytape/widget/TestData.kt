package io.activitytape.widget

import io.activitytape.widget.domain.*
import java.time.LocalDate
import java.time.LocalTime
import java.util.Random

/** Deterministic, realistic-looking history: a night-owl who commits most evenings and rests some weekends. */
object TestData {
    fun commits(today: LocalDate, days: Int = 120, seed: Long = 7, todayCount: Int? = 14): List<Commit> {
        val rnd = Random(seed); val out = ArrayList<Commit>()
        val repos = listOf("fixture/atlas", "fixture/lantern", "fixture/deep-ml", "fixture/notes")
        for (ago in 0 until days) {
            val d = today.minusDays(ago.toLong())
            val weekend = d.dayOfWeek.value >= 6
            var n = (if (weekend) 3 else 9) + rnd.nextInt(14) - 4
            if (ago in 18..20 || ago in 41..42) n = 0                     // quiet stretches so streaks and gaps are real
            if (ago == 0 && todayCount != null) n = todayCount
            repeat(n.coerceAtLeast(0)) {
                val peak = rnd.nextInt(100)
                val hour = when { peak < 55 -> 20 + rnd.nextInt(4); peak < 80 -> 14 + rnd.nextInt(4); peak < 93 -> 9 + rnd.nextInt(3); else -> rnd.nextInt(3) }
                val repo = repos[if (rnd.nextInt(10) < 5) 0 else rnd.nextInt(repos.size)]
                val t = d.atTime(LocalTime.of(hour, rnd.nextInt(60), rnd.nextInt(60))).atZone(Ist.ZONE).toInstant().toEpochMilli()
                val sha = Integer.toHexString(rnd.nextInt()) + Integer.toHexString(rnd.nextInt()) + ago + it
                out += Commit(sha, repo, MESSAGES[rnd.nextInt(MESSAGES.size)], "https://github.com/$repo/commit/$sha", t)
            }
        }
        return out.sortedByDescending { it.epochMs }
    }

    fun snapshot(today: LocalDate, login: String = "fixture", fetchedMs: Long = System.currentTimeMillis(), todayCount: Int? = 14) =
        Snapshot(login, fetchedMs, commits(today, todayCount = todayCount), today.minusDays(119), Pulls(3, 11), listOf(RepoMeta("fixture/atlas", "Kotlin", "", 0, 4)),
            Learning("fixture/deep-ml", 0, (0 until 18).map { LearningItem(listOf("math", "problem", "intuition")[it % 3], "Problem ${it + 1}", listOf("easy", "medium", "hard")[it % 3], listOf("Linear Algebra", "Statistics", "Optimisation")[it % 3], "https://example.com/$it", Ist.startOf(today.minusDays((it / 2).toLong())) + 3_600_000L * (9 + it % 10)) }), false)

    private val MESSAGES = listOf(
        "Solve: Tensor Puzzle: Ones Vector from First Principles", "Fix clipping in the tape renderer", "Add rate-limit backoff to search",
        "Refactor sync into incremental windows", "Update progress.json", "Tidy widget accessibility labels", "Handle empty history without crashing",
        "Wire the weekly comparison into insights", "Polish settings sheet spacing", "Write regression test for IST day boundary",
    )
}


/**
 * Puts the app into a known, network-free state for a test and puts the user's own settings back afterwards.
 * Tests seed a snapshot under the login "fixture"; the transport is replaced so no test can ever reach GitHub.
 */
class Sandbox(private val app: PunctumApp) {
    private val login = app.settings.login; private val theme = app.settings.theme; private val stock = app.settings.stock
    private val sound = app.settings.sound; private val haptics = app.settings.haptics
    private val learning = app.settings.learningRepo; private val hidden = app.settings.hiddenRepos; private val snapshot = app.store.read(login)

    fun enter(today: LocalDate, snap: Snapshot = TestData.snapshot(today)) {
        app.httpFactory = { _ -> io.activitytape.widget.data.Http { throw io.activitytape.widget.data.SyncException("offline (test)", io.activitytape.widget.data.SyncException.Kind.OFFLINE) } }
        app.settings.login = "fixture"; app.settings.lastError = ""; app.settings.syncingUntil = 0
        app.settings.theme = "light"; app.settings.stock = "wallpaper"; app.settings.sound = false; app.settings.hiddenRepos = emptySet(); app.settings.learningRepo = "deep-ml"
        app.pointStore.read("fixture").keys.forEach { app.pointStore.remove("fixture", it) }
        app.store.write(snap); app.repository.reload()
    }

    fun exit() {
        app.httpFactory = null; app.networkCheck = null
        app.settings.login = login; app.settings.theme = theme; app.settings.stock = stock; app.settings.sound = sound; app.settings.haptics = haptics; app.settings.hiddenRepos = hidden; app.settings.learningRepo = learning
        app.settings.lastError = ""; app.settings.syncingUntil = 0
        if (snapshot != null) app.store.write(snapshot) else app.store.clear()
        app.repository.reload()
    }
}
