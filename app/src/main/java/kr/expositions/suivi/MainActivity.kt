package kr.expositions.suivi

import android.Manifest
import android.app.NotificationManager
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.MutableStateFlow
import kr.expositions.suivi.data.EventRepository
import kr.expositions.suivi.data.NotificationSchedule
import kr.expositions.suivi.ui.SuiviApp
import kr.expositions.suivi.ui.SuiviTheme
import kr.expositions.suivi.ui.prefersDark

class MainActivity : ComponentActivity() {
    private val repository by lazy { EventRepository(applicationContext) }
    private val notificationsAllowed = MutableStateFlow(false)
    private val exactAlarmAllowed = MutableStateFlow(true)
    private val notificationEvent = MutableStateFlow<String?>(null)
    private val notificationPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { updateNotificationPermission() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) receiveEvent(intent)
        updateNotificationPermission()
        setContent {
            val events by repository.state.collectAsStateWithLifecycle()
            val allowed by notificationsAllowed.collectAsStateWithLifecycle()
            val exactAllowed by exactAlarmAllowed.collectAsStateWithLifecycle()
            val requestedEvent by notificationEvent.collectAsStateWithLifecycle()
            val dark = prefersDark(events.theme)
            SideEffect {
                val insets = WindowCompat.getInsetsController(window, window.decorView)
                insets.isAppearanceLightStatusBars = !dark
                insets.isAppearanceLightNavigationBars = !dark
            }
            LaunchedEffect(repository) {
                repository.load()
                repository.refreshIfStale()
            }
            LaunchedEffect(events.loaded, exactAllowed) {
                if (events.loaded) NotificationSchedule.ensureScheduled(applicationContext)
            }
            SuiviTheme(dark) {
                SuiviApp(
                    repository = repository,
                    state = events,
                    notificationsAllowed = allowed,
                    exactAlarmAllowed = exactAllowed,
                    onRequestNotifications = ::requestNotifications,
                    onRequestExactAlarm = ::requestExactAlarm,
                    notificationEvent = requestedEvent,
                    onEventRequestHandled = { notificationEvent.value = null },
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        updateNotificationPermission()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        receiveEvent(intent)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString(PENDING_EVENT, notificationEvent.value)
        super.onSaveInstanceState(outState)
    }

    override fun onRestoreInstanceState(savedInstanceState: Bundle) {
        super.onRestoreInstanceState(savedInstanceState)
        notificationEvent.value = savedInstanceState.getString(PENDING_EVENT)
    }

    private fun receiveEvent(intent: Intent) {
        if (intent.hasExtra("event_id")) {
            notificationEvent.value = intent.getStringExtra("event_id").orEmpty()
        }
    }

    private fun updateNotificationPermission() {
        val manager = getSystemService(NotificationManager::class.java)
        notificationsAllowed.value = manager?.areNotificationsEnabled() == true
        exactAlarmAllowed.value = NotificationSchedule.hasExactAlarmAccess(this)
    }

    private fun requestNotifications() {
        val permission = Manifest.permission.POST_NOTIFICATIONS
        val preferences = getSharedPreferences("notification_permission", MODE_PRIVATE)
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(permission) != PackageManager.PERMISSION_GRANTED &&
            (!preferences.getBoolean("requested", false) || shouldShowRequestPermissionRationale(permission))
        ) {
            preferences.edit().putBoolean("requested", true).apply()
            notificationPermission.launch(permission)
            return
        }
        val settingsIntent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
        try {
            startActivity(settingsIntent)
        } catch (_: ActivityNotFoundException) {
            startActivity(Intent(Settings.ACTION_SETTINGS))
        }
    }

    private fun requestExactAlarm() {
        val intent = NotificationSchedule.exactAlarmSettingsIntent(this) ?: return
        try {
            startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            startActivity(Intent(Settings.ACTION_SETTINGS))
        }
    }

    private companion object {
        const val PENDING_EVENT = "pending_event_id"
    }
}
