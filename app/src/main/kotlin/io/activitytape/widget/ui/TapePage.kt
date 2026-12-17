package io.activitytape.widget.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import kotlinx.coroutines.launch
import androidx.compose.ui.text.drawText
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import io.activitytape.widget.SyncState
import io.activitytape.widget.data.SyncException
import io.activitytape.widget.domain.*
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

private val DATELINE = DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.ENGLISH)
private val SHORT = DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH)
private val HM = DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH).withZone(Ist.ZONE)

private val SheetTop = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
private val SheetBottom = RoundedCornerShape(bottomStart = 28.dp, bottomEnd = 28.dp)

@Composable
fun TapePage(
    activity: Activity?, sync: SyncState, login: String, selected: LocalDate, arrivals: Int,
    onSelect: (LocalDate) -> Unit, onRetry: () -> Unit, bottomInset: Dp, onLogin: (String) -> Unit = {}, manual: Boolean = false, hidden: Int = 0,
) {
    val c = LocalColors.current
    if (login.isEmpty()) { Welcome(onLogin); return }
    if (activity == null) { EmptySheet(sync, login, manual, onRetry); return }

    var live by remember { mutableStateOf<LocalDate?>(null) }
    var window by rememberSaveable { mutableIntStateOf(30) }
    val length = window.toLong()
    val end = tapeEnd(activity.today, selected, window)
    val start = end.minusDays(length - 1)
    val limit = activity.today.minusDays(179)
    val day = activity.day(selected)
    var unfolded by rememberSaveable(login) { mutableStateOf(false) }
    var track by rememberSaveable(selected, login) { mutableIntStateOf(-1) }
    val visible = remember(day, track) { if (track < 0) day.commits else day.commits.filter { trackOf(it.hour) == track } }
    val uri = LocalUriHandler.current
    val tick = rememberTick()
    // Read only while drawing, so it must keep one identity: a new lambda per recomposition would rebuild the hero's layouts.
    val settled by rememberUpdatedState(selected)
    val shown = remember { { live ?: settled } }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottomInset + 28.dp)) {
        item("hero") {
            Column(Modifier.fillMaxWidth().clip(SheetTop).background(c.paper)) {
                Banner(sync, activity, hidden)
                Hero(
                    activity = activity, settled = selected, dayProvider = shown, window = window,
                    unfolded = unfolded,
                    onOpen = { tick(); unfolded = !unfolded; track = -1 },
                    onCycleWindow = {
                        window = when (window) { 30 -> 60; 60 -> 90; else -> 30 }
                    },
                    onStep = { delta -> val d = selected.plusDays(delta.toLong()); if (!d.isAfter(activity.today) && d >= limit) { tick(); onSelect(d) } },
                )
            }
        }
        item("tape") {
            TapeScrubber(activity, window, selected, end, onScrub = { live = it }, onSettle = { live = null; onSelect(it) }, arrival = arrivals)
        }
        item("transport") {
            Row(Modifier.fillMaxWidth().background(c.paper).padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically) {
                @Composable fun stop(title: String, label: String, enabled: Boolean, target: LocalDate) {
                    Box(Modifier.weight(1f).heightIn(min = 48.dp).pressable(enabled, label = label) { tick(); onSelect(target) },
                        contentAlignment = Alignment.Center) {
                        Caps(title, color = if (enabled) c.accent else c.soft, maxLines = 2)
                    }
                }
                stop("← OLDER", "Previous $window days", start > limit && start > activity.earliest, start.minusDays(1))
                if (selected != activity.today) stop("TODAY", "Return to today", true, activity.today)
                else Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { Caps("IST") }
                stop("NEWER →", "Next $window days", end < activity.today, end.plusDays(length))
            }
        }
        item("ledger") {
            if (unfolded) DayReader(day, track, activity.known(selected)) {
                tick()
                track = if (track == it) -1 else it
            } else if (selected == activity.today) Ledger(activity)
            else if (!activity.known(selected) && visible.isNotEmpty()) TextBlock(top = 8.dp) {
                Caps("Incomplete day · indexed rows only", color = c.ink, maxLines = 2)
            }
        }
        item("dayhead") {
            Column(Modifier.fillMaxWidth().background(c.paper).padding(horizontal = 24.dp).padding(top = 22.dp, bottom = 6.dp)) {
                val repos = remember(visible) { visible.distinctBy { it.repo }.size }
                Caps(if (visible.isEmpty()) "DAY LOG" else "${visible.size}${if (activity.known(selected)) "" else "+"} ${if (visible.size == 1) "COMMIT" else "COMMITS"} · $repos ${if (repos == 1) "REPOSITORY" else "REPOSITORIES"}")
            }
        }
        if (visible.isEmpty() && (!activity.known(selected) || track >= 0)) {
            item("unread") {
                TextBlock(top = 8.dp, bottom = 12.dp) {
                    Txt(if (!activity.known(selected)) "This day hasn’t been fully indexed." else "No commits in this interval.", Type.body())
                }
            }
        } else if (visible.isEmpty()) {
            item("quiet") {
                Column(Modifier.fillMaxWidth().background(c.paper).padding(horizontal = 24.dp).padding(top = 6.dp, bottom = 18.dp)) {
                    Txt(if (selected == activity.today) "Nothing punched yet today." else "A quiet day.", Type.headline(26.sp))
                    Spacer(Modifier.height(6.dp))
                    val s = activity.streak
                    val earlier = activity.latestBefore(selected, 1).firstOrNull()?.day
                    if (earlier != null && earlier >= limit) {
                        Box(Modifier.heightIn(min = 48.dp).pressable(label = "Read previous active day $earlier") { onSelect(earlier) },
                            contentAlignment = Alignment.CenterStart) {
                            Caps("← READ ${earlier.format(SHORT)}", color = c.accent)
                        }
                    }
                    if (selected == activity.today) Txt(when {
                        s.current > 0 -> "Your ${s.current}-day streak is alive until midnight IST."
                        else -> "A commit today starts a new streak."
                    }, Type.body(), color = c.soft)
                }
            }
        } else {
            items(visible, key = { it.key }) { cm ->
                CommitRow(cm) { uri.openExternal(cm.url) }
            }
        }
        item("foot") {
            Column(Modifier.fillMaxWidth().clip(SheetBottom).background(c.paper).padding(24.dp)) {
                Footnote(activity)
            }
        }
    }
}

@Composable
private fun Banner(sync: SyncState, a: Activity, hidden: Int) {
    val c = LocalColors.current
    val text = when {
        sync is SyncState.Running -> "SYNCING WITH GITHUB…"
        sync is SyncState.Failed -> (if (sync.kind == SyncException.Kind.OFFLINE) "OFFLINE" else "SYNC FAILED") + " · SHOWING ${whenLabel(Ist.day(a.snapshot.fetchedMs), a.today)} ${HM.format(Instant.ofEpochMilli(a.snapshot.fetchedMs))}"
        a.snapshot.partial -> "INCOMPLETE HISTORY · INDEXED COMMITS ONLY"
        !a.known(a.today) -> "TODAY HASN’T SYNCED YET"
        hidden > 0 -> "$hidden HIDDEN · MANAGE IN REPOS"
        else -> null
    } ?: return
    Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(7.dp).clip(androidx.compose.foundation.shape.CircleShape).background(if (sync is SyncState.Failed) c.accent else c.soft))
        Spacer(Modifier.width(8.dp))
        Caps(text, color = if (sync is SyncState.Failed) c.accent else c.soft, size = 9.5.sp, maxLines = 2)
    }
}

/**
 * The date, the big numeral and its caption, drawn in one canvas. The day is read only in the draw phase, so dragging
 * across the tape (which changes it up to sixty times a second) costs a redraw and nothing else: no recomposition, no
 * measure pass. Text layouts are cached by the measurer, so a number is laid out once.
 */
@Composable
private fun Hero(activity: Activity, settled: LocalDate, dayProvider: () -> LocalDate, window: Int, unfolded: Boolean, onOpen: () -> Unit, onCycleWindow: () -> Unit, onStep: (Int) -> Unit) {
    val c = LocalColors.current
    val reduce = LocalReduceMotion.current
    val density = LocalDensity.current
    val measurer = androidx.compose.ui.text.rememberTextMeasurer(cacheSize = 96)
    val numSize = with(density) { 132.dp.toSp() }
    val stepDay by rememberUpdatedState(onStep)
    val kick = remember { androidx.compose.animation.core.Animatable(1f) }
    var dir by remember { mutableIntStateOf(1) }
    val scope = rememberCoroutineScope()
    val dateStyle = remember(c) { Type.caps().copy(color = c.ink.copy(alpha = 0.75f)) }
    val capStyle = remember(c) { Type.caps().copy(color = c.ink.copy(alpha = 0.8f)) }
    val rangeStyle = remember(c) { Type.data(12.sp).copy(color = c.soft) }
    // Draw caches are rebuilt only when what they draw changes, not on every recomposition.
    val dateArt = remember(dayProvider, measurer, dateStyle) {
        Modifier.drawWithCache {
            val dates = mutableMapOf<LocalDate, TextLayoutResult>()
            onDrawBehind {
                val date = dayProvider()
                val t = dates.getOrPut(date) {
                    val full = measurer.measure(date.format(DATELINE).uppercase(), dateStyle, maxLines = 1)
                    if (full.size.width <= size.width) full else measurer.measure(date.format(SHORT).uppercase(), dateStyle,
                        maxLines = 1, constraints = Constraints(maxWidth = size.width.toInt()))
                }
                drawText(t, topLeft = Offset(0f, (size.height - t.size.height) / 2f))
            }
        }
    }

    val numberArt = remember(activity, unfolded, c, numSize, measurer, capStyle, rangeStyle, dayProvider, kick) {
        Modifier.drawWithCache {
            // A scrub revisits the same days. Cache within this draw node so a resize,
            // new snapshot, font or palette discards all dependent layouts together.
            class Print(val num: TextLayoutResult, val caption: TextLayoutResult, val range: TextLayoutResult)
            val marks = mutableMapOf<LocalDate, Print>()
            val gap = 14.dp.toPx()
            val hint = measurer.measure(if (unfolded) "− CLOSE" else "+ HOURS", capStyle.copy(color = c.accent))
            val available = size.width - gap
            val limit = minOf(size.width * 0.57f, available - hint.size.width).coerceAtLeast(1f)
            fun prepare(d: LocalDate): Print {
                val value = activity.countLabel(d)
                val commits = activity.day(d).commits
                fun figure(scale: Float) = measurer.measure(value,
                    Type.numeral(numSize * scale, light = commits.isEmpty()).copy(color = c.ink), maxLines = 1)
                val full = figure(1f)
                val num = if (full.size.width > limit) figure(limit / full.size.width) else full
                val remaining = Constraints(maxWidth = (available - num.size.width).toInt().coerceAtLeast(1))
                fun time(commit: Commit) = HM.format(Instant.ofEpochMilli(commit.epochMs))
                val times = when (commits.size) {
                    0 -> if (activity.known(d)) "none indexed" else "not verified"
                    1 -> time(commits.first())
                    else -> "${time(commits.last())} – ${time(commits.first())}"
                }
                val range = measurer.measure(times, rangeStyle, constraints = remaining, maxLines = 2)
                val caption = if (commits.size == 1) "COMMIT" else "COMMITS"
                val cap = measurer.measure(if (d == activity.today) "$caption TODAY" else caption,
                    capStyle, constraints = remaining, maxLines = 2)
                return Print(num, cap, range)
            }
            onDrawBehind {
                val d = dayProvider()
                val mark = marks.getOrPut(d) { prepare(d) }
                val k = kick.value
                val slide = dir * (1f - k) * 20.dp.toPx()
                drawText(mark.num, topLeft = Offset(0f, size.height - mark.num.size.height + slide), alpha = 0.25f + 0.75f * k)
                val x = mark.num.size.width + gap
                val y = size.height - hint.size.height - 24.dp.toPx()
                drawText(hint, topLeft = Offset(x, y + 4.dp.toPx()))
                drawText(mark.range, topLeft = Offset(x, y - mark.range.size.height))
                drawText(mark.caption, topLeft = Offset(x, y - mark.range.size.height - 4.dp.toPx() - mark.caption.size.height))
            }
        }
    }

    Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(top = 10.dp)) {
        Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f).fillMaxHeight().then(dateArt))
            Box(Modifier.heightIn(min = 48.dp).pressable(label = "Tape range: $window days. Tap to change.", onClick = onCycleWindow).padding(start = 12.dp), contentAlignment = Alignment.CenterEnd) {
                Caps("${dayCount(window).uppercase()} ↔", color = c.accent)
            }
        }
        Box(
            Modifier.fillMaxWidth().height(if (density.fontScale > 1.5f) 176.dp else 140.dp)
                .pointerInput(activity.today) {
                    var acc = 0f
                    detectHorizontalDragGestures(onDragStart = { acc = 0f }, onDragEnd = { acc = 0f }) { change, dx ->
                        change.consume(); acc += dx
                        val step = 56.dp.toPx()
                        // dragging right brings earlier days, like pulling the tape through
                        val delta = if (acc > step) -1 else if (acc < -step) 1 else 0
                        if (delta != 0) {
                            acc = 0f
                            dir = delta; stepDay(delta)
                            if (!reduce) scope.launch { kick.snapTo(0f); kick.animateTo(1f, tween(240)) }
                        }
                    }
                }
                .pressable(onClick = onOpen)
                .semantics {
                    val d = settled
                    contentDescription = "${d.format(DATELINE)}: ${spokenCount(activity.countLabel(d))}. " +
                        if (unfolded) "Close day reader" else "Open day reader"
                }
                .then(numberArt),
        )
    }
}

@Composable
private fun DayReader(day: Day, track: Int, complete: Boolean, onPick: (Int) -> Unit) {
    val c = LocalColors.current
    fun interval(i: Int) = "%02d–%02d".format(Locale.ENGLISH, i * 3, i * 3 + 3)
    TextBlock(top = 8.dp) {
        Caps(if (track < 0) "ALL HOURS · IST" else "${interval(track)} IST · TAP AGAIN FOR ALL", color = c.accent)
    }
    FlowRow(Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceEvenly, maxItemsInEachRow = if (LocalDensity.current.fontScale > 1.3f) 2 else 4) {
        day.perTrack.forEachIndexed { i, count ->
            val value = if (complete) "$count" else if (count == 0) "—" else "$count+"
            Box(Modifier.weight(1f).heightIn(min = 48.dp)
                .semantics { selected = i == track }
                .pressable(label = "${interval(i)} IST, ${spokenCount(value)}") { onPick(i) },
                contentAlignment = Alignment.Center) {
                PaperLayer(Modifier.matchParentSize(), build = {
                    val center = Offset(size.width * 0.19f, size.height / 2)
                    if (count > 0) punch(center, holeRadius(16.dp.toPx(), count))
                    else drawCircle(c.faint, 2.dp.toPx(), center)
                    if (track == i) with(Reader) {   // read: the hole fills, the pawls close on it
                        lit(center, if (count > 0) holeRadius(16.dp.toPx(), count) else 3.dp.toPx(), c.accent)
                        pawls(center.x, 6.dp.toPx(), size.height - 6.dp.toPx(), c.accent, 3.5.dp, 0.dp)
                    }
                })
                Caps(interval(i), Modifier.padding(start = 22.dp), color = if (track == i) c.accent else c.ink)
            }
        }
    }
}

@Composable
private fun Ledger(a: Activity) {
    val c = LocalColors.current
    if (!a.known(a.today)) {
        TextBlock(top = 12.dp) { Txt("Totals will return after a complete sync.", Type.data(), color = c.soft) }
        return
    }
    val w = a.week; val s = a.streak; val pr = a.snapshot.pulls
    val large = LocalDensity.current.fontScale > 1.2f
    FlowRow(Modifier.fillMaxWidth().background(c.paper).padding(horizontal = 24.dp).padding(top = 10.dp),
        maxItemsInEachRow = if (large) 2 else 4,
        verticalArrangement = Arrangement.spacedBy(12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        LedgerCell("7 DAYS", if (a.covers(7)) w.thisWeek.toString() else "—", w.percent?.let { (if (it >= 0) "+" else "−") + abs(it) + "%" } ?: if (w.previous == null) "building" else "new", Modifier.weight(1f))
        LedgerCell(if (a.covers(30)) "30 DAYS" else dayCount(a.coverageDays).uppercase(), a.sum(minOf(30, a.coverageDays)).toString(), "${a.activeDays(minOf(30, a.coverageDays))} active", Modifier.weight(1f))
        LedgerCell("STREAK", "${s.current}${if (s.capped && s.current > 0) "+" else ""}", if (s.aliveToday) "alive today" else if (s.current > 0) "ends tonight" else "best ${s.longest}${if (s.longestCapped) "+" else ""}", Modifier.weight(1f))
        LedgerCell("PRS 30D", if (pr == null || pr.merged30 < 0) "—" else pr.merged30.toString(), if (a.snapshot.pullsStale) "cached" else if (pr == null || pr.open < 0) "merged" else "${pr.open} open", Modifier.weight(1f))
    }
}

@Composable
private fun LedgerCell(label: String, value: String, sub: String, modifier: Modifier) {
    val c = LocalColors.current
    Column(modifier.semantics(mergeDescendants = true) { contentDescription = "$label: $value, $sub${if (label == "7 DAYS") " versus the previous seven days" else if (label.startsWith("PRS")) " pull requests merged in the last thirty days" else ""}" }) {
        Caps(label, size = 10.sp)
        Spacer(Modifier.height(4.dp))
        Txt(value, Type.value(25.sp), maxLines = 1)
        Txt(sub, Type.data(10.5.sp), color = c.soft, maxLines = 2)
    }
}

@Composable
private fun CommitRow(cm: Commit, onClick: () -> Unit) {
    val c = LocalColors.current
    Row(
        Modifier.fillMaxWidth().background(c.paper).pressable(role = Role.Button, label = "${HM.format(Instant.ofEpochMilli(cm.epochMs))}, ${cm.shortRepo}: ${cm.message}. Opens on GitHub.", onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Txt(HM.format(Instant.ofEpochMilli(cm.epochMs)), Type.data(12.sp), Modifier.widthIn(min = 52.dp).padding(top = 2.dp, end = 8.dp), color = c.soft)
        Column(Modifier.weight(1f)) {
            Caps(cm.shortRepo, color = c.accent, size = 9.5.sp)
            Spacer(Modifier.height(2.dp))
            Txt(cm.message.ifEmpty { "(no message)" }, Type.body(15.sp), maxLines = 3)
        }
    }
}

@Composable
private fun Footnote(a: Activity) {
    val c = LocalColors.current
    val target = io.activitytape.widget.data.SyncEngine.TARGET_DAYS
    Caps("SOURCE", size = 8.5.sp)
    Spacer(Modifier.height(6.dp))
    Txt("Public default-branch commits as GitHub search indexes them, grouped by day in IST. Not your profile’s contribution graph.", Type.data(11.sp), color = c.soft)
    if (a.verifiedDays < target) {
        Spacer(Modifier.height(10.dp))
        Txt("${a.verifiedDays} of $target days verified. A dash marks an unknown count, + a partial count.", Type.data(11.sp), color = c.accent)
    }
}

/** First run: nothing is read until a GitHub account has been named. */
@Composable
private fun Welcome(onLogin: (String) -> Unit) {
    val c = LocalColors.current
    var name by remember { mutableStateOf("") }
    val valid = io.activitytape.widget.data.Settings.validLogin(name)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).clip(SheetTop).background(c.paper).imePadding().padding(28.dp).padding(top = 8.dp, bottom = 36.dp)) {
        Caps("PUBLIC ACTIVITY  /  IST", color = c.soft)
        Spacer(Modifier.height(10.dp))
        Txt("Whose commits?", Type.headline(34.sp))
        Spacer(Modifier.height(8.dp))
        Txt("Enter a GitHub username to load public commits. Each column is a day. Each hole marks a three-hour interval.", Type.body(), color = c.soft)
        Spacer(Modifier.height(22.dp))
        Field(name, { name = it.trim() }, "GitHub username", valid || name.isEmpty())
        Spacer(Modifier.height(18.dp))
        PunchButton("START", enabled = valid, filled = valid) { onLogin(name) }
    }
}

/** Loading and failure without any cached data. */
@Composable
private fun EmptySheet(sync: SyncState, login: String, manual: Boolean, onRetry: () -> Unit) {
    val c = LocalColors.current
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).clip(SheetTop).background(c.paper).imePadding().padding(28.dp).padding(top = 8.dp, bottom = 40.dp)) {
            when (sync) {
                is SyncState.Failed -> {
                    Caps(if (sync.kind == SyncException.Kind.OFFLINE) "OFFLINE" else "COULD NOT SYNC", color = c.accent)
                    Spacer(Modifier.height(10.dp))
                    Txt(if (sync.kind == SyncException.Kind.OFFLINE) "No connection to GitHub." else if (sync.kind == SyncException.Kind.RATE_LIMITED) "GitHub asked us to slow down." else sync.message, Type.headline(30.sp))
                    Spacer(Modifier.height(10.dp))
                    Txt(if (sync.kind == SyncException.Kind.NOT_FOUND) "There is no public account called “$login”. Check the spelling in settings." else "Nothing has been cached yet. Punctum reads public GitHub activity only; no sign-in is needed.", Type.body(), color = c.soft)
                    Spacer(Modifier.height(22.dp))
                    PunchButton("TRY AGAIN", onClick = onRetry)
                }
                SyncState.Idle -> if (manual) {
                    Caps("SYNC IS MANUAL", color = c.soft)
                    Spacer(Modifier.height(10.dp))
                    Txt("Nothing loaded yet.", Type.headline(32.sp))
                    Spacer(Modifier.height(22.dp))
                    PunchButton("LOAD ${login.uppercase()}", onClick = onRetry)
                } else FirstSync(login)
                else -> FirstSync(login)
            }
        }
    }
}

@Composable
private fun FirstSync(login: String) {
    val c = LocalColors.current
    Caps("FIRST SYNC", color = c.soft)
    Spacer(Modifier.height(10.dp))
    Txt("Feeding the tape…", Type.headline(32.sp))
    Spacer(Modifier.height(8.dp))
    Txt("Reading ${login}’s public commits from the last 30 days. Older history follows in the background.", Type.body(), color = c.soft)
    Spacer(Modifier.height(26.dp))
    PunchingDots(Modifier.fillMaxWidth(0.6f))
}
