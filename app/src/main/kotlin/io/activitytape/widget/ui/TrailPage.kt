package io.activitytape.widget.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.activitytape.widget.domain.*
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.*

private val SheetTop = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
private val SheetBottom = RoundedCornerShape(bottomStart = 28.dp, bottomEnd = 28.dp)
private val DATE = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH).withZone(Ist.ZONE)

/** The three difficulties are three hole sizes, whatever the file calls them. Anything unrecognised is read as medium. */
internal fun difficultyRank(d: String): Int = when (d.lowercase()) { "easy" -> 0; "hard" -> 2; else -> 1 }

/**
 * Progress read from the account's public Deep-ML repository (`progress.json`). Reached only when that file was found.
 *
 * Every solved problem is one hole in a punched card: a row for each topic, a hole for each problem, its size the problem's
 * difficulty. Progress is a pattern you can see fill up, and a hole read with a finger names the problem.
 */
@Composable
fun TrailPage(learning: Learning, today: java.time.LocalDate, bottomInset: Dp, stale: Boolean) {
    val c = LocalColors.current
    val stats = remember(learning, today) { LearningStats(learning, today) }
    val uri = LocalUriHandler.current
    val last30 = remember(stats) { stats.lastDays(30) }
    var kind by rememberSaveable(learning.repo) { mutableStateOf<String?>(null) }
    val tick = rememberTick()

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val columns = ((maxWidth - Inset * 2) / 17.dp).toInt().coerceIn(1, 36)
        val rows = remember(stats, kind, columns) { trailRows(stats.items, kind, columns) }
        val recent = remember(stats, kind) { stats.items.asSequence().filter { kind == null || it.kind == kind }.take(8).toList() }
        val selected = remember(rows) { mutableStateOf<LearningItem?>(null) }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottomInset + 28.dp)) {
            item {
                Column(Modifier.fillMaxWidth().clip(SheetTop).background(c.paper).padding(horizontal = 24.dp).padding(top = 22.dp, bottom = 8.dp)) {
                    Caps(if (stale) "CACHED · ${learning.repo.uppercase()}" else learning.repo.uppercase(), color = if (stale) c.accent else c.soft)
                    Row(verticalAlignment = Alignment.Bottom) {
                        Txt(stats.total.toString(), Type.numeral(with(LocalDensity.current) { (if (stats.total >= 1000) 58.dp else if (stats.total >= 100) 84.dp else 120.dp).toSp() }))
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.padding(bottom = 20.dp)) {
                            Caps("SOLVED", color = c.ink.copy(alpha = 0.8f))
                            Spacer(Modifier.height(4.dp))
                            Txt("%.1f a day".format(Locale.ENGLISH, stats.pace), Type.data(11.5.sp), color = c.soft)
                        }
                    }
                }
            }
            item {
                // Momentum: the last thirty days, with the streak as a number only when there is one.
                Section("") {
                    MiniTape(last30)
                    if (stats.streak > 0) TextBlock(top = 8.dp) { Caps("${stats.streak}-DAY STREAK", color = c.accent) }
                }
            }
            if (stats.byKind.size > 1) item {
                TextBlock(top = 18.dp, bottom = 4.dp) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Choice("ALL", kind == null) { tick(); kind = null }
                        stats.byKind.keys.forEach { k -> Choice(k.uppercase(), kind == k) { tick(); kind = if (kind == k) null else k } }
                    }
                }
            }
            stickyHeader {
                ReadingKey(selected.value) { uri.openExternal(it, learning = true) }
            }
            items(rows, key = { it.key }) { line ->
                if (line.start == 0) TextBlock(top = 12.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Txt(line.topic, Type.bodyMedium(15.sp), Modifier.weight(1f).padding(end = 12.dp), maxLines = 2)
                        Txt(line.total.toString(), Type.data(12.sp), color = c.soft)
                    }
                }
                TrailLine(line, columns, selected)
            }
            item { TextBlock(top = 22.dp, bottom = 4.dp) { Caps("RECENT", size = 9.5.sp) } }
            items(recent) { it ->
                Row(Modifier.fillMaxWidth().background(c.paper).pressable(enabled = safeLink(it.url, learning = true), label = "${it.title}, ${it.difficulty}. Opens on Deep-ML.") { uri.openExternal(it.url, learning = true) }.padding(horizontal = 24.dp, vertical = 11.dp), verticalAlignment = Alignment.Top) {
                    Txt(DATE.format(Instant.ofEpochMilli(it.solvedMs)), Type.data(12.sp), Modifier.widthIn(min = 52.dp).padding(top = 2.dp, end = 8.dp), color = c.soft)
                    Column(Modifier.weight(1f)) {
                        Caps("${it.category} · ${it.difficulty}", color = c.accent, size = 9.sp)
                        Spacer(Modifier.height(2.dp)); Txt(it.title, Type.body(15.sp), maxLines = 2)
                    }
                }
            }
            item { TextBlock(Modifier.clip(SheetBottom), top = 24.dp) {} }
        }
    }
}

@Composable
private fun MiniTape(values: IntArray) {
    val c = LocalColors.current; val peak = max(1, values.max())
    Box(Modifier.fillMaxWidth().height(44.dp).semantics { contentDescription = "Problems solved per day over the last ${values.size} days: ${values.joinToString(", ")}" }) {
        PaperLayer(Modifier.matchParentSize(), build = {
            val ins = Inset.toPx(); val colW = (size.width - 2 * ins) / values.size
            values.forEachIndexed { i, n ->
                val ctr = Offset(ins + colW * (i + 0.5f), size.height / 2)
                if (n > 0) punch(ctr, min(colW, size.height) * (0.14f + 0.26f * sqrt(n / peak.toFloat()))) else drawCircle(c.ink.copy(alpha = 0.16f), 1.dp.toPx(), ctr)
            }
        })
    }
}

internal class TrailRow(val topic: String, val total: Int, val start: Int, val items: List<LearningItem>) {
    val key = "topic:$start:$topic"
}

internal fun trailRows(items: List<LearningItem>, kind: String?, columns: Int): List<TrailRow> {
    val groups = items.asSequence().filter { kind == null || it.kind == kind }.groupBy { it.category }
    return buildList {
        for (topic in groups.keys.sortedWith(compareByDescending<String> { groups.getValue(it).size }.thenBy { it })) {
            val sorted = groups.getValue(topic).sortedBy { it.solvedMs }
            sorted.chunked(columns).forEachIndexed { i, row -> add(TrailRow(topic, sorted.size, i * columns, row)) }
        }
    }
}

@Composable
private fun ReadingKey(item: LearningItem?, open: (String) -> Unit) {
    val c = LocalColors.current
    val height = with(LocalDensity.current) { maxOf(60.dp, 14.sp.toDp() + 15.sp.toDp() * 1.5f) }
    val link = item?.url?.takeIf { safeLink(it, learning = true) }
    val action = if (link != null) Modifier.pressable(label = "${item.title}. Open problem") { open(link) } else Modifier
    Box(Modifier.fillMaxWidth().height(height).background(c.paper).then(action).padding(horizontal = Inset),
        contentAlignment = Alignment.CenterStart) {
        if (item == null) {
            Row(Modifier.fillMaxWidth().semantics { contentDescription = "Hole size shows difficulty" },
                horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                listOf("Easy", "Medium", "Hard").forEachIndexed { i, label ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        androidx.compose.foundation.Canvas(Modifier.size(16.dp)) {
                            drawCircle(c.ink, size.width * (0.15f + 0.1f * i))
                        }
                        Caps(label, size = 10.sp)
                    }
                }
            }
        } else Column {
            Caps("${item.difficulty} · ${DATE.format(Instant.ofEpochMilli(item.solvedMs))}" +
                if (link != null) "   OPEN →" else "", color = c.accent)
            Txt(item.title, Type.body(15.sp), maxLines = 1)
        }
    }
}

@Composable
private fun TrailLine(line: TrailRow, columns: Int, selected: MutableState<LearningItem?>) {
    val c = LocalColors.current
    val tick = rememberTick()
    fun choose(index: Int): Boolean {
        val item = line.items.getOrNull(index) ?: return false
        if (selected.value !== item) { selected.value = item; tick() }
        return true
    }
    Box(Modifier.fillMaxWidth().height(48.dp)
        .semantics {
            val at = line.items.indexOfFirst { it === selected.value }
            contentDescription = "Solved problems by topic: ${line.topic}, ${line.start + 1} to ${line.start + line.items.size} of ${line.total}"
            if (at >= 0) stateDescription = line.items[at].let { "${it.title}, ${it.difficulty}" }
            customActions = listOf(
                CustomAccessibilityAction("Next problem") { choose((at + 1) % line.items.size) },
                CustomAccessibilityAction("Previous problem") { choose(if (at <= 0) line.items.lastIndex else at - 1) },
            )
        }
        .chartInput(line, columns, tick) { dispatcher ->
            val margin = Inset.toPx()
            var original: LearningItem? = null
            fun at(x: Float) = floor((x - margin) * columns / (size.width - 2 * margin)).toInt()
            readChart(dispatcher, accepts = {
                original = selected.value
                at(it.x) in line.items.indices && it.y in 0f..size.height.toFloat()
            }, onFinish = { if (!it) selected.value = original }) { p, _ -> choose(at(p.x)) }
        }) {
        PaperLayer(Modifier.matchParentSize(), build = {
            val slot = (size.width - 2 * Inset.toPx()) / columns
            repeat(columns) { i ->
                val centre = Offset(Inset.toPx() + slot * (i + 0.5f), size.height / 2)
                val item = line.items.getOrNull(i)
                if (item != null) punch(centre, min(slot, 18.dp.toPx()) * (0.17f + 0.11f * difficultyRank(item.difficulty)))
                else drawCircle(c.ink.copy(alpha = 0.14f), 0.9.dp.toPx(), centre)
            }
        }, overlay = {
            val i = line.items.indexOfFirst { it === selected.value }
            if (i >= 0) {
                val slot = (size.width - 2 * Inset.toPx()) / columns
                val x = Inset.toPx() + slot * (i + 0.5f)
                with(Reader) {
                    lit(Offset(x, size.height / 2), min(slot, 18.dp.toPx()) * (0.17f + 0.11f * difficultyRank(line.items[i].difficulty)), c.accent)
                    pawls(x, 4.dp.toPx(), size.height - 4.dp.toPx(), c.accent, 4.dp, 0.dp)
                }
            }
        })
    }
}
