package io.activitytape.widget

import androidx.compose.foundation.layout.height
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import io.activitytape.widget.domain.Activity
import io.activitytape.widget.domain.Ist
import io.activitytape.widget.ui.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

/** Inject real pointer streams into the page nested in a horizontal pager. */
class ChartInputTest {
    @get:Rule val ui = createComposeRule()
    private val today = Ist.today()
    private val data = TestData.snapshot(today)
    private val activity = Activity(data, today)
    private lateinit var pager: PagerState

    private fun page(scale: Float = 1f, content: @Composable () -> Unit) {
        ui.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, scale)) {
                PunctumTheme("ember", false, false) {
                    pager = rememberPagerState(initialPage = 1) { 3 }
                    HorizontalPager(pager, Modifier.height(460.dp)) { if (it == 1) content() }
                }
            }
        }
    }

    private fun scrollPosition(): Float {
        val range = ui.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange))
            .fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange]
        return ui.runOnIdle { range.value() }
    }

    private fun exercise(chart: SemanticsNodeInteraction) {
        fun state() = chart.fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription)
        val before = state()
        chart.performTouchInput { down(center); cancel() }
        assertEquals(before, state())
        chart.performTouchInput { down(0, center); down(1, center + Offset(8f, 0f)); up(1); up(0) }
        assertEquals(before, state())
        chart.performTouchInput { click(Offset(width * 0.33f, centerY)) }
        val tapped = state()
        assertNotEquals(before, tapped)
        chart.performTouchInput { swipe(Offset(width * 0.24f, centerY), Offset(width * 0.73f, centerY), 300) }
        val inspected = state()
        assertNotEquals(tapped, inspected)
        assertEquals(1, ui.runOnIdle { pager.currentPage })
        val initial = scrollPosition()
        chart.performTouchInput { swipe(center, center + Offset(width * 0.08f, -width * 0.29f), 500) }
        assertTrue("page did not advance from $initial", scrollPosition() > initial)
        assertEquals(1, ui.runOnIdle { pager.currentPage })
    }

    @Test fun cancellingTheTapeDragRestoresTheDayAndAllowsAnotherDrag() {
        var settled = today
        var preview: java.time.LocalDate? = null
        page {
            TapeScrubber(activity, 90, today, today,
                onScrub = { preview = it }, onSettle = { settled = it; preview = null })
        }
        val tape = ui.onNodeWithContentDescription("Commit tape", substring = true)
        tape.performTouchInput {
            down(center)
            moveTo(Offset(width * 0.25f, centerY))
        }
        ui.runOnIdle { assertNotNull(preview) }
        tape.performTouchInput { cancel() }
        ui.runOnIdle { assertNull(preview); assertEquals(today, settled) }
        tape.performTouchInput { swipe(center, Offset(width * 0.2f, centerY), 300) }
        ui.runOnIdle { assertTrue(settled < today); assertEquals(1, pager.currentPage) }
    }

    @Test fun rhythmCanBeInspectedAndScrolled() {
        page { RhythmPage(activity, 0.dp) }
        exercise(ui.onNodeWithContentDescription("Punch card of commits", substring = true))
    }

    @Test fun reposCanBeInspectedAndScrolled() {
        page { ReposPage(activity, emptySet(), {}, {}, 0.dp) }
        exercise(ui.onNodeWithContentDescription("atlas:", substring = true))
    }

    @Test fun thousandsOfProblemsStillFeedVerticallyAtLargeType() {
        val seed = data.learning!!
        val history = seed.copy(items = List(5000) { seed.items.first().copy(title = "Reading $it", solvedMs = it.toLong()) })
        page(1.6f) { TrailPage(history, today, 0.dp, false) }
        val chart = ui.onNodeWithContentDescription("Linear Algebra, 1 to", substring = true)
        chart.performScrollTo()
        exercise(chart)
    }
}
