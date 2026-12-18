package io.activitytape.widget.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.activitytape.widget.MainViewModel
import io.activitytape.widget.SyncState
import io.activitytape.widget.domain.Ist
import kotlinx.coroutines.launch
import java.time.LocalDate

private val CORE_TABS = listOf("TAPE", "RHYTHM", "REPOS")

@Composable
fun PunctumRoot(vm: MainViewModel, requestedDay: LocalDate?, onDayConsumed: () -> Unit) {
    val prefs by vm.prefs.collectAsState()
    val indexed by vm.activity.collectAsState()
    val activity = indexed?.takeIf { it.snapshot.login.equals(prefs.login, true) }
    val reduce = LocalReduceMotion.current
    val sync by vm.sync.collectAsState()
    val arrivals by vm.arrivals.collectAsState()
    val stored by vm.snapshot.collectAsState()
    val snapshot = stored?.takeIf { it.login.equals(prefs.login, true) }
    var reading by rememberSaveable { mutableIntStateOf(0) }
    // A sync that ends well sends the reading head across the tape once.
    var passes by remember { mutableIntStateOf(0) }
    var wasRunning by remember { mutableStateOf(false) }
    LaunchedEffect(sync) { if (sync is SyncState.Running) wasRunning = true else { if (wasRunning && sync is SyncState.Idle) passes++; wasRunning = false } }
    val c = LocalColors.current

    // Trail only exists for someone whose Deep-ML progress file was found.
    val learning = snapshot?.learningFor(prefs.login, prefs.learningRepo)?.takeIf { it.items.isNotEmpty() }
    val tabs = if (prefs.login.isEmpty()) listOf("TAPE") else if (learning != null) CORE_TABS + "TRAIL" else CORE_TABS
    val pager = rememberPagerState { tabs.size }
    LaunchedEffect(tabs.size) {
        if (pager.currentPage > tabs.lastIndex) pager.scrollToPage(tabs.lastIndex)
    }
    val scope = rememberCoroutineScope()
    var selectedEpoch by rememberSaveable(prefs.login) { mutableStateOf<Long?>(null) }
    var settingsOpen by rememberSaveable { mutableStateOf(false) }
    var aboutOpen by rememberSaveable { mutableStateOf(false) }
    val today = activity?.today ?: Ist.today()
    val selected = selectedEpoch?.let(LocalDate::ofEpochDay)?.takeIf { it in today.minusDays(179)..today } ?: today

    LaunchedEffect(requestedDay) { requestedDay?.let { reading++; selectedEpoch = it.takeUnless { date -> date == today }?.toEpochDay(); pager.scrollToPage(0); settingsOpen = false; aboutOpen = false; onDayConsumed() } }

    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding().coerceAtLeast(24.dp)
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    Box(Modifier.fillMaxSize().aurora(c) { if (reduce) 0f else pager.currentPage + pager.currentPageOffsetFraction }.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 680.dp).fillMaxSize().padding(top = top)) {
            Header(prefs.login, tabs, sync, pager.currentPage, { pager.currentPageOffsetFraction }, onTab = { scope.launch { if (reduce) pager.scrollToPage(it) else pager.animateScrollToPage(it) } }, onSync = vm::syncNow, onSettings = { settingsOpen = true })
            HorizontalPager(pager, Modifier.fillMaxSize(), beyondViewportPageCount = 1, key = { "${prefs.login}:$it" }) { page ->
                Box(Modifier.padding(horizontal = 12.dp)) {
                    when (page) {
                        0 -> key(prefs.login, reading) { TapePage(activity, sync, prefs.login, selected, arrivals, { selectedEpoch = it.takeUnless { date -> date == today }?.toEpochDay() }, vm::syncNow, bottom, vm::setLogin, prefs.syncHours == 0, prefs.hidden.size, passes) }
                        1 -> RhythmPage(activity, bottom) { day -> reading++; selectedEpoch = day.takeUnless { it == today }?.toEpochDay(); scope.launch { if (reduce) pager.scrollToPage(0) else pager.animateScrollToPage(0) } }
                        2 -> ReposPage(activity, prefs.hidden, vm::toggleRepo, vm::showAllRepos, bottom)
                        else -> if (learning != null) TrailPage(learning, today, bottom, snapshot.learningStale)
                    }
                }
            }
        }
        AnimatedVisibility(settingsOpen, enter = slideInVertically(if (LocalReduceMotion.current) tween(0) else tween(320, easing = FastOutSlowInEasing)) { it } + fadeIn(tween(if (reduce) 0 else 120)),
            exit = slideOutVertically(if (LocalReduceMotion.current) tween(0) else tween(240)) { it } + fadeOut(tween(if (reduce) 0 else 120))) {
            BackHandler(enabled = !aboutOpen) { settingsOpen = false }
            SettingsScreen(prefs, sync, snapshot, activity, SettingsActions(
                onLogin = vm::setLogin, onTheme = vm::setTheme, onPalette = vm::setPalette, onHaptics = vm::setHaptics, onSyncHours = vm::setSyncHours,
                onSyncNow = vm::syncNow, onLearningRepo = vm::setLearningRepo, onShowAll = vm::showAllRepos, onClearCache = vm::clearCache, onAbout = { aboutOpen = true },
            ), { settingsOpen = false }, top + 12.dp, bottom)
        }
        AnimatedVisibility(aboutOpen, enter = slideInVertically(if (reduce) tween(0) else tween(320, easing = FastOutSlowInEasing)) { it } + fadeIn(tween(if (reduce) 0 else 120)),
            exit = slideOutVertically(if (reduce) tween(0) else tween(240)) { it } + fadeOut(tween(if (reduce) 0 else 120))) {
            BackHandler { aboutOpen = false }
            AboutScreen({ aboutOpen = false }, top + 12.dp, bottom)
        }
    }
}

@Composable
private fun Header(login: String, tabs: List<String>, sync: SyncState, page: Int, offset: () -> Float, onTab: (Int) -> Unit, onSync: () -> Unit, onSettings: () -> Unit) {
    val c = LocalColors.current
    val reverse = c.onDesk
    val height = androidx.compose.ui.platform.LocalWindowInfo.current.containerSize.height
    val compact = height in 1 until with(LocalDensity.current) { 500.dp.roundToPx() }
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
        Row(Modifier.fillMaxWidth().padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            if (compact && tabs.size > 1) {
                tabs.forEachIndexed { i, label ->
                    Box(Modifier.weight(1f).heightIn(min = 48.dp).semantics { selected = i == page }
                        .pressable(role = Role.Tab, label = "$label tab${if (i == page) ", selected" else ""}") { onTab(i) },
                        contentAlignment = Alignment.Center) {
                        Caps(label, color = reverse.copy(alpha = if (i == page) 1f else 0.68f))
                    }
                }
            } else {
                Txt("punctum", Type.headline(28.sp), color = reverse, maxLines = 1)
                Txt(if (login.isBlank()) "" else "@$login", Type.data(11.sp),
                    Modifier.weight(1f).padding(start = 12.dp, top = 6.dp), color = reverse.copy(alpha = 0.78f), maxLines = 1)
            }
            if (login.isNotEmpty()) SyncGlyph(sync, reverse, onSync)
            Box(Modifier.size(48.dp).pressable(label = "Settings", onClick = onSettings), contentAlignment = Alignment.Center) {
                Canvas(Modifier.size(20.dp)) { for (i in 0..2) drawCircle(reverse, 2.2.dp.toPx(), Offset(size.width / 2, size.height * (0.15f + 0.35f * i))) }
            }
        }
        if (compact || tabs.size == 1) return@Column
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
            tabs.forEachIndexed { i, label ->
                Box(Modifier.weight(1f).heightIn(min = 48.dp).semantics { selected = i == page }.pressable(role = Role.Tab, label = "$label tab${if (i == page) ", selected" else ""}") { onTab(i) }, contentAlignment = Alignment.Center) {
                    Caps(label, color = reverse.copy(alpha = if (i == page) 1f else 0.86f), size = 10.5.sp)
                }
            }
        }
        // the indicator: four slots, one of them punched, sliding with the pager
        Canvas(Modifier.fillMaxWidth().height(14.dp).padding(horizontal = 4.dp)) {
            val w = size.width / tabs.size
            for (i in tabs.indices) drawCircle(reverse.copy(alpha = 0.35f), 1.6.dp.toPx(), Offset(w * (i + 0.5f), size.height / 2))
            // The reader's pawl: it points up at the page it is on and moves with the pager under the finger.
            val x = w * (page + offset() + 0.5f); val h = 6.dp.toPx(); val half = h * 0.78f; val y = size.height / 2 - 1.dp.toPx()
            drawPath(androidx.compose.ui.graphics.Path().apply { moveTo(x, y - h / 2); lineTo(x - half, y + h / 2); lineTo(x + half, y + h / 2); close() }, reverse)
        }
        Spacer(Modifier.height(10.dp))
    }
}

@Composable
private fun SyncGlyph(sync: SyncState, tint: androidx.compose.ui.graphics.Color, onClick: () -> Unit) {
    val reduce = LocalReduceMotion.current
    val running = sync is SyncState.Running
    val angle = if (running && !reduce) rememberInfiniteTransition(label = "spin").animateFloat(0f, 360f, infiniteRepeatable(tween(900, easing = LinearEasing)), label = "a").value else 0f
    val desc = when (sync) { is SyncState.Running -> "Syncing"; is SyncState.Failed -> "Sync failed. Tap to retry."; else -> "Sync now" }
    Box(Modifier.size(48.dp).pressable(enabled = !running, label = desc, onClick = onClick), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(20.dp).rotate(angle)) {
            val col = if (sync is SyncState.Failed) tint else tint.copy(alpha = if (running) 1f else 0.85f)
            val s = Stroke(1.8.dp.toPx(), cap = StrokeCap.Round)
            drawArc(col, -60f, 290f, false, Offset(2.dp.toPx(), 2.dp.toPx()), Size(size.width - 4.dp.toPx(), size.height - 4.dp.toPx()), style = s)
            val r = (size.width - 4.dp.toPx()) / 2; val a = Math.toRadians(230.0)
            val ex = size.width / 2 + r * Math.cos(a).toFloat(); val ey = size.height / 2 + r * Math.sin(a).toFloat()
            val p = androidx.compose.ui.graphics.Path().apply { moveTo(ex - 3.5.dp.toPx(), ey - 0.5.dp.toPx()); lineTo(ex + 1.5.dp.toPx(), ey - 4.dp.toPx()); lineTo(ex + 2.dp.toPx(), ey + 2.dp.toPx()); close() }
            drawPath(p, col)
        }
    }
}
