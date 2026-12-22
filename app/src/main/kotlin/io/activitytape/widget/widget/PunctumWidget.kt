package io.activitytape.widget.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import androidx.core.net.toUri
import android.os.Build
import android.os.Bundle
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
import io.activitytape.widget.MainActivity
import io.activitytape.widget.R
import io.activitytape.widget.app
import io.activitytape.widget.domain.*
import io.activitytape.widget.work.SyncScheduler
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * The Punctum home-screen widget.
 *
 * Platform limits that shaped it: RemoteViews cannot run custom drawing, animation or horizontal gestures, so the
 * artwork is rendered to bitmaps (one alpha mask per ink, which the launcher tints, so light/dark and wallpaper colour
 * stay live), the tape's columns and the disc's corners are the controls, and the only scrolling is a native collection.
 */
open class PunctumWidget : AppWidgetProvider() {

    override fun onEnabled(context: Context) {
        SyncScheduler.ensurePeriodic(context)
        SyncScheduler.syncNow(context)
    }

    private fun dispatch(context: Context, work: (Context) -> Unit) {
        val pending = goAsync()
        val app = context.applicationContext
        renders.execute {
            try { work(app) }
            catch (e: Exception) { android.util.Log.e("PunctumWidget", "Widget callback failed", e) }
            finally { pending?.finish() }
        }
    }

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = dispatch(context) { app ->
        renderBatch(app, ids)
        val s = app.app().repository.current()
        if (s == null || System.currentTimeMillis() - s.fetchedMs > 3 * 3_600_000L) SyncScheduler.syncNow(app)
    }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, newOptions: Bundle) =
        dispatch(context) { renderBatch(it, intArrayOf(id)) }

    override fun onDeleted(context: Context, ids: IntArray) { ids.forEach { context.app().settings.forget(it) } }

    /** One provider can be removed while the other stays, so the shared midnight alarm only goes with the last widget. */
    override fun onDisabled(context: Context) { if (ids(context).isEmpty()) context.getSystemService(AlarmManager::class.java).cancel(newDayIntent(context)) }

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_SELECT -> {
                val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 0)
                val today = Ist.today()
                val epoch = intent.getLongExtra(EXTRA_DAY, Long.MIN_VALUE)
                if (id <= 0 || epoch !in today.minusDays(WIDGET_HISTORY - 1L).toEpochDay()..today.toEpochDay()) return
                val day = LocalDate.ofEpochDay(epoch)
                val settings = context.app().settings
                val now = System.currentTimeMillis()
                // Tapping the selected column again returns to today.
                if (day == today || (intent.data?.host != "step" && selectedDay(context, id, today, now) == day)) settings.setWidgetDay(id, null, now) else settings.setWidgetDay(id, day, now)
                dispatch(context) { renderBatch(it, intArrayOf(id)) }
            }
            ACTION_SYNC -> if (System.currentTimeMillis() > context.app().settings.syncingUntil) SyncScheduler.syncNow(context, userAsked = true)
            ACTION_NEW_DAY -> dispatch(context) { renderBatch(it, ids(it)) }
            else -> super.onReceive(context, intent)
        }
    }

    companion object {
        const val ACTION_SELECT = "io.activitytape.widget.SELECT_DAY"
        const val ACTION_SYNC = "io.activitytape.widget.SYNC"
        const val ACTION_NEW_DAY = "io.activitytape.widget.NEW_DAY"
        /** Rows pushed per size on Android 12+. They travel in one binder transaction, so a very busy day cannot send them all. */
        private const val MAX_ROWS = 30
        const val EXTRA_DAY = "day"
        private const val SELECTION_TTL_MS = 20 * 60_000L
        private val TIME = DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH).withZone(Ist.ZONE)
        private val LONG_DATE = DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.ENGLISH)

        fun ids(c: Context): IntArray = AppWidgetManager.getInstance(c).let { m ->
            m.getAppWidgetIds(ComponentName(c, PunctumWidget::class.java)) + m.getAppWidgetIds(ComponentName(c, DiscWidget::class.java))
        }

        /** Which picture a placed widget draws is decided by which launcher entry it came from. */
        fun designOf(c: Context, id: Int): Design =
            if (AppWidgetManager.getInstance(c).getAppWidgetInfo(id)?.provider?.className == DiscWidget::class.java.name) Design.DISC else Design.TAPE

        private val renders = java.util.concurrent.Executors.newSingleThreadExecutor()
        private val queued = java.util.concurrent.atomic.AtomicBoolean()

        fun updateAll(c: Context) {
            val app = c.applicationContext
            if (!queued.compareAndSet(false, true)) return
            renders.execute {
                queued.set(false)
                renderBatch(app, ids(app))
            }
        }

        private fun renderBatch(c: Context, ids: IntArray) {
            for (id in ids) try {
                render(c, id)
            } catch (e: Exception) {
                android.util.Log.e("PunctumWidget", "Could not redraw widget $id", e)
                try {
                    val rv = RemoteViews(c.packageName, R.layout.widget_retry)
                    WidgetColours(c, Ist.today().monthValue).apply { background(rv, R.id.retry, Role.SHEET); text(rv, R.id.retry, Role.INK) }
                    rv.setOnClickPendingIntent(R.id.retry, PendingIntent.getActivity(c, id,
                        Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
                    AppWidgetManager.getInstance(c).updateAppWidget(id, rv)
                } catch (fallback: Exception) {
                    android.util.Log.e("PunctumWidget", "Launcher rejected fallback for $id", fallback)
                }
            }
        }

        fun selectedDay(c: Context, id: Int, today: LocalDate, nowMs: Long = System.currentTimeMillis()): LocalDate {
            val settings = c.app().settings
            val sel = settings.widgetDay(id) ?: return today
            if (nowMs - settings.widgetDaySetAt(id) !in 0 until SELECTION_TTL_MS || sel !in today.minusDays(WIDGET_HISTORY - 1L)..today) { settings.setWidgetDay(id, null, nowMs); return today }
            return sel
        }

        fun model(c: Context, id: Int, nowMs: Long = System.currentTimeMillis()): WidgetModel {
            val app = c.app()
            val snap = app.repository.current()
            val today = Ist.today(nowMs)
            val activity = snap?.let { app.repository.indexed(it, app.settings.hiddenRepos, today) }
            return WidgetModel(activity, selectedDay(c, id, today, nowMs), nowMs < app.settings.syncingUntil, app.settings.lastError, snap?.fetchedMs ?: 0L, nowMs,
                needsAccount = app.settings.login.isEmpty(), points = app.pointStore.read(app.settings.login))
        }

        private fun newDayIntent(c: Context) =
            PendingIntent.getBroadcast(c, 0, Intent(c, PunctumWidget::class.java).setAction(ACTION_NEW_DAY), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

        /**
         * "Today" changes at IST midnight whether or not a sync happens, so redraw then. Not a wake-up alarm: it is
         * delivered when the phone is next awake, which is when someone can see the widget.
         */
        private fun scheduleNewDay(c: Context) {
            val now = System.currentTimeMillis()
            val settings = c.app().settings
            val next = nextRedraw(now, ids(c).map { settings.widgetDaySetAt(it) + SELECTION_TTL_MS }, settings.syncingUntil)
            c.getSystemService(AlarmManager::class.java).setWindow(AlarmManager.RTC, next, 10 * 60_000L, newDayIntent(c))
        }

        /**
         * When the widget must next redraw without anything else having happened: IST midnight, when a day someone tapped on
         * reverts to today, and when a sync that was marked as running must be assumed dead. Without the last, a process killed
         * mid-sync would leave the widget on its spinner, showing old numbers, until something else woke it.
         */
        fun nextRedraw(nowMs: Long, selectionExpiries: List<Long>, syncingUntil: Long): Long {
            var next = Ist.startOf(Ist.today(nowMs).plusDays(1))
            for (e in selectionExpiries) if (e > nowMs) next = minOf(next, e)
            if (syncingUntil > nowMs) next = minOf(next, syncingUntil + 1_000L)
            return next
        }

        /** Synchronized: a sync thread and a tap can render at once, and the later update must be built from the later state. */
        @Synchronized fun render(c: Context, id: Int) {
            try { scheduleNewDay(c) } catch (e: Exception) {
                android.util.Log.w("PunctumWidget", "Could not schedule redraw", e)
            }
            val revision = c.app().settings.revision
            val manager = AppWidgetManager.getInstance(c)
            val m = model(c, id)
            val opts = manager.getAppWidgetOptions(id)
            val sizes = if (Build.VERSION.SDK_INT >= 31) sizesFor(opts) else orientationSizes(opts).toList()
            // Android rejects an update whose bitmaps exceed about 1.5 screens of 32-bit pixels. Several very large sizes at once
            // (a foldable, say) can still reach that, so draw those at a lower resolution rather than crash.
            // One byte a pixel for each plane, and at most five planes. Avoid allocating a rejected set before the first binder call.
            val dm = c.resources.displayMetrics
            val pixels = sizes.sumOf { it.width.toDouble() * it.height } * dm.density * dm.density
            val ceiling = dm.widthPixels.toDouble() * dm.heightPixels * 6
            val initial = kotlin.math.sqrt(ceiling / (Layer.entries.size * pixels)).toFloat().coerceAtMost(1f)
            for (factor in RENDER_SCALES) {
                val scale = initial * factor
                try {
                    val views = viewsFor(c, id, opts, m, scale, design = designOf(c, id))
                    if (revision != c.app().settings.revision) return
                    manager.updateAppWidget(id, views)
                    if (Build.VERSION.SDK_INT < 31) {
                        @Suppress("DEPRECATION")
                        manager.notifyAppWidgetViewDataChanged(id, R.id.list)
                    }
                    return
                } catch (e: IllegalArgumentException) {
                    if (!e.message.orEmpty().contains("bitmap memory")) throw e
                    android.util.Log.w("PunctumWidget", "widget $id is too large to draw at scale $scale", e)
                }
            }
            throw IllegalStateException("All widget bitmap sizes rejected")
        }

        private val RENDER_SCALES = floatArrayOf(1f, 0.75f, 0.5f, 0.35f)

        /** What the launcher is handed for [opts]. [sdk] is a parameter so the pre-Android 12 form can be tested on newer devices. */
        fun viewsFor(c: Context, id: Int, opts: Bundle, m: WidgetModel, scale: Float = 1f, sdk: Int = Build.VERSION.SDK_INT, design: Design = Design.TAPE): RemoteViews {
            if (Build.VERSION.SDK_INT >= 31 && sdk >= 31) return RemoteViews(sizesFor(opts).associateWith { build(c, id, it.width, it.height, m, scale, design) })
            // Before Android 12 the launcher takes exactly one render for each screen orientation.
            val (portrait, landscape) = orientationSizes(opts)
            return RemoteViews(build(c, id, landscape.width, landscape.height, m, scale, design), build(c, id, portrait.width, portrait.height, m, scale, design))
        }

        /** Portrait is minimum width by maximum height, landscape maximum width by minimum height. */
        private fun orientationSizes(o: Bundle): Pair<SizeF, SizeF> {
            val minW = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 250).toFloat().coerceIn(110f, 2048f)
            val minH = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 110).toFloat().coerceIn(50f, 2048f)
            val maxW = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, 0).toFloat().takeIf { it > 0 } ?: minW
            val maxH = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0).toFloat().takeIf { it > 0 } ?: minH
            return SizeF(minW, maxH.coerceIn(50f, 2048f)) to SizeF(maxW.coerceIn(110f, 2048f), minH)
        }

        /**
         * The sizes this widget will actually be drawn at. Android reports OPTION_APPWIDGET_MIN_WIDTH / MAX_HEIGHT as the
         * portrait size and MAX_WIDTH / MIN_HEIGHT as the landscape size, so the two real sizes are (minW, maxH) and
         * (maxW, minH). Pairing min with min would build a size the widget never has, and the launcher would stretch it.
         * API 31+ also lists exact sizes (OPTION_APPWIDGET_SIZES); those win when present. At most three are built.
         */
        fun sizesFor(o: Bundle): List<SizeF> {
            val listed = if (Build.VERSION.SDK_INT >= 33) o.getParcelableArrayList(AppWidgetManager.OPTION_APPWIDGET_SIZES, SizeF::class.java).orEmpty()
            else if (Build.VERSION.SDK_INT >= 31) @Suppress("DEPRECATION") (o.getParcelableArrayList<SizeF>(AppWidgetManager.OPTION_APPWIDGET_SIZES).orEmpty())
            else emptyList()
            val (portrait, landscape) = orientationSizes(o)
            val real = if (listed.isNotEmpty()) listed else listOf(portrait, landscape)
            val all = real.filter { it.width in 110f..2048f && it.height in 50f..2048f }.distinctBy { (it.width / 8).toInt() * 1000 + (it.height / 8).toInt() }
            return all.ifEmpty { listOf(portrait) }.sortedBy { it.width * it.height }.let { if (it.size <= 3) it else listOf(it.first(), it[it.size / 2], it.last()) }
        }

        /** The picture alone. The app shows the same one when it offers the widget. */
        fun draw(c: Context, wDp: Float, hDp: Float, m: WidgetModel, design: Design, scale: Float = 1f): Art {
            val density = c.resources.displayMetrics.density * scale; val fonts = c.resources.configuration.fontScale; val kind = Kind.of(wDp, hDp)
            return if (design == Design.DISC) DiscArt(c, density, fonts).render(kind, wDp, hDp, m) else TapeArt(c, density, fonts).render(kind, wDp, hDp, m)
        }

        fun build(c: Context, id: Int, wDp: Float, hDp: Float, m: WidgetModel, scale: Float = 1f, design: Design = Design.TAPE): RemoteViews {
            val kind = Kind.of(wDp, hDp)
            val art = draw(c, wDp, hDp, m, design, scale)
            val geo = art.geo
            val rv = RemoteViews(c.packageName, R.layout.widget_punctum)
            val colours = WidgetColours(c, m.selected.monthValue)
            for (layer in Layer.entries) {
                val plane = art.layers[layer]
                rv.setViewVisibility(layer.view, if (plane == null) View.GONE else View.VISIBLE)
                if (plane != null) rv.setImageViewBitmap(layer.view, plane)
                // A launcher can reuse the same views after the paper or the appearance changes, so every colour is set every time.
                colours.filter(rv, layer.view, layer.role)
            }
            colours.text(rv, R.id.list_empty, Role.INK)
            colours.spinner(rv, R.id.sync_spin, if (kind == Kind.SMALL && design == Design.DISC) Role.LIT else Role.INK)

            // The geometry is in bitmap pixels; view padding is in screen pixels.
            fun screenPx(v: Float) = kotlin.math.round(v / scale).toInt().coerceAtLeast(0)
            fun place(viewId: Int, r: android.graphics.RectF) =
                rv.setViewPadding(viewId, screenPx(r.left), screenPx(r.top), screenPx(geo.w - r.right), screenPx(geo.h - r.bottom))

            val a = m.activity
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

            // Hero: the big number opens the app on the selected day.
            place(R.id.hero_box, geo.hero)
            val open = PendingIntent.getActivity(c, id * 10 + 1,
                Intent(c, MainActivity::class.java).setAction(Intent.ACTION_VIEW).setData("punctum://day/${m.selected}".toUri()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP), flags)
            rv.setOnClickPendingIntent(R.id.hero_hit, open)
            val n = a?.countLabel(m.selected) ?: "—"
            rv.setContentDescription(R.id.hero_hit, if (a == null) "Punctum. No data yet. Opens the app." else
                "${m.selected.format(LONG_DATE)}: ${spokenCount(n)}.${m.point?.let { " The point: ${it.message}." }.orEmpty()} Opens Punctum.")
            rv.setViewVisibility(R.id.voice_box, if (geo.voice == null) View.GONE else View.VISIBLE)
            geo.voice?.let {
                place(R.id.voice_box, it); rv.setOnClickPendingIntent(R.id.voice_hit, open)
                rv.setContentDescription(R.id.voice_hit, m.point?.let { p -> "The point of the day: ${p.message}." } ?: if (m.count > 0) "What was the point of the day? Opens Punctum." else "Opens Punctum.")
            }

            // Sync control.
            if (geo.sync != null) {
                rv.setViewVisibility(R.id.sync_box, View.VISIBLE)
                place(R.id.sync_box, geo.sync)
                // Without an account there is nothing to refresh: the control opens the app, where one is chosen.
                rv.setOnClickPendingIntent(R.id.sync_hit, if (m.needsAccount) PendingIntent.getActivity(c, id * 10 + 4,
                    Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP), flags)
                else PendingIntent.getBroadcast(c, id * 10 + 2,
                    Intent(c, PunctumWidget::class.java).setAction(ACTION_SYNC).setData("punctum://sync/$id".toUri()), flags))
                rv.setContentDescription(R.id.sync_hit, when {
                    m.needsAccount -> "No GitHub account chosen yet. Opens Punctum to set one up."
                    m.loading -> "Reading GitHub"
                    m.error.isNotEmpty() -> "The last reading failed: ${m.error}. Tap to try again."
                    m.fetchedMs == 0L -> "Not read yet. Tap to load."
                    m.activity?.snapshot?.partial == true -> "Some days are incomplete. Tap to read again."
                    else -> "Last read ${TIME.format(java.time.Instant.ofEpochMilli(m.fetchedMs))} IST. Tap to read again."
                })
            } else rv.setViewVisibility(R.id.sync_box, View.GONE)
            rv.setViewVisibility(R.id.spin_box, if (m.loading && geo.spin != null) View.VISIBLE else View.GONE)
            geo.spin?.let { place(R.id.spin_box, it) }

            // The Disc has no columns to touch: its controls step back, step forward and return to today.
            val disc = geo.design == Design.DISC
            fun control(box: Int, hit: Int, r: android.graphics.RectF?, intent: PendingIntent, description: String) {
                if (r == null) { rv.setViewVisibility(box, View.GONE); return }
                rv.setViewVisibility(box, View.VISIBLE); place(box, r)
                rv.setOnClickPendingIntent(hit, intent); rv.setContentDescription(hit, description)
            }
            fun select(day: LocalDate, code: Int) = PendingIntent.getBroadcast(c, id * 100 + code, Intent(c, PunctumWidget::class.java).setAction(ACTION_SELECT)
                .setData("punctum://step/$id/${day.toEpochDay()}".toUri()).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id).putExtra(EXTRA_DAY, day.toEpochDay()), flags)
            if (disc) {
                val older = m.selected.minusDays(1)
                control(R.id.step_prev_box, R.id.step_prev, geo.prev,
                    select(older, 90), "Previous day, ${older.format(LONG_DATE)}, ${spokenCount(a?.countLabel(older) ?: "—")}.")
                val newer = m.selected.plusDays(1)
                control(R.id.step_next_box, R.id.step_next, geo.next,
                    select(newer, 91), "Next day, ${newer.format(LONG_DATE)}, ${spokenCount(a?.countLabel(newer) ?: "—")}.")
                control(R.id.step_home_box, R.id.step_home, geo.home, select(m.today, 92), "Back to today, ${spokenCount(a?.countLabel(m.today) ?: "—")}.")
            } else for (b in intArrayOf(R.id.step_prev_box, R.id.step_next_box, R.id.step_home_box)) rv.setViewVisibility(b, View.GONE)

            // Tape columns are the date controls.
            place(R.id.hits, geo.tape)
            rv.setViewVisibility(R.id.hits, if (disc) View.GONE else View.VISIBLE)
            for (i in 0 until 30) {
                if (disc) break
                val hit = hitId(i)
                if (i >= geo.days.size) { rv.setViewVisibility(hit, View.GONE); continue }
                rv.setViewVisibility(hit, View.VISIBLE)
                val d = geo.days[i]
                rv.setOnClickPendingIntent(hit, PendingIntent.getBroadcast(c, id * 100 + i + 1000,
                    Intent(c, PunctumWidget::class.java).setAction(ACTION_SELECT).setData("punctum://select/$id/${d.toEpochDay()}".toUri())
                        .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id).putExtra(EXTRA_DAY, d.toEpochDay()), flags))
                val cnt = a?.countLabel(d) ?: "—"
                rv.setContentDescription(hit, (if (d == m.selected) "Selected. " else "") + "${d.format(LONG_DATE)}, ${spokenCount(cnt)}. Show this day.")
            }

            // Scrollable commit history for the selected day (tall widgets only).
            if (geo.list != null) {
                rv.setViewVisibility(R.id.list_box, View.VISIBLE)
                place(R.id.list_box, geo.list)
                val shown = listFor(a, m.selected)
                val commits = shown.commits
                rv.setTextViewText(R.id.list_empty, if (m.needsAccount) "Open Punctum to choose an account." else if (a == null) "Waiting for the first reading." else if (!a.known(m.selected)) "This day has not been read yet." else if (m.isToday) "Nothing yet today." else "A rest.")
                rv.setEmptyView(R.id.list, R.id.list_empty)
                rv.setPendingIntentTemplate(R.id.list, PendingIntent.getActivity(c, id * 10 + 3,
                    Intent(c, OpenLinkActivity::class.java), PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)))
                if (Build.VERSION.SDK_INT >= 31) {
                    val b = RemoteViews.RemoteCollectionItems.Builder().setHasStableIds(true).setViewTypeCount(1)
                    commits.take(MAX_ROWS).forEach { b.addItem(it.epochMs xor it.key.hashCode().toLong(), CommitRows.row(c, colours, it, if (shown.earlier) whenLabel(it.day, a!!.today) else "", marked = m.point?.key == it.key)) }
                    if (commits.size > MAX_ROWS) b.addItem(Long.MIN_VALUE, CommitRows.more(c, colours, commits.size - MAX_ROWS, m.selected))
                    rv.setRemoteAdapter(R.id.list, b.build())
                } else {
                    @Suppress("DEPRECATION")
                    rv.setRemoteAdapter(R.id.list, Intent(c, CommitListService::class.java).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id).setData("punctum://list/$id/${m.selected}".toUri()))
                }
            } else rv.setViewVisibility(R.id.list_box, View.GONE)
            return rv
        }

        /** What the tall widget lists: the day's own commits, or when a verified day is empty, the latest ones before it. */
        class Shown(val commits: List<Commit>, val earlier: Boolean)
        fun listFor(a: Activity?, selected: LocalDate): Shown = when {
            a == null -> Shown(emptyList(), false)
            a.isQuiet(selected) -> Shown(a.latestBefore(selected), true)
            else -> Shown(a.day(selected).commits, false)
        }

        private fun hitId(i: Int): Int = HIT_IDS[i]
        private val HIT_IDS = intArrayOf(
            R.id.hit_0, R.id.hit_1, R.id.hit_2, R.id.hit_3, R.id.hit_4, R.id.hit_5, R.id.hit_6, R.id.hit_7, R.id.hit_8, R.id.hit_9,
            R.id.hit_10, R.id.hit_11, R.id.hit_12, R.id.hit_13, R.id.hit_14, R.id.hit_15, R.id.hit_16, R.id.hit_17, R.id.hit_18, R.id.hit_19,
            R.id.hit_20, R.id.hit_21, R.id.hit_22, R.id.hit_23, R.id.hit_24, R.id.hit_25, R.id.hit_26, R.id.hit_27, R.id.hit_28, R.id.hit_29)
    }
}
