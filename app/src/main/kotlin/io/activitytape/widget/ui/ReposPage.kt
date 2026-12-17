package io.activitytape.widget.ui

import androidx.compose.animation.*
import androidx.compose.foundation.background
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

@Composable
fun ReposPage(activity: Activity?, hidden: Set<String>, onToggle: (String) -> Unit, onShowAll: () -> Unit, bottomInset: Dp) {
    val c = LocalColors.current
    val hiddenCount = hidden.size
    var window by rememberSaveable { mutableIntStateOf(30) }
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    if (activity == null || (activity.total == 0 && hiddenCount == 0)) { Placeholder("REPOSITORIES", "No repositories yet.", "Once commits are indexed, each repository gets a fingerprint of when it is worked on."); return }
    val repos = remember(activity, window) { activity.repos(window) }
    val uri = LocalUriHandler.current

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottomInset + 28.dp)) {
        item {
            Column(Modifier.fillMaxWidth().clip(SheetTop).background(c.paper).padding(horizontal = 24.dp).padding(top = 22.dp, bottom = 14.dp)) {
                if (!activity.covers(window)) Caps("PARTIAL · INDEXED COMMITS ONLY", color = c.accent, maxLines = 2)
                Caps("REPOSITORIES · LAST ${dayCount(window).uppercase()}")
                Spacer(Modifier.height(10.dp))
                Txt(if (repos.isEmpty()) "Nothing in this window." else "${repos.size} ${if (repos.size == 1) "repository" else "repositories"} touched.", Type.headline(30.sp))
                Spacer(Modifier.height(16.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { for (w in listOf(7, 30, 90)) Choice("${w}D", window == w) { window = w } }
            }
        }
        if (hiddenCount > 0) {
            item("hidden") { TextBlock(top = 8.dp) { Caps("HIDDEN FROM APP AND WIDGET", maxLines = 2) } }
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
            Column(Modifier.fillMaxWidth().pressable(role = androidx.compose.ui.semantics.Role.Button, label = "${r.short}, ${spokenCount(count)}. ${if (expanded) "Collapse" else "Expand"}") { open = if (expanded) null else r.repo }) {
                TextBlock(top = 14.dp, bottom = 10.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Txt(r.short, Type.title(22.sp), maxLines = 1)
                            Spacer(Modifier.height(2.dp))
                            Caps(listOfNotNull(r.language.ifEmpty { null }, "${r.activeDays} active ${if (r.activeDays == 1) "day" else "days"}", "last ${AGO.format(Instant.ofEpochMilli(r.lastMs))}").joinToString(" · "), size = 9.sp)
                        }
                        Column(horizontalAlignment = Alignment.End) { Txt(count, Type.value(26.sp)); Caps("${(r.share * 100).roundToInt()}%", size = 9.sp) }
                    }
                }
                Fingerprint(r)
                val reduce = LocalReduceMotion.current
                AnimatedVisibility(expanded, enter = if (reduce) EnterTransition.None else expandVertically() + fadeIn(),
                    exit = if (reduce) ExitTransition.None else shrinkVertically() + fadeOut()) {
                    TextBlock(top = 12.dp) {
                        r.preview.forEach { cm ->
                            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                                Txt(AGO.format(Instant.ofEpochMilli(cm.epochMs)), Type.data(11.sp), Modifier.widthIn(min = 52.dp).padding(end = 8.dp), color = c.soft)
                                Txt(cm.message.ifEmpty { "(no message)" }, Type.body(13.5.sp), Modifier.weight(1f), maxLines = 2)
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            PunchButton("GITHUB", filled = false) { uri.openExternal("https://github.com/${r.repo}") }
                            PunchButton("HIDE FROM STATS", filled = false) { open = null; onToggle(r.repo) }
                        }
                    }
                }
                TextBlock(Modifier.height(10.dp)) {}
            }
        }
        item {
            Column(Modifier.fillMaxWidth().clip(SheetBottom).background(c.paper).padding(24.dp)) {
                if (hiddenCount > 1) {
                    Txt("$hiddenCount ${if (hiddenCount == 1) "repository is" else "repositories are"} hidden from every statistic and from the widget.", Type.data(11.5.sp), color = c.soft)
                    Spacer(Modifier.height(10.dp)); PunchButton("SHOW ALL", filled = false, onClick = onShowAll)
                } else Txt("Tap a repository for its latest commits.", Type.data(11.5.sp), color = c.soft)
            }
        }
    }
}

/** Eight holes, one per three-hour block: the repository's time-of-day signature. */
@Composable
private fun Fingerprint(r: RepoStat) {
    val c = LocalColors.current
    val peak = max(1, r.perTrack.max())
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    Box(Modifier.fillMaxWidth().height(48.dp).semantics { contentDescription = "Time of day signature for ${r.short}: ${r.perTrack.joinToString(", ")} commits per three-hour block" }) {
        PaperLayer(Modifier.matchParentSize(), build = {
            val ins = Inset.toPx(); val colW = (size.width - 2 * ins) / TRACKS; val area = 34.dp.toPx(); val unit = min(colW, area)
            val st = Type.caps().copy(color = c.soft, fontSize = 8.5.sp)
            for (t in 0 until TRACKS step 2) {   // the hours behind the eight holes, so a fingerprint can be read
                val l = measurer.measure("%02d".format(t * 3), st)
                drawText(l, topLeft = Offset(ins + colW * (t + 0.5f) - l.size.width / 2f, area + 1.dp.toPx()))
            }
            for (t in 0 until TRACKS) {
                val ctr = Offset(ins + colW * (t + 0.5f), area / 2); val n = r.perTrack[t]
                if (n > 0) punch(ctr, unit * (0.12f + 0.36f * sqrt(n / peak.toFloat()))) else drawCircle(c.ink.copy(alpha = 0.16f), 1.dp.toPx(), ctr)
            }
        })
    }
}
