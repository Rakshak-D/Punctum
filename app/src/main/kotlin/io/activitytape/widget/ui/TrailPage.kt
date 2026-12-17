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
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.drawText
import io.activitytape.widget.domain.*
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.*

private val SheetTop = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
private val SheetBottom = RoundedCornerShape(bottomStart = 28.dp, bottomEnd = 28.dp)
private val DATE = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH).withZone(Ist.ZONE)

/** Learning progress read from the account's public Deep-ML repository (progress.json). Hidden when there is none. */
@Composable
fun TrailPage(learning: Learning?, today: java.time.LocalDate, repoSetting: String, login: String, bottomInset: Dp, stale: Boolean, sync: io.activitytape.widget.SyncState, onOpenSettings: () -> Unit) {
    val c = LocalColors.current
    if (learning == null || learning.items.isEmpty()) {
        Column(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxWidth().clip(SheetTop).background(c.paper).padding(28.dp).padding(bottom = 40.dp)) {
                Caps("TRAIL")
                Spacer(Modifier.height(10.dp))
                Txt(when {
                    repoSetting.isBlank() -> "Trail is off."
                    sync is io.activitytape.widget.SyncState.Running -> "Reading progress…"
                    learning != null -> "No problems solved yet."
                    else -> "Progress unavailable."
                }, Type.headline(28.sp))
                Spacer(Modifier.height(8.dp))
                Txt("Punctum looks for a public repository named “${repoSetting.ifBlank { "deep-ml" }}” under $login with a progress.json file written by Deep-ML. When it exists, your solved problems appear here.", Type.body(), color = c.soft)
                Spacer(Modifier.height(20.dp))
                PunchButton("CHANGE REPOSITORY", filled = false, onClick = onOpenSettings)
            }
        }
        return
    }
    val stats = remember(learning, today) { LearningStats(learning, today) }
    val uri = LocalUriHandler.current
    val last30 = remember(stats) { stats.lastDays(30) }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottomInset + 28.dp)) {
        item {
            Column(Modifier.fillMaxWidth().clip(SheetTop).background(c.paper).padding(horizontal = 24.dp).padding(top = 22.dp, bottom = 8.dp)) {
                if (stale) Caps("CACHED PROGRESS · REFRESH FAILED", color = c.accent)
                Caps("TRAIL · ${learning.repo.uppercase()}")
                Row(verticalAlignment = Alignment.Bottom) {
                    Txt(stats.total.toString(), Type.numeral(with(androidx.compose.ui.platform.LocalDensity.current) { (if (stats.total >= 1000) 58.dp else if (stats.total >= 100) 84.dp else 120.dp).toSp() }))
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.padding(bottom = 20.dp)) {
                        Caps("SOLVED", color = c.ink.copy(alpha = 0.8f))
                        Spacer(Modifier.height(4.dp))
                        Txt("${stats.activeDays} active ${if (stats.activeDays == 1) "day" else "days"} · %.1f a day".format(Locale.ENGLISH, stats.pace), Type.data(11.5.sp), color = c.soft)
                    }
                }
            }
        }
        item {
            Section("LAST 30 DAYS") {
                MiniTape(last30)
                TextBlock(top = 8.dp) { Txt(if (stats.streak > 0) "${stats.streak}-day learning streak." else "No problem solved in the last day or two.", Type.data(11.5.sp), color = c.soft) }
            }
        }
        item {
            Section("BY KIND") {
                Column { stats.byKind.forEach { (k, n) -> DotRow(k.replaceFirstChar { it.uppercase() }, n, stats.total) } }
            }
        }
        item {
            Section("BY DIFFICULTY") {
                Column {
                    listOf("easy", "medium", "hard").forEach { d -> stats.byDifficulty[d]?.let { DotRow(d.replaceFirstChar { it.uppercase() }, it, stats.total) } }
                    stats.byDifficulty.filterKeys { it !in listOf("easy", "medium", "hard") }.forEach { (d, n) -> DotRow(d.replaceFirstChar { it.uppercase() }, n, stats.total) }
                }
            }
        }
        if (stats.byCategory.isNotEmpty()) item {
            Section("TOPICS") { Column { stats.byCategory.take(6).forEach { (k, n) -> DotRow(k, n, stats.total) } } }
        }
        item { Column(Modifier.fillMaxWidth().background(c.paper).padding(horizontal = 24.dp).padding(top = 26.dp, bottom = 6.dp)) { Caps("RECENTLY SOLVED", size = 9.5.sp) } }
        items(stats.items.take(12)) { it ->
            Row(Modifier.fillMaxWidth().background(c.paper).pressable(enabled = safeLink(it.url, learning = true), label = "${it.title}, ${it.difficulty}. Opens on Deep-ML.") { uri.openExternal(it.url, learning = true) }.padding(horizontal = 24.dp, vertical = 11.dp), verticalAlignment = Alignment.Top) {
                Txt(DATE.format(Instant.ofEpochMilli(it.solvedMs)), Type.data(12.sp), Modifier.widthIn(min = 52.dp).padding(top = 2.dp, end = 8.dp), color = c.soft)
                Column(Modifier.weight(1f)) {
                    Caps("${it.kind} · ${it.difficulty}", color = c.accent, size = 9.sp)
                    Spacer(Modifier.height(2.dp)); Txt(it.title, Type.body(15.sp), maxLines = 2)
                }
            }
        }
        item {
            Column(Modifier.fillMaxWidth().clip(SheetBottom).background(c.paper).padding(24.dp)) {
                Txt("Read from ${learning.repo}/progress.json${if (learning.generatedMs > 0) ", generated ${DATE.format(Instant.ofEpochMilli(learning.generatedMs))}" else ""}. Nothing is written back.", Type.data(11.sp), color = c.soft)
            }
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
                if (n > 0) punch(ctr, min(colW, size.height) * (0.14f + 0.34f * sqrt(n / peak.toFloat()))) else drawCircle(c.ink.copy(alpha = 0.16f), 1.dp.toPx(), ctr)
            }
        })
    }
}

/** A label, a row of 20 slots punched in proportion to the share, and the number; all drawn on one paper layer. */
@Composable
private fun DotRow(label: String, n: Int, total: Int) {
    val c = LocalColors.current; val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    val filled = ((n * 20.0) / max(1, total)).roundToInt().coerceIn(if (n > 0) 1 else 0, 20)
    Box(Modifier.fillMaxWidth().height(34.dp).semantics(mergeDescendants = true) { contentDescription = "$label: $n of $total" }) {
        PaperLayer(Modifier.matchParentSize(), build = {
            val ins = Inset.toPx(); val labelW = 108.dp.toPx(); val valueW = 36.dp.toPx(); val w = (size.width - 2 * ins - labelW - valueW) / 20f
            val l = measurer.measure(label, Type.bodyMedium(14.sp).copy(color = c.ink), overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, softWrap = false, maxLines = 1, constraints = androidx.compose.ui.unit.Constraints(maxWidth = (labelW - 10.dp.toPx()).toInt())); drawText(l, topLeft = Offset(ins, (size.height - l.size.height) / 2f))
            for (i in 0 until 20) { val ctr = Offset(ins + labelW + w * (i + 0.5f), size.height / 2); if (i < filled) punch(ctr, min(w, size.height) * 0.36f) else drawCircle(c.ink.copy(alpha = 0.16f), 1.dp.toPx(), ctr) }
            val t = measurer.measure(n.toString(), Type.value(17.sp).copy(color = c.ink)); drawText(t, topLeft = Offset(size.width - ins - t.size.width, (size.height - t.size.height) / 2f))
        })
    }
}
