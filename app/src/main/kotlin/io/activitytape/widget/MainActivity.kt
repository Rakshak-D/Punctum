package io.activitytape.widget

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.Lifecycle
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.*
import io.activitytape.widget.domain.Ist
import io.activitytape.widget.ui.PunctumRoot
import io.activitytape.widget.ui.PunctumTheme
import io.activitytape.widget.work.SyncScheduler
import java.time.LocalDate
import java.time.format.DateTimeParseException

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()
    private var requested by mutableStateOf<LocalDate?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) requested = dayFrom(intent)
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    val next = Ist.startOf(Ist.today().plusDays(1))
                    delay((next - System.currentTimeMillis()).coerceAtLeast(100))
                    vm.refreshToday()
                    if (app().settings.syncHours > 0) SyncScheduler.syncNow(this@MainActivity)
                }
            }
        }
        setContent {
            val prefs by vm.prefs.collectAsState()
            val dark = when (prefs.theme) { "dark" -> true; "light" -> false; else -> isSystemInDarkTheme() }
            SideEffect {
                enableEdgeToEdge(
                    statusBarStyle = if (dark) SystemBarStyle.dark(Color.TRANSPARENT) else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
                    navigationBarStyle = if (dark) SystemBarStyle.dark(Color.TRANSPARENT) else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
                )
            }
            PunctumTheme(prefs.palette, dark, prefs.haptics) { PunctumRoot(vm, requested) { requested = null } }
        }
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); setIntent(intent); requested = dayFrom(intent) }

    override fun onStart() {
        super.onStart()
        vm.refreshToday()
        val app = app()
        app.repository.reload()
        val s = app.repository.current()
        // Fresh enough? Otherwise refresh quietly; the tape keeps showing the cached data meanwhile.
        if (s == null || (app.settings.syncHours > 0 && (System.currentTimeMillis() - s.fetchedMs > 20 * 60_000L || Ist.day(s.fetchedMs) != Ist.today()))) SyncScheduler.syncNow(this)
        io.activitytape.widget.widget.PunctumWidget.updateAll(this)
    }

    private fun dayFrom(i: Intent?): LocalDate? =
        i?.data?.takeIf { it.scheme == "punctum" && it.host == "day" }?.lastPathSegment?.let { try { LocalDate.parse(it) } catch (_: DateTimeParseException) { null } }
}
