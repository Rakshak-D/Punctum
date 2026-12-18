package io.activitytape.widget.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.Alignment
import androidx.compose.foundation.Canvas
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.activitytape.widget.domain.*
import kotlin.math.*

private val DAYS = listOf("MON", "TUE", "WED", "THU", "FRI", "SAT", "SUN")
private val SheetTop = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
private val SheetBottom = RoundedCornerShape(bottomStart = 28.dp, bottomEnd = 28.dp)

@Composable
fun RhythmPage(activity: Activity?, bottomInset: Dp, onOpenDay: (java.time.LocalDate) -> Unit = {}) {
    val c = LocalColors.current
    if (activity == null || activity.total == 0) { Placeholder(Feed.BLANK, "Nothing to read yet"); return }
    val r = remember(activity) { activity.rhythm() }
    if (r.total == 0) { Placeholder(Feed.BLANK, "No recent punches indexed"); return }
    val insights = remember(activity) { activity.insights() }
    val lead = insights.firstOrNull { it.id == "rhythm" }
    // The lead and the week comparison are already on this page as charts; what is left are facts nothing else shows.
    val readings = remember(insights) { insights.filter { it.id != "rhythm" && it.id != "week" && it.figure.isNotEmpty() } }

    var pick by rememberSaveable(activity.snapshot.login, stateSaver = pickSaver) { mutableStateOf<Pick?>(null) }
    var weekColumn by rememberSaveable(activity.snapshot.login, activity.today) { mutableIntStateOf(6) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottomInset + 28.dp)) {
        item {
            TextBlock(Modifier.clip(SheetTop), top = 22.dp, bottom = 6.dp) {
                Caps(if (!activity.covers(r.days)) "${dayCount(r.days).uppercase()} · PARTIAL" else dayCount(r.days).uppercase(), color = if (!activity.covers(r.days)) c.accent else c.soft)
                Spacer(Modifier.height(10.dp))
                Txt(lead?.title ?: "When you work", Type.headline(32.sp))
            }
        }
        item("rhythm") { RhythmCard(r, activity.covers(r.days), pick) { pick = it } }
        if (activity.covers(7)) item("comparison") { Section("") { WeekCompareRows(activity, onOpenDay, weekColumn) { weekColumn = it } } }
        if (readings.isNotEmpty()) {
            item { TextBlock(top = 18.dp, bottom = 0.dp) { Spacer(Modifier.height(1.dp)) } }
            items(readings, key = { it.id }) { Reading(it, onOpenDay) }
        }
        item { TextBlock(Modifier.clip(SheetBottom), top = 24.dp) {} }
    }
}

/** One fact as a number with its label, not a sentence. If it names a day, touching it opens that day on the tape. */
@Composable
private fun Reading(i: Insight, onOpenDay: (java.time.LocalDate) -> Unit) {
    val c = LocalColors.current
    val day = i.day
    val open = if (day != null) Modifier.pressable(label = "${i.title}. ${i.body} Open this day.") { onOpenDay(day) } else Modifier.semantics(mergeDescendants = true) { contentDescription = "${i.title}. ${i.body}" }
    TextBlock {
        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).then(open).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Txt(i.figure, Type.headline(34.sp), Modifier.width(112.dp))
            Column(Modifier.weight(1f)) {
                Caps(i.label, color = c.ink, size = 9.5.sp, maxLines = 2)
                if (i.detail.isNotEmpty()) Caps(i.detail, size = 9.5.sp, maxLines = 2)
            }
            if (day != null) Canvas(Modifier.size(14.dp)) {
                val s = 1.6.dp.toPx(); val path = androidx.compose.ui.graphics.Path().apply { moveTo(size.width * 0.3f, size.height * 0.15f); lineTo(size.width * 0.8f, size.height / 2); lineTo(size.width * 0.3f, size.height * 0.85f) }
                drawPath(path, c.accent, style = Stroke(s, cap = androidx.compose.ui.graphics.StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
            }
        }
    }
}

/** A titled block: paper text above, then punched content that draws its own paper across the full width. */
@Composable
internal fun Section(title: String, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        if (title.isNotEmpty()) TextBlock(top = 26.dp, bottom = 10.dp) { Caps(title, size = 9.5.sp) } else TextBlock(top = 18.dp) {}
        content()
    }
}

internal sealed interface Pick {
    data class Cell(val index: Int) : Pick
    data class Hour(val hour: Int) : Pick
    data class Weekday(val row: Int) : Pick

    fun step(delta: Int, byDay: Boolean): Pick = when (this) {
        is Cell -> Cell(if (byDay) (index + delta * 24 + 168) % 168 else index / 24 * 24 + (index % 24 + delta + 24) % 24)
        is Hour -> if (byDay) Cell((if (delta > 0) 0 else 144) + hour) else Hour((hour + delta + 24) % 24)
        is Weekday -> if (byDay) Weekday((row + delta + 7) % 7) else Cell(row * 24 + if (delta > 0) 0 else 23)
    }
}

private val pickSaver = Saver<Pick?, Int>(
    save = { when (it) {
        null -> null
        is Pick.Cell -> it.index
        is Pick.Hour -> 168 + it.hour
        is Pick.Weekday -> 192 + it.row
    } },
    restore = { when (it) {
        in 0..167 -> Pick.Cell(it)
        in 168..191 -> Pick.Hour(it - 168)
        in 192..198 -> Pick.Weekday(it - 192)
        else -> null
    } },
)

/** All dimensions in pixels. Keep a positive grid even in a split window. */
internal class CardGeo(val width: Float, d: Float, fontScale: Float) {
    val ins = min(24f * d, width * 0.06f)
    val text = min(10f * d * fontScale, width / 28f)
    val gridL = ins + 3f * text + min(2f * d, width * 0.01f)
    val totalR = width - ins
    val totalL = totalR - 4f * text
    val gap = min(14f * d, width * 0.04f)
    val gridR = totalL - gap
    val colW = (gridR - gridL) / 24
    val rowH = max(26f, 18f * fontScale) * d
    val top = max(24f, 18f * fontScale) * d
    val bottom = top + rowH * 7
    val stackTop = bottom + 14f * d
    val stackH = 54f * d
    val height = stackTop + stackH + 8f * d
    val unit = min(colW, rowH)
    fun x(h: Int) = gridL + colW * (h + 0.5f)
    fun y(row: Int) = top + rowH * (row + 0.5f)
    fun pick(o: Offset): Pick? {
        if (o.y >= top && o.y < bottom && o.x >= totalL && o.x < totalR) {
            return Pick.Weekday(((o.y - top) / rowH).toInt().coerceAtMost(6))
        }
        if (o.x < gridL || o.x >= gridR || colW <= 0f) return null
        val col = ((o.x - gridL) / colW).toInt().coerceAtMost(23)
        return when {
            o.y >= top && o.y < bottom -> Pick.Cell(((o.y - top) / rowH).toInt().coerceAtMost(6) * 24 + col)
            o.y >= stackTop && o.y < stackTop + stackH -> Pick.Hour(col)
            else -> null
        }
    }
}

internal class WeekGeo(width: Float, margin: Float, label: Float, value: Float) {
    val ins = min(margin, width * 0.06f)
    val labelW = min(label, width * 0.29f)
    val valueW = min(value, width * 0.22f)
    val left = ins + labelW
    val right = width - ins - valueW
    val colW = (right - left) / 7f
    fun x(i: Int) = left + colW * (i + 0.5f)
    fun at(x: Float) = if (x >= left && x < right) ((x - left) / colW).toInt().coerceAtMost(6) else -1
}

/**
 * One chart for the whole rhythm: 7 weekdays by 24 hours, with the totals for each hour punched beneath their columns and the
 * totals for each weekday beside their rows. Touch a cell, a column or a row and the reader closes on it.
 */
@Composable
private fun RhythmCard(r: Rhythm, complete: Boolean, pick: Pick?, select: (Pick?) -> Unit) {
    val c = LocalColors.current
    val measurer = rememberTextMeasurer()
    val tick = rememberTick()
    val reduce = LocalReduceMotion.current
    val peakCell = remember(r) { r.grid.indexOf(r.peakGrid).coerceAtLeast(0) }
    val glide = remember { Animatable(if (reduce || pick != null) 1f else 0f) }
    LaunchedEffect(reduce, pick == null) {
        if (reduce || pick != null) glide.snapTo(1f)
        else if (glide.value < 1f) {
            kotlinx.coroutines.delay(250)
            glide.animateTo(1f, tween(1100, easing = FastOutSlowInEasing))
        }
    }
    val shown = pick ?: Pick.Cell(peakCell)
    val peak = max(1, r.peakGrid)
    val peakHour = remember(r) { max(1, r.hourly.max()) }
    fun share(n: Int) = (n * 100.0 / r.total).roundToInt()
    val readout = when (val p = shown) {
        is Pick.Cell -> "${DAYS[p.index / 24]} ${"%02d".format(p.index % 24)}:00 · ${r.grid[p.index]}" + if (pick == null) " · PEAK" else ""
        is Pick.Hour -> "${"%02d".format(p.hour)}:00 · ${r.hourly[p.hour]} · ${share(r.hourly[p.hour])}%"
        is Pick.Weekday -> "${DAYS[p.row]} · ${r.weekday[p.row]} · ${share(r.weekday[p.row])}%"
    }
    val spoken = when (val p = shown) {
        is Pick.Cell -> "${DAYS[p.index / 24]} ${p.index % 24}:00, ${spokenCount(r.grid[p.index].toString())}"
        is Pick.Hour -> "Every ${p.hour}:00 hour, ${spokenCount(r.hourly[p.hour].toString())}, ${share(r.hourly[p.hour])} percent"
        is Pick.Weekday -> "Every ${DAYS[p.row]}, ${spokenCount(r.weekday[p.row].toString())}, ${share(r.weekday[p.row])} percent"
    }
    fun step(delta: Int, byDay: Boolean): Boolean {
        select(shown.step(delta, byDay))
        return true
    }
    val d = androidx.compose.ui.platform.LocalDensity.current
    val labelScale = d.fontScale
    val current by rememberUpdatedState(pick)
    val choose by rememberUpdatedState(select)
    Column {
        TextBlock(top = 18.dp, bottom = 8.dp) {
            Caps(readout + if (complete) " · IST" else " · INDEXED", Modifier.height(with(d) { 14.sp.toDp() * 2 }),
                color = if (pick == null) c.soft else c.accent, size = 10.sp, maxLines = 2)
        }
        Box(
            Modifier.fillMaxWidth().height(with(d) { CardGeo(1000f, density, labelScale).height.toDp() })
                .semantics {
                    contentDescription = "Punch card of commits by weekday and hour in IST, 00 through 23. Weekday totals on the right, hourly totals below. Busiest ${DAYS[peakCell / 24]} ${peakCell % 24}:00."
                    stateDescription = if (complete) spoken else "Indexed only. $spoken"
                    customActions = buildList {
                        if (shown is Pick.Cell) {
                            add(CustomAccessibilityAction("Hourly total") { select(Pick.Hour(shown.index % 24)); true })
                            add(CustomAccessibilityAction("Weekday total") { select(Pick.Weekday(shown.index / 24)); true })
                        }
                        add(CustomAccessibilityAction("Next hour") { step(1, false) })
                        add(CustomAccessibilityAction("Previous hour") { step(-1, false) })
                        add(CustomAccessibilityAction("Next weekday") { step(1, true) })
                        add(CustomAccessibilityAction("Previous weekday") { step(-1, true) })
                    }
                }
                .chartInput(r, d, tick) { dispatcher ->
                    var original: Pick? = null
                    var geometry = CardGeo(size.width.toFloat(), density, labelScale)
                    fun hit(p: Offset): Pick? {
                        if (geometry.width != size.width.toFloat()) geometry = CardGeo(size.width.toFloat(), density, labelScale)
                        return geometry.pick(p)
                    }
                    readChart(dispatcher, accepts = { original = current; hit(it) != null },
                        onFinish = { if (!it) choose(original) }) { position, _ ->
                        val next = hit(position)
                        if (next != null && next != current) { choose(next); tick() }
                    }
                },
        ) {
            PaperLayer(Modifier.matchParentSize(),
                build = {
                    val g = CardGeo(size.width, density, labelScale)
                    val style = Type.caps().copy(fontSize = g.text.toSp(), letterSpacing = (g.text * 0.06f).toSp(), color = c.soft)
                    fun mark(value: String, x: Float, y: Float, align: Float = 0f, limit: Float = size.width) {
                        val layout = measurer.measure(value, style)
                        val fitted = if (layout.size.width <= limit) layout else measurer.measure(value,
                            style.copy(fontSize = (g.text * limit / layout.size.width * 0.9f).toSp(), letterSpacing = 0.sp))
                        drawText(fitted, topLeft = Offset(x - fitted.size.width * align, y - fitted.size.height / 2))
                    }
                    val axisY = g.top * 0.4f
                    mark("IST", g.ins, axisY)
                    mark("TOTAL", g.totalR, axisY, 1f, g.totalR - g.totalL)
                    val hours = if (g.colW * 5 < g.text * 1.8f) listOf(0, 12, 23) else listOf(0, 6, 12, 18, 23)
                    for (hour in hours) mark(hour.toString().padStart(2, '0'), g.x(hour), axisY, 0.5f)
                    val rule = g.gridR + g.gap / 2
                    drawLine(c.ink.copy(alpha = 0.22f), Offset(rule, 0f), Offset(rule, g.bottom), 1f)
                    mark("ALL", g.ins, g.stackTop + g.stackH / 2)
                    for (row in 0 until 7) {
                        mark(DAYS[row], g.ins, g.y(row))
                        mark(r.weekday[row].toString(), g.totalR, g.y(row), 1f, g.totalR - g.totalL)
                        for (col in 0 until 24) {
                            val n = r.grid[row * 24 + col]; val ctr = Offset(g.x(col), g.y(row))
                            if (n > 0) punch(ctr, g.unit * (0.12f + 0.28f * sqrt(n / peak.toFloat()))) else drawCircle(c.ink.copy(alpha = 0.16f), 0.9.dp.toPx(), ctr)
                        }
                    }
                    // the hour's total: a stack of holes under its column
                    val rows = 5; val cell = g.stackH / rows
                    for (col in 0 until 24) {
                        val cut = ceil(r.hourly[col] * rows.toFloat() / peakHour).toInt().coerceIn(if (r.hourly[col] > 0) 1 else 0, rows)
                        for (k in 0 until rows) {
                            val ctr = Offset(g.x(col), g.stackTop + g.stackH - cell * (k + 0.5f))
                            if (k < cut) punch(ctr, min(g.colW, cell) * 0.36f) else drawCircle(c.ink.copy(alpha = 0.14f), 0.9.dp.toPx(), ctr)
                        }
                    }
                },
                overlay = {
                    val g = CardGeo(size.width, density, labelScale)
                    val g0 = if (pick == null && !reduce) glide.value else 1f
                    val sel = if (pick == null && g0 < 1f) null else shown
                    val rows = 5; val cell = g.stackH / rows
                    fun cellR(n: Int) = if (n > 0) g.unit * (0.12f + 0.28f * sqrt(n / peak.toFloat())) else 1.3.dp.toPx()
                    when (sel) {
                        is Pick.Cell -> {
                            val row = sel.index / 24; val col = sel.index % 24
                            with(Reader) { lit(Offset(g.x(col), g.y(row)), cellR(r.grid[sel.index]), c.accent); pawls(g.x(col), g.top + g.rowH * row + 1.dp.toPx(), g.top + g.rowH * (row + 1) - 1.dp.toPx(), c.accent, 3.5.dp, 0.dp) }
                        }
                        is Pick.Hour -> {
                            for (row in 0 until 7) with(Reader) { lit(Offset(g.x(sel.hour), g.y(row)), cellR(r.grid[row * 24 + sel.hour]), c.accent) }
                            val cut = ceil(r.hourly[sel.hour] * rows.toFloat() / peakHour).toInt().coerceIn(if (r.hourly[sel.hour] > 0) 1 else 0, rows)
                            for (k in 0 until cut) with(Reader) { lit(Offset(g.x(sel.hour), g.stackTop + g.stackH - cell * (k + 0.5f)), min(g.colW, cell) * 0.4f, c.accent) }
                            with(Reader) { pawls(g.x(sel.hour), g.top, g.stackTop + g.stackH, c.accent, 4.dp, 0.dp) }
                        }
                        is Pick.Weekday -> {
                            for (col in 0 until 24) with(Reader) { lit(Offset(g.x(col), g.y(sel.row)), cellR(r.grid[sel.row * 24 + col]), c.accent) }
                            with(Reader) { pawlsAcross(g.y(sel.row), g.gridL, g.totalR + 1.dp.toPx(), c.accent, 3.dp) }
                        }
                        null -> {
                            // the reader is still crossing the card towards the busiest hour
                            val row = peakCell / 24; val col = peakCell % 24
                            val t = g0
                            val x = g.x(0) + (g.x(col) - g.x(0)) * t
                            with(Reader) { pawls(x, g.top + g.rowH * row + 1.dp.toPx(), g.top + g.rowH * (row + 1) - 1.dp.toPx(), c.accent, 3.5.dp, 0.dp) }
                        }
                    }
                })
        }
    }
}

@Composable
private fun WeekCompareRows(a: Activity, onOpenDay: (java.time.LocalDate) -> Unit, col: Int, select: (Int) -> Unit) {
    val c = LocalColors.current; val measurer = rememberTextMeasurer(); val tick = rememberTick()
    val thisWeek = remember(a) { a.counts(7) }
    val last = remember(a) { a.counts(7, a.today.minusDays(7)) }
    val peak = max(1, max(thisWeek.max(), last.max()))
    val w = a.week
    val hasLast = w.previous != null
    val rows = remember(a) { listOfNotNull("LAST 7D" to thisWeek, if (hasLast) "PRIOR 7D" to last else null) }
    // Column i is the same weekday in both rows, so reading down a column compares like with like.
    val dates = remember(a.today) { List(7) { a.today.minusDays((6 - it).toLong()) } }
    val current by rememberUpdatedState(col)
    val choose by rememberUpdatedState(select)
    val dayFmt = remember { java.time.format.DateTimeFormatter.ofPattern("EEE d MMM", java.util.Locale.ENGLISH) }
    val rowH = 40.dp; val headH = 32.dp; val footH = 10.dp
    // The row labels set the width of the label column, so large text pushes the dots right instead of running into them.
    val smallStyle = Type.caps().copy(color = c.soft, fontSize = 8.5.sp)
    val labelWpx = remember(smallStyle, rows.size, measurer) { rows.maxOf { measurer.measure(it.first, smallStyle).size.width } }
    val typeScale = androidx.compose.ui.platform.LocalDensity.current
    val density = typeScale.density
    val valueStyle = Type.value(18.sp).copy(color = c.ink)
    val valueWidth = remember(measurer, valueStyle, a) {
        maxOf(40f * density, rows.maxOf { measurer.measure(it.second.sum().toString(), valueStyle).size.width } + 8f * density)
    }
    val labelWidth = maxOf(64f * density, labelWpx + 10f * density)
    Column {
        TextBlock(bottom = 6.dp) {
            val d = dates[col]
            Caps(buildString {
                append(d.format(dayFmt)).append(" · ").append(thisWeek[col])
                if (hasLast) append(if (typeScale.fontScale > 1.15f) "\nvs " else "  vs  ").append(d.minusDays(7).format(dayFmt)).append(" · ").append(last[col])
            }, Modifier.height(with(typeScale) { 14.sp.toDp() * 2 }), color = c.accent, size = 9.5.sp, maxLines = 2)
        }
        Box(Modifier.fillMaxWidth().height(headH + rowH * rows.size + footH)
            .semantics {
                contentDescription = rows.joinToString(". ") { "${it.first}: ${it.second.joinToString(", ")} commits per day, total ${it.second.sum()}" }
                stateDescription = "${dates[col].format(dayFmt)}: ${thisWeek[col]}" + if (hasLast) ", the same day a week earlier ${last[col]}" else ""
                customActions = listOf(
                    CustomAccessibilityAction("Next day") { select((col + 1).coerceAtMost(6)); true },
                    CustomAccessibilityAction("Previous day") { select((col - 1).coerceAtLeast(0)); true },
                )
            }
            .chartInput(a, labelWidth, valueWidth, tick) { dispatcher ->
                var original = 6
                val ins = Inset.toPx()
                fun at(p: Offset) = if (p.y >= 0 && p.y < size.height - footH.toPx())
                    WeekGeo(size.width.toFloat(), ins, labelWidth, valueWidth).at(p.x) else -1
                readChart(dispatcher, accepts = { original = current; at(it) >= 0 },
                    onFinish = { if (!it) choose(original) }) { position, _ ->
                    val i = at(position)
                    if (i >= 0 && i != current) { choose(i); tick() }
                }
            }) {
            PaperLayer(Modifier.matchParentSize(), build = {
                val g = WeekGeo(size.width, Inset.toPx(), labelWidth, valueWidth)
                val ins = g.ins; val rh = rowH.toPx(); val hh = headH.toPx()
                val colW = g.colW
                val small = if (g.labelW < labelWidth) smallStyle.copy(
                    fontSize = min(8.5.sp.toPx(), g.labelW / 6f).toSp(), letterSpacing = 0.sp
                ) else smallStyle
                val figure = if (g.valueW < valueWidth) valueStyle.copy(
                    fontSize = (18.sp.toPx() * g.valueW / valueWidth).toSp()
                ) else valueStyle
                val full = dates.map { measurer.measure(it.dayOfWeek.name.take(3), small) }
                val initials = full.maxOf { it.size.width } > colW * 0.92f   // big text: M T W T F S S
                for (i in 0 until 7) {
                    val l = if (initials) measurer.measure(dates[i].dayOfWeek.name.take(1), small) else full[i]
                    drawText(l, topLeft = Offset(g.x(i) - l.size.width / 2f, hh - l.size.height - 8.dp.toPx()))
                }
                rows.forEachIndexed { r, (label, v) ->
                    val cy = hh + rh * (r + 0.5f)
                    val l = measurer.measure(label, small); drawText(l, topLeft = Offset(ins, cy - l.size.height / 2f))
                    for (i in 0 until 7) { val ctr = Offset(g.x(i), cy); if (v[i] > 0) punch(ctr, min(colW, rh) * (0.10f + 0.34f * sqrt(v[i] / peak.toFloat()))) else drawCircle(c.ink.copy(alpha = 0.16f), 1.dp.toPx(), ctr) }
                    val t = measurer.measure(v.sum().toString(), figure); drawText(t, topLeft = Offset(size.width - ins - t.size.width, cy - t.size.height / 2f))
                }
            }, overlay = {
                val g = WeekGeo(size.width, Inset.toPx(), labelWidth, valueWidth)
                val rh = rowH.toPx(); val hh = headH.toPx(); val colW = g.colW
                val x = g.x(col)
                rows.forEachIndexed { r, (_, v) ->
                    with(Reader) { lit(Offset(x, hh + rh * (r + 0.5f)), if (v[col] > 0) min(colW, rh) * (0.10f + 0.34f * sqrt(v[col] / peak.toFloat())) else 1.3.dp.toPx(), c.accent) }
                }
                with(Reader) { pawls(x, hh, hh + rh * rows.size, c.accent, 4.dp, 1.dp) }
            })
        }
        TextBlock(top = 10.dp) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                for (date in listOfNotNull(dates[col], if (hasLast) dates[col].minusDays(7) else null)) {
                    Box(Modifier.heightIn(min = 48.dp).pressable(label = "Open $date on tape") { onOpenDay(date) },
                        contentAlignment = Alignment.Center) {
                        Caps("READ ${date.format(dayFmt)} →", color = c.accent)
                    }
                }
            }
            Caps(when {
                w.previous == null -> "Last week is not indexed yet"
                w.percent == null -> "${w.thisWeek} this week · none the week before"
                w.percent > 0 -> "Up ${w.percent}% on last week"
                w.percent < 0 -> "Down ${-w.percent}% on last week"
                else -> "Level with last week"
            }, color = c.ink, size = 9.5.sp)
        }
    }
}

/** Nothing to show yet: the paper says so itself, with a single line. */
@Composable
internal fun Placeholder(feed: Feed, headline: String) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        TextBlock(Modifier.clip(SheetTop), top = 30.dp, bottom = 18.dp) { Txt(headline, Type.headline(30.sp)) }
        TapeFeed(feed, height = 112.dp)
        TextBlock(Modifier.clip(SheetBottom), top = 24.dp) {}
    }
}
