package io.activitytape.widget.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.activitytape.widget.MainViewModel
import io.activitytape.widget.SyncState
import io.activitytape.widget.art.Stocks
import io.activitytape.widget.data.Settings
import io.activitytape.widget.data.SyncException
import io.activitytape.widget.domain.*
import kotlinx.coroutines.delay
import java.time.LocalDate

private enum class Page(val title: String, val glyph: Glyph) { DAY("Day", Glyph.DISC), ROLL("Roll", Glyph.ROLL), POINTS("Points", Glyph.POINT) }

@Composable
fun PunctumRoot(vm: MainViewModel, requestedDay: LocalDate?, onDayConsumed: () -> Unit) {
    val prefs by vm.prefs.collectAsState(); val sync by vm.sync.collectAsState(); val points by vm.points.collectAsState()
    val indexed by vm.activity.collectAsState(); val stored by vm.snapshot.collectAsState()
    val activity = indexed?.takeIf { it.snapshot.login.equals(prefs.login, true) }
    val snapshot = stored?.takeIf { it.login.equals(prefs.login, true) }
    val today = activity?.today ?: Ist.today()
    val now by produceState(Ist.minuteOfDay(System.currentTimeMillis()).toFloat(), today) { while (true) { value = Ist.minuteOfDay(System.currentTimeMillis()).toFloat(); delay(20_000) } }

    var page by rememberSaveable { mutableStateOf(Page.DAY) }
    val dial = rememberSaveable(prefs.login, saver = Dial.Saver) { Dial() }
    var settingsOpen by rememberSaveable { mutableStateOf(false) }
    var aboutOpen by rememberSaveable { mutableStateOf(false) }
    val states = rememberSaveableStateHolder(); val reduce = LocalReduceMotion.current
    fun open(d: LocalDate) { dial.rest(d.coerceIn(activity?.earliest ?: d, today), today); page = Page.DAY }

    LaunchedEffect(requestedDay, activity != null) { if (requestedDay != null && (activity != null || requestedDay == today)) { open(requestedDay); settingsOpen = false; aboutOpen = false; onDayConsumed() } }
    BackHandler(enabled = page != Page.DAY || !dial.resting || dial.date(today) != today) { if (page != Page.DAY) page = Page.DAY else dial.rest(today, today) }

    Printed((if (page == Page.DAY) dial.date(today) else today).monthValue) {
        val c = LocalPrint.current
        Box(Modifier.fillMaxSize().background(c.sheet)) {
            Column(Modifier.beneath(settingsOpen || aboutOpen).fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top)).imePadding()) {
                Box(Modifier.weight(1f).fillMaxWidth(), Alignment.TopCenter) {
                    Box(Modifier.widthIn(max = if (page == Page.DAY) 1100.dp else 680.dp).fillMaxSize()) {
                        when {
                            prefs.login.isEmpty() -> Welcome(null, "", vm::setLogin)
                            activity == null && (sync as? SyncState.Failed)?.kind == SyncException.Kind.NOT_FOUND -> Welcome("GitHub has no one called ${prefs.login}.", prefs.login, vm::setLogin)
                            activity == null -> Waiting(sync, prefs.login, prefs.syncHours == 0, vm::syncNow) { settingsOpen = true }
                            // Pages change like sheets laid down, not like slides: a short settle, no travel.
                            else -> AnimatedContent(page, transitionSpec = { fadeIn(tween(if (reduce) 0 else 160)) togetherWith fadeOut(tween(if (reduce) 0 else 90)) }, label = "page") { p ->
                                states.SaveableStateProvider("${prefs.login}/$p") {
                                    when (p) {
                                        Page.DAY -> DayPage(activity, points, dial, now, sync, vm.music, prefs.sound, DayActions(vm::togglePoint, vm::setReason, vm::syncNow) { settingsOpen = true })
                                        Page.ROLL -> RollPage(activity, points, snapshot?.learningFor(prefs.login, prefs.learningRepo)?.takeIf { it.items.isNotEmpty() }, prefs.stock == Stocks.MONTHLY, prefs.hidden, vm.music, prefs.sound, vm::toggleRepo, vm::showAllRepos, ::open)
                                        Page.POINTS -> PointsPage(activity, points, ::open)
                                    }
                                }
                            }
                        }
                    }
                }
                if (activity != null && !WindowInsets.isImeVisible) Rail(page) { if (it == Page.DAY && page == Page.DAY) dial.rest(today, today); page = it }
            }
            val rise = if (reduce) snap<androidx.compose.ui.unit.IntOffset>() else tween(300, easing = FastOutSlowInEasing)
            AnimatedVisibility(settingsOpen, enter = slideInVertically(rise) { it }, exit = slideOutVertically(rise) { it }) {
                BackHandler(enabled = !aboutOpen) { settingsOpen = false }
                Box(Modifier.beneath(aboutOpen)) { SettingsScreen(prefs, sync, snapshot, activity, points, vm, { aboutOpen = true }) { settingsOpen = false } }
            }
            AnimatedVisibility(aboutOpen, enter = slideInVertically(rise) { it }, exit = slideOutVertically(rise) { it }) {
                BackHandler { aboutOpen = false }
                AboutScreen { aboutOpen = false }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
private val WindowInsets.Companion.isImeVisible: Boolean @Composable get() = WindowInsets.ime.getBottom(androidx.compose.ui.platform.LocalDensity.current) > 0

@Composable
private fun Rail(page: Page, onPage: (Page) -> Unit) {
    val c = LocalPrint.current
    Row(Modifier.fillMaxWidth().background(c.sheet).windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Bottom)).selectableRow().height(IntrinsicSize.Min), Arrangement.Center) {
        for (p in Page.entries) {
            val on = p == page
            Column(Modifier.weight(1f).widthIn(max = 200.dp).heightIn(min = 60.dp).semantics { selected = on }.pressable(role = Role.Tab, onClick = { onPage(p) }), Arrangement.Center, Alignment.CenterHorizontally) {
                GlyphArt(p.glyph, if (on) c.ink else c.ink.copy(alpha = 0.62f), Modifier.size(24.dp))
                Txt(p.title, if (on) Type.title(13.sp) else Type.label(13.sp), Modifier.padding(top = 2.dp), color = if (on) c.ink else c.soft, maxLines = 1)
            }
        }
    }
}
private fun Modifier.selectableRow() = semantics { isTraversalGroup = true }

/** A made-up but plausible day, so the first thing anyone sees is what the app does. */
private val SAMPLE = listOf(571, 583, 596, 640, 655, 742, 755, 861, 874, 1012, 1190, 1214, 1226, 1301, 1318, 1330, 1377, 1424).mapIndexed { i, m -> Hole(m.toFloat(), "$i", i == 14) }

@Composable
private fun Welcome(problem: String?, wrong: String, onLogin: (String) -> Unit) {
    var name by rememberSaveable { mutableStateOf(wrong) }
    val valid = Settings.validLogin(name); val c = LocalPrint.current
    fun go() { if (valid && !name.equals(wrong, true)) onLogin(name) }
    Column(Modifier.fillMaxSize().navigationBarsPadding().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
        IdleDisc(SAMPLE, Modifier.padding(horizontal = 28.dp).padding(top = 20.dp).widthIn(max = 360.dp))
        Column(Modifier.widthIn(max = 520.dp).fillMaxWidth().padding(horizontal = Inset).padding(top = 22.dp, bottom = 28.dp)) {
            Txt("Whose commits?", Type.voice(34.sp), Modifier.semantics { heading() })
            Spacer(Modifier.height(8.dp))
            Txt(problem ?: "Punctum turns a day of public GitHub commits into a disc you can turn, play, and find the point of.", Type.body(17.sp), Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = c.soft)
            Spacer(Modifier.height(16.dp))
            Field(name, { name = it.trim().take(39) }, "GitHub username", valid = valid || name.isEmpty(), onDone = ::go)
            if (!valid && name.isNotEmpty()) Txt("Letters, digits and single hyphens only.", Type.label(), Modifier.padding(top = 6.dp))
            Spacer(Modifier.height(20.dp))
            PillButton("Read the commits", enabled = valid && !name.equals(wrong, true), onClick = ::go)
            Spacer(Modifier.height(12.dp))
            Txt("No sign-in. Nothing leaves this phone but the question to GitHub.", Type.label(), color = c.soft)
        }
    }
}

/** The wait before the first reading, and what went wrong if there never was one. */
@Composable
private fun Waiting(sync: SyncState, login: String, manual: Boolean, onRetry: () -> Unit, onSettings: () -> Unit) {
    val failed = sync as? SyncState.Failed; val c = LocalPrint.current; val idle = manual && sync == SyncState.Idle
    Column(Modifier.fillMaxSize().navigationBarsPadding().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
        Title("@$login", null, onSettings)
        IdleDisc(emptyList(), Modifier.padding(horizontal = 14.dp).widthIn(max = 420.dp), moving = failed == null && !idle, unread = failed != null || idle)
        Column(Modifier.widthIn(max = 520.dp).fillMaxWidth().padding(horizontal = Inset, vertical = 18.dp).semantics { liveRegion = LiveRegionMode.Polite }) {
            Txt(when {
                idle -> "Ready to read"
                failed == null -> "Reading the last 30 days"
                failed.kind == SyncException.Kind.OFFLINE -> "No connection"
                failed.kind == SyncException.Kind.RATE_LIMITED -> "GitHub asked for a pause"
                else -> "That did not work"
            }, Type.voice(), Modifier.semantics { heading() })
            Spacer(Modifier.height(6.dp))
            Txt(when {
                idle -> "Punctum is set to read only when you ask."
                failed == null -> "The rest of the half year follows by itself, a little at a time."
                failed.kind == SyncException.Kind.OFFLINE -> "Punctum will read as soon as there is one."
                failed.kind == SyncException.Kind.RATE_LIMITED -> "It limits how often anyone can search. A minute is usually enough."
                else -> "${failed.message}."
            }, Type.body(), color = c.soft)
            if (idle || failed != null) { Spacer(Modifier.height(18.dp)); PillButton(if (idle) "Read now" else "Try again", onClick = onRetry) }
        }
    }
}
