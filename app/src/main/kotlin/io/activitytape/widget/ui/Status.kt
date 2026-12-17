package io.activitytape.widget.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/** What a strip of tape is saying. The same paper, four different stories, none of them a spinner. */
enum class Feed {
    /** Paper is moving through the punch and holes are being cut: something is being read. */
    FEEDING,
    /** The tape has been cut short: there is no connection, so nothing newer can arrive. */
    CUT,
    /** Uncut paper: the account exists but nothing has been read from it, or it does not exist. */
    BLANK,
    /** The punch has paused: GitHub asked for a moment. */
    PAUSED,
}

private fun hash(k: Int, t: Int): Int {
    var h = k * 374761393 + t * 668265263
    h = (h xor (h ushr 13)) * 1274126177
    return h xor (h ushr 16)
}

/** A night-owl's habits: a few holes at midday, a heavy evening, the odd small hour. Deterministic by column. */
private fun holeAt(k: Int, t: Int): Int {
    val bias = intArrayOf(0, 0, 1, 1, 2, 3, 4, 3)[t]   // 0 none .. 4 large
    val r = (hash(k, t) and 0xFF) / 255f
    val weekend = k % 7 == 5 || k % 7 == 6
    val odds = if (weekend) 0.22f * bias else 0.33f * bias
    return if (r < odds) 1 + ((hash(k, t + 9) and 3).coerceAtMost(3)) else 0
}

/**
 * A strip of paper with real holes. In [Feed.FEEDING] the paper runs through a punch head at the right and new columns are cut as
 * they arrive. Reduced motion shows the same paper at rest. The strip carries its own paper, so the holes show the backdrop.
 */
@Composable
fun TapeFeed(mode: Feed, modifier: Modifier = Modifier, height: Dp = 112.dp, description: String? = null) {
    val c = LocalColors.current
    val reduce = LocalReduceMotion.current
    val moving = !reduce && mode == Feed.FEEDING
    val phase = if (moving) rememberInfiniteTransition(label = "feed").animateFloat(0f, 60_000f, infiniteRepeatable(tween(60_000 * 380, easing = LinearEasing)), label = "phase").value else 0f
    Canvas(
        modifier.fillMaxWidth().height(height).graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .then(if (description != null) Modifier.semantics { contentDescription = description } else Modifier.clearAndSetSemantics { }),
    ) {
        drawRect(c.paper)
        val cols = 24
        val colW = size.width / cols; val rowH = size.height / TRACKS_FEED
        val unit = min(colW, rowH)
        val whole = floor(phase).toInt(); val frac = phase - whole
        val head = cols * 0.74f
        val cut = cols * 0.58f
        for (i in -1..cols) {
            val k = i + whole
            val x = (i - frac + 0.5f) * colW
            if (x < -colW || x > size.width + colW) continue
            for (t in 0 until TRACKS_FEED) {
                val y = rowH * (t + 0.5f)
                val col = i - frac
                when {
                    mode == Feed.CUT && col > cut -> {}                                     // nothing beyond the cut
                    mode == Feed.BLANK -> drawCircle(c.ink.copy(alpha = 0.13f), max(0.9.dp.toPx(), unit * 0.07f), Offset(x, y))
                    mode == Feed.PAUSED && col > head - 6 -> drawCircle(c.ink.copy(alpha = 0.13f), max(0.9.dp.toPx(), unit * 0.07f), Offset(x, y))
                    col > head && mode == Feed.FEEDING -> drawCircle(c.ink.copy(alpha = 0.13f), max(0.9.dp.toPx(), unit * 0.07f), Offset(x, y))
                    else -> {
                        val n = holeAt(k, t)
                        if (n > 0) {
                            // A hole is cut with a small overshoot, like a punch coming down: it settles to its size after the head.
                            val age = ((head - col) / 2.2f).coerceIn(0f, 1f)
                            val pop = if (mode == Feed.FEEDING && !reduce) 1f + 0.35f * (1f - age) * (1f - age) else 1f
                            drawCircle(Color.Black, holeRadius(unit, n) * pop, Offset(x, y), blendMode = BlendMode.Clear)
                        } else drawCircle(c.ink.copy(alpha = 0.13f), max(0.9.dp.toPx(), unit * 0.07f), Offset(x, y))
                    }
                }
            }
        }
        when (mode) {
            Feed.FEEDING, Feed.PAUSED -> {
                val hx = head * colW
                drawLine(c.accent.copy(alpha = if (mode == Feed.PAUSED) 0.45f else 0.9f), Offset(hx, 4.dp.toPx()), Offset(hx, size.height - 4.dp.toPx()), 1.4.dp.toPx())
                with(Reader) { pawls(hx, 6.dp.toPx(), size.height - 6.dp.toPx(), c.accent, 5.dp, 0.dp) }
            }
            Feed.CUT -> {
                // A torn edge: the paper ends in a zig-zag, the way a cut tape does.
                val edge = cut * colW
                val tooth = rowH * 0.5f
                val tear = Path().apply {
                    moveTo(edge, 0f)
                    var y = 0f; var out = true
                    while (y < size.height) { y += tooth; lineTo(edge + if (out) 6.dp.toPx() else -2.dp.toPx(), min(y, size.height)); out = !out }
                    lineTo(size.width, size.height); lineTo(size.width, 0f); close()
                }
                drawPath(tear, Color.Black, blendMode = BlendMode.Clear)
            }
            Feed.BLANK -> {}
        }
    }
}

private const val TRACKS_FEED = 8

/** The hole language as an icon: how many commits a hole stands for, drawn at the four sizes it comes in. */
@Composable
fun HoleScale(modifier: Modifier = Modifier) {
    val c = LocalColors.current
    Canvas(modifier.height(22.dp).fillMaxWidth().clearAndSetSemantics { }) {
        val u = 8.dp.toPx()
        for (n in 1..4) {
            val cx = 14.dp.toPx() + (n - 1) * 34.dp.toPx()
            drawCircle(c.ink, holeRadius(u * 2f, n), Offset(cx, size.height / 2))
        }
    }
}

/** The punched pattern of the feeding tape, exposed so a test can prove it is neither empty nor solid. */
internal fun feedPattern(columns: Int): IntArray = IntArray(columns * 8) { holeAt(it / 8, it % 8) }

internal fun feedDensity(columns: Int): Float = feedPattern(columns).count { it > 0 } / (columns * 8f)
