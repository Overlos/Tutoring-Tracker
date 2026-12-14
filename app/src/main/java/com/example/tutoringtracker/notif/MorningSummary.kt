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
import com.example.tutoringtracker.data.Repository
import com.example.tutoringtracker.data.formatTime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/** An optional notification each morning listing the lessons of the day. */
object MorningSummary {
    private const val CHANNEL_ID = "morning_summary"
    private const val NOTIFICATION_ID = Int.MAX_VALUE
    private const val DEFAULT_MINUTES = 7 * 60 + 30

    private fun prefs(context: Context) = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    fun isEnabled(context: Context): Boolean = prefs(context).getBoolean("morningEnabled", false)

    fun minutes(context: Context): Int = prefs(context).getLong("morningMinutes", DEFAULT_MINUTES.toLong()).toInt()

    fun set(context: Context, enabled: Boolean, minutes: Int) {
        prefs(context).edit().putBoolean("morningEnabled", enabled).putLong("morningMinutes", minutes.toLong()).apply()
        schedule(context)
    }

    /** Arms (or removes) the next alarm. Safe to call at any time. */
    fun schedule(context: Context) {
        val alarmManager = context.getSystemService(AlarmManager::class.java)
        val pendingIntent = PendingIntent.getBroadcast(
            context, 0, Intent(context, MorningReceiver::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        if (!isEnabled(context)) {
            alarmManager.cancel(pendingIntent)
            return
        }
        val now = LocalDateTime.now()
        val time = LocalTime.of(minutes(context) / 60, minutes(context) % 60)
        var next = LocalDate.now().atTime(time)
        if (!next.isAfter(now)) next = next.plusDays(1)
        val trigger = next.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        if (Build.VERSION.SDK_INT >= 31 && !alarmManager.canScheduleExactAlarms()) {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pendingIntent)
        } else {
            alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pendingIntent)
        }
    }

    @SuppressLint("MissingPermission")
    suspend fun show(context: Context) {
        val lessons = Repository(context).lessonsOfDay(LocalDate.now().toEpochDay())
        if (lessons.isEmpty()) return
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID, context.getString(R.string.morning_channel), NotificationManager.IMPORTANCE_DEFAULT
            )
        )
        val lines = lessons.joinToString("\n") { (lesson, name) -> "${formatTime(lesson.startMinutes)}  $name" }
        val open = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(context.getString(R.string.morning_notif_title, lessons.size.toString()))
            .setContentText(lines.replace("\n", " · "))
            .setStyle(NotificationCompat.BigTextStyle().bigText(lines))
            .setAutoCancel(true)
            .setContentIntent(open)
            .build()
        NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
    }
}

class MorningReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                Repository(app).generateLessons()
                MorningSummary.show(app)
            } finally {
                MorningSummary.schedule(app)
                pending.finish()
            }
        }
    }
}
