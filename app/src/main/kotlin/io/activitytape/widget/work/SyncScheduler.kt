package io.activitytape.widget.work

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.work.*
import io.activitytape.widget.app
import io.activitytape.widget.data.SyncEngine
import io.activitytape.widget.domain.Ist
import java.util.concurrent.TimeUnit

object SyncScheduler {
    private val net = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    fun ensurePeriodic(c: Context) {
        val hours = c.app().settings.syncHours
        val wm = WorkManager.getInstance(c)
        if (hours <= 0) { wm.cancelUniqueWork("periodic"); return }
        val req = PeriodicWorkRequestBuilder<SyncWorker>(hours.toLong(), TimeUnit.HOURS, 30, TimeUnit.MINUTES)
            .setConstraints(net).setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 10, TimeUnit.MINUTES).build()
        wm.enqueueUniquePeriodicWork("periodic", ExistingPeriodicWorkPolicy.UPDATE, req)
    }

    /**
     * Foreground or widget-initiated refresh. Replaces nothing that is already running. Without a network the work waits
     * for one, so nothing claims to be syncing; a refresh the user asked for says why.
     */
    fun syncNow(c: Context, userAsked: Boolean = false, replace: Boolean = false) {
        val repository = c.app().repository
        if (!hasNetwork(c) && (userAsked || repository.current() == null)) repository.markOffline()
        WorkManager.getInstance(c).enqueueUniqueWork("now", if (replace) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP,
            OneTimeWorkRequestBuilder<SyncWorker>().setConstraints(net).build())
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
    fun backfillLater(c: Context) {
        WorkManager.getInstance(c).enqueueUniqueWork("backfill", ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<SyncWorker>().setInitialDelay(75, TimeUnit.SECONDS).setConstraints(net).build())
    }
}

class SyncWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result {
        val app = applicationContext.app()
        val before = app.repository.current()
        val ok = app.repository.syncBlocking { isStopped }
        if (!ok && (app.repository.state.value as? io.activitytape.widget.SyncState.Failed)?.kind in
            setOf(io.activitytape.widget.data.SyncException.Kind.INVALID, io.activitytape.widget.data.SyncException.Kind.NOT_FOUND)) return Result.failure()
        if (!ok) return if (runAttemptCount < 3) Result.retry() else Result.failure()
        val after = app.repository.current()
        // Keep deepening history only while it is actually progressing.
        if (SyncEngine.needsBackfill(after, Ist.today()) && after?.coverageStart != before?.coverageStart) SyncScheduler.backfillLater(applicationContext)
        return Result.success()
    }
}
