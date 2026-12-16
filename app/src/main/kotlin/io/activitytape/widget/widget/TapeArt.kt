package io.activitytape.widget.widget

import android.content.Context
import android.graphics.*
import androidx.core.graphics.createBitmap
import io.activitytape.widget.R
import io.activitytape.widget.domain.*
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.*

/** Widget compositions. Chosen from the size the launcher gives us, never from a setting. */
enum class Kind {
    /** One row tall: today's number and the tape. */
    STRIP,
    /** About 2×2: number over a short tape. */
    SMALL,
    /** About 4×2: number and date at the left, the tape at full height on the right. */
    WIDE,
    /** About 4×3 and up: number, ledger, 30-day tape and a scrollable list of the day's commits. */
    TALL;

    companion object { fun of(wDp: Float, hDp: Float) = when { hDp < 92f -> STRIP; wDp < 200f -> SMALL; hDp < 200f -> WIDE; else -> TALL } }
}

class WidgetModel(
    val activity: Activity?, val selected: LocalDate, val loading: Boolean, val error: String,
    val fetchedMs: Long, val nowMs: Long,
) {
    val today: LocalDate = activity?.today ?: Ist.today(nowMs)
    val isToday get() = selected == today
    val count get() = activity?.count(selected) ?: 0
}

/** Where everything landed, in pixels, so click targets sit exactly over the artwork. */
class Geo(
    val kind: Kind, val w: Int, val h: Int, val days: List<LocalDate>, val tape: RectF, val hero: RectF, val sync: RectF?, val list: RectF?,
    /** Where the ink of every piece of text landed, and of the commit count alone, so tests can prove nothing collides or vanishes. */
    val texts: List<RectF>, val number: RectF,
)

/** Alpha masks that the launcher tints. paper: the opaque sheet with real holes; ink and accent: what is printed on it. */
class Art(val paper: Bitmap, val ink: Bitmap, val accent: Bitmap, val geo: Geo)

private val DATELINE = DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH)
private val MONTH = DateTimeFormatter.ofPattern("MMM", Locale.ENGLISH)
private val HM = DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH).withZone(Ist.ZONE)

fun dateline(d: LocalDate): String = d.format(DATELINE).uppercase(Locale.ENGLISH)

class TapeArt(context: Context, private val density: Float, fontScale: Float) {
    private val fs = min(fontScale, 1.3f)
    private val display: Typeface = context.resources.getFont(R.font.fraunces)
    private val mono: Typeface = context.resources.getFont(R.font.jetbrains_mono)
    // [density] is lower than the display's when a very large widget is drawn at reduced resolution, so scale the system's pixel radius to match.
    private val radius = if (android.os.Build.VERSION.SDK_INT >= 31) context.resources.getDimension(android.R.dimen.system_app_widget_background_radius) * (density / context.resources.displayMetrics.density) else 24f * density

    private fun dp(v: Float) = v * density
    private fun sp(v: Float) = v * density * fs
    private val SOFT = Color.argb(165, 255, 255, 255)
    private val FAINT = Color.argb(62, 255, 255, 255)

    private fun type(size: Float, face: Typeface, align: Paint.Align = Paint.Align.LEFT, spacing: Float = 0f, variation: String? = null, color: Int = Color.WHITE) =
        Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            this.color = color; textSize = size; typeface = face; textAlign = align; letterSpacing = spacing
            if (variation != null) fontVariationSettings = variation
        }

    private fun caps(size: Float, align: Paint.Align = Paint.Align.LEFT, color: Int = SOFT) = type(sp(size), mono, align, 0.09f, color = color)

    fun render(kind: Kind, wDp: Float, hDp: Float, m: WidgetModel): Art {
        val w = (wDp * density).roundToInt().coerceAtLeast(8); val h = (hDp * density).roundToInt().coerceAtLeast(8)
        val paper = createBitmap(w, h, Bitmap.Config.ALPHA_8)
        val ink = createBitmap(w, h, Bitmap.Config.ALPHA_8)
        val accent = createBitmap(w, h, Bitmap.Config.ALPHA_8)
        val cp = Canvas(paper); val ci = Canvas(ink); val ca = Canvas(accent)
        cp.drawRoundRect(0f, 0f, w.toFloat(), h.toFloat(), radius, radius, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE })
        val punch = Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR) }

        val texts = ArrayList<RectF>()
        fun Canvas.text(s: String, x: Float, y: Float, p: Paint): RectF {
            val b = Rect(); p.getTextBounds(s, 0, s.length, b)
            val left = when (p.textAlign) { Paint.Align.LEFT -> x; Paint.Align.CENTER -> x - p.measureText(s) / 2; Paint.Align.RIGHT -> x - p.measureText(s) }
            drawText(s, x, y, p)
            return RectF(left + b.left, y + b.top, left + b.right, y + b.bottom).also { if (s.isNotEmpty()) texts += it }
        }

        val a = m.activity; val noData = a == null
        val pad = dp(if (kind == Kind.SMALL || kind == Kind.STRIP) 13f else 16f)
        val axisH = dp(13f)
        val W = w.toFloat(); val H = h.toFloat()

        // ---------- geometry per composition ----------
        val leftZone = when (kind) { Kind.STRIP -> W * 0.27f; Kind.WIDE -> min(dp(112f), W * 0.32f); else -> 0f }
        val tapeL = pad + (if (leftZone > 0) leftZone + dp(8f) else 0f)
        val tapeR = W - pad
        val headerTall = dp(104f)
        val tape = when (kind) {
            Kind.STRIP -> RectF(tapeL, pad, tapeR, H - pad)
            Kind.WIDE -> RectF(tapeL, pad, tapeR, H - pad - axisH)
            Kind.SMALL -> { val th = dp(40f); val b = H - pad - axisH + dp(2f); RectF(tapeL, b - th, tapeR, b) }
            Kind.TALL -> { val top = pad + headerTall + dp(8f); RectF(tapeL, top, tapeR, top + dp(76f)) }
        }
        val cols = min(30, max(10, (tape.width() / dp(8.5f)).toInt()))
        val days = (cols - 1 downTo 0).map { m.today.minusDays(it.toLong()) }
        val colW = tape.width() / cols; val rowH = tape.height() / TRACKS
        fun cx(i: Int) = tape.left + colW * (i + 0.5f)
        fun cy(t: Int) = tape.top + rowH * (t + 0.5f)
        val unit = min(colW, rowH)

        // ---------- the tape ----------
        if (kind == Kind.SMALL || kind == Kind.TALL) { var x = pad + dp(2f); val y = tape.top - dp(5f); while (x < W - pad) { cp.drawCircle(x, y, dp(0.9f), punch); x += dp(7f) } }
        val dimple = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = FAINT }
        // A hairline rim in the ink colour keeps every hole legible when the wallpaper behind it happens to match the paper.
        val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = dp(1f); color = Color.argb(95, 255, 255, 255) }
        for (i in 0 until cols) {
            val day = a?.day(days[i])
            for (t in 0 until TRACKS) {
                val n = day?.perTrack?.get(t) ?: 0
                if (n > 0) {
                    val r = unit * (0.27f + 0.2f * min(1f, (n - 1) / 3f))
                    cp.drawCircle(cx(i), cy(t), r, punch); ci.drawCircle(cx(i), cy(t), r, rim)
                }
                else ci.drawCircle(cx(i), cy(t), max(dp(0.7f), unit * 0.07f), dimple)
            }
            cp.drawCircle(cx(i), tape.top + rowH * 4f, unit * 0.12f, punch)   // sprocket hole between tracks 3 and 4
        }
        val sel = days.indexOf(m.selected)
        if (sel >= 0) {
            val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = Color.WHITE; strokeWidth = dp(1.4f) }
            ca.drawRoundRect(RectF(tape.left + colW * sel + dp(1.2f), tape.top - dp(2f), tape.left + colW * (sel + 1) - dp(1.2f), tape.bottom + dp(2f)), colW / 2f, colW / 2f, ring)
        }
        a?.latest?.let { c ->   // a fresh commit (under three hours old) glows
            val di = days.indexOf(c.day)
            if (di >= 0 && m.fetchedMs - c.epochMs < 3 * 3_600_000L)
                ca.drawCircle(cx(di), cy(trackOf(c.hour)), unit * 0.64f, Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = Color.WHITE; strokeWidth = dp(1.2f) })
        }
        if (kind != Kind.STRIP) {      // month ticks under the tape
            val lp = caps(8f, color = Color.argb(140, 255, 255, 255))
            // Month starts become ticks; the oldest column is labelled only if it does not crowd the first month tick.
            val ticks = ArrayList<Pair<Float, String>>()
            for (i in 0 until cols) {
                val d = days[i]
                if (d.dayOfMonth == 1) ticks += (tape.left + colW * i) to d.format(MONTH).uppercase()
                else if (i == 0) ticks += tape.left to "${d.dayOfMonth} ${d.format(MONTH).uppercase()}"
            }
            if (ticks.size > 1 && ticks[1].first - ticks[0].first < dp(64f) && days[0].dayOfMonth != 1) ticks.removeAt(0)
            for ((x, label) in ticks) if (x + lp.measureText(label) <= tape.right - dp(44f)) ci.text(label, x, tape.bottom + dp(12f), lp)
            if (sel >= 0 && !m.isToday) ca.text(m.selected.dayOfMonth.toString(), tape.right, tape.bottom + dp(12f), caps(8f, Paint.Align.RIGHT, Color.WHITE))
            else ci.text("TODAY", tape.right, tape.bottom + dp(12f), caps(8f, Paint.Align.RIGHT, Color.argb(140, 255, 255, 255)))
        }

        // ---------- the number ----------
        val count = m.count
        var number = RectF()
        val numText = if (noData) "—" else count.toString()
        fun numeral(x: Float, top: Float, bottom: Float, maxW: Float): RectF {
            val weight = if (noData || count == 0) 300 else 560
            val p = type(1f, display, variation = "'wght' $weight, 'opsz' 144, 'SOFT' 100, 'WONK' 0")
            var size = (bottom - top) / 0.70f
            p.textSize = size
            val b = Rect(); p.getTextBounds(numText, 0, numText.length, b)
            if (b.width() > maxW) { size *= maxW / b.width(); p.textSize = size; p.getTextBounds(numText, 0, numText.length, b) }
            number = ci.text(numText, x - b.left, bottom, p)
            return RectF(x - dp(4f), bottom - b.height() - dp(6f), x + b.width() + dp(10f), bottom + dp(6f))
        }
        val unitLabel = if (noData) "NO DATA YET" else if (m.isToday) "COMMITS TODAY" else "COMMITS"
        /** The long date ("TUE 15 DEC") when it fits in [maxW], otherwise just "15 DEC". */
        fun fittedDate(paint: Paint, maxW: Float): String {
            val full = dateline(m.selected)
            return if (paint.measureText(full) <= maxW) full else "${m.selected.dayOfMonth} ${m.selected.format(MONTH).uppercase()}"
        }

        // ---------- the sync control ----------
        fun syncText() = when {
            m.loading -> "SYNCING"
            noData && m.error.isNotEmpty() -> "RETRY"
            noData -> "LOAD"
            m.error.isNotEmpty() -> "RETRY"
            else -> HM.format(Instant.ofEpochMilli(m.fetchedMs))
        }
        fun sync(x: Float, baseline: Float, right: Boolean, iconOnly: Boolean = false): RectF {
            val label = if (iconOnly && !(m.loading || m.error.isNotEmpty() || noData)) "" else syncText(); val warn = !m.loading && (m.error.isNotEmpty() || noData)
            val lp = caps(9.5f, if (right) Paint.Align.RIGHT else Paint.Align.LEFT, if (warn) Color.WHITE else SOFT)
            val tw = lp.measureText(label); val ic = dp(10f)
            val textX = if (right) x else x + ic + dp(6f)
            (if (warn) ca else ci).text(label, textX, baseline, lp)
            val iconCx = if (right) x - tw - dp(6f) - ic / 2 else x + ic / 2
            if (!m.loading) drawRefresh(ca, iconCx, baseline - dp(3.4f), ic / 2)
            val left = if (right) iconCx - ic / 2 - dp(14f) else x - dp(10f)
            val rgt = if (right) x + dp(12f) else textX + tw + dp(14f)
            return RectF(max(0f, left), max(0f, baseline - dp(22f)), min(W, rgt), baseline + dp(11f))
        }

        var hero: RectF; var syncRect: RectF? = null; var list: RectF? = null
        when (kind) {
            Kind.STRIP -> {
                ci.text(if (m.isToday) "TODAY" else "${m.selected.dayOfMonth} ${m.selected.format(MONTH).uppercase()}", pad, pad + sp(8f), caps(7.5f))
                numeral(pad, pad + sp(13f), H - pad, leftZone - dp(4f))
                hero = RectF(0f, 0f, tapeL - dp(4f), H)
            }
            Kind.SMALL -> {
                val base = pad + sp(9f)
                val narrow = W < dp(150f)
                val dp9 = caps(9f)
                ci.text(fittedDate(dp9, W - 2 * pad - dp(if (narrow) 26f else 66f)), pad, base, dp9)
                syncRect = sync(W - pad, base, true, iconOnly = narrow)
                val numBottom = tape.top - dp(24f)
                numeral(pad, base + dp(8f), numBottom, W * 0.56f)
                ci.text(unitLabel, pad, numBottom + dp(13f), caps(8f))
                hero = RectF(0f, syncRect.bottom, W, tape.top - dp(4f))
            }
            Kind.WIDE -> {
                val base = pad + sp(9f)
                // Short widgets move sync up beside the date as a bare icon so the numeral gets the room.
                val compact = H < dp(150f)
                val dp9 = caps(9f)
                ci.text(fittedDate(dp9, if (compact) leftZone - dp(24f) else leftZone), pad, base, dp9)
                val numBottom = if (compact) H - pad - dp(15f) else H - pad - dp(40f)
                numeral(pad, base + dp(10f), numBottom, leftZone)
                ci.text(unitLabel, pad, numBottom + dp(14f), caps(8f))
                if (compact) {
                    syncRect = sync(pad + leftZone, base, true, iconOnly = true)
                    hero = RectF(0f, syncRect.bottom, tapeL - dp(4f), H)
                } else {
                    syncRect = sync(pad, numBottom + dp(31f), false)
                    hero = RectF(0f, 0f, tapeL - dp(4f), syncRect.top)
                }
            }
            Kind.TALL -> {
                val base = pad + sp(9.5f)
                ci.text(dateline(m.selected), pad, base, caps(9.5f, color = SOFT))
                syncRect = sync(W - pad, base, true)
                val top = base + dp(8f); val numBottom = tape.top - dp(26f)
                numeral(pad, top, numBottom, W * 0.34f)
                ci.text(unitLabel, pad, numBottom + dp(14f), caps(8.5f))
                val lx = W * 0.50f; val rx = W - pad
                val gap = (numBottom + dp(14f) - top) / 3f
                ledger(a).forEachIndexed { i, r ->
                    val y = top + gap * (i + 0.74f)
                    val lab = caps(8.5f); ci.text(r.label, lx, y, lab)
                    val vp = type(sp(15f), display, Paint.Align.RIGHT, variation = "'wght' 520, 'opsz' 36, 'SOFT' 100, 'WONK' 0")
                    val reserve = if (r.delta != null) dp(40f) else 0f
                    ci.text(r.value, rx - reserve, y, vp)
                    r.delta?.let { ca.text(it, rx, y, type(sp(9.5f), mono, Paint.Align.RIGHT)) }
                    var dx = lx + lab.measureText(r.label) + dp(6f); val stop = rx - reserve - vp.measureText(r.value) - dp(6f)
                    val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = FAINT }
                    while (dx < stop) { ci.drawCircle(dx, y - dp(2f), dp(0.7f), dot); dx += dp(4f) }
                }
                list = RectF(pad - dp(4f), tape.bottom + axisH + dp(10f), W - pad + dp(4f), H - pad)
                hero = RectF(0f, syncRect.bottom, lx - dp(8f), tape.top - dp(6f))
            }
        }
        return Art(paper, ink, accent, Geo(kind, w, h, days, tape, hero, syncRect, list, texts, number))
    }

    private class Row(val label: String, val value: String, val delta: String? = null)

    private fun ledger(a: Activity?): List<Row> {
        if (a == null) return listOf(Row("7 DAYS", "—"), Row("30 DAYS", "—"), Row("STREAK", "—"))
        val wk = a.week
        val d = wk.percent?.let { (if (it >= 0) "+" else "−") + abs(it) + "%" }
        val s = a.streak
        return listOf(
            Row("7 DAYS", wk.thisWeek.toString(), d),
            Row(if (a.covers(30)) "30 DAYS" else "${a.coverageDays} DAYS", a.sum(min(30, a.coverageDays)).toString()),
            Row("STREAK", if (s.current == 0) "0d" else "${s.current}d${if (s.capped) "+" else ""}"),
        )
    }

    private fun drawRefresh(c: Canvas, cx: Float, cy: Float, r: Float) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = Color.WHITE; strokeWidth = dp(1.4f); strokeCap = Paint.Cap.ROUND }
        c.drawArc(RectF(cx - r, cy - r, cx + r, cy + r), -60f, 290f, false, p)
        val ang = Math.toRadians(230.0); val ex = cx + r * cos(ang).toFloat(); val ey = cy + r * sin(ang).toFloat()
        val path = Path().apply { moveTo(ex - dp(3.2f), ey - dp(0.6f)); lineTo(ex + dp(1.2f), ey - dp(3.4f)); lineTo(ex + dp(1.8f), ey + dp(1.6f)); close() }
        c.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE })
    }
}
