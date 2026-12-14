package com.example.tutoringtracker.notif

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.tutoringtracker.data.AutoBackup
import com.example.tutoringtracker.data.Repository

/** Keeps the calendar filled 12 weeks ahead and the lesson-end alarms armed without the app being opened. */
class DailyWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = try {
        Repository(applicationContext).generateLessons()
        AutoBackup.run(applicationContext)
        MorningSummary.schedule(applicationContext)
        Result.success()
    } catch (_: Exception) {
        Result.retry()
    }
}
