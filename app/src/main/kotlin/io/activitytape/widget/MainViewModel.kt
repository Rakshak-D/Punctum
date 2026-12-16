package io.activitytape.widget

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.activitytape.widget.data.Prefs
import io.activitytape.widget.domain.*
import io.activitytape.widget.work.SyncScheduler
import io.activitytape.widget.widget.PunctumWidget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import java.time.LocalDate

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as PunctumApp
    private val repo = app.repository

    val prefs: StateFlow<Prefs> = app.settings.changes().stateIn(viewModelScope, SharingStarted.Eagerly, app.settings.prefs())
    val sync: StateFlow<SyncState> = repo.state
    val arrivals: StateFlow<Int> = repo.arrivals

    private val today = MutableStateFlow(Ist.today())
    fun refreshToday() { today.value = Ist.today() }

    /** The fully indexed view. Rebuilt off the main thread whenever data, today's date or hidden repositories change. */
    val activity: StateFlow<Activity?> = combine(repo.snapshot, prefs.map { it.hidden }.distinctUntilChanged(), today) { snap, hidden, t ->
        snap?.let { Activity(it.without(hidden), t) }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Eagerly,
        repo.current()?.let { Activity(it.without(app.settings.hiddenRepos), Ist.today()) })

    val snapshot: StateFlow<Snapshot?> = repo.snapshot

    fun syncNow() = SyncScheduler.syncNow(app, userAsked = true)
    fun setLogin(login: String) = repo.changeLogin(login)
    fun setTheme(v: String) { app.settings.theme = v }
    fun setPalette(v: String) { app.settings.palette = v; PunctumWidget.updateAll(app) }
    fun setHaptics(v: Boolean) { app.settings.haptics = v }
    fun setSyncHours(v: Int) { app.settings.syncHours = v; SyncScheduler.ensurePeriodic(app) }
    fun setLearningRepo(v: String) { app.settings.learningRepo = v; syncNow() }
    fun toggleRepo(repo: String) {
        val key = repo.lowercase(); val cur = app.settings.hiddenRepos
        app.settings.hiddenRepos = if (key in cur) cur - key else cur + key
        PunctumWidget.updateAll(app)
    }
    fun showAllRepos() { app.settings.hiddenRepos = emptySet(); PunctumWidget.updateAll(app) }
    fun clearCache() { app.store.clear(); repo.reload(); app.settings.lastError = ""; PunctumWidget.updateAll(app); syncNow() }
}
