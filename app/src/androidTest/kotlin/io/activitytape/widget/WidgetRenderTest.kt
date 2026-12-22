package io.activitytape.widget

import android.appwidget.AppWidgetHostView
import android.content.Context
import android.content.res.Configuration
import android.graphics.*
import android.os.Parcel
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ListView
import android.widget.RemoteViews
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.core.net.toUri
import io.activitytape.widget.art.Stocks
import io.activitytape.widget.domain.*
import io.activitytape.widget.domain.Point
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
    fun shoot(name: String, wDp: Float, hDp: Float, night: Boolean, m: WidgetModel? = null, design: io.activitytape.widget.widget.Design = io.activitytape.widget.widget.Design.TAPE, transparent: Boolean = false): Pair<Bitmap, View> {
        app.settings.theme = if (night) "dark" else "light"   // the app's choice, not the launcher's, decides
        val ctx = configured(night); val d = ctx.resources.displayMetrics.density
        val w = (wDp * d).roundToInt(); val h = (hDp * d).roundToInt(); val margin = (14 * d).roundToInt()
        var result: Bitmap? = null; var host: AppWidgetHostView? = null
        inst.runOnMainSync {
            val model = m ?: PunctumWidget.model(ctx, 1)
            val views = roundTrip(PunctumWidget.build(ctx, 1, wDp, hDp, model, design = design))
            val hv = AppWidgetHostView(ctx)
            val info = android.appwidget.AppWidgetManager.getInstance(ctx).getInstalledProvidersForPackage(ctx.packageName, null).first()
            hv.setAppWidget(1, info)
            hv.setPadding(0, 0, 0, 0)   // real launchers do not add the legacy default padding
            hv.updateAppWidget(views)
            // The host swaps in "Couldn't add widget." when inflation throws; that is a hard failure, not a screenshot.
            check(hv.findViewById<View>(R.id.root) != null) { "Widget failed to inflate in the host ($name): see logcat AppWidgetHostView" }
            hv.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)); hv.layout(0, 0, w, h)
            val inset = if (transparent) 0 else margin
            val bmp = if (transparent) Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                else backdrop(w + 2 * inset, h + 2 * inset, night)
            val c = Canvas(bmp)
            c.translate(inset.toFloat(), inset.toFloat())
            hv.draw(c)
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
            if (!night) {
                // The picker previews and the README's pictures come from real RemoteViews, on one paper and with some points kept.
                val stock = app.settings.stock; app.settings.stock = "marigold"
                val a = Activity(app.repository.current()!!, today)
                for (ago in listOf(1L, 2, 4, 5, 8, 9, 13, 17, 20)) a.day(today.minusDays(ago)).commits.let { if (it.isNotEmpty()) app.pointStore.put("fixture", Point.of(it[it.size / 2])) }
                for (clear in listOf(true, false)) {
                    val name = if (clear) "picker" else "readme"
                    shoot("${name}_tape", 320f, 140f, false, transparent = clear)
                    shoot("${name}_disc", 150f, 150f, false, design = Design.DISC, transparent = clear)
                }
                shoot("readme_disc_wide", 320f, 140f, false, design = Design.DISC)
                app.pointStore.read("fixture").keys.forEach { app.pointStore.remove("fixture", it) }; app.settings.stock = stock
            }
            // The cramped end of each layout, where text is most likely to collide.
            shoot("widget_squat_$tag", 110f, 110f, night)
            shoot("widget_squat_wide_$tag", 180f, 100f, night)
            shoot("widget_short_tall_$tag", 250f, 200f, night)
            shoot("widget_narrow_tall_$tag", 200f, 300f, night)
            shoot("widget_thin_strip_$tag", 180f, 50f, night)
            val disc = io.activitytape.widget.widget.Design.DISC
            shoot("disc_strip_$tag", 250f, 60f, night, design = disc)
            shoot("disc_small_$tag", 150f, 150f, night, design = disc)
            shoot("disc_wide_$tag", 320f, 140f, night, design = disc)
            shoot("disc_tall_$tag", 320f, 300f, night, design = disc)
            shoot("disc_squat_$tag", 110f, 110f, night, design = disc)
            // The same day once its point has been found.
            val open = PunctumWidget.model(target, 1); val chosen = open.activity!!.day(today).commits[4]
            val answered = WidgetModel(open.activity, today, false, "", open.fetchedMs, open.nowMs, points = mapOf(today to Point.of(chosen)))
            shoot("disc_answered_small_$tag", 150f, 150f, night, answered, disc)
            shoot("disc_answered_wide_$tag", 320f, 140f, night, answered, disc)
            shoot("disc_answered_tall_$tag", 320f, 300f, night, answered, disc)
            shoot("widget_answered_wide_$tag", 320f, 140f, night, answered)
            // Reading an earlier day: today's count stays in sight on both designs.
            val base = PunctumWidget.model(target, 1)
            val earlier = WidgetModel(base.activity, today.minusDays(3), false, "", base.fetchedMs, base.nowMs)
            shoot("widget_selected_wide_$tag", 320f, 140f, night, earlier)
            shoot("disc_selected_small_$tag", 150f, 150f, night, earlier, disc)
            shoot("disc_selected_wide_$tag", 320f, 140f, night, earlier, disc)
        }
    }

    /** Numbers from an earlier day carry that day's name, where the layout shows a sync time at all (the strip has no room and, with nothing verified for today, reads INCOMPLETE instead). */
    @Test fun anOldSyncNamesItsDay() {
        val a = Activity(app.repository.current()!!, today); val now = System.currentTimeMillis()
        for ((name, size) in listOf("small" to (150f to 150f), "tall" to (320f to 300f))) {
            val fresh = WidgetModel(a, today, false, "", now, now)
            val old = WidgetModel(a, today, false, "", now - 26 * 3_600_000L, now)
            val freshArt = TapeArt(target, target.resources.displayMetrics.density, 1f).render(Kind.of(size.first, size.second), size.first, size.second, fresh)
            val oldArt = TapeArt(target, target.resources.displayMetrics.density, 1f).render(Kind.of(size.first, size.second), size.first, size.second, old)
            shoot("widget_stale_$name", size.first, size.second, false, old)
            assertFalse("$name: an old sync does not look like a fresh one", oldArt.layers.getValue(Layer.INK).sameAs(freshArt.layers.getValue(Layer.INK)))
        }
    }

    @Test fun everyPaperRenders() {
        for (p in Stocks.ALL.map { it.id }) for (night in listOf(false, true)) {
            app.settings.stock = p
            shoot("paper_${p}_${if (night) "night" else "day"}", 320f, 140f, night); shoot("paper_disc_${p}_${if (night) "night" else "day"}", 150f, 150f, night, design = Design.DISC)
        }
    }

    /** Before anyone chooses, the widget wears the paper of the month it is showing. */
    @Test fun theMonthlyPaperFollowsTheDayBeingRead() {
        app.settings.stock = Stocks.MONTHLY; app.settings.theme = "light"
        val ctx = configured(false); val a = Activity(app.repository.current()!!, today)
        for (day in listOf(today, today.withDayOfMonth(1).minusDays(1))) inst.runOnMainSync {
            val root = roundTrip(PunctumWidget.build(ctx, 1, 320f, 300f, WidgetModel(a, day, false, "", 1L, 1L))).apply(ctx, FrameLayout(ctx))
            assertEquals("$day", Stocks.of(day.monthValue).paper, tint(root))
        }
    }

    private fun tint(root: View, layer: Int = R.id.layer_paper): Int {
        val pixel = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
        Canvas(pixel).drawPaint(Paint().apply { color = Color.WHITE; colorFilter = root.findViewById<android.widget.ImageView>(layer).colorFilter })
        return pixel.getPixel(0, 0)
    }

    /** The reported bug: Light in the app left the widget dark whenever the phone itself was in dark mode. */
    @Test fun appearanceChoiceDecidesTheWidgetNotTheLauncher() {
        val cases = listOf(Triple("light", true, false), Triple("dark", false, true), Triple("system", true, true), Triple("system", false, false))
        for (stock in listOf("marigold", "parijat", Stocks.WALLPAPER)) for ((mode, launcherIsDark, expectDark) in cases) {
            app.settings.stock = stock; app.settings.theme = mode
            val ctx = configured(launcherIsDark)
            inst.runOnMainSync {
                val root = roundTrip(PunctumWidget.build(ctx, 1, 320f, 300f, PunctumWidget.model(ctx, 1))).apply(ctx, FrameLayout(ctx))
                assertEquals("$stock, app=$mode, launcher=${if (launcherIsDark) "dark" else "light"}", expectDark, Color.luminance(tint(root)) < 0.15f)
            }
        }
    }

    @Test fun wallpaperReplacesFixedColoursOnReusedViews() {
        val ctx = configured(false)
        val commit = app.repository.current()!!.commits.first()
        inst.runOnMainSync {
            fun widget() = roundTrip(PunctumWidget.build(ctx, 1, 320f, 300f, PunctumWidget.model(ctx, 1)))
            fun row() = roundTrip(CommitRows.row(ctx, WidgetColours(ctx, today.monthValue), commit, marked = true))
            app.settings.stock = "neem"
            val parent = FrameLayout(ctx); val root = widget().apply(ctx, parent); val line = row().apply(ctx, parent)
            val words = line.findViewById<android.widget.TextView>(R.id.row_msg); val neem = Stocks.fixed("neem")!!
            assertEquals(neem.ink, words.currentTextColor); assertEquals(neem.spot, tint(line, R.id.row_spot)); assertEquals(neem.paper, tint(root))
            app.settings.stock = Stocks.WALLPAPER
            widget().reapply(ctx, root); row().reapply(ctx, line)
            if (android.os.Build.VERSION.SDK_INT >= 31) {
                assertEquals(ctx.getColor(R.color.pt_sheet), tint(root))
                assertEquals(ctx.getColor(R.color.pt_ink), words.currentTextColor); assertEquals(ctx.getColor(R.color.pt_spot), tint(line, R.id.row_spot))
            } else assertEquals(Stocks.of(today.monthValue).ink, words.currentTextColor)
        }
    }

    // The detached host has no system widget ID to bind a RemoteViewsService on Android 8–11.
    // Drive its production factory and parcel the rows just as the service bridge would.
    private fun collection(host: View): ListView {
        val list = host.findViewById<ListView>(R.id.list)
        if (android.os.Build.VERSION.SDK_INT >= 31) return list
        val factory = CommitListFactory(app, 1)
        factory.onCreate()
        factory.onDataSetChanged()
        val rows = List(factory.count) { roundTrip(checkNotNull(factory.getViewAt(it))) }
        factory.onDestroy()
        list.adapter = object : android.widget.BaseAdapter() {
            override fun getCount() = rows.size
            override fun getItem(position: Int) = rows[position]
            override fun getItemId(position: Int) = position.toLong()
            override fun getView(position: Int, recycled: View?, parent: ViewGroup): View {
                val row = getItem(position)
                if (recycled == null) return row.apply(parent.context, parent)
                row.reapply(parent.context, recycled)
                return recycled
            }
        }
        host.measure(View.MeasureSpec.makeMeasureSpec(host.width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(host.height, View.MeasureSpec.EXACTLY))
        host.layout(0, 0, host.width, host.height)
        return list
    }

    @Test fun overflowRowDropsRecycledCommitDetails() {
        app.store.write(TestData.snapshot(today, todayCount = 37))
        val (_, host) = shoot("overflow", 320f, 300f, false)
        inst.runOnMainSync {
            val list = collection(host)
            val adapter = list.adapter
            val first = adapter.getView(0, null, list)
            val row = if (android.os.Build.VERSION.SDK_INT >= 31) {
                assertEquals(31, adapter.count)
                adapter.getView(30, first, list)
            } else {
                // A service fetches individual rows on demand, without the inline transaction cap.
                assertEquals(37, adapter.count)
                val last = adapter.getView(36, first, list)
                assertTrue(last.findViewById<android.widget.TextView>(R.id.row_msg).text.isNotEmpty())
                roundTrip(CommitRows.more(app, WidgetColours(app, today.monthValue), 7, today)).reapply(app, last)
                last
            }
            assertEquals("no old time or repository", View.GONE, row.findViewById<View>(R.id.row_meta).visibility)
            assertEquals("and nothing to mark", View.GONE, row.findViewById<View>(R.id.row_point).visibility)
            assertEquals("7 more in Punctum", row.findViewById<View>(R.id.row_text).contentDescription.toString())
        }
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
            val list = collection(host)
            assertEquals("history lists the selected day's commits", a.count(today), list.adapter.count)
            assertTrue("at least one whole row", list.childCount > 0)
            assertEquals("whole rows at rest", list.height, list.getChildAt(list.childCount - 1).bottom)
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

    /** The reported empty space: a quiet day on a tall widget continues with the latest earlier commits instead of a blank. */
    @Test fun aQuietDayOnATallWidgetListsTheLatestEarlierCommits() {
        sandbox.exit(); sandbox.enter(today, TestData.snapshot(today, todayCount = 0))
        val (_, host) = shoot("widget_tall_quiet", 320f, 300f, false)
        inst.runOnMainSync {
            val list = collection(host)
            assertTrue("the list is not empty on a quiet day", list.adapter.count > 0)
            val first = list.adapter.getView(0, null, list)
            val label = first.findViewById<android.widget.TextView>(R.id.row_meta).text.toString()
            assertTrue("rows say which day they are from, got \"$label\"", label.matches(Regex("(Yesterday|[A-Z][a-z]{2} \\d{1,2}|\\d{1,2} [A-Z][a-z]{2}), \\d\\d:\\d\\d .*")))
            assertTrue("the spoken label names the day", first.findViewById<View>(R.id.row_text).contentDescription.contains(today.minusDays(1).dayOfWeek.getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.ENGLISH)))
            assertEquals("an earlier day cannot be marked from today", View.GONE, first.findViewById<View>(R.id.row_point).visibility)
        }
    }

    /**
     * The selection is a column being read: its holes are filled with ink and two pawls close on it. That has to be visible for
     * every kind of day (today, a quiet day, a busy day) and at every size, and nowhere else on the tape.
     */
    @Test fun theSelectedColumnIsReadOnEveryKindOfDay() {
        val a = Activity(app.repository.current()!!, today)
        val density = target.resources.displayMetrics.density
        for ((kind, size) in listOf(Kind.STRIP to (250f to 60f), Kind.SMALL to (150f to 150f), Kind.WIDE to (320f to 140f), Kind.TALL to (320f to 300f))) {
            // Only days a widget of this size actually shows can be selected on it.
            val shown = TapeArt(target, density, 1f).render(kind, size.first, size.second, WidgetModel(a, today, false, "", 0L, System.currentTimeMillis())).geo.days
            val busy = shown.maxByOrNull { a.count(it) }!!
            val aQuietToday = Activity(TestData.snapshot(today, todayCount = 0), today)
            for ((act, selected) in listOf(a to today, aQuietToday to today, a to busy)) {
                val quiet = act === aQuietToday
                val m = WidgetModel(act, selected, false, "", System.currentTimeMillis(), System.currentTimeMillis())
                val art = TapeArt(target, density, 1f).render(kind, size.first, size.second, m)
                val ink = art.layers.getValue(Layer.INK); val sheet = art.layers.getValue(Layer.SHEET)
                val g = art.geo; val col = g.days.indexOf(selected); val other = if (col == 0) 1 else 0
                val colW = g.tape.width() / g.days.size; val rowH = g.tape.height() / 8
                fun alpha(bmp: Bitmap, x: Float, y: Float) = Color.alpha(bmp.getPixel(x.toInt().coerceIn(0, bmp.width - 1), y.toInt().coerceIn(0, bmp.height - 1)))
                val msg = "$kind selecting ${if (quiet) "a quiet today" else if (selected == today) "a busy today" else "a busy past day"}"
                for (t in 0 until 8) {
                    val y = g.tape.top + rowH * (t + 0.5f)
                    assertTrue("$msg: watch $t is read", alpha(ink, g.tape.left + colW * (col + 0.5f), y) > 128)
                    // An empty hour elsewhere is a faint prick of the same ink; an hour with work in it is a hole, with neither ink nor paper.
                    val beside = alpha(ink, g.tape.left + colW * (other + 0.5f), y)
                    if (act.day(g.days[other]).perTrack[t] > 0) {
                        assertEquals("$msg: a neighbouring hole is not filled in", 0, beside)
                        assertTrue("$msg: a hole with work in it is really a hole", alpha(sheet, g.tape.left + colW * (other + 0.5f), y) < 40)
                    } else assertTrue("$msg: an empty hour beside it stays faint, was $beside", beside <= 100)
                }
                assertTrue("$msg: upper pawl", alpha(ink, g.tape.left + colW * (col + 0.5f), g.tape.top - 3f * density) > 128)
                assertTrue("$msg: lower pawl", alpha(ink, g.tape.left + colW * (col + 0.5f), g.tape.bottom + 3f * density) > 128)
            }
        }
    }

    /** The ring on a row marks the point of the day without opening anything, and only for a commit Punctum has read. */
    @Test fun aRingOnTheWidgetMarksThePoint() {
        val commit = Activity(app.repository.current()!!, today).day(today).commits[2]
        fun tap(uri: android.net.Uri) = target.startActivity(android.content.Intent(target, OpenLinkActivity::class.java).setData(uri).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
        fun wait(what: String, ok: () -> Boolean) { val until = System.currentTimeMillis() + 20_000; while (System.currentTimeMillis() < until && !ok()) Thread.sleep(100); assertTrue(what, ok()) }
        fun link(key: String) = "punctum://point/".toUri().buildUpon().appendPath(today.toString()).appendPath(key).build()
        assertTrue(app.pointStore.read("fixture").isEmpty())
        tap(link("fixture/atlas@not-a-commit")); Thread.sleep(1500); assertTrue("an unknown commit is ignored", app.pointStore.read("fixture").isEmpty())
        tap(link(commit.key)); wait("the point was not kept") { app.pointStore.read("fixture")[today]?.key == commit.key }
        val row = CommitRows.row(target, WidgetColours(target, today.monthValue), commit, marked = PunctumWidget.model(target, 1).point?.key == commit.key)
        inst.runOnMainSync { assertEquals(View.VISIBLE, row.apply(target, FrameLayout(target)).findViewById<View>(R.id.row_spot).visibility) }
        tap(link(commit.key)); wait("the point was not taken back") { app.pointStore.read("fixture").isEmpty() }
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
