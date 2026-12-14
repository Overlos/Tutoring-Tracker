package com.example.tutoringtracker

import android.app.Application
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.example.tutoringtracker.notif.DailyWorker
import com.example.tutoringtracker.notif.MorningSummary
import com.example.tutoringtracker.notif.NotificationHelper
import java.util.concurrent.TimeUnit

class TutoringApp : Application() {
    override fun onCreate() {
        super.onCreate()
        NotificationHelper.createChannel(this)
        MorningSummary.schedule(this)

        // Keeps the calendar filled 12 weeks ahead and the alarms armed even if the app is never opened.
        // KEEP: re-enqueueing on every start must not reset the schedule.
        val request = PeriodicWorkRequestBuilder<DailyWorker>(1, TimeUnit.DAYS)
            .setConstraints(Constraints.Builder().setRequiresBatteryNotLow(true).build())
            .build()
        WorkManager.getInstance(this).enqueueUniquePeriodicWork(
            "daily_lesson_refill", ExistingPeriodicWorkPolicy.KEEP, request
        )
    }
}
