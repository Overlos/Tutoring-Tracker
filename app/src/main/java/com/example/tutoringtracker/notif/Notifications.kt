package com.example.tutoringtracker.notif

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.example.tutoringtracker.MainActivity
import com.example.tutoringtracker.R
import com.example.tutoringtracker.data.Lesson
import com.example.tutoringtracker.data.LessonStatus
import com.example.tutoringtracker.data.Repository
import com.example.tutoringtracker.data.endDateTime
import com.example.tutoringtracker.data.formatCurrency
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId

object NotificationHelper {
    const val CHANNEL_ID = "lesson_end"
    const val EXTRA_LESSON = "lessonId"
    const val ACTION_PAID = "com.example.tutoringtracker.PAID"
    const val ACTION_UNPAID = "com.example.tutoringtracker.UNPAID"
    const val ACTION_SKIPPED = "com.example.tutoringtracker.SKIPPED"

    private const val IMMUTABLE_UPDATE = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT

    fun createChannel(context: Context) {
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.notif_channel),
            NotificationManager.IMPORTANCE_HIGH,
        )
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    private fun alarmIntent(context: Context, lessonId: Long): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            (lessonId * 10).toInt(),
            Intent(context, LessonEndReceiver::class.java).putExtra(EXTRA_LESSON, lessonId),
            IMMUTABLE_UPDATE
        )

    /** Alarms are only set for the next 3 weeks (Android limits alarms per app); the window rolls forward automatically. */
    fun scheduleAll(context: Context, lessons: List<Lesson>) {
        val limit = LocalDate.now().toEpochDay() + 21
        lessons.filter { it.status == LessonStatus.SCHEDULED && it.epochDay <= limit }
            .forEach { schedule(context, it) }
    }

    fun schedule(context: Context, lesson: Lesson) {
        val trigger = lesson.endDateTime().atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        if (trigger <= System.currentTimeMillis()) return
        val alarmManager = context.getSystemService(AlarmManager::class.java)
        val pendingIntent = alarmIntent(context, lesson.id)
        if (Build.VERSION.SDK_INT >= 31 && !alarmManager.canScheduleExactAlarms()) {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pendingIntent)
        } else {
            alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pendingIntent)
        }
    }

    fun cancel(context: Context, lessonId: Long) {
        context.getSystemService(AlarmManager::class.java).cancel(alarmIntent(context, lessonId))
        NotificationManagerCompat.from(context).cancel(lessonId.toInt())
    }

    @SuppressLint("MissingPermission")
    fun show(context: Context, lesson: Lesson, studentName: String) {
        val openIntent = PendingIntent.getActivity(
            context,
            (lesson.id * 10 + 1).toInt(),
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(EXTRA_LESSON, lesson.id)
            },
            IMMUTABLE_UPDATE
        )

        fun actionIntent(code: Int, action: String) = PendingIntent.getBroadcast(
            context,
            (lesson.id * 10 + code).toInt(),
            Intent(context, LessonActionReceiver::class.java).setAction(action).putExtra(EXTRA_LESSON, lesson.id),
            IMMUTABLE_UPDATE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(context.getString(R.string.notif_title, studentName))
            .setContentText(context.getString(R.string.notif_text, studentName, formatCurrency(lesson.amountDue)))
            .setStyle(
                NotificationCompat.BigTextStyle()
                    .bigText(context.getString(R.string.notif_big, studentName, formatCurrency(lesson.amountDue)))
            )
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(openIntent)
            .addAction(0, context.getString(R.string.paid), actionIntent(2, ACTION_PAID))
            .addAction(0, context.getString(R.string.not_paid), actionIntent(3, ACTION_UNPAID))
            .addAction(0, context.getString(R.string.skipped), actionIntent(4, ACTION_SKIPPED))
            .build()

        NotificationManagerCompat.from(context).notify(lesson.id.toInt(), notification)
    }
}

/** Alarm fires at the end of a lesson. */
class LessonEndReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getLongExtra(NotificationHelper.EXTRA_LESSON, -1L)
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val repo = Repository(context.applicationContext)
                val pair = repo.lessonWithName(id)
                if (pair != null && pair.first.status == LessonStatus.SCHEDULED) {
                    NotificationHelper.show(context.applicationContext, pair.first, pair.second)
                }
                repo.generateLessons()
            } finally {
                pending.finish()
            }
        }
    }
}

/** Paid / Not paid / Skipped buttons on the notification. */
class LessonActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getLongExtra(NotificationHelper.EXTRA_LESSON, -1L)
        val action = intent.action
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                Repository(context.applicationContext).quickClose(id, action)
                NotificationManagerCompat.from(context).cancel(id.toInt())
            } finally {
                pending.finish()
            }
        }
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                Repository(context.applicationContext).generateLessons()
                MorningSummary.schedule(context.applicationContext)
            } finally {
                pending.finish()
            }
        }
    }
}
