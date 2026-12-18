package io.activitytape.widget.ui

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * The light behind the paper. Every punched hole in Punctum is a real hole, so what shows through it is the identity of the
 * app: three soft lights of the palette on a warm (light) or near-black (dark) base, the way a sheet looks when it is held
 * up to a window.
 *
 * The field is a pure function of position, so the same maths draws it, sizes the masthead's ink and is tested against
 * contrast, with no rendering involved. It is evaluated on a small grid once per palette and size, then stretched.
 */
object Aurora {
    private class Light(val x: Float, val y: Float, val r: Float, val colour: Color)

    private fun lights(c: PunctumColors) = listOf(
        Light(0.08f, 0.30f, 0.95f, c.accent),
        Light(0.98f, 0.38f, 0.95f, c.accent2),
        Light(0.25f, 0.92f, 1.00f, lerp(c.accent, c.accent2, 0.5f)),
    )

    private fun lerp(a: Color, b: Color, t: Float) = Color(a.red + (b.red - a.red) * t, a.green + (b.green - a.green) * t, a.blue + (b.blue - a.blue) * t, 1f)

    /** How far down (as a fraction of the height) the masthead's scrim reaches: past the tabs, so they sit on a veil, not on a light. */
    const val SCRIM_END = 0.30f

    /** The quiet colour the lights sit on. */
    fun base(c: PunctumColors): Color = if (c.dark) Color(0xFF0B0A09) else Color(0xFFE9E1D3)

    /** How strongly the lights glow. */
    private fun strength(c: PunctumColors) = if (c.dark) 0.78f else 0.92f

    /**
     * The colour at ([u], [v]) in 0..1 across a field whose height is [aspect] times its width. [scrimEnd] is how far down
     * (0..1) the masthead's scrim reaches and [scrim] its strength at the top.
     */
    fun colourAt(c: PunctumColors, u: Float, v: Float, aspect: Float, scrim: Float = 0.46f, scrimEnd: Float = SCRIM_END): Color {
        val b = base(c)
        var r = b.red; var g = b.green; var bl = b.blue
        val a = strength(c)
        for (l in lights(c)) {
            val t = (hypot(u - l.x, (v - l.y) * aspect) / l.r).coerceIn(0f, 1f)
            val k = a * (1f - t)
            r += (l.colour.red - r) * k; g += (l.colour.green - g) * k; bl += (l.colour.blue - bl) * k
        }
        val s = scrim * (1f - (v / scrimEnd).coerceIn(0f, 1f))
        r += (b.red - r) * s; g += (b.green - g) * s; bl += (b.blue - bl) * s
        return Color(r, g, bl, 1f)
    }

    /** WCAG relative luminance. */
    fun luminance(c: Color): Float {
        fun lin(x: Float) = if (x <= 0.03928f) x / 12.92f else Math.pow(((x + 0.055f) / 1.055f).toDouble(), 2.4).toFloat()
        return 0.2126f * lin(c.red) + 0.7152f * lin(c.green) + 0.0722f * lin(c.blue)
    }

    fun contrast(a: Color, b: Color): Float {
        val la = luminance(a); val lb = luminance(b)
        return (max(la, lb) + 0.05f) / (min(la, lb) + 0.05f)
    }

    /** The masthead sits in the top fifth of a phone; this is the worst contrast [ink] meets anywhere in it. */
    fun worstContrast(c: PunctumColors, ink: Color, scrim: Float, aspect: Float = 2.2f): Float {
        var worst = Float.MAX_VALUE
        for (i in 0..12) for (j in 0..8) {
            val u = i / 12f; val v = 0.02f + 0.17f * j / 8f
            worst = min(worst, contrast(ink, colourAt(c, u, v, aspect, scrim)))
        }
        return worst
    }

    /** What the masthead is printed in, and how much scrim keeps it readable over the lights. */
    class Masthead(val ink: Color, val scrim: Float, val contrast: Float)

    private val INK_DARK = Color(0xFF14120F)
    private val INK_LIGHT = Color(0xFFF4F0EA)

    fun masthead(c: PunctumColors): Masthead {
        val ink = if (c.dark) INK_LIGHT else INK_DARK
        var scrim = 0.46f
        var worst = worstContrast(c, ink, scrim)
        while (worst < 5.2f && scrim < 0.94f) { scrim += 0.06f; worst = worstContrast(c, ink, scrim) }
        return Masthead(ink, scrim, worst)
    }

    /** Evaluates the field on a coarse grid. Smooth gradients lose nothing when stretched, and it costs a few thousand sums. */
    internal fun render(c: PunctumColors, w: Int, h: Int, scrim: Float, scrimEnd: Float): ImageBitmap {
        val gw = 36; val gh = (gw * h.toFloat() / max(1, w)).roundToInt().coerceIn(24, 160)
        val bmp = ImageBitmap(gw, gh)
        val px = IntArray(gw * gh)
        val aspect = h.toFloat() / max(1, w)
        for (y in 0 until gh) for (x in 0 until gw) {
            px[y * gw + x] = colourAt(c, (x + 0.5f) / gw, (y + 0.5f) / gh, aspect, scrim, scrimEnd).toArgbInt()
        }
        bmp.asAndroidBitmap().setPixels(px, 0, gw, 0, 0, gw, gh)
        return bmp
    }

    private fun Color.toArgbInt(): Int =
        (0xFF shl 24) or ((red * 255f + 0.5f).toInt() shl 16) or ((green * 255f + 0.5f).toInt() shl 8) or (blue * 255f + 0.5f).toInt()
}

/**
 * The backdrop behind everything. [shift] is read while drawing (page position, in pages), so swiping between pages slides the
 * lights a little and costs no recomposition.
 */
fun Modifier.aurora(c: PunctumColors, scrimEnd: Float = Aurora.SCRIM_END, shift: () -> Float = { 0f }): Modifier = drawWithCache {
    val m = c.masthead
    val bmp = Aurora.render(c, size.width.roundToInt().coerceAtLeast(1), size.height.roundToInt().coerceAtLeast(1), m.scrim, scrimEnd)
    val width = size.width.roundToInt()
    val extra = (width * 0.16f).roundToInt()
    val destination = IntSize(width + extra, size.height.roundToInt())
    onDrawBehind {
        drawImage(bmp, dstOffset = IntOffset(fieldLeft(extra, shift()), 0), dstSize = destination, filterQuality = FilterQuality.High)
    }
}

// Round the overscan only once. Even an interrupted fling can never move more than the spare pixels.
internal fun fieldLeft(extra: Int, page: Float): Int =
    -(extra * (0.5f + page * 0.15f).coerceIn(0f, 1f)).roundToInt()
