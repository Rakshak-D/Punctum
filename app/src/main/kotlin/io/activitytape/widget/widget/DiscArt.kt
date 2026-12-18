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

/** Which picture of the same activity a widget draws. Each design is its own launcher entry, so each widget keeps its own. */
enum class Design { TAPE, DISC }

private val DAYLINE = DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH)
private val HM = DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH).withZone(Ist.ZONE)

/** Where on the 24-hour dial a minute of the day sits: midnight at the top, noon at the bottom, clockwise, as on a 24-hour watch. */
fun dialAngle(minuteOfDay: Int): Double = minuteOfDay / 1440.0 * 2 * PI

internal const val WIDGET_HISTORY = 30

/** Radii in mask pixels. Include ink and the selection stroke in the clearance. */
internal class Reel(outer: Float, density: Float, strip: Boolean) {
    val edge = outer - 4f * density
    val hub = if (strip) 6f * density else max(17f * density, outer * 0.36f)
    private val space = (edge - hub - 3f * density).coerceAtLeast(0f)
    val count = (1 + (space / (6.5f * density)).toInt()).coerceAtMost(WIDGET_HISTORY)
    val pitch = if (count > 1) space / (count - 1) else 6.5f * density
    val hole = min(1.85f * density, pitch * 0.25f)
    fun radius(index: Int) = edge - (count - 1 - index) * pitch
}

internal data class Slot(val start: Int, val span: Int, val count: Int)

/** Join minutes closer than a punch diameter, cutting the circular sequence at a real gap. */
internal fun slots(minutes: List<Int>, radius: Float, clearance: Float): List<Slot> {
    if (minutes.isEmpty()) return emptyList()
    val times = minutes.sorted()
    val gap = 1440 * asin((clearance / (2 * radius)).coerceIn(0f, 1f)) / PI
    val result = ArrayList<Slot>()
    var start = 0
    for (i in 1..times.size) {
        if (i == times.size || times[i] - times[i - 1] > gap) {
            result += Slot(times[start], times[i - 1] - times[start], i - start)
            start = i
        }
    }
    if (1440 + times.first() - times.last() <= gap) {
        val last = result.removeAt(result.lastIndex)
        if (result.isEmpty()) return listOf(last.copy(span = 1440))
        val first = result.first()
        result[0] = Slot(last.start, 1440 + first.start + first.span - last.start, first.count + last.count)
    }
    return result
}

/** Each day is a groove. Preserve the minute endpoints of bursts and the exact count in the hub. */
class DiscArt(context: Context, private val density: Float, fontScale: Float) {
    private val rowPx = context.resources.getDimensionPixelSize(R.dimen.commit_row_height)
    private val screenScale = density / context.resources.displayMetrics.density
    private val fs = min(fontScale, 1.3f)
    private val display: Typeface = context.resources.getFont(R.font.fraunces)
    private val mono: Typeface = context.resources.getFont(R.font.jetbrains_mono)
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
        val W = w.toFloat(); val H = h.toFloat()
        val a = m.activity; val noData = a == null

        val texts = ArrayList<RectF>()
        fun Canvas.text(s: String, x: Float, y: Float, p: Paint): RectF {
            val b = Rect(); p.getTextBounds(s, 0, s.length, b)
            val left = when (requireNotNull(p.textAlign)) { Paint.Align.LEFT -> x; Paint.Align.CENTER -> x - p.measureText(s) / 2; Paint.Align.RIGHT -> x - p.measureText(s) }
            drawText(s, x, y, p)
            return RectF(left + b.left, y + b.top, left + b.right, y + b.bottom).also { if (s.isNotEmpty()) texts += it }
        }
        fun fit(paint: Paint, s: String, maxW: Float) = paint.apply { val tw = measureText(s); if (tw > maxW && tw > 0) textSize *= maxW / tw }

        // ---------- where the pieces go ----------
        val pad = dp(if (kind == Kind.STRIP || kind == Kind.SMALL) 10f else 14f)
        val box: RectF; var panel: RectF? = null; var bar: RectF? = null
        when (kind) {
            Kind.STRIP -> { val d = min(H - 2 * pad, W * 0.38f); box = RectF(pad, pad, pad + d, pad + d); panel = RectF(box.right + dp(10f), pad, W - pad, H - pad) }
            Kind.SMALL -> {
                val barH = dp(24f)
                val avail = RectF(pad, pad, W - pad, H - pad - barH)
                val d = min(avail.width(), avail.height())
                box = RectF(avail.centerX() - d / 2, avail.centerY() - d / 2, avail.centerX() + d / 2, avail.centerY() + d / 2)
                bar = RectF(pad, H - pad - barH, W - pad, H - pad)
            }
            Kind.WIDE -> { val d = min(H - 2 * pad, W * 0.5f); box = RectF(pad, pad, pad + d, pad + d); panel = RectF(box.right + dp(14f), pad, W - pad, H - pad) }
            Kind.TALL -> { val d = min(min(dp(168f), W * 0.46f), H - 2 * pad); box = RectF(pad, pad, pad + d, pad + d); panel = RectF(box.right + dp(14f), pad, W - pad, box.bottom) }
        }

        // ---------- the disc ----------
        val cx = box.centerX(); val cy = box.centerY()
        val outer = box.width() / 2
        val reel = Reel(outer, density, kind == Kind.STRIP)
        val hub = reel.hub
        val n = reel.count
        val end = minOf(m.today, m.selected.plusDays(n - 1L))
        val days = (n - 1 downTo 0).map { end.minusDays(it.toLong()) }     // oldest first, like the tape
        fun ring(i: Int) = reel.radius(i)
        val groove = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = max(dp(0.6f), 1f); color = Color.argb(46, 255, 255, 255) }
        val dash = Paint(groove).apply { pathEffect = DashPathEffect(floatArrayOf(dp(1.6f), dp(2.6f)), 0f); color = Color.argb(70, 255, 255, 255) }
        val strong = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = dp(1.2f); color = Color.argb(150, 255, 255, 255) }
        val sel = days.indexOf(m.selected)
        val todayIx = days.indexOf(m.today)
        for (i in days.indices) {
            val d = days[i]
            val unread = a != null && !a.known(d) && a.count(d) == 0
            val weekend = d.dayOfWeek.value >= 6
            when {
                unread || noData -> ci.drawCircle(cx, cy, ring(i), dash)
                i == todayIx -> ci.drawCircle(cx, cy, ring(i), strong)
                else -> ci.drawCircle(cx, cy, ring(i), if (weekend) Paint(groove).apply { color = Color.argb(84, 255, 255, 255) } else groove)
            }
        }
        // Four short hour marks outside the punches.
        val tick = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = max(dp(0.9f), 1f); color = Color.argb(120, 255, 255, 255) }
        for (hr in 0 until 24 step 6) {
            val t = dialAngle(hr * 60); val s = sin(t).toFloat(); val c = cos(t).toFloat()
            val r0 = outer - dp(if (hr % 12 == 0) 1.6f else 1f); val r1 = outer
            ci.drawLine(cx + r0 * s, cy - r0 * c, cx + r1 * s, cy - r1 * c, tick)
        }
        val selectedInk = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
        val outline = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(155, 255, 255, 255) }
        val erase = Paint(punch)
        for (i in days.indices) {
            val radius = ring(i)
            val day = a?.day(days[i]) ?: continue
            if (i == sel) {
                val line = if (a.known(days[i])) strong else dash
                ca.drawCircle(cx, cy, radius, Paint(line).apply { color = Color.WHITE; strokeWidth = dp(1f) })
            }
            val rim = reel.hole + dp(0.55f)
            val bursts = slots(day.commits.map { Ist.minuteOfDay(it.epochMs) }, radius, 2 * rim + dp(0.65f))
            for (slot in bursts) {
                fun mark(canvas: Canvas, paint: Paint, width: Float) {
                    if (slot.span == 0) {
                        val angle = dialAngle(slot.start)
                        paint.style = Paint.Style.FILL
                        canvas.drawCircle(cx + radius * sin(angle).toFloat(), cy - radius * cos(angle).toFloat(), width, paint)
                    } else {
                        paint.style = Paint.Style.STROKE
                        paint.strokeCap = Paint.Cap.ROUND
                        paint.strokeWidth = 2 * width
                        canvas.drawArc(cx - radius, cy - radius, cx + radius, cy + radius,
                            slot.start / 4f - 90f, slot.span / 4f, false, paint)
                    }
                }
                mark(cp, punch, reel.hole)
                mark(ci, outline, rim)
                mark(ci, erase, reel.hole)
                if (i == sel) mark(ca, selectedInk, reel.hole)
            }
        }

        // ---------- the number ----------
        val numText = a?.countLabel(m.selected) ?: "—"
        val count = m.count
        val numberInHub = kind != Kind.STRIP
        var number = RectF()
        fun numeral(x: Float, centreY: Float, maxW: Float, maxH: Float, align: Paint.Align): RectF {
            val weight = if (noData || count == 0) 300 else 560
            val p = type(1f, display, align, variation = "'wght' $weight, 'opsz' 144, 'SOFT' 100, 'WONK' 0")
            var size = maxH / 0.70f
            p.textSize = size
            val b = Rect(); p.getTextBounds(numText, 0, numText.length, b)
            if (b.width() > maxW) { size *= maxW / b.width(); p.textSize = size; p.getTextBounds(numText, 0, numText.length, b) }
            val base = centreY - b.exactCenterY()
            return ci.text(numText, x, base, p).also { number = it }
        }
        if (numberInHub) numeral(cx, cy, hub * 1.5f, hub * 1.1f, Paint.Align.CENTER)

        // ---------- words and controls ----------
        val commitUnit = if (numText == "1") "COMMIT" else "COMMITS"
        val caption = if (m.needsAccount) "NO ACCOUNT" else if (noData) "NO DATA YET" else if (!a.known(m.selected)) "INCOMPLETE" else if (m.isToday) "$commitUnit TODAY" else commitUnit
        fun dateWord(p: Paint, maxW: Float, todayWord: Boolean = false): String {
            val full = m.selected.format(DAYLINE).uppercase(Locale.ENGLISH)
            if (todayWord && m.isToday) return if (p.measureText("TODAY") <= maxW) "TODAY" else ""
            val short = "${m.selected.dayOfMonth} ${m.selected.month.getDisplayName(java.time.format.TextStyle.SHORT, Locale.ENGLISH).uppercase()}"
            return when { p.measureText(full) <= maxW -> full; p.measureText(short) <= maxW -> short; else -> "${m.selected.dayOfMonth}" }
        }
        val stale = !noData && Ist.day(m.fetchedMs) != m.today
        fun syncText() = when {
            m.loading -> "SYNCING"
            m.needsAccount -> "SET UP"
            noData && m.error.isNotEmpty() -> "RETRY"
            noData -> "LOAD"
            m.error.isNotEmpty() -> "RETRY"
            a.snapshot.partial -> "PARTIAL"
            else -> whenLabel(Ist.day(m.fetchedMs), m.today).let { d -> (if (d.isEmpty()) "" else "$d ") + HM.format(Instant.ofEpochMilli(m.fetchedMs)) }
        }
        val shout = m.loading || m.error.isNotEmpty() || noData || stale || a.snapshot.partial
        fun drawRefresh(cx0: Float, cy0: Float, r: Float) {
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = Color.WHITE; strokeWidth = dp(1.4f); strokeCap = Paint.Cap.ROUND }
            ca.drawArc(RectF(cx0 - r, cy0 - r, cx0 + r, cy0 + r), -60f, 290f, false, p)
            val ang = Math.toRadians(230.0); val ex = cx0 + r * cos(ang).toFloat(); val ey = cy0 + r * sin(ang).toFloat()
            ca.drawPath(Path().apply { moveTo(ex - dp(3.2f), ey - dp(0.6f)); lineTo(ex + dp(1.2f), ey - dp(3.4f)); lineTo(ex + dp(1.8f), ey + dp(1.6f)); close() }, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE })
        }
        /** The sync control: a refresh icon, and its word when something is worth saying. [right] edge-aligns it. */
        fun sync(rightX: Float, baseline: Float, withWord: Boolean, maxW: Float): RectF {
            val word = if (withWord && shout) syncText() else ""
            val ic = dp(10f)
            val lp = fit(caps(9f, Paint.Align.RIGHT, if (!m.loading && (m.error.isNotEmpty() || noData)) Color.WHITE else SOFT), word, maxW - ic - dp(6f))
            val tw = if (word.isEmpty()) 0f else lp.measureText(word)
            val iconCx = rightX - (if (tw > 0) tw + dp(6f) else 0f) - ic / 2
            if (word.isNotEmpty()) ((if (!m.loading && (m.error.isNotEmpty() || noData)) ca else ci)).text(word, rightX, baseline, lp)
            if (!m.loading) drawRefresh(iconCx, baseline - dp(3.4f), ic / 2)
            val left = iconCx - ic / 2 - dp(14f); val right = rightX + dp(12f)
            return RectF(max(0f, left), max(0f, baseline - dp(24f)), min(W, right), baseline + dp(12f))
        }
        fun chevron(x: Float, cyc: Float, dir: Int, enabled: Boolean) {
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND; strokeWidth = dp(1.6f); color = if (enabled) Color.WHITE else Color.argb(70, 255, 255, 255) }
            val s = dp(4.2f)
            val path = Path().apply { moveTo(x - dir * s * 0.5f, cyc - s); lineTo(x + dir * s * 0.5f, cyc); lineTo(x - dir * s * 0.5f, cyc + s) }
            (if (enabled) ca else ci).drawPath(path, p)
        }
        val canPrev = m.selected > m.today.minusDays(WIDGET_HISTORY - 1L)
        val canNext = m.selected < m.today

        var hero = RectF(cx - hub - dp(6f), cy - hub - dp(6f), cx + hub + dp(6f), cy + hub + dp(6f))
        var syncRect: RectF? = null; var prev: RectF? = null; var next: RectF? = null; var home: RectF? = null; var list: RectF? = null
        val minTap = if (kind == Kind.SMALL) dp(30f) else dp(40f)

        /** ‹ [label] › along [r]'s bottom, with the label's room reported so a longer one can give way. */
        fun controls(r: RectF) {
            // With nothing indexed there is nothing to step through; and a row too narrow for two touchable arrows has none.
            val tap = min(minTap, r.width() / 2f - dp(1f))
            if (noData || tap < dp(24f) || r.height() < dp(24f)) return
            val cyc = r.centerY()
            prev = RectF(r.left, r.top, r.left + tap, r.bottom).also { chevron(it.centerX(), cyc, -1, canPrev) }
            next = RectF(r.right - tap, r.top, r.right, r.bottom).also { chevron(it.centerX(), cyc, 1, canNext) }
            val room = r.width() - 2 * tap - dp(6f)
            val base = cyc + sp(3.2f)
            if (!m.isToday && !noData) {
                // reading an earlier day: its date, then today's count so the present is never out of sight
                val tl = caps(8.5f, Paint.Align.LEFT, Color.WHITE); val nl = caps(8.5f)
                val todayText = "TODAY ${a.countLabel(m.today)}"
                var date = dateWord(tl, room); if (date.isNotEmpty() && tl.measureText(date) + nl.measureText("  ·  $todayText") > room) date = ""
                var text = todayText
                if (nl.measureText(todayText) > room) text = a.countLabel(m.today)
                val dw = if (date.isEmpty()) 0f else tl.measureText(date); val gap = if (date.isEmpty()) 0f else nl.measureText("  ·  ")
                val total = dw + gap + nl.measureText(text)
                if (total <= room) {
                    var x = r.centerX() - total / 2
                    if (date.isNotEmpty()) { ca.text(date, x, base, tl); x += dw; ci.text("  ·  ", x, base, nl); x += gap }
                    ci.text(text, x, base, nl)
                }
                if (room >= dp(24f)) home = RectF(r.left + tap, r.top, r.right - tap, r.bottom)
            } else if (kind == Kind.SMALL && !noData) {
                val lp = caps(8.5f, Paint.Align.CENTER)
                if (lp.measureText("TODAY") <= room) ci.text("TODAY", r.centerX(), base, lp)
            }
        }

        when (kind) {
            Kind.SMALL -> {
                val b = bar!!
                syncRect = sync(W - pad, pad + sp(9f), false, dp(60f))
                controls(b)
            }
            Kind.STRIP -> {
                val p = panel!!
                if (!numberInHub) {
                    val nr = numeral(p.left, p.centerY() + sp(2f), p.width() * 0.46f, H * 0.42f, Paint.Align.LEFT)
                    hero = RectF(0f, 0f, p.left + nr.width() + dp(10f), H)
                }
                val line = caps(8f, Paint.Align.LEFT, if (m.isToday) SOFT else Color.WHITE)
                val lx = number.right + dp(8f)
                val room = p.right - lx - dp(16f)
                val label = dateWord(line, room, todayWord = true).takeIf { line.measureText(it) <= room }.orEmpty()
                if (label.isNotEmpty()) (if (m.isToday) ci else ca).text(label, lx, p.top + sp(8f), line)
                syncRect = sync(W - pad, p.top + sp(9f), false, dp(60f))
                // stepping sits to the right of the number
                val bx = RectF(max(lx + dp(4f), W - pad - 2 * minTap - dp(6f)), max(p.top + dp(14f), p.bottom - dp(34f)), W - pad, p.bottom)
                controls(bx)
            }
            Kind.WIDE, Kind.TALL -> {
                val p = panel!!
                val base = p.top + sp(9.5f)
                syncRect = sync(p.right, base, true, p.width() * 0.6f)
                val dl = caps(9.5f, Paint.Align.LEFT, if (m.isToday) SOFT else Color.WHITE)
                val dw = dateWord(dl, max(dp(18f), syncRect.left - p.left + dp(8f)))
                if (dw.isNotEmpty()) (if (m.isToday) ci else ca).text(dw, p.left, base, dl)
                val capP = fit(caps(8.5f), caption, p.width())
                ci.text(caption, p.left, base + sp(15f), capP)
                // the ledger: today first when reading another day, otherwise the week, the month and the streak
                val rows: List<Pair<String, String>> = when {
                    a == null || !a.known(a.today) -> listOf("7 DAYS" to "—", "30 DAYS" to "—", "STREAK" to "—")
                    !m.isToday -> {
                        val day = a.day(m.selected); val known = a.known(m.selected)
                        fun reading(k: Int) = if (known) "$k" else if (k > 0) "$k+" else "—"
                        listOf("TODAY" to a.countLabel(m.today), "REPOS" to reading(day.commits.distinctBy { it.repo }.size), "SLOTS" to reading(day.commits.map { trackOf(it.hour) }.toSet().size))
                    }
                    else -> {
                        val s = a.streak
                        listOf("7 DAYS" to (if (a.covers(7)) a.week.thisWeek.toString() else "—"),
                            (if (a.covers(30)) "30 DAYS" else "${a.coverageDays} DAYS") to a.sum(min(30, a.coverageDays)).toString(),
                            "STREAK" to (if (s.current == 0) "0d" else "${s.current}d${if (s.capped) "+" else ""}"))
                    }
                }
                val ctrlH = dp(34f)
                val top = base + sp(26f)
                val fits = ((p.bottom - ctrlH - top) / sp(17f)).toInt().coerceIn(0, 3)
                val lab = caps(8.5f)
                val vp = type(sp(15f), display, Paint.Align.RIGHT, variation = "'wght' 480, 'opsz' 24, 'SOFT' 100, 'WONK' 0")
                val shrink = min(1f, rows.minOf { (p.width() - dp(6f)) / (lab.measureText(it.first) + vp.measureText(it.second) + dp(10f)) })
                lab.textSize *= shrink; vp.textSize *= shrink
                rows.take(fits).forEachIndexed { i, (l, v) ->
                    val y = top + sp(17f) * (i + 0.74f)
                    ci.text(l, p.left, y, lab); ci.text(v, p.right, y, vp)
                    val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = FAINT }
                    var dx = p.left + lab.measureText(l) + dp(6f); val stop = p.right - vp.measureText(v) - dp(6f)
                    while (dx < stop) { ci.drawCircle(dx, y - dp(2f), dp(0.7f), dot); dx += dp(4f) }
                }
                controls(RectF(p.left, p.bottom - ctrlH, p.right, p.bottom))
                if (kind == Kind.TALL) {
                    // Match the XML row in display pixels, even when masks use reduced resolution.
                    val start = ((box.bottom + dp(12f)) / screenScale).roundToInt()
                    val room = (H / screenScale).roundToInt() - start - (pad / screenScale).roundToInt()
                    val rowsHeight = room / rowPx * rowPx
                    if (rowsHeight > 0) {
                        val y = start + (room - rowsHeight) / 2
                        list = RectF(pad - dp(4f), y * screenScale, W - pad + dp(4f), (y + rowsHeight) * screenScale)
                    }
                }
            }
        }
        return Art(paper, ink, accent, Geo(kind, w, h, days, box, hero, syncRect, list, texts, number, prev, next, home, Design.DISC))
    }
}
