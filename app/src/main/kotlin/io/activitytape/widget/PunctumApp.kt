package io.activitytape.widget

import android.app.Application
import io.activitytape.widget.data.*
import io.activitytape.widget.widget.PunctumWidget
import io.activitytape.widget.work.SyncScheduler
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import io.activitytape.widget.domain.Snapshot

class PunctumApp : Application() {
    val settings by lazy { Settings(getSharedPreferences("punctum", MODE_PRIVATE)) }
    val store by lazy { SnapshotStore(filesDir) }
    val repository by lazy { Repository(this) }

    /**
     * Test seam: instrumented tests install a fake transport here so they never reach the network. Production code never
     * sets it, so the real client (HTTPS, allow-listed hosts only) is always used.
     */
    @Volatile var httpFactory: ((cancelled: () -> Boolean) -> Http)? = null

    /** Test seam: instrumented tests answer "is there a network?" themselves. Production code never sets it. */
    @Volatile var networkCheck: (() -> Boolean)? = null

    override fun onCreate() {
        super.onCreate()
        instance = this
        SyncScheduler.ensurePeriodic(this)
    }

    companion object {
        @Volatile lateinit var instance: PunctumApp private set
    }
}

fun android.content.Context.app(): PunctumApp = applicationContext as PunctumApp

sealed interface SyncState {
    data object Idle : SyncState
    data object Running : SyncState
    data class Failed(val message: String, val kind: SyncException.Kind?) : SyncState
}

/** One place that owns "the current snapshot" and "is a sync running". Widgets and the app both read it. */
class Repository(private val app: PunctumApp) {
    private val _snapshot = MutableStateFlow(app.store.read(app.settings.login))
    val snapshot: StateFlow<Snapshot?> = _snapshot.asStateFlow()
    private val _state = MutableStateFlow<SyncState>(app.settings.lastError.takeIf { it.isNotEmpty() }?.let { SyncState.Failed(it, null) } ?: SyncState.Idle)
    val state: StateFlow<SyncState> = _state.asStateFlow()
    /** Increments when a sync finds more commits than before, so the UI can celebrate. */
    private val _arrivals = MutableStateFlow(0)
    val arrivals: StateFlow<Int> = _arrivals.asStateFlow()

    fun current(): Snapshot? = app.store.read(app.settings.login)

    fun reload() { _snapshot.value = app.store.read(app.settings.login) }

    fun changeLogin(login: String) {
        if (login.equals(app.settings.login, true)) return
        app.settings.login = login
        app.store.clear(); _snapshot.value = null
        app.settings.lastError = ""; _state.value = SyncState.Idle
        PunctumWidget.updateAll(app)
        SyncScheduler.syncNow(app, userAsked = true)
    }

    /** A refresh was asked for with no network: report it instead of showing a sync that cannot start. */
    fun markOffline() {
        val message = "No connection to GitHub"
        app.settings.syncingUntil = 0L; app.settings.lastError = message; app.settings.lastErrorKind = SyncException.Kind.OFFLINE.name
        _state.value = SyncState.Failed(message, SyncException.Kind.OFFLINE)
        PunctumWidget.updateAll(app)
    }

    fun markQueued() { app.settings.syncingUntil = System.currentTimeMillis() + 3 * 60_000L; _state.value = SyncState.Running; PunctumWidget.updateAll(app) }

    /** Blocking; called from WorkManager or a worker coroutine. Never throws. Returns true on success. */
    fun syncBlocking(cancelled: () -> Boolean = { false }): Boolean {
        val login = app.settings.login
        app.settings.syncingUntil = System.currentTimeMillis() + 3 * 60_000L
        _state.value = SyncState.Running
        PunctumWidget.updateAll(app)
        return try {
            val prior = app.store.read(login)
            val next = SyncEngine.sync(prior, login, System.currentTimeMillis(), GitHub(app.httpFactory?.invoke(cancelled) ?: UrlConnectionHttp(cancelled)), app.settings.learningRepo)
            if (app.settings.login.equals(login, true)) {
                app.store.write(next); _snapshot.value = next
                if (prior != null && next.commits.size > prior.commits.size && next.commits.firstOrNull()?.epochMs ?: 0 > prior.commits.firstOrNull()?.epochMs ?: 0) _arrivals.value += 1
            }
            app.settings.lastError = ""; app.settings.lastErrorKind = ""; _state.value = SyncState.Idle
            true
        } catch (e: SyncException) {
            app.settings.lastError = e.message ?: "Sync failed"; app.settings.lastErrorKind = e.kind.name
            _state.value = SyncState.Failed(app.settings.lastError, e.kind); false
        } catch (e: java.io.InterruptedIOException) {
            _state.value = SyncState.Idle; false
        } catch (e: Exception) {
            app.settings.lastError = "Unexpected response from GitHub"; _state.value = SyncState.Failed(app.settings.lastError, SyncException.Kind.SERVER); false
        } finally {
            app.settings.syncingUntil = 0L
            PunctumWidget.updateAll(app)
        }
    }
}
