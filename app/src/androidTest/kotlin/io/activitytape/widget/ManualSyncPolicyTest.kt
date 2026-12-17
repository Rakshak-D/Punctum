package io.activitytape.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.WorkInfo
import androidx.work.WorkManager
import io.activitytape.widget.data.Settings
import io.activitytape.widget.data.SnapshotStore
import io.activitytape.widget.domain.Ist
import io.activitytape.widget.widget.PunctumWidget
import io.activitytape.widget.work.SyncScheduler
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** "Manual" sync must mean manual on every path: app start, widget add, widget refresh, midnight, and backfill. */
@RunWith(AndroidJUnit4::class)
class ManualSyncPolicyTest {
    private val ctx: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val app get() = ctx.applicationContext as PunctumApp
    private val sandbox by lazy { Sandbox(app) }
    private var hours = 0

    @Before fun setUp() {
        WorkManager.getInstance(ctx).cancelAllWork().result.get()
        hours = app.settings.syncHours
        // A snapshot stale enough that the widget's old "refresh if older than 3 h" rule would have fired.
        val today = Ist.today()
        sandbox.enter(today, TestData.snapshot(today).copy(fetchedMs = System.currentTimeMillis() - 5 * 3_600_000L))
        app.settings.syncHours = 0
    }

    @After fun tearDown() {
        WorkManager.getInstance(ctx).cancelAllWork().result.get()
        app.settings.syncHours = hours
        sandbox.exit()
    }

    private fun pending(name: String) = WorkManager.getInstance(ctx).getWorkInfosForUniqueWork(name).get()
        .count { it.state == WorkInfo.State.ENQUEUED || it.state == WorkInfo.State.RUNNING || it.state == WorkInfo.State.BLOCKED }

    @Test fun widgetPathsDoNotSyncInManualMode() {
        val widget = PunctumWidget()
        widget.onEnabled(ctx)
        widget.onUpdate(ctx, AppWidgetManager.getInstance(ctx), intArrayOf())
        SyncScheduler.syncNow(ctx)
        SyncScheduler.backfillLater(ctx, userAsked = false)
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        assertEquals("no 'now' work", 0, pending("now"))
        assertEquals("no periodic work", 0, pending("periodic"))
        assertEquals("no backfill work", 0, pending("backfill"))
    }

    @Test fun anExplicitRequestStillSyncs() {
        SyncScheduler.syncNow(ctx, userAsked = true)
        assertEquals(1, pending("now"))
    }

    @Test fun anAutomaticIntervalSchedulesPeriodicWork() {
        app.settings.syncHours = 6
        SyncScheduler.ensurePeriodic(ctx)
        assertEquals(1, pending("periodic"))
        app.settings.syncHours = 0
        SyncScheduler.ensurePeriodic(ctx)
        assertEquals(0, pending("periodic"))
    }

    @Test fun anInstallThatNeverChoseAnAccountKeepsItsStoredOne() {
        val dir = java.io.File(ctx.cacheDir, "migration-${System.nanoTime()}").apply { mkdirs() }
        val store = SnapshotStore(dir)
        val prefs = ctx.getSharedPreferences("migration-${System.nanoTime()}", Context.MODE_PRIVATE)
        try {
            val fresh = Settings(prefs)
            PunctumApp.migrateFromBuiltInAccount(fresh, store)
            assertEquals("a fresh install stays on the welcome page", "", fresh.login)
            assertFalse(fresh.hasLogin)

            store.write(TestData.snapshot(Ist.today()))
            PunctumApp.migrateFromBuiltInAccount(fresh, store)
            assertEquals("fixture", fresh.login)
            assertEquals("deep-ml", fresh.learningRepo)

            fresh.login = "someone-else"
            PunctumApp.migrateFromBuiltInAccount(fresh, store)
            assertEquals("a chosen account is never overwritten", "someone-else", fresh.login)
        } finally { prefs.edit().clear().commit(); dir.deleteRecursively() }
    }

    @Test fun aQueuedRequestCannotCrossAnAccountReset() {
        val old = app.settings.revision
        app.settings.hiddenRepos = setOf("fixture/atlas")
        app.settings.setWidgetDay(997, Ist.today().minusDays(2), System.currentTimeMillis())
        app.settings.invalidate("other", null)
        assertFalse(app.repository.syncBlocking(old))
        assertNull(app.repository.current())
        assertTrue(app.settings.hiddenRepos.isEmpty())
        assertTrue(app.settings.learningRepo.isEmpty())
        assertNull(app.settings.widgetDay(997))
        SyncScheduler.backfillLater(ctx, true, old)
        assertEquals(0, pending("backfill"))
    }
}
