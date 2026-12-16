package io.activitytape.widget

import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.res.Configuration
import android.graphics.*
import android.hardware.display.DisplayManager
import android.os.Bundle
import android.os.Parcel
import android.os.ParcelFileDescriptor
import android.util.SizeF
import android.view.Display
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ListView
import android.widget.RemoteViews
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.activitytape.widget.domain.*
import io.activitytape.widget.widget.*
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.math.roundToInt

/**
 * Builds the widget with the production code, sends it through a Parcel exactly like the launcher receives it,
 * inflates it in an AppWidgetHostView at an exact size, and writes PNGs for human inspection.
 */
@RunWith(AndroidJUnit4::class)
class WidgetRenderTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val target: Context = inst.targetContext
    private val app get() = target.applicationContext as PunctumApp
    private lateinit var out: File
    private val today get() = Ist.today()

    private val sandbox by lazy { Sandbox(app) }

    @Before fun seed() {
        out = File(target.getExternalFilesDir(null), "shots").also { it.mkdirs() }
        sandbox.enter(today)
    }

    @org.junit.After fun restore() = sandbox.exit()

    private fun configured(night: Boolean): Context {
        val cfg = Configuration(target.resources.configuration)
        cfg.uiMode = (cfg.uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or (if (night) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO)
        return target.createConfigurationContext(cfg)
    }

    private fun roundTrip(v: RemoteViews): RemoteViews {
        val p = Parcel.obtain()
        try { v.writeToParcel(p, 0); p.setDataPosition(0); return RemoteViews.CREATOR.createFromParcel(p) } finally { p.recycle() }
    }

    private fun backdrop(w: Int, h: Int, night: Boolean): Bitmap {
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); val c = Canvas(b); val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), if (night) intArrayOf(0xFF1B2A4A.toInt(), 0xFF5B2A6B.toInt(), 0xFFB5563E.toInt()) else intArrayOf(0xFFF6B27A.toInt(), 0xFFE0708A.toInt(), 0xFF6D7BD8.toInt()), null, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
        p.shader = null; p.color = if (night) 0x55FFC857 else 0x66FFFFFF
        c.drawCircle(w * 0.78f, h * 0.30f, h * 0.35f, p); p.color = if (night) 0x4400E5FF else 0x44FFE6A8; c.drawCircle(w * 0.2f, h * 0.9f, h * 0.45f, p)
        return b
    }

    /** Inflates [views] at wDp×hDp inside an AppWidgetHostView, draws it over a backdrop and returns the result. */
    fun shoot(name: String, wDp: Float, hDp: Float, night: Boolean, m: WidgetModel? = null): Pair<Bitmap, View> {
        val ctx = configured(night); val d = ctx.resources.displayMetrics.density
        val w = (wDp * d).roundToInt(); val h = (hDp * d).roundToInt(); val margin = (14 * d).roundToInt()
        var result: Bitmap? = null; var host: AppWidgetHostView? = null
        inst.runOnMainSync {
            val model = m ?: PunctumWidget.model(ctx, 1)
            val views = roundTrip(PunctumWidget.build(ctx, 1, wDp, hDp, model))
            val hv = AppWidgetHostView(ctx)
            val info = android.appwidget.AppWidgetManager.getInstance(ctx).getInstalledProvidersForPackage(ctx.packageName, null).first()
            hv.setAppWidget(1, info)
            hv.setPadding(0, 0, 0, 0)   // real launchers do not add the legacy default padding
            hv.updateAppWidget(views)
            // The host swaps in "Couldn't add widget." when inflation throws; that is a hard failure, not a screenshot.
            check(hv.findViewById<View>(R.id.root) != null) { "Widget failed to inflate in the host ($name): see logcat AppWidgetHostView" }
            hv.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)); hv.layout(0, 0, w, h)
            val bmp = backdrop(w + 2 * margin, h + 2 * margin, night); val c = Canvas(bmp); c.translate(margin.toFloat(), margin.toFloat()); hv.draw(c)
            result = bmp; host = hv
        }
        File(out, "$name.png").outputStream().use { result!!.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return result!! to host!!
    }

    @Test fun gallery() {
        for (night in listOf(false, true)) {
            val tag = if (night) "dark" else "light"
            shoot("widget_strip_$tag", 250f, 60f, night)
            shoot("widget_small_$tag", 150f, 150f, night)
            shoot("widget_wide_$tag", 320f, 140f, night)
            shoot("widget_tall_$tag", 320f, 300f, night)
        }
    }

    @Test fun everyPaletteRenders() {
        for (p in listOf("ember", "signal", "moss", "orchid")) { app.settings.palette = p; shoot("palette_${p}_light", 320f, 140f, false); shoot("palette_${p}_dark", 320f, 140f, true) }
        app.settings.palette = "wallpaper"
    }

    @Test fun inflatesWithRealControlsAndCorrectState() {
        val (_, host) = shoot("assert_wide", 320f, 300f, false)
        val a = Activity(app.repository.current()!!, today)
        inst.runOnMainSync {
            val tape = host.findViewById<ViewGroup>(R.id.hits)
            assertNotNull(tape)
            var visible = 0; var clickable = 0
            for (i in 0 until tape.childCount) { val c = tape.getChildAt(i); if (c.visibility == View.VISIBLE) { visible++; if (c.hasOnClickListeners()) clickable++ } }
            assertEquals("every visible tape column is a control", visible, clickable); assertTrue("30 columns on a wide widget", visible == 30)
            val list = host.findViewById<ListView>(R.id.list)
            assertEquals("history lists the selected day's commits", a.count(today), list.adapter.count)
            val row = list.adapter.getView(0, null, list)
            assertTrue((row.findViewById<android.widget.TextView>(R.id.row_msg)).text.isNotEmpty())
            assertTrue("hero describes the count for accessibility", host.findViewById<View>(R.id.hero_hit).contentDescription.contains("${a.count(today)} commit"))
            assertNotNull(host.findViewById<View>(R.id.sync_hit).contentDescription)
        }
    }

    @Test fun selectingADayChangesTheWidget() {
        val ctx = target
        val before = PunctumWidget.model(ctx, 9)
        app.settings.setWidgetDay(9, today.minusDays(3), System.currentTimeMillis())
        val after = PunctumWidget.model(ctx, 9)
        assertEquals(today, before.selected); assertEquals(today.minusDays(3), after.selected)
        assertEquals(Activity(app.repository.current()!!, today).count(today.minusDays(3)), after.count)
        shoot("selected_day", 320f, 300f, false, after)
        app.settings.setWidgetDay(9, null, 0)
    }

    @Test fun staleSelectionRevertsToToday() {
        app.settings.setWidgetDay(11, today.minusDays(5), System.currentTimeMillis() - 30 * 60_000L)
        assertEquals(today, PunctumWidget.selectedDay(target, 11, today))
    }

    @Test fun statesWithoutData() {
        app.store.clear(); app.repository.reload()
        shoot("state_empty_light", 320f, 140f, false); shoot("state_empty_dark", 320f, 300f, true)
        app.settings.lastError = "No connection to GitHub"; shoot("state_error", 320f, 140f, false)
        app.settings.lastError = ""; app.settings.syncingUntil = System.currentTimeMillis() + 60_000; shoot("state_syncing", 320f, 140f, false)
        app.settings.syncingUntil = 0
    }

    @Test fun zeroCommitDayAndHugeCounts() {
        app.store.write(TestData.snapshot(today, todayCount = 0)); app.repository.reload()
        shoot("today_zero", 320f, 140f, false)
        app.store.write(TestData.snapshot(today, todayCount = 187)); app.repository.reload()
        shoot("today_187", 320f, 140f, false); shoot("today_187_small", 150f, 150f, true)
    }

    @Test fun launcherSizesAreAllHandled() {
        for ((w, h) in listOf(110f to 50f, 110f to 110f, 180f to 110f, 250f to 110f, 250f to 200f, 400f to 140f, 400f to 500f, 600f to 90f)) shoot("size_${w.toInt()}x${h.toInt()}", w, h, false)
    }

    private fun shell(command: String) { ParcelFileDescriptor.AutoCloseInputStream(inst.uiAutomation.executeShellCommand(command)).use { it.readBytes() } }

    /**
     * Regression: a widget resized tall needed more bitmap memory than Android allows one widget, so updateAppWidget
     * threw and the app crashed. Only a bound widget is held to that limit, so bind one and give it screen-sized options.
     */
    @Test fun screenSizedWidgetStaysWithinTheSystemBitmapLimit() {
        shell("appwidget grantbind --package ${target.packageName} --user 0")
        val host = AppWidgetHost(target, 0x5043)
        val id = host.allocateAppWidgetId()
        try {
            val manager = AppWidgetManager.getInstance(target)
            assertTrue("bind a widget", manager.bindAppWidgetIdIfAllowed(id, ComponentName(target, PunctumWidget::class.java)))
            // The system derives the limit from the physical panel, whatever `wm size` says.
            val mode = target.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY).mode
            val d = target.resources.displayMetrics.density
            val w = mode.physicalWidth / d; val h = mode.physicalHeight / d
            manager.updateAppWidgetOptions(id, Bundle().apply {
                putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, w.toInt()); putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, w.toInt())
                putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, h.toInt()); putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, h.toInt())
                // Three sizes, as a foldable launcher can list.
                putParcelableArrayList(AppWidgetManager.OPTION_APPWIDGET_SIZES, arrayListOf(SizeF(w, h), SizeF(h, w), SizeF(w * 0.9f, h * 0.9f)))
            })
            inst.runOnMainSync { PunctumWidget.render(target, id) }
            inst.waitForIdleSync()
        } finally {
            host.deleteAppWidgetId(id)
            shell("appwidget revokebind --package ${target.packageName} --user 0")
        }
    }

    /** Regression: the launcher reports min width / max height as the portrait size. Pairing min with min made it stretch the render. */
    @Test fun sizesAreThePortraitAndLandscapePairsNotMinWithMin() {
        val o = android.os.Bundle().apply {
            putInt(android.appwidget.AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 368); putInt(android.appwidget.AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 124)
            putInt(android.appwidget.AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, 731); putInt(android.appwidget.AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 223)
        }
        val sizes = PunctumWidget.sizesFor(o).map { it.width.toInt() to it.height.toInt() }.toSet()
        org.junit.Assert.assertEquals(setOf(368 to 223, 731 to 124), sizes)
    }
}
