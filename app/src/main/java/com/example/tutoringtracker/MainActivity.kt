package com.example.tutoringtracker

import android.Manifest
import android.app.KeyguardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import com.example.tutoringtracker.notif.NotificationHelper
import com.example.tutoringtracker.ui.AppLock
import com.example.tutoringtracker.ui.AppRoot
import com.example.tutoringtracker.ui.MainViewModel
import com.example.tutoringtracker.ui.theme.TutoringTrackerTheme

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    // ---- App lock ----
    private var locked by mutableStateOf(false)
    // The screens are only built after the first unlock: nothing can then appear over the lock screen.
    private var opened by mutableStateOf(false)
    private var prompting = false
    private var promptWanted = false
    private var stoppedAt = 0L
    private var pendingLessonId = -1L

    /** The system PIN screen used before Android 11. */
    private val credentialLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        prompting = false
        if (it.resultCode == RESULT_OK) unlock()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (Build.VERSION.SDK_INT >= 33 &&
            ((ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED))
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        locked = AppLock.isEnabled(this) && AppLock.isAvailable(this)
        opened = !locked
        promptWanted = locked

        // Only on a fresh start: after a rotation the same intent would reopen an already closed dialog.
        if (savedInstanceState == null) handleIntent(intent)
        viewModel.refresh()

        setContent {
            TutoringTrackerTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    if (opened) AppRoot(viewModel = viewModel)
                }
                // A window of its own, so it also covers dialogs that were already open.
                if (locked) {
                    Dialog(
                        onDismissRequest = { moveTaskToBack(true) },
                        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false)
                    ) {
                        LockScreen(onUnlock = { askToUnlock() })
                    }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        if (lockDue()) {
            locked = true
            promptWanted = true
        }
        stoppedAt = 0L
    }

    /** True when the app was away long enough to ask again: a short trip to another app does not. */
    private fun lockDue(): Boolean =
        stoppedAt > 0L && SystemClock.elapsedRealtime() - stoppedAt > RELOCK_AFTER_MS &&
            AppLock.isEnabled(this) && AppLock.isAvailable(this)

    override fun onResume() {
        super.onResume()
        if (locked && promptWanted) askToUnlock()
    }

    override fun onStop() {
        super.onStop()
        if (!locked && !isChangingConfigurations) stoppedAt = SystemClock.elapsedRealtime()
    }

    private fun askToUnlock() {
        promptWanted = false
        if (prompting) return
        prompting = true
        val title = getString(R.string.app_lock_title)
        if (Build.VERSION.SDK_INT >= 30) {
            BiometricPrompt.Builder(this)
                .setTitle(title)
                .setAllowedAuthenticators(
                    BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL
                )
                .build()
                .authenticate(CancellationSignal(), mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                        prompting = false
                        unlock()
                    }

                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                        // Cancelled or too many attempts: the button on the lock screen tries again.
                        prompting = false
                    }
                })
        } else {
            @Suppress("DEPRECATION")
            val intent = getSystemService(KeyguardManager::class.java).createConfirmDeviceCredentialIntent(title, null)
            if (intent == null) {
                prompting = false
                unlock()
            } else {
                credentialLauncher.launch(intent)
            }
        }
    }

    private fun unlock() {
        locked = false
        opened = true
        if (pendingLessonId > 0) viewModel.openLessonId.value = pendingLessonId
        pendingLessonId = -1L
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
            // While locked, the lesson waits for the unlock.
            val mustWait = locked || lockDue()
            if (mustWait) pendingLessonId = lessonId else viewModel.openLessonId.value = lessonId
            intent?.removeExtra(NotificationHelper.EXTRA_LESSON)
        }
    }

    private companion object {
        const val RELOCK_AFTER_MS = 60_000L
    }
}

@Composable
private fun LockScreen(onUnlock: () -> Unit) {
    Surface(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(text = stringResource(R.string.app_name), style = MaterialTheme.typography.headlineMedium)
            Button(onClick = onUnlock) { Text(stringResource(R.string.unlock)) }
        }
    }
}
