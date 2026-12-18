package io.activitytape.widget

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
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
import kotlin.math.roundToInt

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

    private fun rhythmChart() = ui.onNodeWithContentDescription("Punch card of commits", substring = true)

    @Test fun aSidewaysStartCanTurnIntoVerticalScroll() {
        page { RhythmPage(activity, 0.dp) }
        val chart = rhythmChart()
        val start = scrollPosition()
        val slop = with(ui.density) { 8.dp.toPx() }
        chart.performTouchInput {
            val p = center
            down(p)
            moveTo(p + Offset(1.5f * slop, -1.1f * slop))
            moveTo(p + Offset(2f * slop, -4f * slop))
            moveTo(p + Offset(2f * slop, -10f * slop))
            up()
        }
        assertTrue("Diagonal start trapped the list", scrollPosition() > start)
        assertEquals(1, ui.runOnIdle { pager.currentPage })
    }

    @Test fun sustainedDiagonalDoesNotGetHeldBetweenAxes() {
        page { RhythmPage(activity, 0.dp) }
        val chart = rhythmChart().performScrollTo()
        val original = chart.reading()
        val start = scrollPosition()
        chart.performTouchInput {
            down(center)
            repeat(6) { moveBy(Offset(width * 0.05f, -width * 0.04f), 55) }
            up()
        }
        assertTrue(scrollPosition() > start)
        assertEquals(original, chart.reading())
        assertEquals(1, ui.runOnIdle { pager.currentPage })
    }

    @Test fun blankRightMarginDoesNotChooseAWeekday() {
        page { RhythmPage(activity, 0.dp) }
        val chart = rhythmChart()
        fun state() = chart.fetchSemanticsNode().config[SemanticsProperties.StateDescription]
        val before = state()
        chart.performTouchInput { click(Offset(width - 2f, centerY)) }
        assertEquals(before, state())
    }

    private fun SemanticsNodeInteraction.reading() =
        fetchSemanticsNode().config[SemanticsProperties.StateDescription]

    private fun SemanticsNodeInteraction.action(label: String) {
        val action = fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsActions.CustomActions]
            .single { it.label == label }
        ui.runOnIdle { assertTrue(action.action()) }
    }

    private fun geometry(chart: SemanticsNodeInteraction, scale: Float = 1f) =
        CardGeo(chart.fetchSemanticsNode().size.width.toFloat(), ui.density.density, scale)

    @Test fun everyTotalAndRepresentativeCellsMatchTheirOwnCountsAndActions() {
        page { RhythmPage(activity, 0.dp) }
        val chart = rhythmChart().performScrollTo()
        val g = geometry(chart)
        val r = activity.rhythm()
        val days = listOf("MON", "TUE", "WED", "THU", "FRI", "SAT", "SUN")
        val start = scrollPosition()
        fun select(p: Offset) = chart.performTouchInput { click(p) }
        fun count(n: Int) = if (n == 1) "1 commit" else "$n commits"
        fun total(n: Int) = "${count(n)}, ${(100.0 * n / r.total).roundToInt()} percent"
        fun hour(h: Int) = "Every $h:00 hour, ${total(r.hourly[h])}"
        fun weekday(d: Int) = "Every ${days[d]}, ${total(r.weekday[d])}"
        fun cell(d: Int, h: Int) = "${days[d]} $h:00, ${count(r.grid[d * 24 + h])}"
        for (h in 0..23) {
            select(Offset(g.x(h), g.stackTop + g.stackH * 0.8f))
            assertEquals(hour(h), chart.reading())
        }
        chart.action("Next hour"); assertEquals(hour(0), chart.reading())
        chart.action("Previous hour"); assertEquals(hour(23), chart.reading())
        chart.action("Next weekday"); assertEquals(cell(0, 23), chart.reading())
        for (d in 0..6) {
            select(Offset((g.totalL + g.totalR) / 2, g.y(d)))
            assertEquals(weekday(d), chart.reading())
        }
        chart.action("Next weekday"); assertEquals(weekday(0), chart.reading())
        chart.action("Previous weekday"); assertEquals(weekday(6), chart.reading())
        chart.action("Next hour"); assertEquals(cell(6, 0), chart.reading())
        for ((d, h) in listOf(0 to 0, 0 to 23, 3 to 12, 6 to 0, 6 to 23)) {
            select(Offset(g.x(h), g.y(d)))
            assertEquals(cell(d, h), chart.reading())
        }
        chart.action("Next weekday"); assertEquals(cell(0, 23), chart.reading())
        chart.action("Previous hour"); assertEquals(cell(0, 22), chart.reading())
        select(Offset(g.x(3), g.bottom + 2f))
        select(Offset(g.gridR + g.gap / 2, g.y(1)))
        assertEquals(cell(0, 22), chart.reading())
        assertEquals(start, scrollPosition(), 0f)
    }

    @Test fun scrollFromEachDataRegionThroughTheLastReadingAndBack() {
        page { RhythmPage(activity, 0.dp) }
        val chart = rhythmChart().performScrollTo()
        val list = ui.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange))
        val g = geometry(chart)
        val hr = Offset(g.x(6), g.stackTop + g.stackH * 0.75f)
        chart.performTouchInput { click(hr) }
        val selected = chart.reading()
        for (p in listOf(Offset(g.x(22), g.y(4)), Offset(g.totalR - g.text, g.y(4)), hr)) {
            chart.performScrollTo()
            val initial = scrollPosition()
            chart.performTouchInput { swipe(p, p + Offset(-g.colW, -3 * g.rowH), 390) }
            assertTrue("scroll did not advance from $p", scrollPosition() > initial)
            assertEquals(selected, chart.reading())
        }
        repeat(2) { list.performTouchInput { swipeUp(durationMillis = 210) } }
        val end = activity.insights().last { it.id !in listOf("rhythm", "week") && it.figure.isNotEmpty() }
        ui.onNodeWithContentDescription(end.title, substring = true).assertIsDisplayed()
        val stop = scrollPosition()
        list.performTouchInput { swipeUp() }
        assertEquals(stop, scrollPosition(), 0f)
        repeat(3) { list.performTouchInput { swipeDown(durationMillis = 210) } }
        assertEquals(0f, scrollPosition(), 0f)
        assertEquals(selected, chart.reading())
        assertEquals(1, ui.runOnIdle { pager.currentPage })
    }

    @Test fun narrowCardKeepsTheDayAcrossRefreshButResetsForAnotherAccount() {
        val feed = mutableStateOf(activity)
        page(1.6f) { Box(Modifier.width(260.dp)) { RhythmPage(feed.value, 0.dp) } }
        val chart = rhythmChart().performScrollTo()
        val g = geometry(chart, 1.6f)
        chart.performTouchInput { click(Offset(g.totalR - g.text, g.y(4))) }
        assertTrue(chart.reading().startsWith("Every FRI,"))
        val refreshed = Activity(TestData.snapshot(today, todayCount = 53), today)
        ui.runOnIdle { feed.value = refreshed }
        assertTrue(chart.reading().startsWith("Every FRI, " + refreshed.rhythm().weekday[4] + " commits"))
        ui.runOnIdle { feed.value = Activity(data.copy(login = "another"), today) }
        assertFalse(chart.reading().startsWith("Every"))
    }

    @Test fun turningAfterACommittedTapeScrubRestoresTheDayAndMovesTheList() {
        var settled = today
        var preview: java.time.LocalDate? = null
        page {
            LazyColumn {
                item {
                    TapeScrubber(activity, 90, today, today,
                        onScrub = { preview = it }, onSettle = { settled = it; preview = null })
                }
                item { Spacer(Modifier.height(650.dp)) }
            }
        }
        val tape = ui.onNodeWithContentDescription("Commit tape", substring = true)
        val start = scrollPosition()
        tape.performTouchInput { down(center); moveBy(Offset(-width / 5f, 0f)) }
        ui.runOnIdle { assertNotNull(preview) }
        tape.performTouchInput {
            repeat(4) { moveBy(Offset(0f, -width / 16f), 45) }
            up()
        }
        assertTrue(scrollPosition() > start)
        ui.runOnIdle { assertNull(preview); assertEquals(today, settled); assertEquals(1, pager.currentPage) }
    }

    @Test fun interruptedScrubRestoresSelectionAndADeadMarginCanPage() {
        page { RhythmPage(activity, 0.dp) }
        val chart = rhythmChart().performScrollTo()
        val before = chart.reading()
        chart.performTouchInput { down(center); moveBy(Offset(width / 4f, 0f)); cancel() }
        assertEquals(before, chart.reading())
        chart.performTouchInput {
            down(0, center); moveBy(0, Offset(width / 5f, 0f))
            down(1, center); up(1); up(0)
        }
        assertEquals(before, chart.reading())
        chart.performTouchInput { swipe(Offset(2f, centerY), Offset(width * 0.9f, centerY), 250) }
        assertEquals(0, ui.runOnIdle { pager.currentPage })
    }
}
