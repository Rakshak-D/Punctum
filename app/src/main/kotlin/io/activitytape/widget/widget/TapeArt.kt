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
    /** No GitHub account has been chosen yet, so there is nothing to sync. */
    val needsAccount: Boolean = false,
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
    /** The Disc steps through days with these three controls instead of tape columns. */
    val prev: RectF? = null, val next: RectF? = null, val home: RectF? = null,
    val design: Design = Design.TAPE,
)

/** Alpha masks that the launcher tints. paper: the opaque sheet with real holes; ink and accent: what is printed on it. */
class Art(val paper: Bitmap, val ink: Bitmap, val accent: Bitmap, val geo: Geo)

private val DATELINE = DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH)
private val MONTH = DateTimeFormatter.ofPattern("MMM", Locale.ENGLISH)
private val HM = DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH).withZone(Ist.ZONE)

fun dateline(d: LocalDate): String = d.format(DATELINE).uppercase(Locale.ENGLISH)

class TapeArt(context: Context, private val density: Float, fontScale: Float) {
    private val rowPx = context.resources.getDimensionPixelSize(R.dimen.commit_row_height)
    private val screenScale = density / context.resources.displayMetrics.density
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
            val left = when (requireNotNull(p.textAlign)) { Paint.Align.LEFT -> x; Paint.Align.CENTER -> x - p.measureText(s) / 2; Paint.Align.RIGHT -> x - p.measureText(s) }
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
        val earlier = kind == Kind.TALL && a?.isQuiet(m.selected) == true && a.latestBefore(m.selected, 1).isNotEmpty()
        // Below this a small widget has no room for the month axis or a label under the number.
        val squat = kind == Kind.SMALL && H < dp(150f)
        val tape = when (kind) {
            Kind.STRIP -> RectF(tapeL, pad, tapeR, H - pad)
            Kind.WIDE -> RectF(tapeL, pad, tapeR, H - pad - axisH)
            Kind.SMALL -> {
                val th = if (squat) min(dp(40f), H * 0.28f) else dp(40f)
                val b = if (squat) H - pad else H - pad - axisH + dp(2f)
                RectF(tapeL, b - th, tapeR, b)
            }
            // The shortest tall widgets get a shorter tape, so it and its axis stay on the sheet.
            Kind.TALL -> { val top = pad + headerTall + dp(8f); RectF(tapeL, top, tapeR, top + min(dp(if (earlier) 61f else 76f), H - top - axisH - dp(6f))) }
        }
        val cols = min(30, max(10, (tape.width() / dp(8.5f)).toInt()))
        // Keep the selected column on the paper even after a resize.
        val end = minOf(m.today, m.selected.plusDays(cols - 1L))
        val days = (cols - 1 downTo 0).map { end.minusDays(it.toLong()) }
        val colW = tape.width() / cols; val rowH = tape.height() / TRACKS
        fun cx(i: Int) = tape.left + colW * (i + 0.5f)
        fun cy(t: Int) = tape.top + rowH * (t + 0.5f)
        val unit = min(colW, rowH)

        // ---------- the tape ----------
        val dimple = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = FAINT }
        // A hairline rim in the ink colour keeps every hole legible when the wallpaper behind it happens to match the paper.
        val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = dp(1f); color = Color.argb(95, 255, 255, 255) }
        val weekend = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(115, 255, 255, 255) }
        val notch = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = max(dp(1f), 1f); color = Color.argb(150, 255, 255, 255) }
        val dashed = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = max(dp(1f), 1f); color = Color.argb(90, 255, 255, 255); pathEffect = DashPathEffect(floatArrayOf(dp(2f), dp(3f)), 0f) }
        for (i in 0 until cols) {
            val d = days[i]
            // Round marks register weekends, and a notch at both edges marks each Monday, so weeks can be counted without any text.
            if (d.dayOfWeek.value >= 6) ci.drawCircle(cx(i), tape.top - dp(2.5f), min(colW * 0.26f, dp(1f)), weekend)
            if (d.dayOfWeek.value == 1) { val x = tape.left + colW * i
                ci.drawLine(x, tape.top - dp(4f), x, tape.top - dp(1f), notch); ci.drawLine(x, tape.bottom + dp(1f), x, tape.bottom + dp(4f), notch) }
            // A day that has not been read yet is a dashed strip, never a run of empty dimples: unread is not the same as quiet.
            if (a == null || (!a.known(d) && a.count(d) == 0)) { ci.drawLine(cx(i), tape.top + rowH * 0.3f, cx(i), tape.bottom - rowH * 0.3f, dashed); continue }
            val day = a.day(d)
            for (t in 0 until TRACKS) {
                val n = day.perTrack[t]
                if (n > 0) {
                    val r = unit * (0.24f + 0.16f * min(1f, (n - 1) / 3f))
                    cp.drawCircle(cx(i), cy(t), r, punch); ci.drawCircle(cx(i), cy(t), r, rim)
                }
                else ci.drawCircle(cx(i), cy(t), max(dp(0.7f), unit * 0.07f), dimple)
            }
        }
        val sel = days.indexOf(m.selected)
        if (sel >= 0) {
            // The column being read (see ui/Reader.kt): its holes fill with the accent, the feed hole engages, and two pawls close on it.
            val read = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
            val dayRead = a?.day(days[sel])
            if (a != null && (a.known(m.selected) || m.count > 0)) for (t in 0 until TRACKS) {
                val n = dayRead?.perTrack?.get(t) ?: 0
                ca.drawCircle(cx(sel), cy(t), if (n > 0) unit * (0.24f + 0.16f * min(1f, (n - 1) / 3f)) else max(dp(1f), unit * 0.13f), read)
            }
            val ph = dp(4f); val half = ph * 0.78f; val gap = dp(1.5f)
            ca.drawPath(Path().apply { moveTo(cx(sel), tape.top - gap); lineTo(cx(sel) - half, tape.top - gap - ph); lineTo(cx(sel) + half, tape.top - gap - ph); close() }, read)
            ca.drawPath(Path().apply { moveTo(cx(sel), tape.bottom + gap); lineTo(cx(sel) - half, tape.bottom + gap + ph); lineTo(cx(sel) + half, tape.bottom + gap + ph); close() }, read)
        }
        val ti = days.indexOf(m.today)
        if (ti >= 0 && !m.isToday) {   // reading an earlier day: today keeps a solid tick, so the present is never lost
            val x = cx(ti); val th = dp(3.5f)
            ci.drawPath(Path().apply { moveTo(x, tape.bottom + dp(1.5f)); lineTo(x - th, tape.bottom + dp(1.5f) + th * 1.5f); lineTo(x + th, tape.bottom + dp(1.5f) + th * 1.5f); close() }, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE })
        }
        a?.latest?.let { c ->   // a fresh commit (under three hours old) glows
            val di = days.indexOf(c.day)
            if (di >= 0 && m.nowMs - c.epochMs in 0 until 3 * 3_600_000L)
                ca.drawCircle(cx(di), cy(trackOf(c.hour)), unit * 0.64f, Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = Color.WHITE; strokeWidth = dp(1.2f) })
        }
        if (kind != Kind.STRIP && !squat) {      // month ticks under the tape
            val lp = caps(8f, color = Color.argb(140, 255, 255, 255))
            // Month starts become ticks; the oldest column is labelled only if it does not crowd the first month tick.
            val ticks = ArrayList<Pair<Float, String>>()
            for (i in 0 until cols) {
                val d = days[i]
                if (d.dayOfMonth == 1) ticks += (tape.left + colW * i) to d.format(MONTH).uppercase()
                else if (i == 0) ticks += tape.left to "${d.dayOfMonth} ${d.format(MONTH).uppercase()}"
            }
            if (ticks.size > 1 && ticks[1].first - ticks[0].first < dp(64f) && days[0].dayOfMonth != 1) ticks.removeAt(0)
            val reading = sel >= 0 && !m.isToday
            val endText = if (reading) "TODAY ${a?.countLabel(m.today) ?: "—"}" else "TODAY"
            val endPaint = caps(8f, Paint.Align.RIGHT, if (reading) Color.WHITE else Color.argb(140, 255, 255, 255))
            // Month labels give way to the right-hand label, whatever its width.
            val room = tape.right - endPaint.measureText(endText) - dp(10f)
            for ((x, label) in ticks) if (x + lp.measureText(label) <= room) ci.text(label, x, tape.bottom + dp(12f), lp)
            ci.text(endText, tape.right, tape.bottom + dp(12f), endPaint)
        }

        // ---------- the number ----------
        val count = m.count
        var number = RectF()
        val numText = a?.countLabel(m.selected) ?: "—"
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
        val commitUnit = if (numText == "1") "COMMIT" else "COMMITS"
        val unitLabel = if (m.needsAccount) "NO ACCOUNT" else if (noData) "NO DATA YET" else if (!a.known(m.selected)) "INCOMPLETE" else if (m.isToday) "$commitUnit TODAY" else commitUnit
        /** The long date ("TUE 15 DEC") when it fits in [maxW], otherwise just "15 DEC". */
        fun fittedDate(paint: Paint, maxW: Float): String {
            val full = dateline(m.selected)
            return if (paint.measureText(full) <= maxW) full else "${m.selected.dayOfMonth} ${m.selected.format(MONTH).uppercase()}"
        }
        /** Shrinks [paint] until [s] is no wider than [maxW]. */
        fun fit(paint: Paint, s: String, maxW: Float) = paint.apply { val tw = measureText(s); if (tw > maxW && tw > 0) textSize *= maxW / tw }
        /** The date, when what is left of the line holds it. A status word takes precedence over it. */
        fun date(baseline: Float, maxW: Float) {
            val p = caps(9f); val s = fittedDate(p, maxW)
            if (p.measureText(s) <= maxW) {
                if (m.isToday) ci.text(s, pad, baseline, p)
                else ca.text(s, pad, baseline, p.apply { color = Color.WHITE })
            }
        }

        // ---------- the sync control ----------
        /** The label under the big number, shortened to fit a narrow column: "COMMITS TODAY" drops a word before it shrinks. */
        fun unit(baseline: Float, size: Float, maxW: Float) {
            val word = if (caps(size).measureText(unitLabel) <= maxW || !m.isToday || noData) unitLabel else "TODAY"
            ci.text(word, pad, baseline, fit(caps(size), word, maxW))
        }
        fun syncText() = when {
            m.loading -> "SYNCING"
            m.needsAccount -> "SET UP"
            noData && m.error.isNotEmpty() -> "RETRY"
            noData -> "LOAD"
            m.error.isNotEmpty() -> "RETRY"
            a.snapshot.partial -> "PARTIAL"
            // Numbers from an earlier day say so, so an old widget never passes for a fresh one.
            else -> whenLabel(Ist.day(m.fetchedMs), m.today).let { d -> (if (d.isEmpty()) "" else "$d ") + HM.format(Instant.ofEpochMilli(m.fetchedMs)) }
        }
        val stale = !noData && Ist.day(m.fetchedMs) != m.today
        fun syncLabel(iconOnly: Boolean) = if (iconOnly && !(m.loading || m.error.isNotEmpty() || noData || stale)) "" else syncText()
        /** How much of a line the sync control takes: its icon, plus the gap and word when it shows one. */
        fun syncWidth(iconOnly: Boolean) = syncLabel(iconOnly).let { if (it.isEmpty()) 0f else caps(9.5f).measureText(it) + dp(6f) } + dp(10f)
        fun sync(x: Float, baseline: Float, right: Boolean, iconOnly: Boolean = false, maxW: Float = Float.MAX_VALUE): RectF {
            val label = syncLabel(iconOnly); val warn = !m.loading && (m.error.isNotEmpty() || noData)
            val ic = dp(10f)
            val lp = fit(caps(9.5f, if (right) Paint.Align.RIGHT else Paint.Align.LEFT, if (warn) Color.WHITE else SOFT), label, maxW - ic - dp(6f))
            val tw = lp.measureText(label)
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
                val day = if (m.isToday) "TODAY" else "${m.selected.dayOfMonth} ${m.selected.format(MONTH).uppercase()}"
                ci.text(day, pad, pad + sp(8f), fit(caps(7.5f), day, leftZone + dp(4f)))
                val top = pad + sp(13f)
                numeral(pad, top, max(H - pad, top + dp(12f)), leftZone - dp(4f))
                hero = RectF(0f, 0f, tapeL - dp(4f), H)
            }
            Kind.SMALL -> {
                val base = pad + sp(9f)
                val narrow = W < dp(150f)
                date(base, W - 2 * pad - syncWidth(narrow) - dp(16f))
                syncRect = sync(W - pad, base, true, iconOnly = narrow)
                if (squat) {
                    // The label moves beside the number, if there is room for it at all.
                    val numBottom = tape.top - dp(8f)
                    numeral(pad, base + dp(6f), numBottom, W * 0.56f)
                    val word = if (noData) "NO DATA" else if (!a.known(m.selected)) "INCOMPLETE" else commitUnit
                    val lp = caps(8f); val x = number.right + dp(8f)
                    if (x + lp.measureText(word) <= W - pad) ci.text(word, x, numBottom, lp)
                } else {
                    val numBottom = tape.top - dp(24f)
                    numeral(pad, base + dp(8f), numBottom, W * 0.56f)
                    ci.text(unitLabel, pad, numBottom + dp(13f), fit(caps(8f), unitLabel, W - 2 * pad))
                }
                hero = RectF(0f, syncRect.bottom, W, tape.top - dp(4f))
            }
            Kind.WIDE -> {
                val base = pad + sp(9f)
                // Short widgets move sync up beside the date as a bare icon so the numeral gets the room.
                val compact = H < dp(150f)
                date(base, if (compact) leftZone - syncWidth(true) - dp(14f) else leftZone)
                val numBottom = if (compact) H - pad - dp(15f) else H - pad - dp(40f)
                numeral(pad, base + dp(10f), numBottom, leftZone)
                unit(numBottom + dp(14f), 8f, leftZone)
                if (compact) {
                    syncRect = sync(pad + leftZone, base, true, iconOnly = true, maxW = leftZone)
                    hero = RectF(0f, syncRect.bottom, tapeL - dp(4f), H)
                } else {
                    syncRect = sync(pad, numBottom + dp(31f), false, maxW = leftZone)
                    hero = RectF(0f, 0f, tapeL - dp(4f), syncRect.top)
                }
            }
            Kind.TALL -> {
                val base = pad + sp(9.5f)
                date(base, W - 2 * pad - syncWidth(false) - dp(12f))
                syncRect = sync(W - pad, base, true)
                val top = base + dp(8f); val numBottom = tape.top - dp(26f)
                numeral(pad, top, numBottom, W * 0.34f)
                val rx = W - pad
                val gap = (numBottom + dp(14f) - top) / 3f
                val rows = if (a == null || m.isToday) ledger(a) else {
                    val day = a.day(m.selected)
                    val known = a.known(m.selected)
                    fun reading(n: Int) = if (known) "$n" else if (n > 0) "$n+" else "—"
                    listOf(Row("TODAY", a.countLabel(m.today)),
                        Row("REPOS", reading(day.commits.distinctBy { it.repo }.size)),
                        Row("TRACKS", reading(day.mask.countOneBits())))
                }
                val lab = caps(8.5f)
                val vp = type(sp(15f), display, Paint.Align.RIGHT, variation = "'wght' 480, 'opsz' 24, 'SOFT' 100, 'WONK' 0")
                val dpct = type(sp(9.5f), mono, Paint.Align.RIGHT)
                // The ledger starts half way across. On narrow widgets it moves left, then gives up the percentage, then shrinks.
                val minX = pad + W * 0.34f + dp(8f)
                fun reserve(r: Row, delta: Boolean) = if (delta && r.delta != null) max(dp(40f), dpct.measureText(r.delta) + dp(6f)) else 0f
                fun room(delta: Boolean) = rows.minOf { (rx - minX - dp(6f) - reserve(it, delta)) / (lab.measureText(it.label) + vp.measureText(it.value)) }
                val withDelta = room(true) >= 1f
                val shrink = min(1f, room(withDelta))
                lab.textSize *= shrink; vp.textSize *= shrink
                val lx = max(minX, min(W * 0.50f, rx - rows.maxOf { lab.measureText(it.label) + dp(6f) + vp.measureText(it.value) + reserve(it, withDelta) }))
                unit(numBottom + dp(14f), 8.5f, lx - pad - dp(6f))
                rows.forEachIndexed { i, r ->
                    val y = top + gap * (i + 0.74f)
                    ci.text(r.label, lx, y, lab)
                    val right = rx - reserve(r, withDelta)
                    ci.text(r.value, right, y, vp)
                    if (withDelta) r.delta?.let { ca.text(it, rx, y, dpct) }
                    var dx = lx + lab.measureText(r.label) + dp(6f); val stop = right - vp.measureText(r.value) - dp(6f)
                    val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = FAINT }
                    while (dx < stop) { ci.drawCircle(dx, y - dp(2f), dp(0.7f), dot); dx += dp(4f) }
                }
                // Match the XML row in display pixels, even when masks use reduced resolution.
                val start = ((tape.bottom + axisH + dp(if (earlier) 25f else 10f)) / screenScale).roundToInt()
                val room = (H / screenScale).roundToInt() - start - (pad / screenScale).roundToInt()
                val rowsHeight = room / rowPx * rowPx
                if (rowsHeight > 0) {
                    if (earlier) ca.text("EARLIER COMMITS", pad, tape.bottom + axisH + dp(18f), caps(8.5f, color = Color.WHITE))
                    val y = start + (room - rowsHeight) / 2
                    list = RectF(pad - dp(4f), y * screenScale, W - pad + dp(4f), (y + rowsHeight) * screenScale)
                }
                hero = RectF(0f, syncRect.bottom, lx - dp(8f), tape.top - dp(6f))
            }
        }
        return Art(paper, ink, accent, Geo(kind, w, h, days, tape, hero, syncRect, list, texts, number))
    }

    private class Row(val label: String, val value: String, val delta: String? = null)

    private fun ledger(a: Activity?): List<Row> {
        if (a == null || !a.known(a.today)) return listOf(Row("7 DAYS", "—"), Row("30 DAYS", "—"), Row("STREAK", "—"))
        val wk = a.week
        val d = wk.percent?.let { (if (it >= 0) "+" else "−") + abs(it) + "%" }
        val s = a.streak
        return listOf(
            Row("7 DAYS", if (a.covers(7)) wk.thisWeek.toString() else "—", d),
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
