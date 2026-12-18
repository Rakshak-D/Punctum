package io.activitytape.widget

import io.activitytape.widget.domain.LearningItem
import io.activitytape.widget.ui.fieldLeft
import io.activitytape.widget.ui.trailRows
import io.activitytape.widget.widget.Reel
import io.activitytape.widget.widget.Slot
import io.activitytape.widget.widget.slots
import kotlin.math.roundToInt
import org.junit.Assert.*
import org.junit.Test

class InstrumentTest {
    @Test fun fieldCoversBothEdgesDuringSwipesAndOvershoot() {
        for (width in listOf(1, 109, 320, 390, 411, 720, 1080, 1440, 2049, 3840)) {
            val extra = (width * 0.16f).roundToInt()
            var prior = 0
            for (step in -4000..6000) {
                val x = fieldLeft(extra, step / 1000f)
                assertTrue(x <= 0 && x + width + extra >= width)
                assertTrue(prior - x in 0..1)
                prior = x
            }
            assertEquals(-(extra * 0.5f).roundToInt(), fieldLeft(extra, 0f))
        }
    }

    @Test fun everyGrooveHasRoomForTheFullPunchAndItsRim() {
        for (scale in listOf(0.35f, 1f, 1.75f, 2.625f, 4f)) for (diameter in 30..344) {
            val outer = diameter * scale / 2
            val reel = Reel(outer, scale, diameter < 48)
            val extent = reel.hole + 0.55f * scale
            assertTrue(reel.count in 1..30)
            assertTrue(reel.edge + extent < outer)
            assertTrue(reel.radius(0) - extent > reel.hub)
            for (i in 1 until reel.count) assertTrue(reel.radius(i) - reel.radius(i - 1) > 2 * extent)
        }
    }

    @Test fun closeMinutesJoinWithoutDroppingAnyCommits() {
        assertEquals(emptyList<Slot>(), slots(emptyList(), 32f, 4f))
        assertEquals(listOf(Slot(1439, 2, 4), Slot(720, 0, 1)),
            slots(listOf(1, 0, 1439, 0, 720), 32f, 4f))
        assertEquals(listOf(Slot(15, 0, 5000)), slots(List(5000) { 15 }, 10f, 4f))
        assertEquals(listOf(Slot(0, 1440, 14400)), slots(List(14400) { it % 1440 }, 100f, 5f))
    }

    @Test fun trailSplitsEvenASingleHugeTopicAtTheViewportWidth() {
        val history = List(20000) {
            LearningItem(if (it % 3 == 0) "math" else "code", "$it", "hard", if (it < 2) "A" else "B", "", it.toLong())
        }
        for (width in listOf(1, 10, 18, 36)) {
            val rows = trailRows(history.reversed(), null, width)
            assertTrue(rows.all { it.items.size in 1..width })
            assertEquals(19998, rows.first().total)
            assertEquals(rows.size, rows.distinctBy { it.key }.size)
            assertEquals(history.drop(2) + history.take(2), rows.flatMap { it.items })
        }
        assertEquals(history.filter { it.kind == "math" }.toSet(),
            trailRows(history, "math", 8).flatMap { it.items }.toSet())
    }
}
