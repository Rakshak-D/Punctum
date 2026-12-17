package io.activitytape.widget.work

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.work.*
import io.activitytape.widget.SyncState
import io.activitytape.widget.app
import io.activitytape.widget.data.SyncEngine
import io.activitytape.widget.data.SyncException
import io.activitytape.widget.domain.Ist
import java.util.concurrent.TimeUnit

/** The one rule about when GitHub may be contacted, kept free of Android so it can be tested directly. */
object SyncPolicy {
    /** [syncHours] of 0 means manual: only a request a person made counts. Nothing is read before an account is chosen. */
    fun allows(syncHours: Int, login: String, userAsked: Boolean) = login.isNotEmpty() && (userAsked || syncHours > 0)
}

/**
 * Every network sync starts here. The chosen policy lives in one place: with "manual" selected, only a request the
 * person made (a tap on a refresh control, a new account) reaches GitHub. Widgets being placed, resized, redrawn or
 * restored, the app opening, midnight and leftover background work all ask without that flag and are turned away.
 */
object SyncScheduler {
    private const val KEY_USER = "user"
    private const val KEY_REVISION = "revision"

    fun cancelPending(c: Context) {
        val wm = WorkManager.getInstance(c)
        wm.cancelUniqueWork("now")
        wm.cancelUniqueWork("backfill")
    }

    private val net = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    fun ensurePeriodic(c: Context) {
        val hours = c.app().settings.syncHours
        val wm = WorkManager.getInstance(c)
        if (hours <= 0) { wm.cancelUniqueWork("periodic"); wm.cancelUniqueWork("backfill"); return }
        val req = PeriodicWorkRequestBuilder<SyncWorker>(hours.toLong(), TimeUnit.HOURS, 30, TimeUnit.MINUTES)
            .setConstraints(net).setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 10, TimeUnit.MINUTES).build()
        wm.enqueueUniquePeriodicWork("periodic", ExistingPeriodicWorkPolicy.UPDATE, req)
    }

    /** Whether work that nobody asked for may use the network right now. */
    fun automaticAllowed(c: Context): Boolean = c.app().settings.let { SyncPolicy.allows(it.syncHours, it.login, userAsked = false) }

    /**
     * Refresh now. [userAsked] marks a request a person made, which runs whatever the policy says. Without a network the
     * work waits for one, so nothing claims to be syncing; a refresh the person asked for says why.
     */
    fun syncNow(c: Context, userAsked: Boolean = false, replace: Boolean = false) {
        val app = c.app()
        if (!SyncPolicy.allows(app.settings.syncHours, app.settings.login, userAsked)) return
        val repository = app.repository
        if (!hasNetwork(c) && (userAsked || repository.current() == null)) repository.markOffline()
        WorkManager.getInstance(c).enqueueUniqueWork("now", if (replace || userAsked) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP,
            OneTimeWorkRequestBuilder<SyncWorker>().setConstraints(net).setInputData(workDataOf(KEY_USER to userAsked, KEY_REVISION to app.settings.revision)).build())
    }

    /**
     * Whether the device has any internet-capable network. Not `activeNetwork`, which is also null while Android blocks a
     * background app's traffic, and would report a tap on the widget as offline.
     */
    private fun hasNetwork(c: Context): Boolean {
        c.app().networkCheck?.let { return it() }
        val connectivity = c.getSystemService(ConnectivityManager::class.java)
        @Suppress("DEPRECATION")
        return connectivity.allNetworks.any { connectivity.getNetworkCapabilities(it)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true }
    }

    /** Follow-up that deepens history one chunk at a time, outside the search rate-limit window. */
    internal fun backfillLater(c: Context, userAsked: Boolean, revision: Long = c.app().settings.revision) {
        val app = c.app()
        if (revision != app.settings.revision) return
        if (!userAsked && !automaticAllowed(c)) return
        WorkManager.getInstance(c).enqueueUniqueWork("backfill", ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<SyncWorker>().setInitialDelay(75, TimeUnit.SECONDS).setConstraints(net)
                .setInputData(workDataOf(KEY_USER to userAsked, KEY_REVISION to revision)).build())
    }

    internal fun revision(params: WorkerParameters, current: Long): Long =
        if (KEY_USER in params.inputData.keyValueMap)
            params.inputData.getLong(KEY_REVISION, 0L)
        else current // A periodic job always follows the current account.

    internal fun userAsked(params: WorkerParameters) = params.inputData.getBoolean(KEY_USER, false)
}

class SyncWorker(context: Context, private val params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result {
        val app = applicationContext.app()
        val userAsked = SyncScheduler.userAsked(params)
        // Work queued under another policy can still be waiting when the policy changes.
        if (!userAsked && !SyncScheduler.automaticAllowed(applicationContext)) return Result.success()
        val revision = SyncScheduler.revision(params, app.settings.revision)
        fun obsolete() = isStopped || revision != app.settings.revision ||
            (!userAsked && !SyncScheduler.automaticAllowed(applicationContext))
        if (obsolete()) return Result.success()
        val before = app.repository.current()
        val ok = app.repository.syncBlocking(revision, ::obsolete)
        if (obsolete()) return Result.success()
        val failure = app.repository.state.value as? SyncState.Failed
        if (!ok && failure?.kind in setOf(SyncException.Kind.INVALID, SyncException.Kind.NOT_FOUND)) return Result.failure()
        if (!ok) return if (runAttemptCount < 3) Result.retry() else Result.failure()
        val after = app.repository.current()
        // Keep deepening history only while it is actually progressing. A refresh the person asked for in manual mode
        // finishes its own backfill; nothing else does.
        if (SyncEngine.needsBackfill(after, Ist.today()) && after?.coverageStart != before?.coverageStart &&
            (userAsked || SyncScheduler.automaticAllowed(applicationContext))) SyncScheduler.backfillLater(applicationContext, userAsked, revision)
        return Result.success()
    }
}
