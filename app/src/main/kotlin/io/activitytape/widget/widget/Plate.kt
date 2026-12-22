package io.activitytape.widget.widget

import android.content.Context
import android.graphics.*
import android.graphics.text.LineBreaker
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withTranslation
import io.activitytape.widget.R
import io.activitytape.widget.art.Pricks
import io.activitytape.widget.domain.*
import io.activitytape.widget.domain.Point
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.min
import kotlin.math.roundToInt

/** Widget compositions. Chosen from the size the launcher gives us, never from a setting. */
enum class Kind {
    /** One row tall. */ STRIP,
    /** About 2×2. */ SMALL,
    /** About 4×2. */ WIDE,
    /** About 4×3 and up, with a scrolling list of the day's commits. */ TALL;

    companion object { fun of(wDp: Float, hDp: Float) = when { hDp < 92f -> STRIP; wDp < 200f -> SMALL; hDp < 200f -> WIDE; else -> TALL } }
}

/** Which picture of the same activity a widget draws. Each design is its own launcher entry, so each widget keeps its own. */
enum class Design { TAPE, DISC }

internal const val WIDGET_HISTORY = 30

class WidgetModel(
    val activity: Activity?, val selected: LocalDate, val loading: Boolean, val error: String,
    val fetchedMs: Long, val nowMs: Long,
    /** No GitHub account has been chosen yet, so there is nothing to read. */
    val needsAccount: Boolean = false,
    /** The commit marked as the point of each day. */
    val points: Map<LocalDate, Point> = emptyMap(),
) {
    val today: LocalDate = activity?.today ?: Ist.today(nowMs)
    val isToday get() = selected == today
    val count get() = activity?.count(selected) ?: 0
    val label: String get() = activity?.countLabel(selected) ?: "—"
    val point: Point? get() = points[selected]
    val known get() = activity?.known(selected) == true
    /** Numbers from an earlier day say so, so an old widget never passes for a fresh one. */
    val stale get() = activity != null && Ist.day(fetchedMs) != today
    val wrong get() = !loading && (error.isNotEmpty() || activity == null)

    /** What the refresh control has to say. Empty when all is well. */
    fun status(always: Boolean = false): String = when {
        loading -> "Reading"
        needsAccount -> "Set up"
        activity == null -> if (error.isNotEmpty()) "Try again" else "Load"
        error.isNotEmpty() -> "Try again"
        activity.snapshot.partial -> "Incomplete"
        stale || always -> whenLabel(Ist.day(fetchedMs), today).let { d -> (if (d.isEmpty()) "" else "$d ") + HM.format(Instant.ofEpochMilli(fetchedMs)) }
        else -> ""
    }

    private companion object { val HM: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH).withZone(Ist.ZONE) }
}

/** Where everything landed, in pixels, so click targets sit exactly over the artwork. */
class Geo(
    val kind: Kind, val design: Design, val w: Int, val h: Int, val days: List<LocalDate>, /** The tape, or the disc's box. */ val tape: RectF, val hero: RectF, val sync: RectF?, val list: RectF?,
    /** Where the ink of every piece of text landed, and of the commit count alone, so tests can prove nothing collides or vanishes. */
    val texts: List<RectF>, val number: RectF,
    /** The Disc steps through days with these instead of tape columns. */
    val prev: RectF? = null, val next: RectF? = null, val home: RectF? = null,
    /** The words that ask for, or give, the point of the day. */
    val voice: RectF? = null,
    /** Where the refresh glyph is, so that a spinner can stand in for it. */
    val spin: RectF? = null,
)

/** The colour separations of a widget, in printing order. Each is an alpha mask that the launcher tints. */
enum class Layer(val view: Int, val role: Role) {
    SHEET(R.id.layer_paper, Role.SHEET), BODY(R.id.layer_body, Role.BODY), INK(R.id.layer_ink, Role.INK), LIT(R.id.layer_lit, Role.LIT), SPOT(R.id.layer_accent, Role.SPOT)
}

class Art(val layers: Map<Layer, Bitmap>, val geo: Geo)

private val DAYLINE = DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH)
fun dateline(d: LocalDate): String = d.format(DAYLINE)

/**
 * One widget being drawn. [density] is lower than the display's when a very large widget has to be drawn at reduced
 * resolution. Text grows with the system font size up to 1.3 times, which is what the small compositions can hold.
 */
internal class Plate(context: Context, val density: Float, fontScale: Float, wDp: Float, hDp: Float) {
    val w = (wDp * density).roundToInt().coerceAtLeast(8); val h = (hDp * density).roundToInt().coerceAtLeast(8)
    val W = w.toFloat(); val H = h.toFloat()
    private val display = context.resources.displayMetrics.density
    val screenScale = density / display
    val rowPx = context.resources.getDimensionPixelSize(R.dimen.commit_row_height)
    val corner = if (android.os.Build.VERSION.SDK_INT >= 31) context.resources.getDimension(android.R.dimen.system_app_widget_background_radius) * screenScale else 24f * density
    private val fs = min(fontScale, 1.3f)
    private val next: Typeface = context.resources.getFont(R.font.atkinson_next)
    val texts = ArrayList<RectF>()
    private val planes = java.util.EnumMap<Layer, Bitmap>(Layer::class.java)
    private val canvases = java.util.EnumMap<Layer, Canvas>(Layer::class.java)
    val punch = Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR) }

    fun dp(v: Float) = v * density
    fun sp(v: Float) = v * density * fs
    /** Planes are made when first printed on, so a composition pays only for the colours it uses. */
    fun on(l: Layer): Canvas = canvases.getOrPut(l) { Canvas(createBitmap(w, h, Bitmap.Config.ALPHA_8).also { planes[l] = it }) }
    fun fill(alpha: Float = 1f) = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb((alpha * 255).roundToInt(), 255, 255, 255) }
    fun pen(width: Float, alpha: Float = 1f) = fill(alpha).apply { style = Paint.Style.STROKE; strokeWidth = width; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    fun sheet() = on(Layer.SHEET).drawRoundRect(0f, 0f, W, H, corner, corner, fill())

    fun type(size: Float, weight: Int = 560, alpha: Float = 1f, align: Paint.Align = Paint.Align.LEFT) = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        color = Color.argb((alpha * 255).roundToInt(), 255, 255, 255); textSize = sp(size); typeface = next; textAlign = align; fontVariationSettings = "'wght' $weight"
    }
    fun fit(p: TextPaint, s: String, maxW: Float) = p.apply { val tw = measureText(s); if (tw > maxW && tw > 0) textSize *= maxW / tw }

    fun text(l: Layer, s: String, x: Float, y: Float, p: Paint): RectF {
        val b = Rect(); p.getTextBounds(s, 0, s.length, b)
        val left = when (requireNotNull(p.textAlign)) { Paint.Align.LEFT -> x; Paint.Align.CENTER -> x - p.measureText(s) / 2; Paint.Align.RIGHT -> x - p.measureText(s) }
        on(l).drawText(s, x, y, p)
        return RectF(left + b.left, y + b.top, left + b.right, y + b.bottom).also { if (s.isNotBlank()) texts += it }
    }

    // The constant is compiled in as a number, and that number has meant the same since Android 6.
    @android.annotation.SuppressLint("InlinedApi")
    /** Words set in lines no wider than [box], as many as fit. Returns the room they took. */
    fun paragraph(l: Layer, s: String, box: RectF, p: TextPaint, most: Int): RectF {
        val line = p.fontMetrics.let { it.descent - it.ascent } * 1.02f
        val lines = min(most, (box.height() / line).toInt()); if (lines < 1 || box.width() < dp(30f)) return RectF(box.left, box.top, box.left, box.top)
        val set = StaticLayout.Builder.obtain(s, 0, s.length, p, box.width().toInt()).setMaxLines(lines).setEllipsize(TextUtils.TruncateAt.END).setIncludePad(false).setLineSpacing(0f, 1.02f)
            .setBreakStrategy(LineBreaker.BREAK_STRATEGY_HIGH_QUALITY).build()
        on(l).withTranslation(box.left, box.top) { set.draw(this) }
        val wide = (0 until set.lineCount).maxOf { set.getLineWidth(it) }
        return RectF(box.left, box.top, box.left + wide, box.top + set.height).also { texts += it }
    }

    /** A pricked figure of [height], or as tall as [maxW] allows. [x] is its left edge or, when [centred], its middle. */
    fun number(l: Layer, value: String, x: Float, top: Float, height: Float, maxW: Float, centred: Boolean = false): RectF {
        val wide = Pricks.width(value); val hh = min(height, maxW / wide)
        val left = if (centred) x - wide * hh / 2 else x; val t = top + (height - hh) * if (centred) 0.5f else 1f
        val c = on(l); val p = fill()
        for (q in Pricks.text(value)) c.drawCircle(left + q.x * hh, t + q.y * hh, q.r * hh, p)
        return RectF(left, t, left + wide * hh, t + hh).also { texts += it }
    }

    /** The app's glyphs, on the same 24-unit square. */
    fun glyph(l: Layer, name: Char, cx: Float, cy: Float, size: Float, alpha: Float = 1f) {
        val u = size / 24f; val c = on(l); val p = pen(2.3f * u, alpha)
        fun line(vararg v: Float) = c.drawPath(Path().apply { moveTo(cx + (v[0] - 12) * u, cy + (v[1] - 12) * u); for (i in 2 until v.size step 2) lineTo(cx + (v[i] - 12) * u, cy + (v[i + 1] - 12) * u) }, p)
        when (name) {
            '<' -> line(14.5f, 5.5f, 8f, 12f, 14.5f, 18.5f)
            '>' -> line(9.5f, 5.5f, 16f, 12f, 9.5f, 18.5f)
            '|' -> { line(6f, 5.5f, 12.5f, 12f, 6f, 18.5f); line(17.5f, 5.5f, 17.5f, 18.5f) }
            'o' -> { c.drawArc(cx - 7.5f * u, cy - 7.5f * u, cx + 7.5f * u, cy + 7.5f * u, 25f, 290f, false, p); line(17.5f, 2.6f, 17.5f, 7f, 13.1f, 7f) }
        }
    }

    var spin: RectF? = null; private set
    /** The refresh glyph, or the empty place where the launcher turns a spinner instead. */
    fun refresh(l: Layer, cx: Float, cy: Float, size: Float, loading: Boolean) {
        if (!loading) glyph(l, 'o', cx, cy, size)
        spin = RectF(cx - size / 2, cy - size / 2, cx + size / 2, cy + size / 2)
    }

    /** Whole list rows in display pixels, whatever resolution the masks use, between [top] and the bottom margin. */
    fun rows(top: Float, pad: Float): RectF? {
        val start = (top / screenScale).roundToInt(); val room = (H / screenScale).roundToInt() - start - (pad / screenScale).roundToInt()
        val tall = room / rowPx * rowPx
        return if (tall <= 0) null else RectF(pad - dp(4f), start * screenScale, W - dp(4f), (start + tall) * screenScale)
    }

    fun art(geo: Geo) = Art(planes, geo)
}
