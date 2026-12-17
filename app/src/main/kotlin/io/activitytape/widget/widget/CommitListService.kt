package io.activitytape.widget.widget

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.widget.RemoteViews
import android.widget.RemoteViewsService
import io.activitytape.widget.app
import io.activitytape.widget.domain.Activity
import io.activitytape.widget.domain.Commit
import io.activitytape.widget.domain.Ist

/** Collection adapter for Android 8–11. Android 12+ pushes the rows directly and never binds this service. */
class CommitListService : RemoteViewsService() {
    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory {
        val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 0)
        return object : RemoteViewsFactory {
            private var rows: List<Commit> = emptyList()
            override fun onCreate() {}
            override fun onDataSetChanged() {
                val snap = applicationContext.app().repository.current()
                val today = Ist.today()
                rows = snap?.let { Activity(it.without(applicationContext.app().settings.hiddenRepos), today).day(PunctumWidget.selectedDay(applicationContext, id, today)).commits }.orEmpty()
            }
            override fun onDestroy() { rows = emptyList() }
            override fun getCount() = rows.size
            override fun getViewAt(position: Int): RemoteViews? = rows.getOrNull(position)?.let { CommitRows.row(applicationContext, it) }
            override fun getLoadingView(): RemoteViews? = null
            override fun getViewTypeCount() = 1
            override fun getItemId(position: Int) = rows.getOrNull(position)?.let { it.epochMs xor it.key.hashCode().toLong() } ?: position.toLong()
            override fun hasStableIds() = true
        }
    }
}
