package io.activitytape.widget.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.Dp

/**
 * How Punctum shows what is selected, in the app and (drawn by TapeArt with the same geometry) on the widget.
 *
 * A tape reader finds a column with a pair of pawls, one above and one below, and senses the holes under them. So the selected
 * column is "read": two small pawls close on it, every hole in it fills with the accent, and an empty day still shows a column
 * of small accent dots between the pawls, so no day is ever left without a mark. There is no outline.
 */
object Reader {
    /** The two pawls that close on a column centred at [x], pointing at the tape from [tapeTop] and [tapeBottom]. */
    fun DrawScope.pawls(x: Float, tapeTop: Float, tapeBottom: Float, color: Color, size: Dp, gap: Dp = Dp(1.5f)) {
        val h = size.toPx(); val half = h * 0.78f; val g = gap.toPx()
        drawPath(Path().apply { moveTo(x, tapeTop - g); lineTo(x - half, tapeTop - g - h); lineTo(x + half, tapeTop - g - h); close() }, color)
        drawPath(Path().apply { moveTo(x, tapeBottom + g); lineTo(x - half, tapeBottom + g + h); lineTo(x + half, tapeBottom + g + h); close() }, color)
    }

    /** The same two pawls turned on their side, closing on a row from its left and right ends. */
    fun DrawScope.pawlsAcross(y: Float, left: Float, right: Float, color: Color, size: Dp, gap: Dp = Dp(1.5f)) {
        val h = size.toPx(); val half = h * 0.78f; val g = gap.toPx()
        drawPath(Path().apply { moveTo(left - g, y); lineTo(left - g - h, y - half); lineTo(left - g - h, y + half); close() }, color)
        drawPath(Path().apply { moveTo(right + g, y); lineTo(right + g + h, y - half); lineTo(right + g + h, y + half); close() }, color)
    }

    /** A hole that is being read: filled with the accent. [r] is the hole's own radius, or a dimple's when the position is empty. */
    fun DrawScope.lit(center: Offset, r: Float, color: Color) = drawCircle(color, r, center)
}
