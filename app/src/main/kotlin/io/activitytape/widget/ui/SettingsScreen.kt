package io.activitytape.widget.ui

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.os.Build
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.activitytape.widget.MainViewModel
import io.activitytape.widget.SyncState
import io.activitytape.widget.art.Stocks
import io.activitytape.widget.data.Prefs
import io.activitytape.widget.data.Settings
import io.activitytape.widget.domain.*
import io.activitytape.widget.widget.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate

@Composable
fun SettingsScreen(prefs: Prefs, sync: SyncState, snapshot: Snapshot?, activity: Activity?, points: Map<LocalDate, Point>, vm: MainViewModel, onAbout: () -> Unit, onClose: () -> Unit) {
    val c = LocalPrint.current; val ctx = LocalContext.current; val today = activity?.today ?: Ist.today()
    Sheet("Settings", onClose) {
        Section("Whose commits")
        var name by remember(prefs.login) { mutableStateOf(prefs.login) }
        val valid = Settings.validLogin(name); val changed = valid && !name.equals(prefs.login, true)
        Field(name, { name = it.trim().take(39) }, "GitHub username", valid = valid || name.isEmpty()) { if (changed) vm.setLogin(name) }
        if (!valid && name.isNotEmpty()) Note("Letters, digits and single hyphens only.")
        if (changed) { Spacer(Modifier.height(12.dp)); PillButton("Read $name instead") { vm.setLogin(name) } }

        Section("Paper")
        Note(when (prefs.stock) {
            Stocks.MONTHLY -> "A new one each month, for what is in flower or in the air in India. This is ${Stocks.of(today.monthValue).title}."
            Stocks.WALLPAPER -> if (Build.VERSION.SDK_INT >= 31) "Coloured from your wallpaper." else "Wallpaper colours need Android 12, so the month's paper stands in."
            else -> "${Stocks.fixed(prefs.stock)?.title ?: "Paper"}, all year."
        })
        Spacer(Modifier.height(12.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Choice("Changes monthly", prefs.stock == Stocks.MONTHLY) { vm.setStock(Stocks.MONTHLY) }
            Choice("Wallpaper", prefs.stock == Stocks.WALLPAPER) { vm.setStock(Stocks.WALLPAPER) }
        }
        Spacer(Modifier.height(10.dp))
        FlowRow(Modifier.offset(x = (-7).dp), maxItemsInEachRow = 6) { for (s in Stocks.ALL) Swatch(s, prefs.stock == s.id) { vm.setStock(s.id) } }
        Spacer(Modifier.height(14.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for ((id, label) in listOf("system" to "As the phone", "light" to "Day", "dark" to "Night")) Choice(label, prefs.theme == id) { vm.setTheme(id) }
        }

        Section("Touch and sound")
        Switch(prefs.sound, "Sound", vm::setSound)
        Note("Only when you turn or play the disc. A phone on silent stays silent, unless headphones are in.")
        Spacer(Modifier.height(4.dp))
        Switch(prefs.haptics, "Feel the holes", vm::setHaptics)

        Section("On the home screen")
        val model = remember(activity, points, sync, prefs) { WidgetModel(activity, today, false, "", snapshot?.fetchedMs ?: 0L, System.currentTimeMillis(), prefs.login.isEmpty(), points) }
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(18.dp), Alignment.CenterVertically) {
            WidgetPicture(model, Design.DISC, 132f, 132f)
            Column(Modifier.weight(1f)) { Txt("The disc", Type.title(19.sp)); Note("Today, round the clock. Larger sizes add the question and the commits."); Spacer(Modifier.height(10.dp)); PillButton("Add the disc", filled = false) { requestPin(ctx, Design.DISC) } }
        }
        Spacer(Modifier.height(22.dp))
        WidgetPicture(model, Design.TAPE, 316f, 150f)
        Spacer(Modifier.height(12.dp))
        Txt("The tape", Type.title(19.sp)); Note("The last month, with real holes that show your wallpaper. Touch a column to read that day.")
        Spacer(Modifier.height(10.dp)); PillButton("Add the tape", filled = false) { requestPin(ctx, Design.TAPE) }

        Section("Reading GitHub")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for ((h, l) in listOf(1 to "Hourly", 2 to "Every 2 hours", 6 to "Every 6 hours", 0 to "When I ask")) Choice(l, prefs.syncHours == h) { vm.setSyncHours(h) }
        }
        Spacer(Modifier.height(12.dp))
        Note(when {
            sync is SyncState.Running -> "Reading now."
            sync is SyncState.Failed -> "The last try failed: ${sync.message}."
            snapshot == null -> "Nothing read yet."
            else -> "Last read ${whenLabel(Ist.day(snapshot.fetchedMs), today).let { if (it.isEmpty()) "" else "$it, " }}${clock(snapshot.fetchedMs)} IST. ${spokenCount(snapshot.commits.size.toString())}${if (snapshot.partial) ", with some days incomplete" else ""}."
        })
        Spacer(Modifier.height(10.dp))
        PillButton("Read now", filled = false, enabled = prefs.login.isNotEmpty() && sync !is SyncState.Running, onClick = vm::syncNow)
        if (prefs.hidden.isNotEmpty()) { Spacer(Modifier.height(10.dp)); PillButton("Show ${prefs.hidden.size} hidden ${if (prefs.hidden.size == 1) "repository" else "repositories"}", filled = false, onClick = vm::showAllRepos) }

        Section("Deep-ML")
        Note("If one of your repositories holds a Deep-ML progress.json, its solved problems can be read on the roll too.")
        var repo by remember(prefs.login, prefs.learningRepo) { mutableStateOf(prefs.learningRepo) }
        val fine = repo.isBlank() || (repo !in setOf(".", "..") && repo.matches(Regex("[A-Za-z0-9_.-]{1,100}")))
        Field(repo, { repo = it.trim() }, "Repository name", valid = fine)
        if (!fine) Note("Only the repository's name, without the owner or a link.")
        if (fine && repo != prefs.learningRepo) { Spacer(Modifier.height(12.dp)); PillButton(if (repo.isBlank()) "Stop reading it" else "Read $repo") { vm.setLearningRepo(repo) } }

        Section("Kept on this phone")
        if (points.isNotEmpty()) {
            Note("Your ${if (points.size == 1) "point is" else "${points.size} points are"} stored nowhere else. Save a copy if you would miss ${if (points.size == 1) "it" else "them"}.")
            Spacer(Modifier.height(10.dp)); PillButton("Save a copy", filled = false, glyph = Glyph.SHARE) { shareText(ctx, Recap.all(points.values)) }
            Spacer(Modifier.height(14.dp))
        }
        var sure by remember(prefs.login) { mutableStateOf(false) }
        if (sure) {
            Txt("Forget the commits read so far and read them again? Your points and settings stay.", Type.strong())
            Row(Modifier.padding(top = 12.dp), Arrangement.spacedBy(8.dp)) { PillButton("Read again") { sure = false; vm.clearCache() }; PillButton("Cancel", filled = false) { sure = false } }
        } else PillButton("Read everything again", filled = false) { sure = true }

        Spacer(Modifier.height(34.dp))
        PillButton("About Punctum", onClick = onAbout)
    }
}

/** A full page laid over the others. */
@Composable
internal fun Sheet(title: String, onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val c = LocalPrint.current; val close = remember { FocusRequester() }
    LaunchedEffect(Unit) { close.requestFocus() }                // for a keyboard; under a finger nothing takes focus
    // Touches stop here, or the bare parts of the sheet would press what lies beneath it.
    Column(Modifier.fillMaxSize().pointerInput(Unit) {}.background(c.sheet).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Vertical)), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.widthIn(max = 680.dp).fillMaxWidth().padding(start = Inset, end = 6.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Txt(title, Type.voice(), Modifier.weight(1f).semantics { heading() })
            GlyphButton(Glyph.CLOSE, "Close", Modifier.focusRequester(close), onClick = onClose)
        }
        Column(Modifier.widthIn(max = 680.dp).fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = Inset).padding(bottom = 36.dp), content = content)
    }
}

@Composable internal fun Section(title: String) { Spacer(Modifier.height(30.dp)); Txt(title, Type.title(21.sp), Modifier.semantics { heading() }); Spacer(Modifier.height(10.dp)) }
@Composable internal fun Note(text: String) = Txt(text, Type.body(15.sp), Modifier.padding(top = 2.dp), color = LocalPrint.current.soft)

@Composable private fun Swatch(s: io.activitytape.widget.art.Stock, chosen: Boolean, onClick: () -> Unit) {
    val c = LocalPrint.current
    Box(Modifier.size(52.dp).semantics { selected = chosen }.pressable(role = Role.RadioButton, label = "${s.title} paper, all year", onClick = onClick), Alignment.Center) {
        if (chosen) Box(Modifier.size(48.dp).border(2.4.dp, c.ink, Round))
        Canvas(Modifier.size(38.dp).clip(Round)) { drawRect(Color(s.paper)); drawCircle(Color(s.ink), size.width * 0.5f, style = androidx.compose.ui.graphics.drawscope.Stroke(1.6.dp.toPx())); drawCircle(Color(s.ink), size.width * 0.17f) }
    }
}

/** The real widget, drawn by the code that draws it for the launcher and tinted with this page's print. */
@Composable
private fun WidgetPicture(m: WidgetModel, design: Design, wDp: Float, hDp: Float) {
    val ctx = LocalContext.current; val c = LocalPrint.current
    val art by produceState<Art?>(null, m, design) { value = withContext(Dispatchers.Default) { PunctumWidget.draw(ctx, wDp, hDp, m, design) } }
    Canvas(Modifier.size(wDp.dp, hDp.dp).clearAndSetSemantics { }) {
        val a = art ?: return@Canvas
        for ((layer, plane) in a.layers) drawImage(plane.asImageBitmap(), dstOffset = IntOffset.Zero, dstSize = IntSize(size.width.px(), size.height.px()), colorFilter = ColorFilter.tint(when (layer) {
            // The page behind is the same paper, so the sheet is printed in ink and its words in paper to stand apart from it.
            Layer.SHEET -> c.body; Layer.BODY -> c.body; Layer.INK -> c.lit; Layer.LIT -> c.lit; Layer.SPOT -> c.spot
        }))
    }
}

private fun requestPin(ctx: Context, design: Design) {
    val m = AppWidgetManager.getInstance(ctx)
    if (m.isRequestPinAppWidgetSupported) m.requestPinAppWidget(ComponentName(ctx, if (design == Design.DISC) DiscWidget::class.java else PunctumWidget::class.java), null, null)
    else android.widget.Toast.makeText(ctx, "Hold a finger on the home screen, choose Widgets, then Punctum.", android.widget.Toast.LENGTH_LONG).show()
}
