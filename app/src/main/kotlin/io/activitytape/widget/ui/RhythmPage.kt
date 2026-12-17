package io.activitytape.widget.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*
import androidx.compose.ui.semantics.semantics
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
    val insights = remember(activity) { activity.insights() }
    val lead = insights.firstOrNull { it.id == "rhythm" }
    // The lead and the week comparison are already on this page as charts; what is left are facts nothing else shows.
    val readings = remember(insights) { insights.filter { it.id != "rhythm" && it.id != "week" && it.figure.isNotEmpty() } }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottomInset + 28.dp)) {
        item {
            TextBlock(Modifier.clip(SheetTop), top = 22.dp, bottom = 6.dp) {
                Caps(if (!activity.covers(r.days)) "${dayCount(r.days).uppercase()} · PARTIAL" else dayCount(r.days).uppercase(), color = if (!activity.covers(r.days)) c.accent else c.soft)
                Spacer(Modifier.height(10.dp))
                Txt(lead?.title ?: "When you work", Type.headline(32.sp))
            }
        }
        item { RhythmCard(r) }
        if (activity.covers(7)) item { Section("") { WeekCompareRows(activity, onOpenDay) } }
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

private sealed interface Pick {
    data class Cell(val index: Int) : Pick       // weekday * 24 + hour
    data class Hour(val hour: Int) : Pick
    data class Weekday(val row: Int) : Pick
}

/** Where the rhythm card puts things, so drawing and touch agree. */
private class CardGeo(val width: Float, val d: Float, labelScale: Float) {
    val ins = Inset.value * d
    val labelW = (if (labelScale > 1.3f) 52f else 32f) * d
    val meterW = 40f * d
    val gridL = ins + labelW
    val gridR = width - ins - meterW
    val colW = (gridR - gridL) / 24f
    val rowH = 26f * d
    val gridH = rowH * 7
    val stackTop = gridH + 14f * d
    val stackH = 54f * d
    val labelTop = stackTop + stackH + 6f * d
    val height = labelTop + 18f * d
    val unit = min(colW, rowH)
    fun x(h: Int) = gridL + colW * (h + 0.5f)
    fun y(row: Int) = rowH * (row + 0.5f)
    fun pick(o: Offset): Pick? {
        val col = floor((o.x - gridL) / colW).toInt()
        return when {
            o.y in 0f..gridH && col in 0..23 -> Pick.Cell(((o.y / rowH).toInt().coerceIn(0, 6)) * 24 + col)
            o.y > gridH && o.y <= labelTop && col in 0..23 -> Pick.Hour(col)
            o.y in 0f..gridH && o.x >= gridR -> Pick.Weekday((o.y / rowH).toInt().coerceIn(0, 6))
            else -> null
        }
    }
}

/**
 * One chart for the whole rhythm: 7 weekdays by 24 hours, with the totals for each hour punched beneath their columns and the
 * totals for each weekday beside their rows. Touch a cell, a column or a row and the reader closes on it.
 */
@Composable
private fun RhythmCard(r: Rhythm) {
    val c = LocalColors.current
    val measurer = rememberTextMeasurer()
    val tick = rememberTick()
    val reduce = LocalReduceMotion.current
    val peakCell = remember(r) { r.grid.indexOf(r.peakGrid).coerceAtLeast(0) }
    var pick by remember(r) { mutableStateOf<Pick?>(null) }
    // On arrival the reader slides across the card and settles on the busiest hour: the chart shows how to be read.
    val glide = remember(r) { Animatable(if (reduce) 1f else 0f) }
    LaunchedEffect(r) { if (!reduce) { glide.snapTo(0f); kotlinx.coroutines.delay(250); glide.animateTo(1f, tween(1100, easing = FastOutSlowInEasing)) } }
    val shown = pick ?: Pick.Cell(peakCell)
    val peak = max(1, r.peakGrid)
    val peakHour = max(1, r.hourly.max()); val peakDay = max(1, r.weekday.max())
    val readout = when (val p = shown) {
        is Pick.Cell -> "${DAYS[p.index / 24]} ${"%02d".format(p.index % 24)}:00 · ${r.grid[p.index]}" + if (pick == null) "  ·  BUSIEST" else ""
        is Pick.Hour -> "${"%02d".format(p.hour)}:00 · ${r.hourly[p.hour]} · ${(r.hourly[p.hour] * 100f / max(1, r.total)).roundToInt()}%"
        is Pick.Weekday -> "${DAYS[p.row]} · ${r.weekday[p.row]} · ${(r.weekday[p.row] * 100f / max(1, r.total)).roundToInt()}%"
    }
    val spoken = when (val p = shown) {
        is Pick.Cell -> "${DAYS[p.index / 24]} ${p.index % 24}:00, ${spokenCount(r.grid[p.index].toString())}"
        is Pick.Hour -> "Every ${p.hour}:00 hour, ${spokenCount(r.hourly[p.hour].toString())}"
        is Pick.Weekday -> "Every ${DAYS[p.row]}, ${spokenCount(r.weekday[p.row].toString())}"
    }
    fun step(delta: Int, byDay: Boolean): Boolean {
        val cur = (pick as? Pick.Cell)?.index ?: peakCell
        pick = Pick.Cell((cur + if (byDay) delta * 24 else delta + 168) % 168); return true
    }
    val labelStyle = Type.caps().copy(color = c.soft, fontSize = 8.5.sp)
    val d = androidx.compose.ui.platform.LocalDensity.current
    val labelScale = d.fontScale
    Column {
        TextBlock(top = 18.dp, bottom = 8.dp) {
            Caps(readout, color = if (pick == null) c.soft else c.accent, size = 9.5.sp, maxLines = 2)
        }
        Box(
            Modifier.fillMaxWidth().height(with(d) { CardGeo(1000f, density, labelScale).height.toDp() })
                .semantics {
                    contentDescription = "Punch card of commits by weekday and hour, with totals for each. Busiest ${DAYS[peakCell / 24]} ${peakCell % 24}:00."
                    stateDescription = spoken
                    customActions = listOf(
                        CustomAccessibilityAction("Next hour") { step(1, false) }, CustomAccessibilityAction("Previous hour") { step(-1, false) },
                        CustomAccessibilityAction("Next weekday") { step(1, true) }, CustomAccessibilityAction("Previous weekday") { step(6, true) },
                    )
                }
                .pointerInput(r) {
                    val g = CardGeo(size.width.toFloat(), density, labelScale)
                    fun set(o: Offset) { val p = g.pick(o); if (p != null && p != pick) { pick = p; tick() } }
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        set(down.position)
                        do {
                            val ev = awaitPointerEvent(); val ch = ev.changes.firstOrNull() ?: break
                            if (ch.isConsumed) break
                            val drag = ch.position - down.position
                            if (abs(drag.x) > viewConfiguration.touchSlop && abs(drag.x) > abs(drag.y)) ch.consume()
                            set(ch.position)
                        } while (ch.pressed)
                    }
                },
        ) {
            PaperLayer(Modifier.matchParentSize(),
                build = {
                    val g = CardGeo(size.width, density, labelScale)
                    for (row in 0 until 7) {
                        val l = measurer.measure(DAYS[row], labelStyle); drawText(l, topLeft = Offset(g.ins, g.y(row) - l.size.height / 2f))
                        for (col in 0 until 24) {
                            val n = r.grid[row * 24 + col]; val ctr = Offset(g.x(col), g.y(row))
                            if (n > 0) punch(ctr, g.unit * (0.12f + 0.36f * sqrt(n / peak.toFloat()))) else drawCircle(c.ink.copy(alpha = 0.16f), 0.9.dp.toPx(), ctr)
                        }
                        // the weekday's total: four slots, as many cut as its share of the busiest day
                        val cut = ceil(r.weekday[row] * 4f / peakDay).toInt().coerceIn(if (r.weekday[row] > 0) 1 else 0, 4)
                        for (k in 0 until 4) {
                            val ctr = Offset(g.gridR + 10.dp.toPx() + k * 8.dp.toPx(), g.y(row))
                            if (k < cut) punch(ctr, 3.2.dp.toPx()) else drawCircle(c.ink.copy(alpha = 0.16f), 0.9.dp.toPx(), ctr)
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
                    for (h in listOf(0, 6, 12, 18)) { val l = measurer.measure("%02d".format(h), labelStyle); drawText(l, topLeft = Offset(g.x(h) - l.size.width / 2f, g.labelTop)) }
                },
                overlay = {
                    val g = CardGeo(size.width, density, labelScale)
                    val g0 = glide.value
                    val sel = if (pick == null && g0 < 1f) null else shown
                    val rows = 5; val cell = g.stackH / rows
                    fun cellR(n: Int) = if (n > 0) g.unit * (0.12f + 0.36f * sqrt(n / peak.toFloat())) else 1.3.dp.toPx()
                    when (sel) {
                        is Pick.Cell -> {
                            val row = sel.index / 24; val col = sel.index % 24
                            with(Reader) { lit(Offset(g.x(col), g.y(row)), cellR(r.grid[sel.index]), c.accent); pawls(g.x(col), g.rowH * row + 1.dp.toPx(), g.rowH * (row + 1) - 1.dp.toPx(), c.accent, 3.5.dp, 0.dp) }
                        }
                        is Pick.Hour -> {
                            for (row in 0 until 7) with(Reader) { lit(Offset(g.x(sel.hour), g.y(row)), cellR(r.grid[row * 24 + sel.hour]), c.accent) }
                            val cut = ceil(r.hourly[sel.hour] * rows.toFloat() / peakHour).toInt().coerceIn(if (r.hourly[sel.hour] > 0) 1 else 0, rows)
                            for (k in 0 until cut) with(Reader) { lit(Offset(g.x(sel.hour), g.stackTop + g.stackH - cell * (k + 0.5f)), min(g.colW, cell) * 0.4f, c.accent) }
                            with(Reader) { pawls(g.x(sel.hour), 0f, g.stackTop + g.stackH, c.accent, 4.dp, 0.dp) }
                        }
                        is Pick.Weekday -> {
                            for (col in 0 until 24) with(Reader) { lit(Offset(g.x(col), g.y(sel.row)), cellR(r.grid[sel.row * 24 + col]), c.accent) }
                            val cut = ceil(r.weekday[sel.row] * 4f / peakDay).toInt().coerceIn(if (r.weekday[sel.row] > 0) 1 else 0, 4)
                            for (k in 0 until cut) with(Reader) { lit(Offset(g.gridR + 10.dp.toPx() + k * 8.dp.toPx(), g.y(sel.row)), 3.2.dp.toPx(), c.accent) }
                            with(Reader) { pawlsAcross(g.y(sel.row), g.gridL - 4.dp.toPx(), g.gridR + 10.dp.toPx() + 3 * 8.dp.toPx() + 8.dp.toPx(), c.accent, 4.dp) }
                        }
                        null -> {
                            // the reader is still crossing the card towards the busiest hour
                            val row = peakCell / 24; val col = peakCell % 24
                            val t = g0
                            val x = g.x(0) + (g.x(col) - g.x(0)) * t
                            with(Reader) { pawls(x, g.rowH * row + 1.dp.toPx(), g.rowH * (row + 1) - 1.dp.toPx(), c.accent, 3.5.dp, 0.dp) }
                        }
                    }
                })
        }
    }
}

@Composable
private fun WeekCompareRows(a: Activity, onOpenDay: (java.time.LocalDate) -> Unit) {
    val c = LocalColors.current; val measurer = rememberTextMeasurer(); val tick = rememberTick()
    val thisWeek = a.counts(7); val last = a.counts(7, a.today.minusDays(7))
    val peak = max(1, max(thisWeek.max(), last.max()))
    val w = a.week
    val hasLast = w.previous != null
    val rows = listOfNotNull("THIS WEEK" to thisWeek, if (hasLast) "LAST WEEK" to last else null)
    // Column i is the same weekday in both rows, so reading down a column compares like with like.
    val dates = List(7) { a.today.minusDays((6 - it).toLong()) }
    var col by remember(a.today) { mutableIntStateOf(6) }
    val dayFmt = remember { java.time.format.DateTimeFormatter.ofPattern("EEE d MMM", java.util.Locale.ENGLISH) }
    val rowH = 40.dp; val headH = 32.dp; val footH = 10.dp
    // The row labels set the width of the label column, so large text pushes the dots right instead of running into them.
    val smallStyle = Type.caps().copy(color = c.soft, fontSize = 8.5.sp)
    val labelWpx = remember(smallStyle, rows.size) { rows.maxOf { measurer.measure(it.first, smallStyle).size.width } }
    val density = androidx.compose.ui.platform.LocalDensity.current.density
    fun labelW(ins: Float) = maxOf(84f * density, labelWpx + 12f * density)
    Column {
        TextBlock(bottom = 6.dp) {
            val d = dates[col]
            Caps(buildString {
                append(d.format(dayFmt)).append(" · ").append(thisWeek[col])
                if (hasLast) append("   vs   ").append(d.minusDays(7).format(dayFmt)).append(" · ").append(last[col])
            }, color = c.accent, size = 9.5.sp, maxLines = 2)
        }
        Box(Modifier.fillMaxWidth().height(headH + rowH * rows.size + footH)
            .semantics {
                contentDescription = rows.joinToString(". ") { "${it.first}: ${it.second.joinToString(", ")} commits per day, total ${it.second.sum()}" }
                stateDescription = "${dates[col].format(dayFmt)}: ${thisWeek[col]}" + if (hasLast) ", the same day a week earlier ${last[col]}" else ""
                customActions = listOf(
                    CustomAccessibilityAction("Next day") { col = (col + 1).coerceAtMost(6); true },
                    CustomAccessibilityAction("Previous day") { col = (col - 1).coerceAtLeast(0); true },
                )
            }
            .pointerInput(a) {
                val ins = Inset.toPx(); val labelW = labelW(ins); val valueW = 44.dp.toPx()
                fun at(x: Float) = ((x - ins - labelW) / ((size.width - 2 * ins - labelW - valueW) / 7f)).toInt().takeIf { x >= ins + labelW && it in 0..6 } ?: -1
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    var i = at(down.position.x); if (i >= 0 && i != col) { col = i; tick() }
                    do {
                        val ev = awaitPointerEvent(); val ch = ev.changes.firstOrNull() ?: break
                        if (ch.isConsumed) break
                        val drag = ch.position - down.position
                        if (kotlin.math.abs(drag.x) > viewConfiguration.touchSlop && kotlin.math.abs(drag.x) > kotlin.math.abs(drag.y)) ch.consume()
                        i = at(ch.position.x); if (i >= 0 && i != col) { col = i; tick() }
                    } while (ch.pressed)
                }
            }) {
            PaperLayer(Modifier.matchParentSize(), build = {
                val ins = Inset.toPx(); val rh = rowH.toPx(); val hh = headH.toPx(); val labelW = labelW(ins); val valueW = 44.dp.toPx()
                val colW = (size.width - 2 * ins - labelW - valueW) / 7f
                val small = smallStyle
                val full = dates.map { measurer.measure(it.dayOfWeek.name.take(3), small) }
                val initials = full.maxOf { it.size.width } > colW * 0.92f   // big text: M T W T F S S
                for (i in 0 until 7) {
                    val l = if (initials) measurer.measure(dates[i].dayOfWeek.name.take(1), small) else full[i]
                    drawText(l, topLeft = Offset(ins + labelW + colW * (i + 0.5f) - l.size.width / 2f, hh - l.size.height - 8.dp.toPx()))
                }
                rows.forEachIndexed { r, (label, v) ->
                    val cy = hh + rh * (r + 0.5f)
                    val l = measurer.measure(label, small); drawText(l, topLeft = Offset(ins, cy - l.size.height / 2f))
                    for (i in 0 until 7) { val ctr = Offset(ins + labelW + colW * (i + 0.5f), cy); if (v[i] > 0) punch(ctr, min(colW, rh) * (0.10f + 0.34f * sqrt(v[i] / peak.toFloat()))) else drawCircle(c.ink.copy(alpha = 0.16f), 1.dp.toPx(), ctr) }
                    val t = measurer.measure(v.sum().toString(), Type.value(18.sp).copy(color = c.ink)); drawText(t, topLeft = Offset(size.width - ins - t.size.width, cy - t.size.height / 2f))
                }
            }, overlay = {
                val ins = Inset.toPx(); val rh = rowH.toPx(); val hh = headH.toPx(); val labelW = labelW(ins); val valueW = 44.dp.toPx(); val colW = (size.width - 2 * ins - labelW - valueW) / 7f
                val x = ins + labelW + colW * (col + 0.5f)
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
