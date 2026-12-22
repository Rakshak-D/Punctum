package io.activitytape.widget.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate

/** Drawn on a 24-unit square with one round pen, so they sit with the pricked figures. */
enum class Glyph { BACK, FORTH, NOW, REFRESH, PLAY, STOP, CLOSE, SEARCH, TUNE, OUT, COPY, SHARE, DISC, ROLL, POINT }

@Composable
fun GlyphArt(glyph: Glyph, color: Color, modifier: Modifier = Modifier, turn: Float = 0f) = Canvas(modifier) { rotate(turn) { glyph(glyph, color) } }

fun DrawScope.glyph(g: Glyph, color: Color) {
    val u = size.minDimension / 24f
    val pen = Stroke(2.2f * u, cap = StrokeCap.Round, join = StrokeJoin.Round)
    fun o(x: Float, y: Float) = Offset(x * u, y * u)
    fun line(vararg p: Float, close: Boolean = false, fill: Boolean = false) {
        val path = Path().apply { moveTo(p[0] * u, p[1] * u); for (i in 2 until p.size step 2) lineTo(p[i] * u, p[i + 1] * u); if (close) close() }
        if (fill) drawPath(path, color, style = Fill)
        drawPath(path, color, style = pen)
    }
    fun dot(x: Float, y: Float, r: Float) = drawCircle(color, r * u, o(x, y))
    fun ring(x: Float, y: Float, r: Float) = drawCircle(color, r * u, o(x, y), style = pen)
    when (g) {
        Glyph.BACK -> line(14.5f, 5.5f, 8f, 12f, 14.5f, 18.5f)
        Glyph.FORTH -> line(9.5f, 5.5f, 16f, 12f, 9.5f, 18.5f)
        Glyph.NOW -> { line(6f, 5.5f, 12.5f, 12f, 6f, 18.5f); line(17.5f, 5.5f, 17.5f, 18.5f) }
        Glyph.REFRESH -> { drawArc(color, 25f, 290f, false, o(4.5f, 4.5f), Size(15 * u, 15 * u), style = pen); line(17.5f, 2.6f, 17.5f, 7f, 13.1f, 7f) }
        Glyph.PLAY -> line(8f, 5.5f, 18f, 12f, 8f, 18.5f, close = true, fill = true)
        Glyph.STOP -> line(7.5f, 7.5f, 16.5f, 7.5f, 16.5f, 16.5f, 7.5f, 16.5f, close = true, fill = true)
        Glyph.CLOSE -> { line(6f, 6f, 18f, 18f); line(18f, 6f, 6f, 18f) }
        Glyph.SEARCH -> { ring(10.5f, 10.5f, 6f); line(15.2f, 15.2f, 20f, 20f) }
        Glyph.TUNE -> { line(4f, 8f, 20f, 8f); line(4f, 16f, 20f, 16f); dot(9f, 8f, 3.4f); dot(15.5f, 16f, 3.4f) }
        Glyph.OUT -> { line(7.5f, 16.5f, 16.5f, 7.5f); line(9f, 7.2f, 16.8f, 7.2f, 16.8f, 15f) }
        Glyph.COPY -> { line(9f, 9f, 19f, 9f, 19f, 20f, 9f, 20f, close = true); line(5.5f, 15f, 5f, 15f, 5f, 4f, 15f, 4f, 15f, 5f) }
        Glyph.SHARE -> { line(12f, 14f, 12f, 4f); line(8f, 7.5f, 12f, 3.6f, 16f, 7.5f); line(6f, 12f, 5f, 12f, 5f, 20f, 19f, 20f, 19f, 12f, 18f, 12f) }
        Glyph.DISC -> { ring(12f, 12f, 9f); dot(12f, 12f, 1.8f); dot(16.4f, 9f, 1.5f); dot(8.2f, 15.4f, 1.5f) }
        Glyph.ROLL -> for (row in 0..2) for (col in 0..3) { val on = (row * 3 + col * 2) % 4 != 1; dot(4f + col * 5.33f, 5.5f + row * 6.5f, if (on) 2f else 0.9f) }
        Glyph.POINT -> { ring(12f, 12f, 8f); dot(12f, 12f, 3.4f) }
    }
}
