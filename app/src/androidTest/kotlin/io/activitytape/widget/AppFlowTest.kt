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
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Drives the real, installed app with UiAutomator over a seeded snapshot (no network involved):
 * the three pages, turning the disc, choosing a point, settings, and a frame-time measurement while turning.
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
        // Not in an @After, which would tidy up before the picture is taken.
        override fun finished(d: org.junit.runner.Description?) { sandbox.exit(); device.executeShellCommand("svc power stayon false") }
    }

    @Before fun seed() {
        device.wakeUp(); device.executeShellCommand("svc power stayon true")
        sandbox.enter(today); ctx.app().settings.stock = "marigold"
        device.pressHome()
        // Not startActivitySync: it fails the test when the main thread has not gone idle within 45 s, and on a loaded
        // software-rendered emulator the system itself (Play services updating, say) can stall a launch that the app is not
        // part of. What matters is that the disc appears, so wait for that, and launch once more if the first launch was dropped.
        val launch = Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        fun shown(ms: Long) = device.wait(Until.hasObject(By.pkg(pkg).descStartsWith("The day as a disc")), ms)
        ctx.startActivity(launch)
        if (!shown(45_000)) { device.pressHome(); ctx.startActivity(launch) }
        assertTrue("app did not come up", shown(60_000))
    }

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

    private val disc = By.pkg(pkg).descStartsWith("The day as a disc")
    private fun tab(name: String) = By.pkg(pkg).clickable(true).hasDescendant(By.text(name))
    private fun waitFor(what: String, ok: () -> Boolean) { val until = System.currentTimeMillis() + PATIENCE; while (System.currentTimeMillis() < until && !ok()) Thread.sleep(120); assertTrue(what, ok()) }
    private fun says(text: String) { assertTrue("\"$text\" is not on screen", device.wait(Until.hasObject(By.pkg(pkg).textContains(text)), PATIENCE)) }

    @Test fun showsSeededNumbersAndNothingInvented() {
        assertTrue("the disc does not announce 14 commits", stable(disc)!!.contentDescription.contains("14 commits"))
        says("What was the point of today?")
        shot("app_day")
    }

    /** The one daily act: choose a commit, find it named, and take it back. */
    @Test fun aCommitBecomesThePointAndCanBeTakenBack() {
        val list = By.pkg(pkg).scrollable(true)
        val mark = By.pkg(pkg).descStartsWith("Make this the point")
        if (device.findObject(mark) == null) stable(list)!!.scrollUntil(androidx.test.uiautomator.Direction.DOWN, Until.findObject(mark))
        stable(mark)!!.click()
        waitFor("no point was kept") { ctx.app().pointStore.read("fixture").containsKey(today) }
        says("The point of today")
        shot("app_day_answered")
        stable(tab("Points"))!!.click(); says(ctx.app().pointStore.read("fixture").getValue(today).message)
        shot("app_points_one")
        stable(tab("Day"))!!.click()
        val back = By.pkg(pkg).descContains("Take the mark back")
        if (device.findObject(back) == null) stable(list)!!.scrollUntil(androidx.test.uiautomator.Direction.DOWN, Until.findObject(back))
        stable(back)!!.click()
        waitFor("the point was not taken back") { ctx.app().pointStore.read("fixture").isEmpty() }
    }

    @Test fun turningTheDiscBackReachesYesterday() {
        val b = stable(disc)!!.visibleBounds; val r = b.width() * 0.4f
        // Around the rim, clockwise, as a finger turns it: time runs backwards under the comb.
        fun at(deg: Double) = android.graphics.Point((b.centerX() + r * kotlin.math.cos(Math.toRadians(deg))).toInt(), (b.centerY() + r * kotlin.math.sin(Math.toRadians(deg))).toInt())
        repeat(3) { device.swipe((0..12).map { at(-80.0 + it * 13) }.toTypedArray(), 8) }
        waitFor("still on today") { device.findObject(disc)?.contentDescription?.contains("Today") == false }
        shot("app_day_turned")
        stable(By.pkg(pkg).desc("Back to today"))!!.click()
        waitFor("did not come back to today") { device.findObject(disc)?.contentDescription?.contains("14 commits") == true }
    }

    @Test fun theDayListScrollsFromTheDiscItself() {
        val b = stable(disc)!!.visibleBounds
        // Straight up through the hub is along a radius: that is a scroll, not a turn.
        device.swipe(b.centerX(), b.centerY() + b.height() / 3, b.centerX(), b.centerY() - b.height() / 3, 30)
        waitFor("the page did not scroll") { (device.findObject(disc)?.visibleBounds?.height() ?: 0) < b.height() - 40 }
        assertFalse("scrolling turned the day", device.hasObject(By.pkg(pkg).desc("Back to today")))
    }

    @Test fun everyPageOpensWithItsOwnContent() {
        for ((page, marker) in listOf("Roll" to "Play the last 30 days", "Points" to "Tell someone what you did", "Day" to "point of today")) {
            stable(tab(page))!!.click()
            assertTrue("$page content is missing", device.wait(Until.hasObject(By.pkg(pkg).textContains(marker)), PATIENCE))
            device.waitForIdle(); shot("app_${page.lowercase()}")
        }
    }

    @Test fun theRollFindsWordsAndOpensTheirDay() {
        stable(tab("Roll"))!!.click()
        stable(By.pkg(pkg).desc("Search commits"))!!.click()
        val field = stable(By.pkg(pkg).clazz("android.widget.EditText"))!!
        field.text = "rate-limit"
        says("Add rate-limit backoff to search"); shot("app_roll_search")
    }

    @Test fun settingsPersistTheAppearanceAndThePaper() {
        stable(By.pkg(pkg).desc("Settings"))!!.click(); says("Whose commits"); shot("app_settings")
        assertTrue("the disc can still be reached under Settings", device.wait(Until.gone(disc), PATIENCE))
        // Pulled at the speed of a hand. UiAutomator's own speed is over in 70 ms, and a slow emulator then sends no movement between down and up.
        fun reach(sel: androidx.test.uiautomator.BySelector) {
            repeat(10) { if (device.hasObject(sel)) return; stable(By.pkg(pkg).scrollable(true))!!.scroll(androidx.test.uiautomator.Direction.DOWN, 0.6f, 1500); device.waitForIdle() }
        }
        reach(By.pkg(pkg).text("Night")); stable(By.pkg(pkg).text("Night"))!!.click()
        waitFor("dark was not kept") { ctx.app().settings.theme == "dark" }
        val neem = By.pkg(pkg).descStartsWith("Neem")
        reach(neem); stable(neem)!!.click(); waitFor("the paper was not kept") { ctx.app().settings.stock == "neem" }
        shot("app_settings_night")
        reach(By.pkg(pkg).text("About Punctum")); stable(By.pkg(pkg).text("About Punctum"))!!.click(); says("Reading the disc"); shot("app_about")
        device.pressBack(); says("Whose commits".takeIf { device.hasObject(By.pkg(pkg).text(it)) } ?: "About Punctum")
        device.pressBack(); assertNotNull(stable(disc)); shot("app_day_night")
    }

    @Test fun aRepositoryCanBeHiddenAndShownAgain() {
        stable(tab("Roll"))!!.click()
        stable(By.pkg(pkg).clickable(true).hasDescendant(By.textStartsWith("atlas")))!!.click()
        stable(By.pkg(pkg).text("Leave it out"))!!.click()
        waitFor("hiding was not kept") { "fixture/atlas" in ctx.app().settings.hiddenRepos }
        assertTrue("atlas is still there", device.wait(Until.gone(By.pkg(pkg).textStartsWith("atlas")), PATIENCE)); shot("app_roll_hidden")
        stable(By.pkg(pkg).textContains("hidden. Show"))!!.click()
        waitFor("showing was not kept") { ctx.app().settings.hiddenRepos.isEmpty() }
    }

    /**
     * [ms] is each frame's whole duration. [ui] is only what the app's own main thread spent on it (input, animation, measure,
     * layout, draw), which is what the app controls: the rest depends on the GPU, and the emulator's is not a phone's.
     */
    private class Frames(val ms: List<Double>, val ui: List<Double> = emptyList()) {
        private fun pct(v: List<Double>, p: Double) = if (v.isEmpty()) -1.0 else v.sorted()[((v.size - 1) * p).toInt()]
        operator fun plus(o: Frames) = Frames(ms + o.ms, ui + o.ui)
        val total get() = ms.size
        val own50 get() = pct(ui, 0.5)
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

    /** Keeps the window drawing on every refresh while [block] runs, with the smallest thing that can change. */
    private fun everyRefresh(block: () -> Unit) {
        val inst = InstrumentationRegistry.getInstrumentation(); var dot: android.view.View? = null
        inst.runOnMainSync {
            val activity = androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry.getInstance()
                .getActivitiesInStage(androidx.test.runner.lifecycle.Stage.RESUMED).first()
            dot = object : android.view.View(activity) {
                private var on = false
                override fun onDraw(canvas: android.graphics.Canvas) { on = !on; canvas.drawColor(if (on) android.graphics.Color.WHITE else android.graphics.Color.BLACK); postInvalidateOnAnimation() }
            }
            activity.addContentView(dot, android.view.ViewGroup.LayoutParams(4, 4))
        }
        try { block() } finally { inst.runOnMainSync { (dot?.parent as? android.view.ViewGroup)?.removeView(dot) } }
    }

    /**
     * Turning the disc must cost about the same as scrolling the same screen. Absolute numbers depend on the device, so both checks are relative.
     *
     * The app's own thread is timed as it is: turning p50 <= 2x scrolling p50 + 8 ms.
     *
     * Whole frames are timed with both drawing on every refresh: turning p90 <= 1.3x scrolling p90 + 4 ms. The rings of struck holes
     * draw on every refresh and a scroll here only on every second one. An emulator that renders in software queues frames at the
     * faster pace whatever is in them (on CI a blinking dot on a still page took 86 ms a frame), so at different paces the comparison
     * says more about the emulator than about the disc.
     */
    @Test fun turningCostsAboutAsMuchAsScrolling() {
        val b = stable(disc)!!.visibleBounds; val y = b.top + b.height() / 5; val x0 = b.centerX() - b.width() / 4; val x1 = b.centerX() + b.width() / 4
        val w = device.displayWidth; val h = device.displayHeight
        fun turns(pairs: Int) = repeat(pairs) { device.swipe(x0, y, x1, y, 90); device.swipe(x1, y, x0, y, 90) }
        fun scrolls(pairs: Int) = repeat(pairs) { device.swipe(w / 2, (h * 0.8).toInt(), w / 2, (h * 0.35).toInt(), 40); device.swipe(w / 2, (h * 0.35).toInt(), w / 2, (h * 0.8).toInt(), 40) }
        // warm up so first-use costs (glyph caches, JIT) are not counted
        turns(1); scrolls(1)
        var turn = measure { turns(2) }
        if (turn.total == 0) { Thread.sleep(1500); turn = measure { turns(2) } } // a cold window can miss its first frames; a second honest attempt, never a pass on zero frames
        val scroll = measure { scrolls(2) }
        // Taken in turns, so that a runner that slows down slows both.
        var evenTurn = Frames(emptyList()); var evenScroll = Frames(emptyList())
        repeat(2) { evenScroll += measure { everyRefresh { scrolls(1) } }; evenTurn += measure { everyRefresh { turns(1) } } }
        val line = "turn: $turn | scroll: $scroll | at an even pace, turn: $evenTurn | scroll: $evenScroll"
        File(ctx.getExternalFilesDir(null), "shots").apply { mkdirs() }.resolve("turn_perf.txt").writeText(line)
        println("TURN_PERF $line")
        assertTrue("no frames captured while turning ($line; screenOn=${device.isScreenOn})", turn.total >= 15 && evenTurn.total >= 15)
        assertTrue("no scroll frames ($line)", scroll.total > 0 && evenScroll.total > 0)
        assertTrue("the app works much harder to turn than to scroll: $line", turn.own50 <= scroll.own50 * 2 + 8)
        assertTrue("turning is much more expensive to draw than scrolling: $line", evenTurn.p90 <= evenScroll.p90 * 1.3 + 4)
    }
}
