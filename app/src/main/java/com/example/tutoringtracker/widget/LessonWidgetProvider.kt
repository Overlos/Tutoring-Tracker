package com.example.tutoringtracker.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.example.tutoringtracker.MainActivity
import com.example.tutoringtracker.R
import com.example.tutoringtracker.data.Repository
import com.example.tutoringtracker.data.formatTime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.LocalDate

/** Home-screen widget: today's and tomorrow's lessons. Tapping it opens the app. */
class LessonWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, appWidgetIds: IntArray) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val body = buildBody(context)
                val open = PendingIntent.getActivity(
                    context, 0, Intent(context, MainActivity::class.java),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                )
                appWidgetIds.forEach { id ->
                    val views = RemoteViews(context.packageName, R.layout.widget_lessons)
                    views.setTextViewText(R.id.widget_title, context.getString(R.string.app_name))
                    views.setTextViewText(R.id.widget_body, body)
                    views.setOnClickPendingIntent(R.id.widget_root, open)
                    manager.updateAppWidget(id, views)
                }
            } finally {
                pending.finish()
            }
        }
    }

    private suspend fun buildBody(context: Context): String {
        val today = LocalDate.now().toEpochDay()
        val lessons = Repository(context).widgetLessons()
        val sb = StringBuilder()
        listOf(today to R.string.widget_today, today + 1 to R.string.widget_tomorrow).forEach { (day, title) ->
            val items = lessons.filter { it.first.epochDay == day }.sortedBy { it.first.startMinutes }
            sb.append("• ").append(context.getString(title)).append(":\n")
            if (items.isEmpty()) {
                sb.append("   ").append(context.getString(R.string.widget_empty)).append("\n")
            } else {
                items.take(5).forEach { (lesson, name) ->
                    sb.append("   • ").append(formatTime(lesson.startMinutes)).append(" — ").append(name).append("\n")
                }
            }
        }
        return sb.toString().trimEnd()
    }

    companion object {
        /** Asks every placed widget to redraw (called after any change to lessons). */
        fun requestUpdate(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, LessonWidgetProvider::class.java))
            if (ids.isEmpty()) return
            context.sendBroadcast(
                Intent(context, LessonWidgetProvider::class.java)
                    .setAction(AppWidgetManager.ACTION_APPWIDGET_UPDATE)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
            )
        }
    }
}
