package io.activitytape.widget.widget

import android.content.Context
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.RectF
import io.activitytape.widget.art.Rosette
import io.activitytape.widget.domain.*
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * One day as a disc, the same face the app turns. Midnight is at the top and the hours run clockwise. The smallest one is the
 * disc itself, lying on the wallpaper; larger ones lay it on a sheet, with the day's question and its commits.
 */
class DiscArt(private val context: Context, private val density: Float, private val fontScale: Float) {

    fun render(kind: Kind, wDp: Float, hDp: Float, m: WidgetModel): Art {
        val p = Plate(context, density, fontScale, wDp, hDp)
        return when (kind) { Kind.STRIP -> strip(p, m); Kind.SMALL -> small(p, m); else -> sheet(p, kind, m) }
    }

    /** What the hub says under the number. */
    private fun word(m: WidgetModel): String = when {
        m.needsAccount -> "set up"; m.loading && m.activity == null -> "reading"; m.activity == null -> if (m.error.isNotEmpty()) "try again" else "load"
        m.isToday -> if (m.stale) whenLabel(Ist.day(m.fetchedMs), m.today) else "today"
        else -> "${m.selected.dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.ENGLISH)} ${m.selected.dayOfMonth}"
    }

    /** Draws the disc and returns where the number landed. */
    private fun face(p: Plate, r: Rosette, m: WidgetModel, word: String): RectF {
        p.on(Layer.BODY).drawCircle(r.cx, r.cy, r.radius, p.fill())
        val lit = p.on(Layer.LIT); val unread = !m.known && m.count == 0
        val until = if (m.isToday && !unread) Ist.minuteOfDay(m.nowMs).toFloat() else DAY_MINUTES.toFloat()
        if (unread) lit.drawCircle(r.cx, r.cy, (r.inner + r.outer) / 2, p.pen(p.dp(1.2f), 0.55f).apply { pathEffect = DashPathEffect(floatArrayOf(p.dp(2f), p.dp(5f)), 0f) })
        else for (q in Rosette.QUARTERS) if (q <= until) lit.drawCircle(r.x(q), r.y(q), max(p.dp(0.65f), r.radius * 0.0075f), p.fill(0.45f))
        val hole = max(p.dp(2f), r.radius * 0.046f)
        val commits = m.activity?.day(m.selected)?.commits.orEmpty()
        fun at(c: Commit) = Ist.minuteOfDay(c.epochMs).toFloat()
        for (c in commits) if (c.key != m.point?.key) { val x = r.x(at(c)); val y = r.y(at(c)); lit.drawCircle(x, y, hole + max(p.dp(0.6f), 1f), p.punch); lit.drawCircle(x, y, hole, p.fill()) }
        commits.firstOrNull { it.key == m.point?.key }?.let { c ->
            val x = r.x(at(c)); val y = r.y(at(c))
            lit.drawCircle(x, y, hole * 1.9f, p.punch)
            p.on(Layer.SPOT).drawCircle(x, y, hole * 1.75f, p.pen(max(p.dp(1.1f), hole * 0.3f))); p.on(Layer.SPOT).drawCircle(x, y, hole * 1.1f, p.fill())
        }
        val size = r.radius * 0.40f
        // The word has to lie wholly in the hub, clear of the holes; on the smallest discs the number has the hub to itself.
        val label = p.type(11.5f, 600, align = Paint.Align.CENTER); val spoken = hypot(label.measureText(word) / 2, size / 2 + p.sp(11.5f)) <= r.inner
        val top = r.cy - size / 2 - if (spoken) p.sp(5.5f) else 0f
        val number = p.number(Layer.LIT, m.label, r.cx, top, size, r.radius * 0.74f, centred = true)
        if (spoken) p.text(Layer.LIT, word, r.cx, top + size + p.sp(14f), label)
        return number
    }

    private fun canBack(m: WidgetModel) = m.activity != null && m.selected > m.today.minusDays(WIDGET_HISTORY - 1L)

    /** The disc alone, with its controls lying in the corners a circle leaves free. In a tall or a wide cell they stay by the disc. */
    private fun small(p: Plate, m: WidgetModel): Art {
        val s = p.dp(if (min(p.W, p.H) < p.dp(130f)) 12f else 15f)
        // As large as the corners allow, without touching what lies in them.
        val halfW = p.W / 2; val halfH = p.H / 2
        val reach = sqrt((halfW - s) * (halfW - s) + (halfH - s) * (halfH - s)) - s - p.dp(2.5f)
        val r = Rosette(halfW, halfH, min(min(halfW, halfH) - p.dp(1f), reach))
        val number = face(p, r, m, word(m))
        val away = r.radius + s + p.dp(2.5f)
        fun beside(across: Float) = sqrt(max(0f, away * away - across * across))
        val dx = if (p.W > p.H) min(halfW - s, beside(halfH - s)) else halfW - s; val dy = if (p.H > p.W) min(halfH - s, beside(halfW - s)) else halfH - s
        fun satellite(right: Boolean, low: Boolean, glyph: Char, layer: Layer = Layer.LIT): RectF {
            val x = if (right) halfW + dx else halfW - dx; val y = if (low) halfH + dy else halfH - dy
            p.on(Layer.BODY).drawCircle(x, y, s, p.fill())
            if (glyph == 'o') p.refresh(layer, x, y, s * 1.25f, m.loading) else p.glyph(layer, glyph, x, y, s * 1.35f)
            val t = max(p.dp(24f), min(p.dp(48f), min(p.W, p.H) * 0.30f))
            val l = if (right) x + s - t else x - s; val u = if (low) y + s - t else y - s
            return RectF(l, u, l + t, u + t)
        }
        val sync = satellite(right = true, low = false, 'o', if (m.wrong || m.stale) Layer.SPOT else Layer.LIT)
        val prev = if (canBack(m)) satellite(right = false, low = true, '<') else null
        val next = if (!m.isToday && m.activity != null) satellite(right = true, low = true, '>') else null
        val home = if (!m.isToday && m.activity != null) satellite(right = false, low = false, '|') else null
        val hub = r.radius * 0.72f
        return p.art(Geo(Kind.SMALL, Design.DISC, p.w, p.h, listOf(m.selected), RectF(r.cx - r.radius, r.cy - r.radius, r.cx + r.radius, r.cy + r.radius),
            RectF(r.cx - hub, r.cy - hub, r.cx + hub, r.cy + hub), sync, null, p.texts, number, prev, next, home, spin = p.spin))
    }

    /** Too low for a disc, so the day is unrolled: one line from midnight to midnight. */
    private fun strip(p: Plate, m: WidgetModel): Art {
        p.sheet()
        val pad = p.dp(14f); val a = m.activity
        val tall = min(p.H - 2 * pad, p.dp(44f)); val number = p.number(Layer.INK, m.label, pad, (p.H - tall) / 2, tall, p.W * 0.24f)
        // The narrowest strips give up some of the space around things so that the line itself can still be read.
        val slim = p.W < p.dp(150f); val tap = p.dp(if (slim) 30f else 40f)
        val sync = RectF(p.W - tap, 0f, p.W, p.H)
        p.refresh(Layer.INK, p.W - p.dp(if (slim) 18f else 22f), p.H / 2, p.dp(if (slim) 15f else 18f), m.loading)
        val left = max(number.right + p.dp(if (slim) 9f else 16f), pad + p.W * 0.20f); val right = p.W - tap - p.dp(if (slim) 1f else 8f)
        val roomy = p.H >= p.dp(56f)
        val y = if (roomy) p.H / 2 + p.sp(9f) else p.H / 2
        if (roomy) {
            val t = p.type(12.5f, 600)
            val said = if (m.status().isNotEmpty()) m.status() else if (m.isToday) "Today" else dateline(m.selected)
            if (t.measureText(said) <= right - left) p.text(Layer.INK, said, left, p.H / 2 - p.sp(6f), t)
        }
        val unread = a == null || (!m.known && m.count == 0)
        if (unread) p.on(Layer.INK).drawLine(left, y, right, y, p.pen(p.dp(1.2f), 0.5f).apply { pathEffect = DashPathEffect(floatArrayOf(p.dp(2f), p.dp(5f)), 0f) })
        else {
            for (t in 0..8) p.on(Layer.INK).drawCircle(left + (right - left) * t / 8, y, p.dp(1f), p.fill(0.5f))
            val hole = p.dp(4.4f)
            fun x(c: Commit) = left + (right - left) * Ist.minuteOfDay(c.epochMs) / DAY_MINUTES
            for (c in a.day(m.selected).commits) { p.on(Layer.INK).drawCircle(x(c), y, hole + p.dp(0.8f), p.punch); p.on(Layer.INK).drawCircle(x(c), y, hole, p.fill()) }
            a.day(m.selected).commits.firstOrNull { it.key == m.point?.key }?.let { c -> p.on(Layer.INK).drawCircle(x(c), y, hole * 1.6f, p.fill()); p.on(Layer.SPOT).drawCircle(x(c), y, hole * 0.85f, p.fill()) }
        }
        return p.art(Geo(Kind.STRIP, Design.DISC, p.w, p.h, listOf(m.selected), RectF(left, y - p.dp(8f), right, y + p.dp(8f)), RectF(0f, 0f, p.W - tap, p.H), sync, null, p.texts, number, spin = p.spin))
    }

    private fun sheet(p: Plate, kind: Kind, m: WidgetModel): Art {
        p.sheet()
        val a = m.activity; val pad = p.dp(12f); val tallKind = kind == Kind.TALL
        val across = if (tallKind) min(min(p.dp(176f), p.W * 0.50f), p.H - 2 * pad) else min(p.H - 2 * pad, p.W * 0.52f)
        val r = Rosette(pad + across / 2, pad + across / 2, across / 2)
        val number = face(p, r, m, word(m))
        val left = pad + across + p.dp(14f); val right = p.W - p.dp(14f); val bottom = pad + across
        // Controls along the foot of the panel: back, forward or home, and refresh.
        val ctrl = p.dp(40f); val mid = bottom - ctrl / 2; val panel = right - left
        var prev: RectF? = null; var next: RectF? = null; var home: RectF? = null; var sync: RectF? = null
        val g = p.dp(20f)
        val slots = if (panel >= ctrl * 3) 3 else if (panel >= ctrl * 2) 2 else if (panel >= p.dp(24f)) 1 else 0
        fun slot(i: Int) = RectF(left - p.dp(10f) + ctrl * i, bottom - ctrl, left - p.dp(10f) + ctrl * (i + 1), bottom)
        if (slots >= 2 && a != null) {
            prev = slot(0).takeIf { canBack(m) }?.also { p.glyph(Layer.INK, '<', it.centerX(), mid, g) }
            next = slot(1).takeIf { !m.isToday }?.also { p.glyph(Layer.INK, '>', it.centerX(), mid, g) }
        }
        if (slots == 3 && !m.isToday && a != null) home = RectF(right - ctrl + p.dp(10f), bottom - ctrl, right + p.dp(10f), bottom).also { p.glyph(Layer.INK, '|', it.centerX(), mid, g) }
        else if (slots >= 1 && right - ctrl + p.dp(10f) >= (next?.right ?: 0f)) { // a step towards today comes before a refresh, which today has
            sync = RectF(right - ctrl + p.dp(10f), bottom - ctrl, right + p.dp(10f), bottom)
            p.refresh(Layer.INK, sync.centerX(), mid, g, m.loading)
        }
        // The question, or its answer.
        val top = pad + p.dp(3f)
        val small = p.type(12.5f, 560, 0.92f)
        val answer = m.point
        val (head, words) = when {
            m.needsAccount -> "" to "Whose commits?"
            a == null -> "" to if (m.error.isNotEmpty()) m.error else "Nothing read yet"
            m.status().isNotEmpty() && m.point == null && (m.wrong || m.stale) -> m.status() to asks(m)
            answer != null -> (if (m.isToday) "The point of today" else dateline(m.selected)) to answer.message.ifEmpty { "(no message)" }
            else -> dateline(m.selected) to asks(m)
        }
        var y = top
        if (head.isNotEmpty() && panel > p.dp(44f)) {
            val hp = p.fit(small, head, panel); y += p.sp(12f); p.text(Layer.INK, head, left, y, hp); y += p.sp(7f)
        }
        val room = RectF(left, y, right, bottom - ctrl - p.dp(2f))
        val narrow = panel < p.dp(110f)
        val voice = p.paragraph(Layer.INK, words, room, p.type(if (narrow) 14.5f else 18f, 740), if (narrow) 5 else 4)
        val list = if (tallKind) p.rows(bottom + p.dp(10f), pad) else null
        val hub = r.radius
        return p.art(Geo(kind, Design.DISC, p.w, p.h, listOf(m.selected), RectF(pad, pad, pad + across, pad + across), RectF(r.cx - hub, r.cy - hub, r.cx + hub, r.cy + hub), sync, list, p.texts, number, prev, next, home,
            RectF(left, 0f, p.W, bottom - ctrl).takeIf { voice.width() > 0 }, p.spin))
    }

    private fun asks(m: WidgetModel): String = when {
        m.count > 0 -> if (m.isToday) "What was the point of today?" else "What was the point of ${m.selected.dayOfWeek.getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.ENGLISH)}?"
        !m.known -> "Not read yet"
        m.isToday -> "Nothing yet today"
        else -> "A rest"
    }
}
