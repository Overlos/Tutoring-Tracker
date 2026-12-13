package com.example.tutoringtracker

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import com.example.tutoringtracker.notif.NotificationHelper
import com.example.tutoringtracker.ui.AppRoot
import com.example.tutoringtracker.ui.MainViewModel
import com.example.tutoringtracker.ui.theme.TutoringTrackerTheme

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (Build.VERSION.SDK_INT >= 33 &&
            ((ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED))
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        // Only on a fresh start: after a rotation the same intent would reopen an already closed dialog.
        if (savedInstanceState == null) handleIntent(intent)
        viewModel.refresh()

        setContent {
            TutoringTrackerTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    AppRoot(viewModel = viewModel)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    /** Tapping the "lesson ended" notification opens that lesson's dialog. */
    private fun handleIntent(intent: Intent?) {
        val lessonId = intent?.getLongExtra(NotificationHelper.EXTRA_LESSON, -1L) ?: -1L
        if (lessonId > 0) {
            viewModel.openLessonId.value = lessonId
            intent?.removeExtra(NotificationHelper.EXTRA_LESSON)
        }
    }
}
