package io.activitytape.widget

import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import io.activitytape.widget.domain.Ist
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Drives the real, installed app with UiAutomator over a seeded snapshot (no network involved):
 * navigation, scrubbing, settings and a frame-time measurement while dragging the tape.
 */
@RunWith(AndroidJUnit4::class)
class AppFlowTest {
    private val ctx: Context = ApplicationProvider.getApplicationContext()
    private val device: UiDevice = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
    private val pkg = "io.activitytape.widget"
    /** Upper bound for UI waits. They return the moment the condition holds; a software-rendered CI emulator needs seconds per frame. */
    private val PATIENCE = 20_000L
    private val today = Ist.today()
    private val sandbox by lazy { Sandbox(ctx.app()) }

    /** On any failure keep what was on screen, so a CI-only failure can be read instead of guessed at. */
    @get:org.junit.Rule val onFailure = object : org.junit.rules.TestWatcher() {
        override fun failed(e: Throwable?, d: org.junit.runner.Description?) {
            val name = d?.methodName ?: "unknown"
            try { shot("FAILED_$name") } catch (_: Throwable) {}
            try { device.dumpWindowHierarchy(File(File(ctx.getExternalFilesDir(null), "shots").apply { mkdirs() }, "FAILED_$name.xml")) } catch (_: Throwable) {}
        }
    }

    @Before fun seed() {
        device.wakeUp(); device.executeShellCommand("svc power stayon true")
        sandbox.enter(today); ctx.app().settings.palette = "ember"
        device.pressHome()
        // Not startActivitySync: it fails the test when the main thread has not gone idle within 45 s, and on a loaded
        // software-rendered emulator the system itself (Play services updating, say) can stall a launch that the app is not
        // part of. What matters is that the tape appears, so wait for that, and launch once more if the first launch was dropped.
        val launch = Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        fun tapeShown(ms: Long) = device.wait(Until.hasObject(By.pkg(pkg).descStartsWith("Commit tape")), ms)
        ctx.startActivity(launch)
        if (!tapeShown(45_000)) { device.pressHome(); ctx.startActivity(launch) }
        assertTrue("app did not come up", tapeShown(60_000))
    }

    @After fun restore() { sandbox.exit(); device.executeShellCommand("svc power stayon false") }

    /** Finds [sel] and waits until its bounds stop changing, so a click is never aimed at a page that is still sliding in. */
    private fun stable(sel: androidx.test.uiautomator.BySelector): androidx.test.uiautomator.UiObject2? {
        val until = System.currentTimeMillis() + PATIENCE
        var last: android.graphics.Rect? = null; var same = 0
        while (System.currentTimeMillis() < until) {
            val o = device.findObject(sel)
            val b = try { o?.visibleBounds } catch (e: Exception) { null }
            if (b != null && b == last) { if (++same >= 3) return o } else { same = 0; last = b }
            Thread.sleep(250)
        }
        return null
    }

    private fun shot(name: String) {
        val dir = File(ctx.getExternalFilesDir(null), "shots").apply { mkdirs() }
        device.takeScreenshot(File(dir, "$name.png"))
    }

    // A short display with three-button navigation can put the commit heading below the
    // fold, particularly when the reader is open. Read it with the same scroll a user makes.
    private fun revealHeading(selector: androidx.test.uiautomator.BySelector) {
        if (ctx.resources.configuration.screenHeightDp >= 800 || device.hasObject(selector)) return
        val x = device.displayWidth / 2
        val h = device.displayHeight
        device.swipe(x, h * 3 / 4, x, h / 2, 36)
        device.waitForIdle()
    }

    @Test fun showsSeededNumbersAndNothingInvented() {
        assertTrue("hero does not announce 14 commits", device.hasObject(By.pkg(pkg).descContains(": 14 commits")))
        revealHeading(By.pkg(pkg).textContains("LANTERN"))
        assertTrue("the day's repositories are not named", device.hasObject(By.pkg(pkg).textContains("LANTERN")))
        shot("app_tape_light")
    }

    @Test fun dayReaderFiltersAndReleasesTheCommitList() {
        stable(By.pkg(pkg).descContains("Show the eight intervals"))!!.click()
        val interval = By.pkg(pkg).descStartsWith("21–24 IST,")
        stable(interval)!!.click()
        val count = TestData.snapshot(today).commits.count { it.day == today && it.hour >= 21 }
        assertTrue(count in 1..13)
        revealHeading(By.pkg(pkg).textContains("· $count COMMIT"))
        assertNotNull(stable(By.pkg(pkg).textContains("· $count COMMIT")))
        shot("app_reader")
        stable(interval)!!.click()
        assertNotNull(stable(By.pkg(pkg).textContains("LANTERN")))
    }

    @Test fun scrubbingMovesTheSelectedDayAndTheCommitList() {
        val tape = device.findObject(By.pkg(pkg).descStartsWith("Commit tape"))
        val before = tape.contentDescription
        val b = tape.visibleBounds
        device.swipe(b.right - 60, b.centerY(), b.centerX(), b.centerY(), 24)
        // poll until the selection has changed (a slow renderer can take seconds to show it)
        var after = before; val until = System.currentTimeMillis() + PATIENCE
        while (System.currentTimeMillis() < until && after == before) { Thread.sleep(150); after = device.findObject(By.pkg(pkg).descStartsWith("Commit tape"))?.contentDescription ?: before }
        assertNotEquals("selected day did not change", before, after)
        assertFalse("still showing today's label", device.hasObject(By.pkg(pkg).text("COMMITS TODAY")))
        shot("app_tape_scrubbed")
    }

    @Test fun olderTapeAndReturnKeepTheLabelAndColumnTogether() {
        stable(By.pkg(pkg).desc("Previous 30 days"))!!.click()
        val past = today.minusDays(30).format(java.time.format.DateTimeFormatter.ofPattern("EEEE d MMMM", java.util.Locale.ENGLISH))
        assertNotNull(stable(By.pkg(pkg).descContains("Selected $past:")))
        stable(By.pkg(pkg).desc("Return to today"))!!.click()
        assertNotNull(stable(By.pkg(pkg).descContains(": 14 commits")))
    }

    @Test fun everyTabOpensWithItsOwnContent() {
        for ((tab, marker) in listOf("RHYTHM" to "PRIOR 7D", "REPOS" to "repositories", "TRAIL" to "SOLVED", "TAPE" to "LANTERN")) {
            device.findObject(By.pkg(pkg).descStartsWith("$tab tab")).click()
            if (tab == "TAPE" && ctx.resources.configuration.screenHeightDp < 800) {
                assertNotNull(stable(By.pkg(pkg).desc("TAPE tab, selected")))
                revealHeading(By.pkg(pkg).textContains(marker))
            }
            val content = if (tab == "RHYTHM") By.pkg(pkg).descContains(marker) else By.pkg(pkg).textContains(marker)
            assertTrue("$tab content missing", device.wait(Until.hasObject(content), PATIENCE))
            // Pager neighbours can publish semantics before the first visible frame of a change.
            assertNotNull("$tab never became selected", stable(By.pkg(pkg).desc("$tab tab, selected")))
            assertNotNull("$tab content did not settle", stable(content))
            shot("app_tab_${tab.lowercase()}")
        }
    }

    @Test fun rapidTabChangesAndAChartSwipeKeepTheIntendedPage() {
        fun tab(name: String) = By.pkg(pkg).descStartsWith("$name tab")
        val positions = listOf("TRAIL", "TAPE", "REPOS", "RHYTHM").map { device.findObject(tab(it)).visibleBounds }
        for (r in positions) device.click(r.centerX(), r.centerY())
        assertNotNull(stable(By.pkg(pkg).desc("RHYTHM tab, selected")))
        val chart = By.pkg(pkg).descStartsWith("Punch card of commits")
        val b = stable(chart)!!.visibleBounds
        device.swipe(b.left + b.width() / 4, b.centerY(), b.right - b.width() / 4, b.centerY(), 30)
        assertNotNull(stable(By.pkg(pkg).desc("RHYTHM tab, selected")))
        device.swipe(b.centerX(), b.centerY(), b.centerX(), b.centerY() - b.height() / 2, 35)
        val after = stable(chart)!!.visibleBounds
        assertTrue("vertical swipe did not move $b to $after", after.bottom < b.bottom - 10)
        shot("rhythm_after_scroll")
    }

    @Test fun settingsPersistTheme() {
        device.findObject(By.pkg(pkg).desc("Settings")).click()
        assertTrue(device.wait(Until.hasObject(By.pkg(pkg).text("Settings")), PATIENCE))
        assertNotNull(stable(By.pkg(pkg).descStartsWith("Disc widget preview")))
        shot("app_settings")
        stable(By.pkg(pkg).descStartsWith("About Punctum"))!!.click()
        assertNotNull(stable(By.pkg(pkg).desc("Close about")))
        shot("app_about")
        device.pressBack()
        assertNotNull(stable(By.pkg(pkg).desc("Close settings")))
        // The appearance cards sit below the widget preview, so reach them the way a person does: by scrolling the sheet.
        val sheet = device.findObject(By.pkg(pkg).scrollable(true))
        val dark = sheet?.scrollUntil(androidx.test.uiautomator.Direction.DOWN, Until.findObject(By.pkg(pkg).text("DARK"))) ?: device.findObject(By.pkg(pkg).text("DARK"))
        dark.click()
        val until = System.currentTimeMillis() + PATIENCE
        while (System.currentTimeMillis() < until && ctx.app().settings.theme != "dark") Thread.sleep(150)
        assertEquals("dark", ctx.app().settings.theme)
        assertNotNull("theme has not repainted", stable(By.pkg(pkg).desc("DARK, selected")))
        shot("app_settings_dark")
        device.pressBack()
        assertTrue(device.wait(Until.hasObject(By.pkg(pkg).descStartsWith("Commit tape")), PATIENCE))
        shot("app_tape_dark")
    }

    @Test fun repositoryCanBeHiddenFromStats() {
        device.findObject(By.pkg(pkg).descStartsWith("REPOS tab")).click()
        assertNotNull("atlas row missing", stable(By.pkg(pkg).descContains("atlas, ")))
        // A tap that lands while the pager is still settling is consumed like any tap on a moving scrollable, so go by the row's own
        // state: tap only while it still says "Expand", and wait for the button once it says "Collapse".
        var hide: androidx.test.uiautomator.UiObject2? = null
        var desc: String? = null
        repeat(4) {
            if (hide != null) return@repeat
            val row = device.findObject(By.pkg(pkg).descContains("atlas, "))
            desc = row?.contentDescription
            if (desc?.endsWith("Show latest commits") == true) row!!.click()
            hide = device.wait(Until.findObject(By.pkg(pkg).text("HIDE")), 6_000)
        }
        assertNotNull("expanded repository did not offer HIDE (row said: $desc)", hide)
        shot("app_expanded")
        hide!!.click()
        // the ViewModel writes the setting asynchronously, so poll instead of reading it the instant the button is tapped
        val saveBy = System.currentTimeMillis() + PATIENCE
        while (System.currentTimeMillis() < saveBy && !ctx.app().settings.hiddenRepos.contains("fixture/atlas")) Thread.sleep(100)
        assertTrue("hiding did not persist fixture/atlas", ctx.app().settings.hiddenRepos.contains("fixture/atlas"))
        val gone = device.wait(Until.gone(By.pkg(pkg).descContains("atlas, ")), PATIENCE)
        shot("app_repo_hidden")
        assertTrue("atlas still listed after hiding", gone)
        stable(By.pkg(pkg).desc("Restore fixture/atlas"))!!.click()
        assertNotNull(stable(By.pkg(pkg).descContains("atlas, ")))
        assertFalse(ctx.app().settings.hiddenRepos.contains("fixture/atlas"))
    }

    /**
     * [ms] is each frame's whole duration. [ui] is only what the app's own main thread spent on it (input, animation, measure,
     * layout, draw), which is what the app controls: the rest depends on the GPU, and the emulator's is not a phone's.
     */
    private class Frames(val ms: List<Double>, val ui: List<Double> = emptyList()) {
        private fun pct(v: List<Double>, p: Double) = if (v.isEmpty()) -1.0 else v.sorted()[((v.size - 1) * p).toInt()]
        val total get() = ms.size
        val p50 get() = pct(ms, 0.5)
        val p90 get() = pct(ms, 0.9)
        val p95 get() = pct(ms, 0.95)
        val janky get() = if (ms.isEmpty()) 0 else 100 * ms.count { it > 16.7 } / ms.size
        override fun toString() = "frames=$total janky=$janky% p50=${"%.1f".format(p50)}ms p90=${"%.1f".format(p90)}ms p95=${"%.1f".format(p95)}ms max=${"%.1f".format(ms.maxOrNull() ?: -1.0)}ms" +
            " ui(p50=${"%.1f".format(pct(ui, 0.5))} p95=${"%.1f".format(pct(ui, 0.95))} max=${"%.1f".format(ui.maxOrNull() ?: -1.0)})"
    }

    /** Collects per-frame durations from the window's own FrameMetrics while [block] drives the UI. */
    private fun measure(block: () -> Unit): Frames {
        val ms = java.util.Collections.synchronizedList(ArrayList<Double>())
        val ui = java.util.Collections.synchronizedList(ArrayList<Double>())
        val listener = android.view.Window.OnFrameMetricsAvailableListener { _, fm, _ ->
            ms += fm.getMetric(android.view.FrameMetrics.TOTAL_DURATION) / 1_000_000.0
            ui += (fm.getMetric(android.view.FrameMetrics.INPUT_HANDLING_DURATION) + fm.getMetric(android.view.FrameMetrics.ANIMATION_DURATION) +
                fm.getMetric(android.view.FrameMetrics.LAYOUT_MEASURE_DURATION) + fm.getMetric(android.view.FrameMetrics.DRAW_DURATION)) / 1_000_000.0
        }
        // The activity can be recreated after launch (configuration/theme changes), so ask for the one that is resumed *now*.
        var win: android.view.Window? = null
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            win = androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry.getInstance()
                .getActivitiesInStage(androidx.test.runner.lifecycle.Stage.RESUMED).firstOrNull()?.window
        }
        val w0 = checkNotNull(win) { "no resumed activity to measure" }
        val handler = android.os.Handler(android.os.Looper.getMainLooper())
        InstrumentationRegistry.getInstrumentation().runOnMainSync { w0.addOnFrameMetricsAvailableListener(listener, handler) }
        try {
            block()
            // Frames are delivered after they finish; on a slow renderer that can be seconds later. Wait until none arrive for a while.
            var last = -1; var quietSince = System.currentTimeMillis(); val giveUp = System.currentTimeMillis() + 20_000
            while (System.currentTimeMillis() < giveUp) {
                Thread.sleep(150)
                val n = ms.size
                if (n != last) { last = n; quietSince = System.currentTimeMillis() } else if (System.currentTimeMillis() - quietSince > 1_500) break
            }
        } finally { InstrumentationRegistry.getInstrumentation().runOnMainSync { w0.removeOnFrameMetricsAvailableListener(listener) } }
        return Frames(ArrayList(ms), ArrayList(ui))
    }

    /**
     * Dragging across the tape must cost about the same as scrolling the same screen. Absolute numbers depend on the device
     * (the emulator renders on a host GPU or in software), so the assertion is relative: scrub p50 <= 2x scroll p50 + 8 ms.
     * Before the hero was made draw-only this ratio was about 2.8x.
     */
    @Test fun scrubbingCostsAboutAsMuchAsScrolling() {
        val b = device.findObject(By.pkg(pkg).descStartsWith("Commit tape")).visibleBounds
        // Stay clear of the screen's edges: a drag that starts in the system's back-gesture zone leaves the app instead of scrubbing.
        b.inset((device.displayWidth * 0.08f).toInt(), 0)
        val w = device.displayWidth; val h = device.displayHeight
        // warm up so first-use costs (glyph caches, JIT) are not counted
        device.swipe(b.right - 40, b.centerY(), b.left + 40, b.centerY(), 30); device.swipe(b.left + 40, b.centerY(), b.right - 40, b.centerY(), 30)
        fun scrubRun() = measure { repeat(6) { i -> val (x0, x1) = if (i % 2 == 0) b.right - 40 to b.left + 40 else b.left + 40 to b.right - 40; device.swipe(x0, b.centerY(), x1, b.centerY(), 90) } }
        var scrub = scrubRun()
        if (scrub.total == 0) { Thread.sleep(1500); scrub = scrubRun() } // a cold window can miss its first frames; a second honest attempt, never a pass on zero frames
        val scroll = measure { repeat(3) { device.swipe(w / 2, (h * 0.75).toInt(), w / 2, (h * 0.3).toInt(), 40); device.swipe(w / 2, (h * 0.3).toInt(), w / 2, (h * 0.75).toInt(), 40) } }
        val line = "scrub: $scrub | scroll: $scroll"
        File(ctx.getExternalFilesDir(null), "shots").apply { mkdirs() }.resolve("scrub_perf.txt").writeText(line)
        println("SCRUB_PERF $line")
        assertTrue("no frames captured during the drag ($line; screenOn=${device.isScreenOn})", scrub.total >= 15)
        assertTrue("no scroll frames ($line)", scroll.total > 0)
        assertTrue("scrubbing is much more expensive than scrolling: $line", scrub.p50 <= scroll.p50 * 2 + 8)
    }
}
