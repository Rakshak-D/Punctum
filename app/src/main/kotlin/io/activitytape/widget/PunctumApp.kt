package io.activitytape.widget

import android.app.Application
import io.activitytape.widget.data.*
import io.activitytape.widget.widget.PunctumWidget
import io.activitytape.widget.work.SyncScheduler
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import io.activitytape.widget.domain.Activity
import io.activitytape.widget.domain.Commit
import io.activitytape.widget.domain.Point
import io.activitytape.widget.domain.Snapshot
import java.time.LocalDate

class PunctumApp : Application() {
    val settings by lazy { Settings(getSharedPreferences("punctum", MODE_PRIVATE)) }
    val store by lazy { SnapshotStore(filesDir) }
    val pointStore by lazy { PointStore(filesDir) }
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
        migrateFromBuiltInAccount(settings, store)
        SyncScheduler.ensurePeriodic(this)
    }

    companion object {

        /**
         * Versions before 2.2 read one built-in account and one built-in Deep-ML repository, and kept the data on disk.
         * Carry both over so that updating never sends anyone back to the welcome page. A fresh install has nothing on disk.
         */
        internal fun migrateFromBuiltInAccount(settings: Settings, store: SnapshotStore) {
            if (settings.hasLogin) return
            val prior = store.onDisk() ?: return
            settings.login = prior.login
            if (!settings.hasLearningRepo) settings.learningRepo = prior.learning?.repo?.substringAfter('/').orEmpty()
        }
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
    private val _snapshot = MutableStateFlow<Snapshot?>(null)
    val snapshot: StateFlow<Snapshot?> = _snapshot.asStateFlow()
    private val _state = MutableStateFlow<SyncState>(app.settings.lastError.takeIf { it.isNotEmpty() }?.let { SyncState.Failed(it, SyncException.Kind.entries.find { kind -> kind.name == app.settings.lastErrorKind }) } ?: SyncState.Idle)
    val state: StateFlow<SyncState> = _state.asStateFlow()
    /** Increments when a sync finds more commits than before, so the UI can celebrate. */
    private val _arrivals = MutableStateFlow(0)
    val arrivals: StateFlow<Int> = _arrivals.asStateFlow()

    /** The commit marked as the point of each day, for the current account. */
    private val _points = MutableStateFlow<Map<LocalDate, Point>>(emptyMap())
    val points: StateFlow<Map<LocalDate, Point>> = _points.asStateFlow()

    fun current(): Snapshot? = app.store.read(app.settings.login)

    @Synchronized fun reload() {
        _snapshot.value = app.store.read(app.settings.login)
        _points.value = app.pointStore.read(app.settings.login)
    }

    /** Marks [c] as the point of its day, or takes the mark back if it already is. */
    fun togglePoint(c: Commit) {
        val login = app.settings.login
        val had = app.pointStore.read(login)[c.day]
        if (had?.key == c.key) app.pointStore.remove(login, c.day)
        // A reason belongs to the commit it was written about, so choosing another commit starts without one.
        else app.pointStore.put(login, Point.of(c))
        pointsChanged(login)
    }

    fun removePoint(day: LocalDate) { val login = app.settings.login; app.pointStore.remove(login, day); pointsChanged(login) }

    fun setReason(day: LocalDate, reason: String) {
        val login = app.settings.login
        val p = app.pointStore.read(login)[day] ?: return
        app.pointStore.put(login, p.copy(note = reason.trim().take(REASON)))
        pointsChanged(login)
    }

    private fun pointsChanged(login: String) {
        if (login == app.settings.login) _points.value = app.pointStore.read(login)
        PunctumWidget.updateAll(app)
    }

    private class Index(val source: Snapshot, val hidden: Set<String>, val activity: Activity)
    private val indexLock = Any()
    private var index: Index? = null

    /** The UI, all widget sizes and the legacy list service share one immutable reading. */
    fun indexed(source: Snapshot, hidden: Set<String>, day: LocalDate): Activity = synchronized(indexLock) {
        val cached = index
        if (cached != null && cached.source === source && cached.hidden == hidden && cached.activity.today == day)
            return cached.activity
        Activity(source.without(hidden), day).also { index = Index(source, hidden.toSet(), it) }
    }

    // Serialize workers without holding the publication lock across network I/O.
    private val workers = Any()
    @Volatile private var generation = 0L

    fun changeLogin(login: String) {
        if (login.equals(app.settings.login, true) || !Settings.validLogin(login)) return
        reset(login = login)
    }

    @Synchronized fun reset(login: String? = null, learningRepo: String? = null) {
        generation++
        if (learningRepo == null) {
            app.store.clear()
            _snapshot.value = null
            synchronized(indexLock) { index = null }
        }
        app.settings.invalidate(login, learningRepo)
        _points.value = app.pointStore.read(app.settings.login)
        SyncScheduler.cancelPending(app)
        app.settings.syncingUntil = 0L
        finish(null)
        PunctumWidget.updateAll(app)
        SyncScheduler.syncNow(app, userAsked = true, replace = true)
    }

    private fun finish(failure: SyncState.Failed?) {
        app.settings.lastError = failure?.message.orEmpty()
        app.settings.lastErrorKind = failure?.kind?.name.orEmpty()
        _state.value = failure ?: SyncState.Idle
    }

    @Synchronized fun markOffline() {
        generation++
        app.settings.syncingUntil = 0L
        finish(SyncState.Failed("No connection to GitHub", SyncException.Kind.OFFLINE))
        PunctumWidget.updateAll(app)
    }

    // WorkManager can wait indefinitely for a constraint. Only the worker declares Running.
    fun syncBlocking(revision: Long = app.settings.revision, cancelled: () -> Boolean = { false }): Boolean {
        val ticket = generation
        return synchronized(workers) { syncOnce(ticket, revision, cancelled) }
    }

    private fun syncOnce(ticket: Long, revision: Long, cancelled: () -> Boolean): Boolean {
        fun obsolete() = ticket != generation || revision != app.settings.revision || cancelled()
        val login = app.settings.login
        if (login.isEmpty()) return false
        val learning = app.settings.learningRepo
        synchronized(this) {
            if (obsolete()) return false
            app.settings.syncingUntil = System.currentTimeMillis() + 3 * 60_000L
            _state.value = SyncState.Running
        }
        PunctumWidget.updateAll(app)
        var failure: SyncState.Failed? = null
        return try {
            val prior = app.store.read(login)
            val http = app.httpFactory?.invoke(::obsolete) ?: UrlConnectionHttp(::obsolete)
            val next = SyncEngine.sync(prior, login, System.currentTimeMillis(), GitHub(http), learning)
            synchronized(this) {
                if (obsolete()) return false
                app.store.write(next)
                _snapshot.value = next
                if (prior != null &&
                    (next.commits.firstOrNull()?.epochMs ?: 0) > (prior.commits.firstOrNull()?.epochMs ?: 0)) {
                    _arrivals.value++
                }
            }
            true
        } catch (e: SyncException) {
            failure = SyncState.Failed(e.message ?: "Sync failed", e.kind)
            false
        } catch (_: java.io.InterruptedIOException) {
            false
        } catch (_: Exception) {
            failure = SyncState.Failed("Could not read or save activity", SyncException.Kind.SERVER)
            false
        } finally {
            synchronized(this) {
                if (ticket == generation) {
                    app.settings.syncingUntil = 0L
                    finish(if (cancelled()) null else failure)
                }
            }
            PunctumWidget.updateAll(app)
        }
    }

    companion object {
        /** The longest reason kept: enough for a sentence, short enough to stay one. */
        const val REASON = 140
    }
}
