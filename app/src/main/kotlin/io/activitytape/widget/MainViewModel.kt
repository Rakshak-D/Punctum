package io.activitytape.widget

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.activitytape.widget.data.Prefs
import io.activitytape.widget.domain.*
import io.activitytape.widget.work.SyncScheduler
import io.activitytape.widget.widget.PunctumWidget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.*
import java.time.LocalDate

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as PunctumApp
    private val repo = app.repository
    private val changes = Dispatchers.IO.limitedParallelism(1)

    val prefs: StateFlow<Prefs> = app.settings.changes().stateIn(viewModelScope, SharingStarted.Eagerly, app.settings.prefs())
    val sync: StateFlow<SyncState> = repo.state
    val arrivals: StateFlow<Int> = repo.arrivals

    private val today = MutableStateFlow(Ist.today())
    fun refreshToday() { today.value = Ist.today() }

    /** The fully indexed view. Rebuilt off the main thread whenever data, today's date or hidden repositories change. */
    val activity: StateFlow<Activity?> = combine(repo.snapshot, prefs.map { it.hidden }.distinctUntilChanged(), today) { snap, hidden, t ->
        snap?.let { repo.indexed(it, hidden, t) }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val snapshot: StateFlow<Snapshot?> = repo.snapshot
    val points: StateFlow<Map<LocalDate, Point>> = repo.points
    val music by lazy { io.activitytape.widget.sound.MusicBox(app) }

    fun togglePoint(c: Commit) { viewModelScope.launch(changes) { repo.togglePoint(c) } }
    fun removePoint(day: LocalDate) { viewModelScope.launch(changes) { repo.removePoint(day) } }
    fun setReason(day: LocalDate, reason: String) { viewModelScope.launch(changes) { repo.setReason(day, reason) } }

    fun syncNow() = SyncScheduler.syncNow(app, userAsked = true)
    fun setLogin(login: String) { viewModelScope.launch(changes) { repo.changeLogin(login) } }
    fun setTheme(v: String) { app.settings.theme = v; PunctumWidget.updateAll(app) }
    fun setStock(v: String) { app.settings.stock = v; PunctumWidget.updateAll(app) }
    fun setSound(v: Boolean) { app.settings.sound = v; if (!v) music.stop() }
    fun setHaptics(v: Boolean) { app.settings.haptics = v }
    fun setSyncHours(v: Int) { app.settings.syncHours = v; SyncScheduler.ensurePeriodic(app) }
    fun setLearningRepo(v: String) { viewModelScope.launch(changes) { repo.reset(learningRepo = v) } }
    fun toggleRepo(repo: String) {
        val key = repo.lowercase(); val cur = app.settings.hiddenRepos
        app.settings.hiddenRepos = if (key in cur) cur - key else cur + key
        PunctumWidget.updateAll(app)
    }
    fun showAllRepos() { app.settings.hiddenRepos = emptySet(); PunctumWidget.updateAll(app) }
    fun clearCache() { viewModelScope.launch(changes) { repo.reset() } }

    override fun onCleared() { music.stop() }
}
