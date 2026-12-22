package io.activitytape.widget

import io.activitytape.widget.data.PointStore
import io.activitytape.widget.data.SnapshotStore
import io.activitytape.widget.domain.*
import io.activitytape.widget.ui.Dial
import io.activitytape.widget.ui.blend
import io.activitytape.widget.ui.nearest
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.nio.file.Files

class PointsTest {
    private val t = Fx.today
    private fun dir(): File = Files.createTempDirectory("points").toFile().also { it.deleteOnExit() }
    private fun c(day: java.time.LocalDate, h: Int, message: String, repo: String = "me/alpha", m: Int = 0) = Fx.commit(day, h, repo, m).copy(message = message)

    // ---------- keeping them ----------
    @Test fun aPointOutlivesARestartAndBelongsToItsAccount() {
        val d = dir(); val p = Point.of(c(t, 9, "Fix “quotes”\\and slashes"), "Because.")
        PointStore(d).put("Me", p)
        assertEquals(mapOf(t to p), PointStore(d).read("me")); assertTrue(PointStore(d).read("other").isEmpty())
        PointStore(d).put("me", Point.of(c(t, 10, "Second thoughts")))
        assertEquals("one point a day", listOf("Second thoughts"), PointStore(d).read("me").values.map { it.message })
        PointStore(d).remove("me", t); assertTrue(PointStore(d).read("me").isEmpty())
    }

    @Test fun clearingTheCommitsNeverTouchesThePoints() {
        val d = dir(); val snapshots = SnapshotStore(d); val points = PointStore(d)
        snapshots.write(Fx.snap(listOf(Fx.commit(t)))); points.put("me", Point.of(Fx.commit(t)))
        snapshots.clear(); assertNull(SnapshotStore(d).read("me")); assertEquals(1, PointStore(d).read("me").size)
    }

    @Test fun aDamagedFileFallsBackToTheOneBefore() {
        val d = dir(); val s = PointStore(d)
        s.put("me", Point.of(c(t.minusDays(1), 9, "first"))); s.put("me", Point.of(c(t, 9, "second")))
        File(d, "points.json").writeText("{ torn")
        assertEquals(listOf("first"), PointStore(d).read("me").values.map { it.message })
        // Writing after that must not replace the good backup with the torn file.
        PointStore(d).put("me", Point.of(c(t, 11, "third"))); File(d, "points.json").writeText("")
        assertTrue(PointStore(d).read("me").values.any { it.message == "first" })
    }

    @Test fun aSlipOfTheFingerDoesNotCostTheReason() {
        val d = dir(); val s = PointStore(d); val right = c(t, 9, "The one"); val wrong = c(t, 10, "Another")
        s.toggle("me", right); s.say("Me", t, "It took all week.")
        s.toggle("me", wrong); assertEquals("a reason stays with its own commit", "", s.read("me")[t]!!.note)
        s.toggle("me", right); assertEquals("It took all week.", s.read("me")[t]!!.note)
        s.toggle("me", right); assertTrue("the mark is taken back", s.read("me").isEmpty())
        s.toggle("me", right); s.say("me", t, ""); s.toggle("me", wrong); s.toggle("me", right)
        assertEquals("a reason that was cleared stays cleared", "", s.read("me")[t]!!.note)
        assertEquals("and it is on disk", "The one", PointStore(d).read("me")[t]!!.message)
    }

    @Test fun aFileThatCannotBeReadIsSetAsideNotOverwritten() {
        val d = dir(); File(d, "points.json").writeText("""{"v":9,"accounts":{}}""")
        PointStore(d).put("me", Point.of(c(t, 9, "New")))
        assertEquals("""{"v":9,"accounts":{}}""", File(d, "points.json.unread").readText()); assertEquals(1, PointStore(d).read("me").size)
    }

    // ---------- after midnight ----------
    @Test fun yesterdayIsOfferedUntilItHasAPoint() {
        val late = c(t.minusDays(1), 23, "Worked late"); val a = Activity(Fx.snap(listOf(late)), t)
        assertEquals(t.minusDays(1), leftOpen(a, emptyMap()))
        assertNull("it has been answered", leftOpen(a, mapOf(late.day to Point.of(late))))
        assertNull("a rest has no point to find", leftOpen(Activity(Fx.snap(listOf(c(t.minusDays(2), 9, "Older"))), t), emptyMap()))
    }

    // ---------- telling someone ----------
    private val y = t.minusDays(1)
    private val work = listOf(c(y, 9, "Fix login"), c(y, 10, "wip"), c(y, 11, "wip"), c(y, 12, "Merge branch 'main' into x"), c(y, 13, "Add tests", "me/beta"), c(t.minusDays(3), 9, "Older work"))

    @Test fun aRecapSaysWhatWasDoneAndLeadsWithThePoint() {
        val p = Point.of(work[0], "It had been broken for a week.")
        assertEquals("""
            Yesterday, Mon 14 Dec: 5 commits in 2 repositories.

            The point:
            - Fix login (alpha)
              It had been broken for a week.

            alpha (4)
            - Fix login
            - wip (×2)

            beta (1)
            - Add tests
        """.trimIndent(), Recap.text(Fx.activity(work), mapOf(y to p), Span.YESTERDAY))
    }

    @Test fun aRecapNeverClaimsMoreThanWasRead() {
        val a = Fx.activity(work)
        assertTrue(Recap.text(a, emptyMap(), Span.WEEK).startsWith("The last 7 days: 6 commits in 2 repositories."))
        val partial = Fx.activity(work, coverage = t.minusDays(1))
        assertTrue(Recap.text(partial, emptyMap(), Span.WEEK).contains("at least"))
        assertEquals("Yesterday, Mon 14 Dec: no commits.", Recap.text(Fx.activity(emptyList()), emptyMap(), Span.YESTERDAY))
        assertEquals("Yesterday, Mon 14 Dec: not fully read yet.", Recap.text(Fx.activity(emptyList(), coverage = t), emptyMap(), Span.YESTERDAY))
    }

    @Test fun aLongRecapIsCutShortAndSaysSo() {
        val many = List(20) { c(y, 9, "change $it", m = it) }; val text = Recap.text(Fx.activity(many), emptyMap(), Span.YESTERDAY)
        assertTrue(text.endsWith("- and 12 more")); assertTrue(text.indexOf("change 0") < text.indexOf("change 1"))
    }

    // ---------- the roll ----------
    @Test fun theRollCanBeAskedForARepositoryAWatchOrWords() {
        val a = Fx.activity(work)
        assertEquals("every day from today to the first", a.rollDays, Roll.rows(a, Search()).size)
        val beta = Roll.rows(a, Search(repo = "me/beta")); assertEquals("the rest of the day stays, unlit", 4, beta.first { it.date == y }.rest.size)
        assertEquals(1, beta.sumOf { it.lit.size }); assertEquals(a.rollDays, beta.size)
        assertEquals(listOf(y), Roll.rows(a, Search(words = " TESTS  beta ")).map { it.date })
        assertEquals(setOf(9, 10, 11), Roll.rows(a, Search(watch = 3)).flatMap { r -> r.lit.map { it.hour } }.toSet())
        assertTrue(Roll.rows(a, Search(words = "nothing like this")).isEmpty())
    }

    @Test fun solvedProblemsAreReadOnTheSameRoll() {
        val l = Learning("me/deep-ml", 0, listOf(LearningItem("math", "Dot product", "easy", "Linear Algebra", "https://www.deep-ml.com/problems/1", Fx.at(y, 21, 5))))
        val c = Roll.solved(l).single(); assertEquals("Linear Algebra", c.shortRepo); assertEquals(y, c.day); assertTrue(Search(words = "dot").matches(c))
    }

    // ---------- turning ----------
    @Test fun turningBackPastMidnightArrivesInTheDayBefore() {
        val a = Fx.activity(listOf(c(t, 1, "early"), c(y, 23, "late"))); val dial = Dial()
        assertEquals(t, dial.date(t)); assertEquals(840f, dial.under(t, 840f), 0f)
        assertEquals(listOf("early"), dial.turn(-800f, a, a.earliest, 840f).map { it.message }); assertEquals(t, dial.date(t)); assertEquals(40f, dial.minute, 0.01f)
        assertEquals(listOf("late"), dial.turn(-120f, a, a.earliest, 840f).map { it.message }); assertEquals(y, dial.date(t)); assertEquals(1360f, dial.minute, 0.01f)
        assertEquals(listOf("late", "early"), dial.turn(200f, a, a.earliest, 840f).map { it.message }); assertEquals(t, dial.date(t)); assertEquals(120f, dial.minute, 0.01f)
    }

    @Test fun theDiscStopsAtThePresentAndAtTheFirstDay() {
        val a = Fx.activity(emptyList(), coverage = y); val dial = Dial()
        dial.turn(5000f, a, a.earliest, 840f); assertEquals(t, dial.date(t)); assertEquals(840f, dial.minute, 0f)
        repeat(4) { dial.turn(-1000f, a, a.earliest, 840f) }; assertEquals(y, dial.date(t)); assertEquals(0f, dial.minute, 0f)
        dial.rest(y, t); assertEquals("a finished day rests at its midnight", 1440f, dial.under(t, 840f), 0f)
        dial.rest(t, t); assertNull("today stays today after midnight", dial.day)
    }

    @Test fun theCombPointsAtACommitOnlyWhenOneIsNear() {
        val a = Fx.activity(listOf(c(t, 9, "nine"), c(t, 9, "nine ten", m = 10)))
        assertEquals("nine ten", nearest(a.day(t), 553f)?.message); assertEquals("nine", nearest(a.day(t), 526f)?.message); assertNull(nearest(a.day(t), 600f))
    }

    @Test fun figuresTurnIntoEachOtherWithoutLosingAHole() {
        val a = floatArrayOf(0f, 0f, 1f, 1f, 1f, 1f); val b = floatArrayOf(2f, 2f, 1f, 3f, 3f, 1f, 4f, 4f, 1f)
        assertEquals(9, blend(a, b, 0.5f).size); assertArrayEquals(b, blend(a, b, 1f), 1e-6f); assertArrayEquals(a, blend(a, floatArrayOf(), 0.2f), 0f)
    }
}
