package io.activitytape.widget

import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.RectF
import android.graphics.drawable.BitmapDrawable
import android.hardware.display.DisplayManager
import android.os.Bundle
import android.os.Parcel
import android.os.ParcelFileDescriptor
import android.util.SizeF
import android.view.Display
import android.widget.FrameLayout
import android.widget.ImageView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.WorkManager
import io.activitytape.widget.domain.*
import io.activitytape.widget.widget.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.min
import kotlin.math.roundToInt

/** Sizing, memory and lifecycle defects found by auditing the widget, each held in place by a test. */
@RunWith(AndroidJUnit4::class)
class WidgetAuditTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val target: Context = inst.targetContext
    private val app get() = target.applicationContext as PunctumApp
    private val today get() = Ist.today()
    private val sandbox by lazy { Sandbox(app) }

    @Before fun seed() = sandbox.enter(today)
    @After fun restore() = sandbox.exit()

    private fun shell(command: String): String =
        ParcelFileDescriptor.AutoCloseInputStream(inst.uiAutomation.executeShellCommand(command)).use { it.readBytes().decodeToString() }

    /** A widget really bound to the system, so system limits apply to it and the app sees it as installed. */
    private fun withBoundWidget(block: (AppWidgetManager, Int) -> Unit) {
        shell("appwidget grantbind --package ${target.packageName} --user 0")
        val host = AppWidgetHost(target, 0x5043)
        val id = host.allocateAppWidgetId()
        try {
            val manager = AppWidgetManager.getInstance(target)
            assertTrue("bind a widget", manager.bindAppWidgetIdIfAllowed(id, ComponentName(target, PunctumWidget::class.java)))
            block(manager, id)
            inst.waitForIdleSync()
        } finally {
            host.deleteAppWidgetId(id)
            shell("appwidget revokebind --package ${target.packageName} --user 0")
        }
    }

    @Test fun coldProcessDoesNotInheritBusyIndicator() {
        val prefs = target.getSharedPreferences("upgrade-test", Context.MODE_PRIVATE)
        val legacy = System.currentTimeMillis() + 180_000L
        prefs.edit().putLong("syncing_until", legacy).apply()
        val running = io.activitytape.widget.data.Settings(prefs)
        running.syncingUntil = legacy
        assertEquals(legacy, running.syncingUntil)
        assertEquals(0L, io.activitytape.widget.data.Settings(prefs).syncingUntil)
    }

    @Test fun offlineInvalidationWinsOverLateNetworkSuccess() {
        val entered = java.util.concurrent.CountDownLatch(1)
        val release = java.util.concurrent.CountDownLatch(1)
        val prior = app.repository.current()
        app.httpFactory = { _ -> io.activitytape.widget.data.Http {
            entered.countDown()
            release.await(10, java.util.concurrent.TimeUnit.SECONDS)
            io.activitytape.widget.data.HttpResult(200, """{"items":[],"total_count":0,"incomplete_results":false}""", emptyMap())
        } }
        val worker = kotlin.concurrent.thread { app.repository.syncBlocking() }
        try {
            assertTrue(entered.await(10, java.util.concurrent.TimeUnit.SECONDS))
            app.repository.markOffline()
        } finally {
            release.countDown()
            worker.join(10_000)
        }
        assertFalse(worker.isAlive)
        assertEquals(prior, app.repository.current())
        assertTrue(app.repository.state.value is SyncState.Failed)
    }

    @Test fun changingAccountDuringARequestRejectsTheOldResponseAndQueuedRevision() {
        val entered = java.util.concurrent.CountDownLatch(1)
        val release = java.util.concurrent.CountDownLatch(1)
        val revision = app.settings.revision
        app.httpFactory = { _ -> io.activitytape.widget.data.Http {
            entered.countDown()
            release.await(10, java.util.concurrent.TimeUnit.SECONDS)
            io.activitytape.widget.data.HttpResult(200, """{"items":[],"total_count":0,"incomplete_results":false}""", emptyMap())
        } }
        val worker = kotlin.concurrent.thread { app.repository.syncBlocking(revision) }
        try {
            assertTrue(entered.await(10, java.util.concurrent.TimeUnit.SECONDS))
            app.repository.changeLogin("second-fixture")
        } finally {
            release.countDown()
            worker.join(10_000)
        }
        assertFalse(worker.isAlive)
        assertFalse(app.repository.syncBlocking(revision))
        assertEquals("second-fixture", app.settings.login)
        assertNull(app.store.read("fixture"))
        assertNull(app.repository.snapshot.value)
        io.activitytape.widget.work.SyncScheduler.cancelPending(target)
    }

    private fun options(minW: Int, minH: Int, maxW: Int, maxH: Int, vararg sizes: SizeF) = Bundle().apply {
        putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, minW); putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, minH)
        putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, maxW); putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, maxH)
        if (sizes.isNotEmpty()) putParcelableArrayList(AppWidgetManager.OPTION_APPWIDGET_SIZES, ArrayList(sizes.toList()))
    }

    /** A widget resized tall needed more bitmap memory than Android allows one widget, so updateAppWidget threw. */
    @Test fun screenSizedWidgetStaysWithinTheSystemBitmapLimit() = withBoundWidget { manager, id ->
        // The system derives the limit from the physical panel, whatever `wm size` says.
        val mode = target.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY).mode
        val d = target.resources.displayMetrics.density
        val w = mode.physicalWidth / d; val h = mode.physicalHeight / d
        // Three sizes, as a foldable launcher can list.
        manager.updateAppWidgetOptions(id, options(w.toInt(), w.toInt(), h.toInt(), h.toInt(), SizeF(w, h), SizeF(h, w), SizeF(w * 0.9f, h * 0.9f)))
        inst.runOnMainSync { PunctumWidget.render(target, id) }
    }

    /** Every row of a busy day was pushed to the launcher once per size, which outgrows what one binder call can carry. */
    @Test fun aVeryBusyDayStillFitsInOneUpdate() {
        val start = Ist.startOf(today)
        val commits = (999 downTo 0).map { Commit("sha$it", "fixture/atlas", "m".repeat(200), "https://github.com/fixture/atlas/commit/" + "a".repeat(40), start + it * 1000L) }
        app.store.write(TestData.snapshot(today).copy(commits = commits)); app.repository.reload()
        val opts = options(368, 330, 731, 582, SizeF(368f, 582f), SizeF(731f, 330f), SizeF(350f, 500f))
        var bytes = 0
        inst.runOnMainSync {
            val p = Parcel.obtain()
            try { PunctumWidget.viewsFor(target, 1, opts, PunctumWidget.model(target, 1)).writeToParcel(p, 0); bytes = p.dataSize() } finally { p.recycle() }
        }
        assertTrue("the update is $bytes bytes; a binder transaction holds about 1 MB for the whole process", bytes < 400_000)
    }

    /** "Today" stayed on yesterday until the next sync, and forever with manual sync or no network. */
    @Test fun aRedrawIsScheduledForTheNextDay() = withBoundWidget { _, id ->
        inst.runOnMainSync { PunctumWidget.render(target, id) }
        assertTrue("an alarm will redraw the widget after midnight", shell("dumpsys alarm").contains(PunctumWidget.ACTION_NEW_DAY))
    }

    /** Without a network the queued sync cannot start, yet the widget span "SYNCING" until one appeared. */
    @Test fun refreshingWithoutANetworkSaysSoInsteadOfSpinning() {
        app.networkCheck = { false }
        try {
            inst.runOnMainSync { PunctumWidget().onReceive(target, Intent(target, PunctumWidget::class.java).setAction(PunctumWidget.ACTION_SYNC)) }
            assertEquals("nothing is running, so nothing may claim to be syncing", 0L, app.settings.syncingUntil)
            assertTrue("the widget offers a retry", app.settings.lastError.isNotEmpty())
        } finally { WorkManager.getInstance(target).cancelUniqueWork("now") }
    }

    /** Before Android 12 the smaller of the two sizes was drawn for both orientations. */
    @Test fun beforeAndroid12TheRenderFollowsTheScreenOrientation() {
        val opts = options(320, 110, 480, 220)   // portrait 320×220, landscape 480×110
        inst.runOnMainSync {
            val views = PunctumWidget.viewsFor(target, 1, opts, PunctumWidget.model(target, 1), sdk = 30)
            for ((orientation, size) in listOf(Configuration.ORIENTATION_PORTRAIT to SizeF(320f, 220f), Configuration.ORIENTATION_LANDSCAPE to SizeF(480f, 110f))) {
                val cfg = Configuration(target.resources.configuration).apply { this.orientation = orientation }
                val ctx = target.createConfigurationContext(cfg)
                val bitmap = (views.apply(ctx, FrameLayout(ctx)).findViewById<ImageView>(R.id.layer_ink).drawable as BitmapDrawable).bitmap
                val d = ctx.resources.displayMetrics.density
                assertEquals("orientation $orientation", (size.width * d).roundToInt() to (size.height * d).roundToInt(), bitmap.width to bitmap.height)
            }
        }
    }

    /**
     * Sweeps the sizes a launcher can hand out, at normal and large font, in every state: the count is legible, no text
     * overlaps other text or the tape or leaves the widget, and nothing is squeezed to nothing.
     */
    @Test fun everySizeShowsTheCountAndKeepsEverythingApart() {
        val density = target.resources.displayMetrics.density
        val now = System.currentTimeMillis()
        val activity = Activity(TestData.snapshot(today, todayCount = 187), today)
        val models = mapOf(
            "today" to WidgetModel(activity, today, false, "", now, now),
            "past day" to WidgetModel(activity, today.minusDays(3), false, "", now, now),
            "syncing" to WidgetModel(activity, today, true, "", now, now),
            "sync failed" to WidgetModel(activity, today, false, "No connection to GitHub", now, now),
            "no data" to WidgetModel(null, today, false, "No connection to GitHub", 0L, now),
        )
        val widths = floatArrayOf(110f, 130f, 150f, 180f, 199f, 200f, 220f, 250f, 320f, 368f, 411f, 600f, 731f)
        val heights = floatArrayOf(50f, 60f, 91f, 92f, 100f, 110f, 124f, 140f, 149f, 150f, 180f, 199f, 200f, 210f, 223f, 224f, 250f, 300f, 420f, 582f)
        val problems = sortedMapOf<String, MutableList<String>>()
        fun overlap(a: RectF, b: RectF) = min(a.right, b.right) - maxOf(a.left, b.left) > 1f && min(a.bottom, b.bottom) - maxOf(a.top, b.top) > 1f
        for (fontScale in floatArrayOf(1f, 1.3f)) {
            val art = TapeArt(target, density, fontScale)
            for ((state, m) in models) for (w in widths) for (h in heights) {
                val kind = Kind.of(w, h)
                val render = art.render(kind, w, h, m)
                val g = render.geo
                fun check(ok: Boolean, problem: String) { if (!ok) problems.getOrPut("$kind $state: $problem") { ArrayList() }.add("${w.toInt()}x${h.toInt()}@$fontScale") }
                val bounds = RectF(-1f, -1f, g.w + 1f, g.h + 1f)
                check(g.texts.all { bounds.contains(it) }, "text leaves the widget")
                check(g.texts.indices.none { i -> (i + 1 until g.texts.size).any { j -> overlap(g.texts[i], g.texts[j]) } }, "text overlaps text")
                check(g.texts.none { overlap(it, g.tape) }, "text overlaps the tape")
                if (m.activity != null) check(g.number.height() >= 10 * density, "the count is missing or unreadably small")
                check(g.tape.top >= 0 && g.tape.height() >= 20 * density && g.tape.bottom + (if (kind == Kind.STRIP) 0f else 12 * density) <= g.h + 1f, "the tape or its axis is cut off")
                check(g.hero.height() >= 10 * density && g.hero.width() > 0, "nothing to tap to open the app")
                g.list?.let { check(it.height() >= 40 * density, "the commit list is a sliver") }
                render.paper.recycle(); render.ink.recycle(); render.accent.recycle()
            }
        }
        assertTrue(problems.entries.joinToString("\n", "\n") { (k, v) -> "$k [${v.size}] ${v.take(12).joinToString()}" }, problems.isEmpty())
    }

    @Test fun narrowingTheWidgetKeepsTheSelectedDayOnPaper() {
        val d = today.minusDays(26)
        val a = Activity(TestData.snapshot(today), today)
        val model = WidgetModel(a, d, false, "", a.snapshot.fetchedMs, System.currentTimeMillis())
        for (width in listOf(110f, 160f, 220f, 368f)) {
            val art = TapeArt(target, 2f, 1f).render(Kind.of(width, 120f), width, 120f, model)
            assertTrue("$width dp lost the reader", d in art.geo.days)
            assertTrue(art.geo.days.last() <= today)
        }
    }

    @Test fun multipleWidgetsShareAnIndexButKeepSeparateReadings() {
        // Midday IST, not the wall clock: the test steps 20 minutes forward and must not cross an IST midnight when CI runs late in the evening.
        val now = io.activitytape.widget.domain.Ist.startOf(today) + 12 * 3_600_000L
        val past = today.minusDays(18)
        app.settings.setWidgetDay(515, past, now)
        try {
            val quiet = PunctumWidget.model(target, 515, now)
            val current = PunctumWidget.model(target, 516, now)
            assertSame(quiet.activity, current.activity)
            assertEquals(0, quiet.count)
            assertEquals(14, current.count)
            assertEquals(14, PunctumWidget.model(target, 515, now + 20 * 60_000).count)
            app.settings.hiddenRepos = setOf("fixture/atlas")
            val filtered = PunctumWidget.model(target, 516, now)
            assertNotSame(current.activity, filtered.activity)
            assertEquals(app.repository.current()!!.commits.count { it.day == today && it.repo != "fixture/atlas" }, filtered.count)
        } finally { app.settings.forget(515) }
    }
}
