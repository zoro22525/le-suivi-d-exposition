package kr.expositions.suivi.data

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.util.Log
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.Operation
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.await
import androidx.work.workDataOf
import kr.expositions.suivi.MainActivity
import kr.expositions.suivi.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeParseException
import java.util.concurrent.TimeUnit

object NotificationSchedule {
    fun ensureScheduled(context: Context) {
        val work = WorkManager.getInstance(context)
        val now = Instant.now()
        val today = now.atZone(koreaZone).toLocalDate()
        scheduleExact(context, now)
        enqueueDailyWork(work, today, now)
        val request = PeriodicWorkRequestBuilder<FeedRefreshWorker>(12, TimeUnit.HOURS)
            .setConstraints(networkAvailable)
            .build()
        work.enqueueUniquePeriodicWork("event-feed-refresh", ExistingPeriodicWorkPolicy.KEEP, request)
    }

    fun hasExactAlarmAccess(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        return context.getSystemService(AlarmManager::class.java)?.canScheduleExactAlarms() == true
    }

    fun exactAlarmSettingsIntent(context: Context): Intent? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null
        return Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.fromParts("package", context.packageName, null))
    }

    internal fun scheduleExact(context: Context, now: Instant) {
        if (!hasExactAlarmAccess(context)) return
        val alarms = context.getSystemService(AlarmManager::class.java) ?: return
        val day = nextExactDigest(now)
        val intent = Intent(context, DigestAlarmReceiver::class.java)
            .setAction(ACTION_DIGEST)
            .putExtra(DIGEST_DATE, day.toString())
        val pending = PendingIntent.getBroadcast(
            context,
            day.toEpochDay().toInt(),
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        try {
            alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, digestAt(day).toEpochMilli(), pending)
        } catch (error: SecurityException) {
            Log.w("EventNotifications", "Exact alarm access changed", error)
        }
    }

    internal fun enqueueDailyWork(work: WorkManager, first: LocalDate, now: Instant): List<Operation> =
        buildList {
            repeat(2) { offset ->
                val day = first.plusDays(offset.toLong())
                if (now < digestAt(day)) {
                    val refresh = OneTimeWorkRequestBuilder<PreDigestRefreshWorker>()
                        .setConstraints(networkAvailable)
                        .setInitialDelay(delayUntil(now, refreshAt(day)), TimeUnit.MILLISECONDS)
                        .setInputData(workDataOf(DIGEST_DATE to day.toString()))
                        .build()
                    add(work.enqueueUniqueWork("event-prefetch-$day", ExistingWorkPolicy.KEEP, refresh))
                }
                val digest = OneTimeWorkRequestBuilder<DigestWorker>()
                    .setInitialDelay(delayUntil(now, digestAt(day)), TimeUnit.MILLISECONDS)
                    .setInputData(workDataOf(DIGEST_DATE to day.toString()))
                    .build()
                add(work.enqueueUniqueWork("event-digest-$day", ExistingWorkPolicy.KEEP, digest))
            }
        }
}

private val networkAvailable = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
private fun delayUntil(now: Instant, target: Instant): Long = Duration.between(now, target).toMillis().coerceAtLeast(0)

class FeedRefreshWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val now = Instant.now()
        val today = now.atZone(koreaZone).toLocalDate()
        val work = WorkManager.getInstance(applicationContext)
        NotificationSchedule.enqueueDailyWork(work, today, now).forEach { it.await() }
        val repository = EventRepository(applicationContext)
        repository.refreshIfStale()
        return if (repository.state.value.syncStatus == SyncStatus.ERROR && runAttemptCount < 2) {
            Result.retry()
        } else {
            Result.success()
        }
    }
}

class PreDigestRefreshWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val day = parseDigestDate(inputData.getString(DIGEST_DATE)) ?: return Result.failure()
        val now = Instant.now()
        if (now < refreshAt(day)) return Result.retry()
        if (day != now.atZone(koreaZone).toLocalDate()) return Result.success()

        val repository = EventRepository(applicationContext)
        val prefetchAge = Duration.between(refreshAt(day), now)
        repository.refreshIfOlderThan(prefetchAge)
        return if (repository.state.value.syncStatus == SyncStatus.ERROR &&
            runAttemptCount < 2 && Instant.now() < digestAt(day)
        ) {
            Result.retry()
        } else {
            Result.success()
        }
    }
}

class DigestWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val day = parseDigestDate(inputData.getString(DIGEST_DATE)) ?: return Result.failure()
        val now = Instant.now()
        if (now < digestAt(day)) return Result.retry()

        val tomorrow = now.atZone(koreaZone).toLocalDate().plusDays(1)
        val work = WorkManager.getInstance(applicationContext)
        NotificationSchedule.enqueueDailyWork(work, tomorrow, now).forEach { it.await() }
        if (isDigestWindow(day, now)) {
            val repository = EventRepository(applicationContext)
            repository.refreshIfOlderThan(Duration.ofMinutes(50))
            if (isDigestWindow(day, Instant.now())) showDigests(applicationContext, repository.state.value, day)
        }
        return Result.success()
    }
}

class DigestAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED,
            AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED -> {
                NotificationSchedule.ensureScheduled(context)
            }
            ACTION_DIGEST -> {
                val now = Instant.now()
                NotificationSchedule.scheduleExact(context, now)
                val day = parseDigestDate(intent.getStringExtra(DIGEST_DATE)) ?: return
                if (!isDigestWindow(day, now)) return

                val pendingResult = goAsync()
                val app = context.applicationContext
                CoroutineScope(Dispatchers.IO).launch {
                    try {
                        val repository = EventRepository(app)
                        repository.load()
                        showDigests(app, repository.state.value, day)
                    } finally {
                        pendingResult.finish()
                    }
                }
            }
        }
    }
}

private const val ACTION_DIGEST = "kr.expositions.suivi.DIGEST_ALARM"
private const val DIGEST_DATE = "digest_date"
private const val DAILY_CHANNEL = "daily-events"
private const val WEEKLY_CHANNEL = "weekly-events"
private const val DAILY_NOTIFICATION = 17
private const val WEEKLY_NOTIFICATION = 18
private val deliveryLock = Any()

private fun parseDigestDate(value: String?): LocalDate? = try {
    value?.let(LocalDate::parse)
} catch (_: DateTimeParseException) {
    null
}

private fun showDigests(context: Context, state: EventState, day: LocalDate) = synchronized(deliveryLock) {
    val notifications = context.getSystemService(NotificationManager::class.java) ?: return@synchronized
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
        context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
    ) {
        return@synchronized
    }
    if (!notifications.areNotificationsEnabled()) return@synchronized

    notifications.createNotificationChannels(
        listOf(
            NotificationChannel(DAILY_CHANNEL, "매일 오후 5시 행사 알림", NotificationManager.IMPORTANCE_DEFAULT),
            NotificationChannel(WEEKLY_CHANNEL, "토요일 주간 행사 요약", NotificationManager.IMPORTANCE_DEFAULT),
        ),
    )
    val synced = state.lastSyncedAt
    val cached = synced == null || synced < refreshAt(day)
    if (state.dailyNotifications) {
        notifications.postDigest(context, day, DAILY_CHANNEL, DAILY_NOTIFICATION, dailyDigest(state.events, day, cached))
    }
    if (state.weeklyNotifications) {
        weeklyDigest(state.events, day, cached)?.let {
            notifications.postDigest(context, day, WEEKLY_CHANNEL, WEEKLY_NOTIFICATION, it)
        }
    }
}

private fun NotificationManager.postDigest(context: Context, day: LocalDate, channel: String, id: Int, digest: Digest) {
    val preferences = context.getSharedPreferences("notification-deliveries", Context.MODE_PRIVATE)
    val date = day.toString()
    if (preferences.getString(channel, null) == date) return
    if (getNotificationChannel(channel)?.importance == NotificationManager.IMPORTANCE_NONE) return
    if (activeNotifications.any { it.id == id && it.notification.extras.getString(DIGEST_DATE) == date }) return

    val openApp = Intent(context, MainActivity::class.java)
        .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        .putExtra("event_id", digest.eventId)
    val pending = PendingIntent.getActivity(context, id, openApp, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    val notification = Notification.Builder(context, channel)
        .setSmallIcon(R.drawable.ic_notification)
        .setContentTitle(digest.title)
        .setContentText(digest.summary)
        .setStyle(Notification.BigTextStyle().bigText(digest.body))
        .setContentIntent(pending)
        .setAutoCancel(true)
        .setCategory(Notification.CATEGORY_REMINDER)
        .addExtras(Bundle().apply { putString(DIGEST_DATE, date) })
        .build()
    try {
        notify(id, notification)
        preferences.edit().putString(channel, date).commit()
    } catch (error: SecurityException) {
        Log.w("EventNotifications", "Notification permission changed", error)
    }
}
