package io.activitytape.widget

import io.activitytape.widget.domain.*
import io.activitytape.widget.ui.feedDensity
import io.activitytape.widget.ui.feedPattern
import io.activitytape.widget.ui.repoDays
import io.activitytape.widget.widget.dialAngle
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.PI

class AtmosphereTest {
    @Test fun theDialPutsMidnightAtTheTopAndNoonAtTheBottom() {
        assertEquals(0.0, dialAngle(0), 1e-9)
        assertEquals(PI / 2, dialAngle(6 * 60), 1e-9)
        assertEquals(PI, dialAngle(12 * 60), 1e-9)
        assertEquals(3 * PI / 2, dialAngle(18 * 60), 1e-9)
        assertTrue(dialAngle(1439) < 2 * PI)
    }

    @Test fun theFeedHasAPatternOfHolesButNotAFullSheet() {
        val d = feedDensity(24)
        assertTrue("density $d", d in 0.1f..0.6f)
        assertEquals(24 * 8, feedPattern(24).size)
    }

    @Test fun repoStripsCountEachDayPerRepositoryOnASharedScale() {
        val d = Fx.today
        val a = Fx.activity(listOf(
            Fx.commit(d, 9, "me/alpha"), Fx.commit(d, 10, "me/alpha"), Fx.commit(d.minusDays(2), 11, "me/beta"),
            Fx.commit(d.minusDays(40), 11, "me/beta"),
        ))
        val strips = repoDays(a, 7)
        assertEquals(7, strips.getValue("me/alpha").size)
        assertEquals(2, strips.getValue("me/alpha").last())
        assertEquals(1, strips.getValue("me/beta")[4])
        assertEquals("a commit outside the window is not drawn", 1, strips.getValue("me/beta").sum())
    }
}
