package io.activitytape.widget.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.content.res.Configuration
import androidx.core.net.toUri
import android.os.Build
import android.os.Bundle
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
import io.activitytape.widget.MainActivity
import io.activitytape.widget.R
import io.activitytape.widget.app
import io.activitytape.widget.data.Settings
import io.activitytape.widget.domain.*
import io.activitytape.widget.work.SyncScheduler
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * The Punctum home-screen widget.
 *
 * Platform limits that shaped it: RemoteViews cannot run custom drawing, animation or horizontal gestures, so the
 * artwork is rendered to bitmaps (paper/ink/accent masks that the launcher tints, which keeps light/dark and
 * wallpaper colour live), the tape columns are the controls, and the only scrolling is a native collection.
 */
class PunctumWidget : AppWidgetProvider() {

    override fun onEnabled(context: Context) {
        SyncScheduler.ensurePeriodic(context)
        SyncScheduler.syncNow(context)
    }

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        ids.forEach { render(context, it) }
        val s = context.app().repository.current()
        if (s == null || System.currentTimeMillis() - s.fetchedMs > 3 * 3_600_000L) SyncScheduler.syncNow(context)
    }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, newOptions: Bundle) = render(context, id)

    override fun onDeleted(context: Context, ids: IntArray) { ids.forEach { context.app().settings.forget(it) } }

    override fun onDisabled(context: Context) { context.getSystemService(AlarmManager::class.java).cancel(newDayIntent(context)) }

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_SELECT -> {
                val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 0)
                val day = LocalDate.ofEpochDay(intent.getLongExtra(EXTRA_DAY, Ist.today().toEpochDay()))
                val settings = context.app().settings
                val now = System.currentTimeMillis()
                // Tapping the selected column again returns to today.
                if (settings.widgetDay(id) == day || day == Ist.today(now)) settings.setWidgetDay(id, null, now) else settings.setWidgetDay(id, day, now)
                render(context, id)
            }
            ACTION_SYNC -> if (System.currentTimeMillis() > context.app().settings.syncingUntil) SyncScheduler.syncNow(context, userAsked = true)
            ACTION_NEW_DAY -> updateAll(context)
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

        fun ids(c: Context): IntArray = AppWidgetManager.getInstance(c).getAppWidgetIds(ComponentName(c, PunctumWidget::class.java))

        fun updateAll(c: Context) { ids(c).forEach { render(c, it) } }

        fun selectedDay(c: Context, id: Int, today: LocalDate, nowMs: Long = System.currentTimeMillis()): LocalDate {
            val settings = c.app().settings
            val sel = settings.widgetDay(id) ?: return today
            if (nowMs - settings.widgetDaySetAt(id) !in 0 until SELECTION_TTL_MS || sel.isAfter(today)) { settings.setWidgetDay(id, null, nowMs); return today }
            return sel
        }

        fun model(c: Context, id: Int, nowMs: Long = System.currentTimeMillis()): WidgetModel {
            val app = c.app()
            val snap = app.repository.current()
            val today = Ist.today(nowMs)
            val activity = snap?.let { Activity(it.without(app.settings.hiddenRepos), today) }
            return WidgetModel(activity, selectedDay(c, id, today, nowMs), nowMs < app.settings.syncingUntil, app.settings.lastError, snap?.fetchedMs ?: 0L, nowMs)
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
            var next = Ist.startOf(Ist.today(now).plusDays(1))
            for (id in ids(c)) {
                val expiry = settings.widgetDaySetAt(id) + SELECTION_TTL_MS
                if (expiry > now) next = minOf(next, expiry)
            }
            c.getSystemService(AlarmManager::class.java).setWindow(AlarmManager.RTC, next, 10 * 60_000L, newDayIntent(c))
        }

        /** Synchronized: a sync thread and a tap can render at once, and the later update must be built from the later state. */
        @Synchronized fun render(c: Context, id: Int) {
            scheduleNewDay(c)
            val manager = AppWidgetManager.getInstance(c)
            val m = model(c, id)
            val opts = manager.getAppWidgetOptions(id)
            val sizes = sizesFor(opts)
            android.util.Log.i("PunctumWidget", "render id=$id sizes=${sizes.joinToString { "${it.width.toInt()}x${it.height.toInt()}" }} opts=min ${opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH)}x${opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT)} max ${opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH)}x${opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT)}")
            // Android rejects an update whose bitmaps exceed about 1.5 screens of 32-bit pixels. Several very large sizes at once
            // (a foldable, say) can still reach that, so draw those at a lower resolution rather than crash.
            // Three ALPHA_8 planes per size. Avoid allocating a rejected set before the first binder call.
            val dm = c.resources.displayMetrics
            val pixels = sizes.sumOf { it.width.toDouble() * it.height } * dm.density * dm.density
            val ceiling = dm.widthPixels.toDouble() * dm.heightPixels * 6
            val initial = kotlin.math.sqrt(ceiling / (3 * pixels)).toFloat().coerceAtMost(1f)
            for (factor in RENDER_SCALES) {
                val scale = initial * factor
                try {
                    manager.updateAppWidget(id, viewsFor(c, id, opts, m, scale))
                    return
                } catch (e: IllegalArgumentException) {
                    if (!e.message.orEmpty().contains("bitmap memory")) throw e
                    android.util.Log.w("PunctumWidget", "widget $id is too large to draw at scale $scale", e)
                }
            }
        }

        private val RENDER_SCALES = floatArrayOf(1f, 0.75f, 0.5f, 0.35f)

        /** What the launcher is handed for [opts]. [sdk] is a parameter so the pre-Android 12 form can be tested on newer devices. */
        fun viewsFor(c: Context, id: Int, opts: Bundle, m: WidgetModel, scale: Float = 1f, sdk: Int = Build.VERSION.SDK_INT): RemoteViews {
            if (Build.VERSION.SDK_INT >= 31 && sdk >= 31) return RemoteViews(sizesFor(opts).associateWith { build(c, id, it.width, it.height, m, scale) })
            // Before Android 12 the launcher takes exactly one render for each screen orientation.
            val (portrait, landscape) = orientationSizes(opts)
            return RemoteViews(build(c, id, landscape.width, landscape.height, m, scale), build(c, id, portrait.width, portrait.height, m, scale))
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

        private fun nightNow(c: Context) = c.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES

        fun build(c: Context, id: Int, wDp: Float, hDp: Float, m: WidgetModel, scale: Float = 1f): RemoteViews {
            val density = c.resources.displayMetrics.density * scale
            val kind = Kind.of(wDp, hDp)
            val art = TapeArt(c, density, c.resources.configuration.fontScale).render(kind, wDp, hDp, m)
            val geo = art.geo
            val rv = RemoteViews(c.packageName, R.layout.widget_punctum)
            rv.setImageViewBitmap(R.id.layer_paper, art.paper)
            rv.setImageViewBitmap(R.id.layer_ink, art.ink)
            rv.setImageViewBitmap(R.id.layer_accent, art.accent)
            applyPalette(c, rv)

            // The geometry is in bitmap pixels; view padding is in screen pixels.
            fun screenPx(v: Float) = kotlin.math.round(v / scale).toInt().coerceAtLeast(0)
            fun place(viewId: Int, r: android.graphics.RectF) =
                rv.setViewPadding(viewId, screenPx(r.left), screenPx(r.top), screenPx(geo.w - r.right), screenPx(geo.h - r.bottom))

            val a = m.activity
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

            // Hero: the big number opens the app on the selected day.
            place(R.id.hero_box, geo.hero)
            rv.setOnClickPendingIntent(R.id.hero_hit, PendingIntent.getActivity(c, id * 10 + 1,
                Intent(c, MainActivity::class.java).setAction(Intent.ACTION_VIEW).setData("punctum://day/${m.selected}".toUri()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP), flags))
            val n = a?.countLabel(m.selected) ?: "—"
            rv.setContentDescription(R.id.hero_hit, if (a == null) "Punctum. No data yet. Opens the app." else
                "${m.selected.format(LONG_DATE)}: ${spokenCount(n)}. Opens Punctum.")

            // Sync control.
            if (geo.sync != null) {
                rv.setViewVisibility(R.id.sync_box, View.VISIBLE)
                place(R.id.sync_box, geo.sync)
                rv.setOnClickPendingIntent(R.id.sync_hit, PendingIntent.getBroadcast(c, id * 10 + 2,
                    Intent(c, PunctumWidget::class.java).setAction(ACTION_SYNC).setData("punctum://sync/$id".toUri()), flags))
                rv.setContentDescription(R.id.sync_hit, when {
                    m.loading -> "Syncing with GitHub"
                    m.error.isNotEmpty() -> "Last sync failed: ${m.error}. Tap to retry."
                    m.fetchedMs == 0L -> "Not synced yet. Tap to load."
                    else -> "Last synced ${TIME.format(java.time.Instant.ofEpochMilli(m.fetchedMs))} IST. Tap to refresh."
                })
                rv.setViewVisibility(R.id.sync_spin, if (m.loading) View.VISIBLE else View.GONE)
            } else rv.setViewVisibility(R.id.sync_box, View.GONE)

            // Tape columns are the date controls.
            place(R.id.hits, geo.tape)
            for (i in 0 until 30) {
                val hit = hitId(i)
                if (i >= geo.days.size) { rv.setViewVisibility(hit, View.GONE); continue }
                rv.setViewVisibility(hit, View.VISIBLE)
                val d = geo.days[i]
                rv.setOnClickPendingIntent(hit, PendingIntent.getBroadcast(c, id * 100 + i + 1000,
                    Intent(c, PunctumWidget::class.java).setAction(ACTION_SELECT).setData("punctum://select/$id/${d.toEpochDay()}".toUri())
                        .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id).putExtra(EXTRA_DAY, d.toEpochDay()), flags))
                val cnt = a?.countLabel(d) ?: "—"
                rv.setContentDescription(hit, "${d.format(LONG_DATE)}, ${spokenCount(cnt)}. Show this day.")
            }

            // Scrollable commit history for the selected day (tall widgets only).
            if (geo.list != null) {
                rv.setViewVisibility(R.id.list_box, View.VISIBLE)
                place(R.id.list_box, geo.list)
                val commits = a?.day(m.selected)?.commits.orEmpty()
                rv.setTextViewText(R.id.list_empty, if (a == null) "Waiting for the first sync." else if (!a.known(m.selected)) "Day not fully indexed." else if (m.isToday) "Nothing punched yet today." else "A quiet day.")
                rv.setEmptyView(R.id.list, R.id.list_empty)
                rv.setPendingIntentTemplate(R.id.list, PendingIntent.getActivity(c, id * 10 + 3,
                    Intent(c, OpenLinkActivity::class.java), PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)))
                if (Build.VERSION.SDK_INT >= 31) {
                    val b = RemoteViews.RemoteCollectionItems.Builder().setHasStableIds(true).setViewTypeCount(1)
                    commits.take(MAX_ROWS).forEach { b.addItem(it.epochMs xor it.key.hashCode().toLong(), CommitRows.row(c, it)) }
                    if (commits.size > MAX_ROWS) b.addItem(Long.MIN_VALUE, CommitRows.more(c, commits.size - MAX_ROWS, m.selected))
                    rv.setRemoteAdapter(R.id.list, b.build())
                } else {
                    @Suppress("DEPRECATION")
                    rv.setRemoteAdapter(R.id.list, Intent(c, CommitListService::class.java).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id).setData("punctum://list/$id/${m.selected}".toUri()))
                    // Deprecated in API 35, but still how a service-backed list is refreshed below API 31.
                    @Suppress("DEPRECATION")
                    AppWidgetManager.getInstance(c).notifyAppWidgetViewDataChanged(id, R.id.list)
                }
            } else rv.setViewVisibility(R.id.list_box, View.GONE)
            return rv
        }

        private fun spokenCount(n: String) = when (n) {
            "—" -> "Commit count unknown"
            "1" -> "1 commit"
            else -> if (n.endsWith("+")) "At least ${n.dropLast(1)} commits" else "$n commits"
        }

        private fun hitId(i: Int): Int = HIT_IDS[i]
        private val HIT_IDS = intArrayOf(
            R.id.hit_0, R.id.hit_1, R.id.hit_2, R.id.hit_3, R.id.hit_4, R.id.hit_5, R.id.hit_6, R.id.hit_7, R.id.hit_8, R.id.hit_9,
            R.id.hit_10, R.id.hit_11, R.id.hit_12, R.id.hit_13, R.id.hit_14, R.id.hit_15, R.id.hit_16, R.id.hit_17, R.id.hit_18, R.id.hit_19,
            R.id.hit_20, R.id.hit_21, R.id.hit_22, R.id.hit_23, R.id.hit_24, R.id.hit_25, R.id.hit_26, R.id.hit_27, R.id.hit_28, R.id.hit_29)

        /**
         * Reapply all colours. A launcher can reuse the same views after a fixed-to-wallpaper change.
         * Fixed palettes: override the tints with explicit light/dark values (the launcher picks per night mode on Android 12+).
         */
        fun applyPalette(c: Context, rv: RemoteViews) {
            val pal = Palettes.fixed(c.app().settings.palette)
            if (pal == null && Build.VERSION.SDK_INT >= 31) {
                rv.setColor(R.id.layer_paper, "setColorFilter", R.color.pt_paper)
                rv.setColor(R.id.layer_ink, "setColorFilter", R.color.pt_ink)
                rv.setColor(R.id.layer_accent, "setColorFilter", R.color.pt_accent)
                rv.setColor(R.id.list_empty, "setTextColor", R.color.pt_ink_soft)
                rv.setColorStateList(R.id.sync_spin, "setIndeterminateTintList", R.color.pt_accent)
                return
            }
            val p = pal ?: Palettes.EMBER
            if (Build.VERSION.SDK_INT >= 31) {
                rv.setColorInt(R.id.layer_paper, "setColorFilter", p.light.paper, p.dark.paper)
                rv.setColorInt(R.id.layer_ink, "setColorFilter", p.light.ink, p.dark.ink)
                rv.setColorInt(R.id.layer_accent, "setColorFilter", p.light.accent, p.dark.accent)
                rv.setColorInt(R.id.list_empty, "setTextColor", p.light.ink, p.dark.ink)
                rv.setColorStateList(R.id.sync_spin, "setIndeterminateTintList", ColorStateList.valueOf(p.light.accent), ColorStateList.valueOf(p.dark.accent))
            } else {
                val h = if (nightNow(c)) p.dark else p.light
                rv.setInt(R.id.layer_paper, "setColorFilter", h.paper)
                rv.setInt(R.id.layer_ink, "setColorFilter", h.ink)
                rv.setInt(R.id.layer_accent, "setColorFilter", h.accent)
                rv.setTextColor(R.id.list_empty, h.ink)
            }
        }
    }
}
