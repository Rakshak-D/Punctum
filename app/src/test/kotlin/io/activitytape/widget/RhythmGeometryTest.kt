package io.activitytape.widget

import androidx.compose.ui.geometry.Offset
import io.activitytape.widget.ui.CardGeo
import io.activitytape.widget.ui.Pick
import io.activitytape.widget.ui.WeekGeo
import org.junit.Assert.*
import org.junit.Test

class RhythmGeometryTest {
    @Test fun drawingAndHitTestsAgreeAcrossWidthsAndFontSizes() {
        for (width in listOf(64f, 172f, 240f, 366f, 408f, 656f)) {
            for (d in listOf(1f, 1.75f, 3f)) for (scale in listOf(1f, 1.6f, 2f)) {
                val g = CardGeo(width * d, d, scale)
                assertTrue(g.gridL > 0 && g.colW > 0 && g.gridR < g.totalL)
                for (row in 0..6) {
                    for (hour in 0..23) {
                        assertEquals(Pick.Cell(row * 24 + hour), g.pick(Offset(g.x(hour), g.y(row))))
                        assertEquals(Pick.Hour(hour), g.pick(Offset(g.x(hour), g.stackTop + 1)))
                        assertNull(g.pick(Offset(g.x(hour), g.bottom + d)))
                        assertNull(g.pick(Offset(g.x(hour), g.top / 2)))
                    }
                    assertEquals(Pick.Weekday(row), g.pick(Offset(g.totalR - d, g.y(row))))
                    for (x in listOf(0f, g.gridL - 1, g.gridR, g.totalR, width * d))
                        assertNull(g.pick(Offset(x, g.y(row))))
                }
                val week = WeekGeo(width * d, 24 * d, 64 * d * scale, 52 * d * scale)
                assertTrue(week.colW > 0)
                for (i in 0..6) assertEquals(i, week.at(week.x(i)))
                assertEquals(-1, week.at(week.left - 1))
                assertEquals(-1, week.at(week.right))
            }
        }
    }

    @Test fun accessibleStepsRoundTripWithoutJumpingToPeak() {
        for (row in 0..6) for (h in 0..23) {
            val cell = Pick.Cell(row * 24 + h)
            for (byDay in listOf(true, false)) assertEquals(cell, cell.step(1, byDay).step(-1, byDay))
            val day = Pick.Weekday(row)
            assertEquals(day, day.step(1, true).step(-1, true))
            val hour = Pick.Hour(h)
            assertEquals(hour, hour.step(-1, false).step(1, false))
        }
    }
}
