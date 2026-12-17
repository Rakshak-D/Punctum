package io.activitytape.widget.ui

import androidx.compose.animation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.text.drawText
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.activitytape.widget.domain.*
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.*

private val SheetTop = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
private val SheetBottom = RoundedCornerShape(bottomStart = 28.dp, bottomEnd = 28.dp)
private val AGO = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH).withZone(Ist.ZONE)

private val DAY = DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH)

@Composable
fun ReposPage(activity: Activity?, hidden: Set<String>, onToggle: (String) -> Unit, onShowAll: () -> Unit, bottomInset: Dp) {
    val c = LocalColors.current
    val hiddenCount = hidden.size
    var window by rememberSaveable { mutableIntStateOf(30) }
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    if (activity == null || (activity.total == 0 && hiddenCount == 0)) { Placeholder(Feed.BLANK, "No repositories yet"); return }
    val repos = remember(activity, window) { activity.repos(window) }
    // One strip per repository on a shared scale: the page reads as a multitrack tape, one track per repository.
    val daily = remember(activity, window) { repoDays(activity, window) }
    val scale = remember(daily) { max(1, daily.values.maxOfOrNull { it.max() } ?: 1) }
    val uri = LocalUriHandler.current
    val tick = rememberTick()

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottomInset + 28.dp)) {
        item {
            Column(Modifier.fillMaxWidth().clip(SheetTop).background(c.paper).padding(horizontal = 24.dp).padding(top = 22.dp, bottom = 6.dp)) {
                Caps(if (!activity.covers(window)) "${dayCount(window).uppercase()} · PARTIAL" else dayCount(window).uppercase(), color = if (!activity.covers(window)) c.accent else c.soft)
                Spacer(Modifier.height(10.dp))
                Txt(if (repos.isEmpty()) "Nothing in this window" else "${repos.size} ${if (repos.size == 1) "repository" else "repositories"}", Type.headline(30.sp))
                Spacer(Modifier.height(14.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { for (w in listOf(7, 30, 90)) Choice("${w}D", window == w) { tick(); window = w } }
            }
        }
        if (hiddenCount > 0) {
            item("hidden") { TextBlock(top = 10.dp) { Caps("HIDDEN", maxLines = 1) } }
            items(hidden.sorted(), key = { "hidden:$it" }) { name ->
                Row(Modifier.fillMaxWidth().background(c.paper).heightIn(min = 48.dp)
                    .pressable(label = "Restore $name") { onToggle(name) }
                    .padding(horizontal = Inset), verticalAlignment = Alignment.CenterVertically) {
                    Txt(name, Type.data(), Modifier.weight(1f), maxLines = 2)
                    Caps("RESTORE", color = c.accent)
                }
            }
        }
        items(repos, key = { it.repo }) { r ->
            val expanded = open == r.repo
            val count = r.count.toString() + if (activity.covers(window)) "" else "+"
            val days = daily[r.repo] ?: IntArray(window)
            Column(Modifier.fillMaxWidth()) {
                RepoHeader(r, count, expanded, window) { tick(); open = if (expanded) null else r.repo }
                Strip(r, days, scale, activity.today)
                val reduce = LocalReduceMotion.current
                AnimatedVisibility(expanded, enter = if (reduce) EnterTransition.None else expandVertically() + fadeIn(),
                    exit = if (reduce) ExitTransition.None else shrinkVertically() + fadeOut()) {
                    Column {
                        Fingerprint(r)
                        r.preview.forEach { cm ->
                            Row(Modifier.fillMaxWidth().background(c.paper)
                                .pressable(label = "${AGO.format(Instant.ofEpochMilli(cm.epochMs))}: ${cm.message}. Opens on GitHub.") { uri.openExternal(cm.url) }
                                .padding(horizontal = Inset, vertical = 10.dp)) {
                                Txt(AGO.format(Instant.ofEpochMilli(cm.epochMs)), Type.data(11.sp), Modifier.widthIn(min = 52.dp).padding(end = 8.dp), color = c.soft)
                                Txt(cm.message.ifEmpty { "(no message)" }, Type.body(14.sp), Modifier.weight(1f), maxLines = 2)
                            }
                        }
                        TextBlock(top = 8.dp, bottom = 6.dp) {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                PunchButton("GITHUB", filled = false) { uri.openExternal("https://github.com/${r.repo}") }
                                PunchButton("HIDE", filled = false) { open = null; onToggle(r.repo) }
                            }
                        }
                    }
                }
                TextBlock(Modifier.height(12.dp)) {}
            }
        }
        item {
            Column(Modifier.fillMaxWidth().clip(SheetBottom).background(c.paper).padding(horizontal = 24.dp).padding(top = 10.dp, bottom = 24.dp)) {
                if (hiddenCount > 1) PunchButton("SHOW ALL $hiddenCount", filled = false, onClick = onShowAll)
            }
        }
    }
}

/** Commits per day for each repository over the last [window] days, oldest first. */
internal fun repoDays(a: Activity, window: Int, end: java.time.LocalDate = a.today): Map<String, IntArray> {
    val out = HashMap<String, IntArray>()
    for (i in 0 until window) {
        val day = a.day(end.minusDays((window - 1 - i).toLong()))
        for (cm in day.commits) out.getOrPut(cm.repo) { IntArray(window) }[i]++
    }
    return out
}

@Composable
private fun RepoHeader(r: RepoStat, count: String, expanded: Boolean, window: Int, onClick: () -> Unit) {
    val c = LocalColors.current
    Box(Modifier.fillMaxWidth().pressable(role = androidx.compose.ui.semantics.Role.Button,
        label = "${r.short}, ${spokenCount(count)}, ${r.activeDays} active ${if (r.activeDays == 1) "day" else "days"}. ${if (expanded) "Hide commits" else "Show latest commits"}", onClick = onClick)) {
        TextBlock(top = 16.dp, bottom = 8.dp) {
            Row(verticalAlignment = Alignment.Bottom) {
                Column(Modifier.weight(1f)) {
                    Txt(r.short, Type.title(22.sp), maxLines = 1)
                    Spacer(Modifier.height(2.dp))
                    Caps(listOfNotNull(r.language.ifEmpty { null }, "${(r.share * 100).roundToInt()}%").joinToString(" · "), size = 9.sp)
                }
                Txt(count, Type.value(28.sp))
            }
        }
    }
}

/** A repository's days as one row of holes, sized on a scale shared by every repository. Drag across it to read a day. */
@Composable
private fun Strip(r: RepoStat, days: IntArray, scale: Int, today: java.time.LocalDate) {
    val c = LocalColors.current
    val tick = rememberTick()
    var at by remember(r.repo, days.size) { mutableIntStateOf(-1) }
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    val note = if (at < 0) "" else "${today.minusDays((days.size - 1 - at).toLong()).format(DAY).uppercase()} · ${days[at]}"
    Box(Modifier.fillMaxWidth().height(30.dp)
        .semantics { contentDescription = "${r.short}: commits per day over ${days.size} days, ${days.sum()} in total" + if (at >= 0) ". ${note.replace("·", ",")}" else "" }
        .pointerInput(days) {
            val ins = Inset.toPx()
            fun idx(x: Float) = (((x - ins) / (size.width - 2 * ins)) * days.size).toInt().coerceIn(0, days.size - 1)
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                var i = idx(down.position.x); if (i != at) { at = i; tick() }
                do {
                    val ev = awaitPointerEvent(); val ch = ev.changes.firstOrNull() ?: break
                    if (ch.isConsumed) break
                    if (abs(ch.position.x - down.position.x) > viewConfiguration.touchSlop) ch.consume()
                    i = idx(ch.position.x); if (i != at) { at = i; tick() }
                } while (ch.pressed)
                at = -1
            }
        }) {
        PaperLayer(Modifier.matchParentSize(), build = {
            val ins = Inset.toPx(); val colW = (size.width - 2 * ins) / days.size; val u = min(colW, size.height * 0.5f)
            for (i in days.indices) {
                val ctr = Offset(ins + colW * (i + 0.5f), size.height / 2)
                val n = days[i]
                if (n > 0) punch(ctr, max(0.7.dp.toPx(), u * (0.16f + 0.34f * sqrt(n / scale.toFloat())) * if (colW > 8.dp.toPx()) 1.2f else 1.9f).coerceAtMost(size.height * 0.46f))
                else drawCircle(c.ink.copy(alpha = 0.14f), 0.7.dp.toPx(), ctr)
            }
        }, overlay = {
            if (at >= 0) {
                val ins = Inset.toPx(); val colW = (size.width - 2 * ins) / days.size; val x = ins + colW * (at + 0.5f)
                with(Reader) { pawls(x, 2.dp.toPx(), size.height - 2.dp.toPx(), c.accent, 3.dp, 0.dp) }
                val l = measurer.measure(note, Type.caps().copy(color = c.accent, fontSize = 9.sp))
                drawText(l, topLeft = Offset((x - l.size.width / 2f).coerceIn(ins, size.width - ins - l.size.width), size.height / 2f - l.size.height / 2f))
            }
        })
    }
}

/** Eight holes, one per three-hour block: the repository's time-of-day signature. */
@Composable
private fun Fingerprint(r: RepoStat) {
    val c = LocalColors.current
    val peak = max(1, r.perTrack.max())
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    Box(Modifier.fillMaxWidth().height(58.dp).semantics { contentDescription = "Time of day for ${r.short}: ${r.perTrack.joinToString(", ")} commits per three-hour block" }) {
        PaperLayer(Modifier.matchParentSize(), build = {
            val ins = Inset.toPx(); val colW = (size.width - 2 * ins) / TRACKS; val area = 38.dp.toPx(); val unit = min(colW, area)
            val st = Type.caps().copy(color = c.soft, fontSize = 8.5.sp)
            for (t in 0 until TRACKS step 2) {
                val l = measurer.measure("%02d".format(t * 3), st)
                drawText(l, topLeft = Offset(ins + colW * (t + 0.5f) - l.size.width / 2f, area + 3.dp.toPx()))
            }
            for (t in 0 until TRACKS) {
                val ctr = Offset(ins + colW * (t + 0.5f), area / 2 + 2.dp.toPx()); val n = r.perTrack[t]
                if (n > 0) punch(ctr, unit * (0.12f + 0.36f * sqrt(n / peak.toFloat()))) else drawCircle(c.ink.copy(alpha = 0.16f), 1.dp.toPx(), ctr)
            }
        })
    }
}
