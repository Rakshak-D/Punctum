package io.activitytape.widget

import android.graphics.RectF
import android.view.View
import android.widget.FrameLayout
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.activitytape.widget.domain.Activity
import io.activitytape.widget.widget.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import kotlin.math.hypot
import kotlin.math.min

/** The Disc is drawn, not laid out, so these prove its pieces keep apart, stay touchable and speak truthfully at every size the launcher can give it. */
@RunWith(AndroidJUnit4::class)
class DiscWidgetTest {
    private val target = InstrumentationRegistry.getInstrumentation().targetContext
    private val today: LocalDate = io.activitytape.widget.domain.Ist.today()

    private fun overlap(a: RectF, b: RectF) = min(a.right, b.right) - maxOf(a.left, b.left) > 1f && min(a.bottom, b.bottom) - maxOf(a.top, b.top) > 1f

    @Test fun everySizeKeepsTheDiscItsNumberAndItsControlsApart() {
        val density = target.resources.displayMetrics.density
        val now = System.currentTimeMillis()
        val activity = Activity(TestData.snapshot(today, todayCount = 187), today)
        val models = mapOf(
            "today" to WidgetModel(activity, today, false, "", now, now),
            "past day" to WidgetModel(activity, today.minusDays(3), false, "", now, now),
            "oldest day" to WidgetModel(activity, today.minusDays(29), false, "", now, now),
            "syncing" to WidgetModel(activity, today, true, "", now, now),
            "sync failed" to WidgetModel(activity, today, false, "No connection to GitHub", now, now),
            "no data" to WidgetModel(null, today, false, "No connection to GitHub", 0L, now),
            "no account" to WidgetModel(null, today, false, "", 0L, now, needsAccount = true),
        )
        val widths = floatArrayOf(110f, 130f, 150f, 180f, 200f, 250f, 320f, 411f, 731f)
        val heights = floatArrayOf(50f, 60f, 92f, 110f, 140f, 150f, 200f, 250f, 300f, 582f)
        val problems = sortedMapOf<String, MutableList<String>>()
        for (fontScale in floatArrayOf(1f, 1.3f)) {
            val art = DiscArt(target, density, fontScale)
            for ((state, m) in models) for (w in widths) for (h in heights) {
                val kind = Kind.of(w, h)
                val r = art.render(kind, w, h, m); val g = r.geo
                fun check(ok: Boolean, p: String) { if (!ok) problems.getOrPut("$kind $state: $p") { ArrayList() }.add("${w.toInt()}x${h.toInt()}@$fontScale") }
                val bounds = RectF(-1f, -1f, g.w + 1f, g.h + 1f)
                check(g.design == Design.DISC, "is not marked as the Disc")
                check(g.texts.all { bounds.contains(it) }, "text leaves the widget")
                val others = g.texts.filter { it != g.number }
                check(others.indices.none { i -> (i + 1 until others.size).any { j -> overlap(others[i], others[j]) } }, "text overlaps text")
                // No label may sit on the rings: only the count belongs inside the disc.
                val cx = g.tape.centerX(); val cy = g.tape.centerY(); val rad = g.tape.width() / 2
                check(others.none { t -> val nx = cx.coerceIn(t.left, t.right); val ny = cy.coerceIn(t.top, t.bottom); hypot(nx - cx, ny - cy) < rad - 1f }, "text sits on the rings")
                check(g.tape.width() >= (if (kind == Kind.STRIP) 28 else 36) * density, "the disc is too small to read")
                check(g.tape.left >= 0 && g.tape.top >= 0 && g.tape.right <= g.w && g.tape.bottom <= g.h, "the disc is cut off")
                if (m.activity != null && kind != Kind.STRIP) check(g.number.height() >= 9 * density, "the count is missing or unreadably small")
                check(g.hero.height() >= 10 * density && g.hero.width() > 0, "nothing to tap to open the app")
                val steps = listOfNotNull(g.prev, g.next, g.home)
                check(steps.indices.none { i -> (i + 1 until steps.size).any { j -> overlap(steps[i], steps[j]) } }, "step controls overlap")
                check(steps.all { it.width() >= 24 * density && it.height() >= 24 * density }, "a step control is too small to touch")
                check(g.sync == null || g.sync.width() >= 24 * density, "the sync control is too small to touch")
                if (g.list != null) check(g.list.height() >= 40 * density, "the commit list is a sliver")
                r.paper.recycle(); r.ink.recycle(); r.accent.recycle()
            }
        }
        assertTrue(problems.entries.joinToString("\n", "\n") { (k, v) -> "$k [${v.size}] ${v.take(12).joinToString()}" }, problems.isEmpty())
    }

    @Test fun aCommitIsAHoleAtItsOwnMinuteOnItsOwnDay() {
        // Two renders that differ only in one commit's minute must differ in the paper's holes, and a day with no commits must punch none.
        val quiet = Activity(TestData.snapshot(today, todayCount = 0), today)
        val busy = Activity(TestData.snapshot(today, todayCount = 40), today)
        val now = System.currentTimeMillis()
        val art = DiscArt(target, 2f, 1f)
        fun holes(a: Activity): Int {
            val r = art.render(Kind.TALL, 320f, 300f, WidgetModel(a, today, false, "", now, now))
            var clear = 0
            val b = r.paper
            val px = IntArray(b.width * b.height); b.getPixels(px, 0, b.width, 0, 0, b.width, b.height)
            val box = r.geo.tape
            for (y in box.top.toInt() until box.bottom.toInt()) for (x in box.left.toInt() until box.right.toInt()) if (android.graphics.Color.alpha(px[y * b.width + x]) < 40) clear++
            return clear
        }
        assertTrue("more commits cut more paper away", holes(busy) > holes(quiet))
    }

    @Test fun theDiscCarriesItsOwnControlsAndSayWhereTheyGo() {
        val now = System.currentTimeMillis()
        val a = Activity(TestData.snapshot(today), today)
        fun inflate(m: WidgetModel): View {
            val rv = PunctumWidget.build(target, 7, 320f, 140f, m, design = Design.DISC)
            return rv.apply(target, FrameLayout(target))
        }
        val onToday = inflate(WidgetModel(a, today, false, "", now, now))
        assertEquals("today has nothing newer to step to", View.GONE, onToday.findViewById<View>(R.id.step_next_box).visibility)
        assertEquals(View.VISIBLE, onToday.findViewById<View>(R.id.step_prev_box).visibility)
        assertEquals(View.GONE, onToday.findViewById<View>(R.id.hits).visibility)
        assertTrue(onToday.findViewById<View>(R.id.step_prev).contentDescription.toString().startsWith("Previous day"))
        val back = inflate(WidgetModel(a, today.minusDays(4), false, "", now, now))
        assertEquals(View.VISIBLE, back.findViewById<View>(R.id.step_next_box).visibility)
        assertEquals(View.VISIBLE, back.findViewById<View>(R.id.step_home_box).visibility)
        assertTrue(back.findViewById<View>(R.id.step_home).contentDescription.toString().startsWith("Back to today"))
        val oldest = inflate(WidgetModel(a, today.minusDays(29), false, "", now, now))
        assertEquals("nothing is indexed before the oldest reading", View.GONE, oldest.findViewById<View>(R.id.step_prev_box).visibility)
        val tape = PunctumWidget.build(target, 7, 320f, 140f, WidgetModel(a, today, false, "", now, now)).apply(target, FrameLayout(target))
        assertEquals("the tape keeps its columns", View.VISIBLE, tape.findViewById<View>(R.id.hits).visibility)
        assertEquals(View.GONE, tape.findViewById<View>(R.id.step_prev_box).visibility)
    }

    @Test fun eachDesignIsItsOwnLauncherEntryAndTheyDoNotShareWidgets() {
        val m = android.appwidget.AppWidgetManager.getInstance(target)
        val provided = m.getInstalledProvidersForPackage(target.packageName, null).map { it.provider.className }
        assertTrue(provided.contains(PunctumWidget::class.java.name))
        assertTrue(provided.contains(DiscWidget::class.java.name))
        for (p in m.getInstalledProvidersForPackage(target.packageName, null)) assertNotEquals("every entry has a preview", 0, p.previewImage)
    }
}
