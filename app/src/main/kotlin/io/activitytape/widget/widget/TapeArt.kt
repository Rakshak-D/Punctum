package io.activitytape.widget.widget

import android.content.Context
import android.graphics.*
import io.activitytape.widget.domain.*
import io.activitytape.widget.domain.Point
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.*

private val MONTH = DateTimeFormatter.ofPattern("MMM", Locale.ENGLISH)

/**
 * The last weeks as a punched tape. Its holes are real: they are cut out of the sheet, and the wallpaper is what is seen
 * through them. The column being read is plugged with ink, and a day's point carries the spot colour.
 */
class TapeArt(private val context: Context, private val density: Float, private val fontScale: Float) {

    fun render(kind: Kind, wDp: Float, hDp: Float, m: WidgetModel): Art {
        val p = Plate(context, density, fontScale, wDp, hDp); p.sheet()
        val W = p.W; val H = p.H; val a = m.activity
        fun dp(v: Float) = p.dp(v)
        val pad = dp(if (kind == Kind.SMALL || kind == Kind.STRIP) 14f else 17f)
        val axisH = p.sp(15f)

        // ---------- geometry per composition ----------
        val leftZone = when (kind) { Kind.STRIP -> W * 0.25f; Kind.WIDE -> min(dp(112f), W * 0.32f); else -> 0f }
        val tapeL = pad + (if (leftZone > 0) leftZone + dp(10f) else 0f)
        val tapeR = W - pad
        val earlier = kind == Kind.TALL && a?.isQuiet(m.selected) == true && a.latestBefore(m.selected, 1).isNotEmpty()
        val squat = kind == Kind.SMALL && H < dp(150f)       // no room for a month axis or a label under the number
        val tape = when (kind) {
            Kind.STRIP -> RectF(tapeL, pad, tapeR, H - pad)
            Kind.WIDE -> RectF(tapeL, pad + dp(2f), tapeR, H - pad - axisH)
            Kind.SMALL -> { val b = if (squat) H - pad else H - pad - axisH + dp(2f); RectF(tapeL, b - (if (squat) min(dp(40f), H * 0.28f) else dp(42f)), tapeR, b) }
            Kind.TALL -> { val top = pad + dp(108f); RectF(tapeL, top, tapeR, top + min(dp(if (earlier) 61f else 76f), H - top - axisH - dp(6f))) }
        }
        val cols = min(WIDGET_HISTORY, max(10, (tape.width() / dp(8.5f)).toInt()))
        val end = minOf(m.today, m.selected.plusDays(cols - 1L))      // the selected column stays on the paper even after a resize
        val days = (cols - 1 downTo 0).map { end.minusDays(it.toLong()) }
        val colW = tape.width() / cols; val rowH = tape.height() / TRACKS
        fun cx(i: Int) = tape.left + colW * (i + 0.5f)
        fun cy(t: Int) = tape.top + rowH * (t + 0.5f)
        val unit = min(colW, rowH)
        fun size(n: Int) = unit * (0.26f + 0.16f * min(1f, (n - 1) / 3f))

        // ---------- the tape ----------
        val sheet = p.on(Layer.SHEET); val ink = p.on(Layer.INK)
        // Keeps a hole legible when the wallpaper behind it matches the paper. It runs round the outside, so the hole stays open however small it is.
        val rimW = min(dp(1f), unit * 0.14f); val rim = p.pen(rimW, 0.55f)
        val fine = p.fill(0.36f); val solid = p.fill()
        val sel = days.indexOf(m.selected)
        for (i in 0 until cols) {
            val d = days[i]
            if (d.dayOfWeek.value >= 6) ink.drawCircle(cx(i), tape.top - dp(3f), min(colW * 0.26f, dp(1.1f)), p.fill(0.6f))
            if (d.dayOfWeek.value == 1) { val x = tape.left + colW * i; val notch = p.pen(dp(1f), 0.7f); ink.drawLine(x, tape.top - dp(4.5f), x, tape.top - dp(1.5f), notch); ink.drawLine(x, tape.bottom + dp(1.5f), x, tape.bottom + dp(4.5f), notch) }
            // A day that has not been read yet is a dashed strip, never a run of empty pricks: unread is not the same as quiet.
            if (a == null || (!a.known(d) && a.count(d) == 0)) { ink.drawLine(cx(i), tape.top + rowH * 0.3f, cx(i), tape.bottom - rowH * 0.3f, p.pen(dp(1f), 0.42f).apply { pathEffect = DashPathEffect(floatArrayOf(dp(2f), dp(3.4f)), 0f) }); continue }
            val day = a.day(d)
            for (t in 0 until TRACKS) {
                val n = day.perTrack[t]; val y = cy(t)
                if (n == 0) { ink.drawCircle(cx(i), y, if (i == sel) max(dp(1.1f), unit * 0.13f) else max(dp(0.7f), unit * 0.07f), if (i == sel) solid else fine); continue }
                if (i == sel) ink.drawCircle(cx(i), y, size(n) + dp(0.5f), solid)
                else { sheet.drawCircle(cx(i), y, size(n), p.punch); ink.drawCircle(cx(i), y, min(size(n), unit * 0.5f - rimW) + rimW / 2, rim) }
            }
            m.points[d]?.let { pt ->
                val y = cy(trackOf(Ist.hour(pt.epochMs))); val r = max(unit * 0.42f, dp(2f))
                ink.drawCircle(cx(i), y, r + dp(0.6f), solid); p.on(Layer.SPOT).drawCircle(cx(i), y, r * 0.62f, solid)
            }
        }
        if (sel >= 0) {      // two pawls close on the column being read
            val ph = dp(4.4f); val half = ph * 0.8f; val gap = dp(1.6f)
            for ((edge, dir) in listOf(tape.top - gap to -1f, tape.bottom + gap to 1f))
                ink.drawPath(Path().apply { moveTo(cx(sel), edge); lineTo(cx(sel) - half, edge + dir * ph); lineTo(cx(sel) + half, edge + dir * ph); close() }, solid)
        }
        a?.latest?.let { c ->      // a commit under three hours old still has a ring round it
            val i = days.indexOf(c.day)
            if (i >= 0 && m.nowMs - c.epochMs in 0 until 3 * 3_600_000L) ink.drawCircle(cx(i), cy(trackOf(c.hour)), unit * 0.70f, p.pen(dp(1.2f)))
        }
        if (kind != Kind.STRIP && !squat) {
            val endText = if (m.isToday || a == null) "Today" else "Today ${a.countLabel(m.today)}"
            val lp = p.type(11f, 560, 0.92f); val ep = p.type(11f, if (m.isToday) 560 else 720, 0.96f, Paint.Align.RIGHT)
            val base = tape.bottom + p.sp(14f); val room = tape.right - ep.measureText(endText) - dp(10f)
            val ticks = ArrayList<Pair<Float, String>>()
            for (i in 0 until cols) { val d = days[i]; if (d.dayOfMonth == 1) ticks += (tape.left + colW * i) to d.format(MONTH) else if (i == 0) ticks += tape.left to "${d.dayOfMonth} ${d.format(MONTH)}" }
            if (ticks.size > 1 && ticks[1].first - ticks[0].first < dp(64f) && days[0].dayOfMonth != 1) ticks.removeAt(0)
            for ((x, label) in ticks) if (x + lp.measureText(label) <= room) p.text(Layer.INK, label, x, base, lp)
            p.text(Layer.INK, endText, tape.right, base, ep)
        }

        // ---------- words, number and controls ----------
        val word = when { m.needsAccount -> "no account"; a == null -> "not read yet"; !a.known(m.selected) -> "so far"; m.label == "1" -> "commit"; else -> "commits" }
        fun date(baseline: Float, maxW: Float, x: Float = pad) {
            val t = p.type(13f, 640)
            val s = listOf(if (m.isToday) "Today" else dateline(m.selected), "${m.selected.dayOfMonth} ${m.selected.format(MONTH)}").firstOrNull { t.measureText(it) <= maxW } ?: return
            p.text(Layer.INK, s, x, baseline, t)
        }
        fun syncWidth(always: Boolean) = m.status(always).let { if (it.isEmpty()) 0f else p.type(12f).measureText(it) + dp(6f) } + dp(16f)
        /** The refresh glyph, and its word when there is one. Its touch area reaches the nearest edges. */
        fun sync(x: Float, baseline: Float, right: Boolean, always: Boolean, maxW: Float, bare: Boolean = false): RectF {
            val said = if (bare) "" else m.status(always); val g = dp(16f); val y = baseline - p.sp(4.4f)
            val t = p.fit(p.type(12f, if (m.wrong || m.stale) 720 else 560, align = if (right) Paint.Align.RIGHT else Paint.Align.LEFT), said, max(dp(12f), maxW - g - dp(6f)))
            val tw = if (said.isEmpty()) 0f else t.measureText(said) + dp(6f)
            val gx = if (right) x - tw - g / 2 else x + g / 2
            if (said.isNotEmpty()) p.text(Layer.INK, said, if (right) x else x + g + dp(6f), baseline, t)
            p.refresh(Layer.INK, gx, y, g, m.loading)
            return if (right) RectF(max(0f, gx - g / 2 - dp(14f)), max(0f, y - dp(24f)), min(W, x + pad), y + dp(24f)) else RectF(0f, y - dp(17f), min(W, x + g + tw + dp(14f)), min(H, y + dp(24f)))
        }

        var number: RectF; var hero: RectF; var syncRect: RectF? = null; var list: RectF? = null
        when (kind) {
            Kind.STRIP -> {
                val t = p.type(11f, 620); val said = m.status().ifEmpty { if (m.isToday) "Today" else "${m.selected.dayOfMonth} ${m.selected.format(MONTH)}" }
                p.text(Layer.INK, said, pad, pad + p.sp(8f), p.fit(t, said, leftZone))
                val top = pad + p.sp(14f); number = p.number(Layer.INK, m.label, pad, top, max(dp(12f), H - pad - top), leftZone)
                hero = RectF(0f, 0f, tapeL - dp(4f), H)
            }
            Kind.SMALL -> {
                val base = pad + p.sp(10f)
                val bottom = if (squat) tape.top - dp(9f) else tape.top - p.sp(12f) - dp(12f)
                val t = p.type(12.5f, 600)
                if (squat && bottom - base - dp(9f) < dp(22f)) {
                    // Too low for a line above the figure: the figure takes the whole height and the words stand beside it.
                    number = p.number(Layer.INK, m.label, pad, pad, bottom - pad, W * 0.46f)
                    syncRect = sync(W - pad, base, true, false, 0f, bare = true)
                    val x = number.right + dp(9f)
                    date(base, W - pad - dp(26f) - x, x)
                    listOf(m.status(), word).firstOrNull { it.isNotEmpty() && t.measureText(it) <= W - pad - x }?.let { p.text(Layer.INK, it, x, bottom, t) }
                    hero = RectF(0f, 0f, syncRect.left, tape.top - dp(4f))
                } else {
                    date(base, W - 2 * pad - syncWidth(false) - dp(12f))
                    syncRect = sync(W - pad, base, true, false, W * 0.6f)
                    number = p.number(Layer.INK, m.label, pad, base + dp(9f), bottom - base - dp(9f), W * 0.62f)
                    if (squat) { if (number.right + dp(8f) + t.measureText(word) <= W - pad) p.text(Layer.INK, word, number.right + dp(8f), bottom, t) }
                    else p.text(Layer.INK, word, pad, bottom + p.sp(14f), p.fit(t, word, W - 2 * pad))
                    hero = RectF(0f, syncRect.bottom, W, tape.top - dp(4f))
                }
            }
            Kind.WIDE -> {
                val base = pad + p.sp(10f); date(base, leftZone)
                val low = H < dp(130f)                 // too low for a line of its own, so refresh becomes a bare glyph by the word
                val foot = H - pad
                val wordBase = if (low) foot else foot - p.sp(22f)
                val top = base + dp(9f); number = p.number(Layer.INK, m.label, pad, top, max(dp(14f), wordBase - p.sp(14f) - top), leftZone)
                val t = p.type(12.5f, 600)
                if (low) { p.text(Layer.INK, word, pad, wordBase, p.fit(t, word, leftZone - dp(22f))); syncRect = RectF(pad + leftZone - dp(34f), H - dp(44f), tapeL - dp(2f), H); p.refresh(Layer.INK, pad + leftZone - dp(9f), wordBase - p.sp(4.4f), dp(16f), m.loading) }
                else { p.text(Layer.INK, word, pad, wordBase, p.fit(t, word, leftZone)); syncRect = sync(pad, foot, false, true, leftZone) }
                hero = RectF(0f, 0f, tapeL - dp(4f), syncRect.top)
            }
            Kind.TALL -> {
                val base = pad + p.sp(10f)
                date(base, W - 2 * pad - syncWidth(true) - dp(12f)); syncRect = sync(W - pad, base, true, true, W * 0.6f)
                val top = base + dp(14f); val wordBase = tape.top - dp(14f)
                number = p.number(Layer.INK, m.label, pad, top, wordBase - p.sp(15f) - top, W * 0.36f)
                p.text(Layer.INK, word, pad, wordBase, p.fit(p.type(12.5f, 600), word, W * 0.36f))
                // Beside the number: the point of the day once there is one, and the longer view until then.
                val lx = pad + W * 0.40f; val rx = W - pad
                val pt = m.point
                if (pt != null) {
                    p.text(Layer.INK, if (m.isToday) "The point" else "The point then", lx, top + p.sp(9f), p.type(12f, 560, 0.94f))
                    p.paragraph(Layer.INK, pt.message.ifEmpty { "(no message)" }, RectF(lx, top + p.sp(14f), rx, tape.top - dp(9f)), p.type(16f, 740), 3)
                } else {
                    val rows = view(a, m); val gap = (wordBase - top) / 3f
                    val lab = p.type(13f, 540, 0.94f); val vp = p.type(16f, 740, align = Paint.Align.RIGHT)
                    val shrink = min(1f, rows.minOf { (rx - lx - dp(8f)) / (lab.measureText(it.first) + vp.measureText(it.second)) }); lab.textSize *= shrink; vp.textSize *= shrink
                    rows.forEachIndexed { i, (l, v) -> val y = top + gap * (i + 1) - (gap - p.sp(12f)) / 2; p.text(Layer.INK, l, lx, y, lab); p.text(Layer.INK, v, rx, y, vp) }
                }
                val under = tape.bottom + axisH + dp(if (earlier) 26f else 10f)
                list = p.rows(under, pad)
                if (earlier && list != null) p.text(Layer.INK, "Before that", pad, tape.bottom + axisH + dp(20f), p.type(13f, 700))
                hero = RectF(0f, syncRect.bottom, lx - dp(8f), tape.top - dp(6f))
            }
        }
        return p.art(Geo(kind, Design.TAPE, p.w, p.h, days, tape, hero, syncRect, list, p.texts, number, spin = p.spin))
    }

    private fun view(a: Activity?, m: WidgetModel): List<Pair<String, String>> = when {
        a == null || !a.known(a.today) -> listOf("7 days" to "—", "30 days" to "—", "In a row" to "—")
        !m.isToday -> {
            val day = a.day(m.selected); val known = a.known(m.selected)
            fun reading(n: Int) = if (known) "$n" else if (n > 0) "$n+" else "—"
            listOf("Today" to a.countLabel(m.today), "Repositories" to reading(day.commits.distinctBy { it.repo }.size), "Watches" to reading(day.mask.countOneBits()))
        }
        else -> a.streak.let { s -> listOf("7 days" to (if (a.covers(7)) a.week.thisWeek.toString() else "—"), (if (a.covers(30)) "30 days" else dayCount(a.coverageDays)) to a.sum(min(30, a.coverageDays)).toString(),
            "In a row" to "${s.current}${if (s.capped) "+" else ""}") }
    }
}
