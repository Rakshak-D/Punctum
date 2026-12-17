package io.activitytape.widget.ui

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.activitytape.widget.BuildConfig
import io.activitytape.widget.SyncState
import io.activitytape.widget.data.Prefs
import io.activitytape.widget.data.Settings
import io.activitytape.widget.domain.Snapshot
import io.activitytape.widget.domain.spokenCount
import io.activitytape.widget.widget.Palettes
import io.activitytape.widget.widget.PunctumWidget
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.Locale
import io.activitytape.widget.domain.Ist

private val HM = DateTimeFormatter.ofPattern("d MMM, HH:mm", Locale.ENGLISH).withZone(Ist.ZONE)

class SettingsActions(
    val onLogin: (String) -> Unit, val onTheme: (String) -> Unit, val onPalette: (String) -> Unit, val onHaptics: (Boolean) -> Unit,
    val onSyncHours: (Int) -> Unit, val onSyncNow: () -> Unit, val onLearningRepo: (String) -> Unit, val onShowAll: () -> Unit, val onClearCache: () -> Unit,
)

@Composable
fun SettingsScreen(prefs: Prefs, sync: SyncState, snapshot: Snapshot?, actions: SettingsActions, onClose: () -> Unit, topInset: androidx.compose.ui.unit.Dp, bottomInset: androidx.compose.ui.unit.Dp) {
    val c = LocalColors.current
    val ctx = LocalContext.current
    Column(Modifier.fillMaxSize().padding(top = topInset).clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)).background(c.paper)) {
        Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Txt("Settings", Type.headline(30.sp), Modifier.weight(1f))
            Box(Modifier.size(48.dp).pressable(label = "Close settings", onClick = onClose), contentAlignment = Alignment.Center) {
                Canvas(Modifier.size(18.dp)) { val s = 1.8.dp.toPx(); drawLine(c.ink, Offset(0f, 0f), Offset(size.width, size.height), s, androidx.compose.ui.graphics.StrokeCap.Round); drawLine(c.ink, Offset(size.width, 0f), Offset(0f, size.height), s, androidx.compose.ui.graphics.StrokeCap.Round) }
            }
        }
        Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = bottomInset + 32.dp)) {
            // ---------------------------------------------------------------- account
            Group("ACCOUNT")
            var name by remember(prefs.login) { mutableStateOf(prefs.login) }
            val valid = Settings.validLogin(name)
            Field(name, { name = it.trim() }, "GitHub username", valid || name.isEmpty())
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                PunchButton("SWITCH", enabled = !name.equals(prefs.login, true) && valid, filled = !name.equals(prefs.login, true) && valid) { if (valid && name != prefs.login) actions.onLogin(name) }
                Spacer(Modifier.width(14.dp))
                Txt(if (!valid && name.isNotEmpty()) "Letters, digits and single hyphens only." else "Public, read-only. No sign-in and no token.", Type.data(11.sp), Modifier.weight(1f), color = if (!valid && name.isNotEmpty()) c.accent else c.soft)
            }
            // ---------------------------------------------------------------- appearance
            Group("APPEARANCE")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for ((id, label) in listOf("system" to "SYSTEM", "light" to "LIGHT", "dark" to "DARK")) Choice(label, prefs.theme == id) { actions.onTheme(id) }
            }
            Spacer(Modifier.height(18.dp))
            Caps("COLOUR", size = 9.sp); Spacer(Modifier.height(10.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Swatch("Wallpaper", prefs.palette == Palettes.WALLPAPER, Brush.sweepGradient(listOf(Color(0xFFF6B27A), Color(0xFFE0708A), Color(0xFF6D7BD8), Color(0xFF58C1B0), Color(0xFFF6B27A)))) { actions.onPalette(Palettes.WALLPAPER) }
                Palettes.ALL.forEach { p -> Swatch(p.name, prefs.palette == p.id, SolidColor(p.light.accent.let { Color(it) })) { actions.onPalette(p.id) } }
            }
            Spacer(Modifier.height(6.dp))
            Txt(if (prefs.palette == Palettes.WALLPAPER) (if (android.os.Build.VERSION.SDK_INT >= 31) "Follows your wallpaper and system colours, on the home screen too." else "Wallpaper colours need Android 12. Ember is used instead.") else "A fixed palette, applied to the app and the widget.", Type.data(11.sp), color = c.soft)
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { Txt("Haptic ticks", Type.bodyMedium()); Txt("A small tick for every day you scrub past.", Type.data(11.sp), color = c.soft) }
                PunchToggle(prefs.haptics, "Haptic ticks", actions.onHaptics)
            }
            // ---------------------------------------------------------------- widget
            Group("HOME-SCREEN WIDGET")
            Txt("Every hole is a commit and your wallpaper shows through. Tap a column to inspect that day, the big number to open Punctum, the clock to sync. Make it taller for a scrollable list of the day’s commits.", Type.body(14.sp), color = c.soft)
            Spacer(Modifier.height(12.dp))
            PunchButton("ADD TO HOME SCREEN") { requestPin(ctx) }
            // ---------------------------------------------------------------- sync
            Group("SYNC")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { for ((h, l) in listOf(0 to "MANUAL", 1 to "1 H", 2 to "2 H", 6 to "6 H")) Choice(l, prefs.syncHours == h) { actions.onSyncHours(h) } }
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Txt(when {
                    sync is SyncState.Running -> "Syncing now…"
                    sync is SyncState.Failed -> "Last attempt failed: ${sync.message}"
                    snapshot == null -> "Not synced yet."
                    else -> "Last synced ${HM.format(Instant.ofEpochMilli(snapshot.fetchedMs))} IST · ${spokenCount(snapshot.commits.size.toString())} indexed"
                }, Type.data(11.5.sp), Modifier.weight(1f), color = if (sync is SyncState.Failed) c.accent else c.soft)
                PunchButton("SYNC NOW", filled = false, enabled = sync !is SyncState.Running) { actions.onSyncNow() }
            }
            Spacer(Modifier.height(6.dp))
            Txt("Android decides exactly when background syncs run; roughly the chosen interval while online.", Type.data(11.sp), color = c.soft)
            // ---------------------------------------------------------------- data
            Group("DATA")
            Caps("LEARNING REPOSITORY (DEEP-ML)", size = 9.sp); Spacer(Modifier.height(6.dp))
            var repo by remember(prefs.learningRepo) { mutableStateOf(prefs.learningRepo) }
            val validRepo = repo.isBlank() || (repo !in setOf(".", "..") && repo.matches(Regex("[A-Za-z0-9_.-]{1,100}")))
            Field(repo, { repo = it.trim() }, "Repository name", validRepo)
            Txt(if (validRepo) "Leave blank to turn off Trail." else "Enter the repository name without the owner or URL.", Type.data(11.sp), color = if (validRepo) c.soft else c.accent)
            Spacer(Modifier.height(10.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PunchButton("SAVE", enabled = validRepo && repo != prefs.learningRepo, filled = validRepo && repo != prefs.learningRepo) { actions.onLearningRepo(repo) }
                if (prefs.hidden.isNotEmpty()) PunchButton("SHOW ${prefs.hidden.size} HIDDEN", filled = false, onClick = actions.onShowAll)
            }
            Spacer(Modifier.height(10.dp))
            var confirm by remember(prefs.login) { mutableStateOf(false) }
            if (confirm) {
                Txt("Remove cached history and download it again? Your settings will stay.", Type.body())
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PunchButton("CANCEL", filled = false) { confirm = false }
                    PunchButton("CLEAR") { confirm = false; actions.onClearCache() }
                }
            } else PunchButton("CLEAR CACHED DATA", filled = false) { confirm = true }
            // ---------------------------------------------------------------- about
            Group("ABOUT")
            Txt("Punctum ${BuildConfig.VERSION_NAME}", Type.title(20.sp))
            Spacer(Modifier.height(8.dp))
            Txt("Commits come from GitHub’s public commit search: default branches of public repositories, grouped by day in Indian Standard Time. That is not your profile’s contribution graph, which also counts private work, reviews and issues. Counts can lag GitHub by a few minutes, and search returns at most 1,000 results per query, so history is indexed in small windows.", Type.data(11.5.sp), color = c.soft)
            Spacer(Modifier.height(10.dp))
            Txt("Typefaces: Fraunces, JetBrains Mono and Instrument Sans, each under the SIL Open Font License 1.1 (full texts ship in the app’s assets).", Type.data(11.5.sp), color = c.soft)
        }
    }
}

@Composable private fun Group(title: String) {
    val c = LocalColors.current
    Spacer(Modifier.height(30.dp)); Box(Modifier.fillMaxWidth().height(1.dp).background(c.hairline)); Spacer(Modifier.height(18.dp))
    Caps(title, color = c.ink.copy(alpha = 0.8f)); Spacer(Modifier.height(12.dp))
}

// Compose 1.13 deprecates the value-based text field; moving to TextFieldState changes input handling, so it is its own change.
@Suppress("DEPRECATION")
@Composable private fun Field(value: String, onChange: (String) -> Unit, hint: String, valid: Boolean) {
    val c = LocalColors.current
    BasicTextField(
        value, onChange, singleLine = true, textStyle = Type.data(16.sp).copy(color = c.ink), cursorBrush = SolidColor(c.accent),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, imeAction = ImeAction.Done, autoCorrectEnabled = false),
        modifier = Modifier.fillMaxWidth().semantics { contentDescription = hint },
        decorationBox = { inner ->
            Column {
                Box(Modifier.fillMaxWidth().heightIn(min = 48.dp), contentAlignment = Alignment.CenterStart) { if (value.isEmpty()) Txt(hint, Type.data(16.sp), color = c.soft); inner() }
                Box(Modifier.fillMaxWidth().height(if (valid) 1.dp else 2.dp).background(if (valid) c.ink.copy(alpha = 0.35f) else c.accent))
            }
        },
    )
}

@Composable private fun Swatch(name: String, selected: Boolean, brush: Brush, onClick: () -> Unit) {
    val c = LocalColors.current
    Box(Modifier.size(48.dp).semantics { this.selected = selected }.pressable(role = Role.RadioButton, label = "$name palette${if (selected) ", selected" else ""}", onClick = onClick), contentAlignment = Alignment.Center) {
        Box(Modifier.size(34.dp).clip(CircleShape).background(brush))
        if (selected) Box(Modifier.size(44.dp).border(2.dp, c.ink, CircleShape))
    }
}

private fun requestPin(ctx: Context) {
    val m = AppWidgetManager.getInstance(ctx)
    if (m.isRequestPinAppWidgetSupported) m.requestPinAppWidget(ComponentName(ctx, PunctumWidget::class.java), null, null)
    else android.widget.Toast.makeText(ctx, "Long-press the home screen, choose Widgets, then Punctum.", android.widget.Toast.LENGTH_LONG).show()
}
