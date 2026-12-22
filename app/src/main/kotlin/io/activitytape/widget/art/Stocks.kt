package io.activitytape.widget.art

import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/** A paper and the one ink printed on it. [spot] is the third colour, kept for the point of a day and nothing else. */
class Stock(val id: String, val month: Int, val title: String, val paper: Int, val ink: Int, val spot: Int)

/**
 * The colours a surface is built from, resolved for day or night. By day the sheet is the paper and the disc is ink. By
 * night the sheet goes dark, and the paper's colour is what shines through every hole.
 */
data class Tones(
    /** The page. */ val sheet: Int, /** Words and lines on the page. */ val ink: Int,
    /** The disc. */ val body: Int, /** Whatever is cut through the disc. */ val lit: Int,
    /** A strip of the roll. */ val strip: Int, /** Holes in the strip. */ val hole: Int,
    val spot: Int, val dark: Boolean,
)

/**
 * Twelve papers, one for each month. The app keeps India's hours, so it follows India's year: what is in flower, in the
 * fields or in the air when the month comes round.
 */
object Stocks {
    private fun s(id: String, month: Int, title: String, paper: Long, ink: Long, spot: Long) =
        Stock(id, month, title, (0xFF000000 or paper).toInt(), (0xFF000000 or ink).toInt(), (0xFF000000 or spot).toInt())

    val ALL = listOf(
        s("mustard", 1, "Mustard", 0xE2B437, 0x2B2410, 0xFF7A5C),
        s("palash", 2, "Palash", 0xF2764A, 0x2E0F14, 0xFFF0C9),
        s("gulal", 3, "Gulal", 0xF58FB0, 0x3A0B2A, 0xFFD84D),
        s("neem", 4, "Neem", 0xA8C957, 0x16290F, 0xFF8E72),
        s("amaltas", 5, "Amaltas", 0xFFD02E, 0x2A1B3D, 0xFF6F61),
        s("mitti", 6, "Mitti", 0xD68F64, 0x26130D, 0xFFE9B8),
        s("monsoon", 7, "Monsoon", 0x93AEBE, 0x10222E, 0xFFB347),
        s("paddy", 8, "Paddy", 0x5DB287, 0x06261E, 0xFFF08A),
        s("kaash", 9, "Kaash", 0xDAD9CC, 0x1F2B38, 0xFF8A4C),
        s("marigold", 10, "Marigold", 0xF7A01D, 0x33112F, 0xFF6A8E),
        s("parijat", 11, "Parijat", 0xF6EFE6, 0x3B1E4A, 0xFF8B3D),
        s("neel", 12, "Neel", 0x6F9BE8, 0x0C1638, 0xFFE27A),
    )

    /** The paper changes on the first of the month. */
    const val MONTHLY = "month"
    /** The phone's own wallpaper colours (Android 12 and newer). */
    const val WALLPAPER = "wallpaper"

    fun of(month: Int): Stock = ALL[(month - 1).coerceIn(0, 11)]
    fun fixed(id: String): Stock? = ALL.firstOrNull { it.id == id }

    /** The stock for [month] under the chosen [setting]. Wallpaper colours come from the system, so here they are null. */
    fun pick(setting: String, month: Int): Stock? = if (setting == WALLPAPER) null else fixed(setting) ?: of(month)

    fun tones(s: Stock, dark: Boolean): Tones =
        if (!dark) Tones(s.paper, s.ink, s.ink, s.paper, s.paper, s.ink, s.spot, false)
        else Tones(mix(s.ink, BLACK, 0.35f), mix(s.paper, WHITE, 0.45f), mix(s.ink, s.paper, 0.12f), s.paper, mix(s.ink, s.paper, 0.10f), s.paper, s.spot, true)

    /** How much of the ink is left in secondary words on the sheet, and in words on the roll. ArtTest holds both to 4.5:1. */
    fun soft(dark: Boolean) = if (dark) 0.74f else 0.86f
    fun rolled(dark: Boolean) = if (dark) 0.92f else 0.90f

    private const val BLACK = 0xFF000000.toInt()
    private const val WHITE = 0xFFFFFFFF.toInt()

    fun mix(a: Int, b: Int, t: Float): Int {
        fun ch(shift: Int): Int { val x = a ushr shift and 0xFF; val y = b ushr shift and 0xFF; return (x + (y - x) * t).roundToInt().coerceIn(0, 255) }
        return (0xFF shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }

    fun luminance(c: Int): Double {
        fun lin(v: Int): Double { val x = v / 255.0; return if (x <= 0.03928) x / 12.92 else ((x + 0.055) / 1.055).pow(2.4) }
        return 0.2126 * lin(c ushr 16 and 0xFF) + 0.7152 * lin(c ushr 8 and 0xFF) + 0.0722 * lin(c and 0xFF)
    }

    fun contrast(a: Int, b: Int): Double { val x = luminance(a); val y = luminance(b); return (max(x, y) + 0.05) / (min(x, y) + 0.05) }
}
