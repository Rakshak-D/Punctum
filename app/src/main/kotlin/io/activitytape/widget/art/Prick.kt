package io.activitytape.widget.art

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.pow

/** One small hole: its centre and radius, in units of the figure's height. */
class Prick(val x: Float, val y: Float, val r: Float)

/**
 * Figures made by pricking. Renaissance workshops moved a drawing onto a wall by pricking holes along its lines; Punctum
 * writes its numbers the same way. Each figure is a single stroke, and holes are walked along it: wide where the stroke
 * runs down and fine where it runs across, as a broad pen would have it.
 */
object Pricks {
    /**
     * Strokes in a box 100 high. M and L take a point, C takes two controls and a point. Strokes meet at a point they share
     * and at an open angle, because two lines that leave a point almost together would run their holes into each other.
     */
    private class Glyph(val width: Float, val path: String)

    private val GLYPHS = mapOf(
        '0' to Glyph(60f, "M30 2C12 2 4 24 4 50C4 76 12 98 30 98C48 98 56 76 56 50C56 24 48 2 30 2"),
        '1' to Glyph(48f, "M5 19L27 2L27 98L6 98M27 98L46 98"),
        '2' to Glyph(60f, "M6 28C6 12 16 2 30 2C44 2 54 12 54 27C54 46 34 62 6 98L56 98"),
        '3' to Glyph(60f, "M6 2L52 2L27 39C46 38 56 52 56 69C56 87 45 98 29 98C16 98 7 91 4 79"),
        '4' to Glyph(62f, "M36 2L4 70L43 70M43 70L60 70M43 70L43 40M43 70L43 98"),
        '5' to Glyph(60f, "M52 2L14 2L9 47C18 42 24 40 32 40C47 40 56 52 56 68C56 86 45 98 28 98C16 98 7 92 4 80"),
        '6' to Glyph(60f, "M50 8C46 4 40 2 34 2C14 2 4 28 4 58C4 84 13 98 30 98C46 98 56 85 56 68C56 51 46 40 33 40C25 40 20 44 17 50"),
        '7' to Glyph(58f, "M4 2L56 2C40 30 26 60 22 98"),
        '8' to Glyph(60f, "M30 48C20 44 9 37 9 25C9 11 17 2 30 2C43 2 51 11 51 25C51 37 40 44 30 48M30 48C18 53 4 59 4 74C4 88 14 98 30 98C46 98 56 88 56 74C56 59 42 53 30 48"),
        '9' to Glyph(60f, "M10 92C14 96 20 98 26 98C46 98 56 72 56 42C56 16 47 2 30 2C14 2 4 15 4 32C4 49 14 60 27 60C35 60 40 56 43 50"),
        '+' to Glyph(46f, "M23 56L23 34M23 56L23 78M23 56L2 56M23 56L44 56"),
        '—' to Glyph(54f, "M4 54L50 54"),
    )
    private const val FINE = 0.021f
    private const val BROAD = 0.047f
    private const val GAP = 0.030f
    private const val SPACE = 13f

    private val cache = HashMap<Char, List<Prick>>()

    /** The holes of one figure, one unit high with its left edge at 0. */
    @Synchronized fun glyph(ch: Char): List<Prick> = cache.getOrPut(ch) { GLYPHS[ch]?.let(::walk).orEmpty() }

    fun width(text: String): Float =
        if (text.isEmpty()) 0f else (text.sumOf { (GLYPHS[it]?.width ?: 0f).toDouble() }.toFloat() + SPACE * (text.length - 1)) / 100f

    /** The holes of a whole number, one unit high, left edge at 0. */
    fun text(value: String): List<Prick> {
        val out = ArrayList<Prick>(); var x = 0f
        for (ch in value) {
            for (p in glyph(ch)) out += Prick(p.x + x, p.y, p.r)
            x += ((GLYPHS[ch]?.width ?: 0f) + SPACE) / 100f
        }
        return out
    }

    private class Line(val x: FloatArray, val y: FloatArray) {
        val at = FloatArray(x.size).also { for (i in 1 until x.size) it[i] = it[i - 1] + hypot(x[i] - x[i - 1], y[i] - y[i - 1]) }
        val length get() = at.last()
        private fun seg(s: Float): Int { var i = at.binarySearch(s); if (i < 0) i = -i - 2; return i.coerceIn(0, x.size - 2) }
        fun point(s: Float): Pair<Float, Float> { val i = seg(s); val d = max(1e-6f, at[i + 1] - at[i]); val t = ((s - at[i]) / d).coerceIn(0f, 1f); return x[i] + (x[i + 1] - x[i]) * t to y[i] + (y[i + 1] - y[i]) * t }
        fun radius(s: Float): Float { val i = seg(s); val dx = x[i + 1] - x[i]; val dy = y[i + 1] - y[i]; return FINE + (BROAD - FINE) * abs(dy / max(1e-6f, hypot(dx, dy))).pow(1.3f) }
    }

    private fun walk(g: Glyph): List<Prick> {
        val out = ArrayList<Prick>()
        for (line in flatten(g.path)) {
            fun march(k: Float): List<Float> {
                val stops = ArrayList<Float>(); var s = 0f
                while (s <= line.length + 1e-4f) {
                    stops += s
                    val here = line.radius(s); val ahead = line.radius((s + here * 2 + GAP).coerceAtMost(line.length))
                    s += (here + ahead + GAP) * k
                }
                return stops
            }
            // Stretch the pitch until the last hole lands on the end of the stroke.
            val wanted = march(1f).size; var lo = 0.7f; var hi = 1.6f
            repeat(24) { val mid = (lo + hi) / 2; if (march(mid).size >= wanted) lo = mid else hi = mid }
            for (s in march(lo).take(wanted)) {
                val (px, py) = line.point(s)
                val met = out.indexOfFirst { hypot(it.x - px, it.y - py) < 0.012f }
                // One hole where strokes meet, and where a loop closes: the broader of the two.
                if (met < 0) out += Prick(px, py, line.radius(s)) else out[met] = Prick(out[met].x, out[met].y, max(out[met].r, line.radius(s)))
            }
        }
        return out
    }

    /** The strokes as short straight runs, cut at every corner so that each corner gets a hole of its own. */
    private fun flatten(path: String): List<Line> {
        val lines = ArrayList<Line>(); val xs = ArrayList<Float>(); val ys = ArrayList<Float>()
        fun close() { if (xs.size > 1) lines += Line(xs.toFloatArray(), ys.toFloatArray()); xs.clear(); ys.clear() }
        fun corner(nx: Float, ny: Float) {
            if (xs.size < 2) return
            val x = xs.last(); val y = ys.last(); val ax = x - xs[xs.size - 2]; val ay = y - ys[ys.size - 2]; val bx = nx - x; val by = ny - y
            if (ax * bx + ay * by < 0.82f * hypot(ax, ay) * hypot(bx, by)) { close(); xs += x; ys += y }
        }
        for (m in Regex("([MLC])([^MLC]*)").findAll(path)) {
            val n = m.groupValues[2].trim().split(' ').map { it.toFloat() / 100f }
            when (m.groupValues[1]) {
                "M" -> { close(); xs += n[0]; ys += n[1] }
                "L" -> { corner(n[0], n[1]); xs += n[0]; ys += n[1] }
                "C" -> {
                    corner(n[0], n[1])
                    val x0 = xs.last(); val y0 = ys.last()
                    for (i in 1..24) {
                        val t = i / 24f; val u = 1 - t
                        xs += u * u * u * x0 + 3 * u * u * t * n[0] + 3 * u * t * t * n[2] + t * t * t * n[4]
                        ys += u * u * u * y0 + 3 * u * u * t * n[1] + 3 * u * t * t * n[3] + t * t * t * n[5]
                    }
                }
            }
        }
        close()
        return lines
    }
}
