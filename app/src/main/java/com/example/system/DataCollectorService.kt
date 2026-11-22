package com.example.system

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.local.BlockingEngineCache
import com.example.data.local.CachedUsageEntity
import com.example.data.local.FosteraDatabase
import com.example.data.remote.FosteraFirestoreRepository
import com.example.domain.ZoneAndDetoxEngine
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class DataCollectorStatus(
    val isRunning: Boolean = false,
    val hasUsagePermission: Boolean = false,
    val lastCollectedAtMs: Long = 0L,
    val lastSyncedAtMs: Long = 0L,
    val trackedPackageCount: Int = 0,
    val todayTotalMinutes: Int = 0,
    val activeForegroundPackage: String? = null,
    val lastError: String? = null
)

/**
 * Foreground dataSync service that periodically collects real-time per-package usage
 * from Android UsageStatsManager, caches it locally in Room/SharedPreferences, and persists
 * daily AppUsageMetric documents to Firestore to power Fostera's dashboard insights.
 */
class DataCollectorService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var collectorJob: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopCollectorCleanly()
            return START_NOT_STICKY
        }

        ensureChannel(this)
        val initialNotification = buildNotification(
            "Real-Time Usage Collector Active",
            "Tracking per-package app time & syncing to Firestore"
        )
        val serviceType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        } else {
            0
        }
        ServiceCompat.startForeground(this, NOTIFICATION_ID_COLLECTOR, initialNotification, serviceType)

        _status.value = _status.value.copy(
            isRunning = true,
            hasUsagePermission = UsageStatsCollector.hasUsageStatsPermission(applicationContext),
            lastError = null
        )

        if (collectorJob?.isActive != true) {
            collectorJob = scope.launch {
                val repo = FosteraFirestoreRepository(applicationContext)
                val dao = FosteraDatabase.getInstance(applicationContext).fosteraDao()

                while (isActive) {
                    collectAndSyncOnce(repo, dao)
                    delay(POLL_INTERVAL_MS)
                }
            }
        }

        return START_STICKY
    }

    private suspend fun collectAndSyncOnce(
        repo: FosteraFirestoreRepository,
        dao: com.example.data.local.FosteraDao
    ) {
        try {
            val hasPerm = UsageStatsCollector.hasUsageStatsPermission(applicationContext)
            if (!hasPerm) {
                _status.value = _status.value.copy(
                    isRunning = true,
                    hasUsagePermission = false,
                    lastError = null
                )
                updateNotification(
                    "Waiting for Usage Access",
                    "Grant Usage Access in Fostera to begin live tracking"
                )
                return
            }

            val snapshot = UsageStatsCollector.collectSnapshot(applicationContext)
            val activeFg = UsageStatsCollector.getCurrentForegroundPackage(applicationContext)
            val dateKey = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

            BlockingEngineCache.saveTodayUsage(applicationContext, snapshot.todayAppBreakdown)
            val entities = snapshot.todayAppBreakdown.map { app ->
                CachedUsageEntity(
                    packageName = app.packageName,
                    appName = app.appName,
                    foregroundMinutes = app.foregroundMinutes,
                    dateKey = dateKey,
                    updatedAtMs = snapshot.collectedAtMs
                )
            }
            dao.upsertUsage(entities)
            dao.purgeOldUsage(dateKey)

            var syncedAtMs = _status.value.lastSyncedAtMs
            var syncError: String? = null
            val uid = Firebase.auth.currentUser?.uid
            if (uid != null && snapshot.todayAppBreakdown.isNotEmpty()) {
                val res = repo.upsertDailyAppUsageMetrics(
                    uid = uid,
                    dateKey = dateKey,
                    items = snapshot.todayAppBreakdown
                )
                res.onSuccess {
                    syncedAtMs = System.currentTimeMillis()
                }.onFailure { err ->
                    syncError = err.localizedMessage ?: "Firestore sync deferred"
                    Log.w(TAG, "Collector Firestore sync error: ${err.message}")
                }
            }

            _status.value = DataCollectorStatus(
                isRunning = true,
                hasUsagePermission = true,
                lastCollectedAtMs = snapshot.collectedAtMs,
                lastSyncedAtMs = syncedAtMs,
                trackedPackageCount = snapshot.todayAppBreakdown.size,
                todayTotalMinutes = snapshot.todayTotalMinutes,
                activeForegroundPackage = activeFg,
                lastError = syncError
            )

            updateNotification(
                "Today: ${ZoneAndDetoxEngine.formatMinutes(snapshot.todayTotalMinutes)} (${snapshot.todayZone.label})",
                "${snapshot.todayAppBreakdown.size} apps tracked • Cloud synced"
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Collector cycle failed", e)
            _status.value = _status.value.copy(
                isRunning = true,
                lastError = e.localizedMessage ?: "Collection error"
            )
        }
    }

    private fun stopCollectorCleanly() {
        collectorJob?.cancel()
        collectorJob = null
        _status.value = _status.value.copy(isRunning = false)
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        collectorJob?.cancel()
        collectorJob = null
        _status.value = _status.value.copy(isRunning = false)
        scope.cancel()
        super.onDestroy()
    }

    private fun updateNotification(title: String, body: String) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(NOTIFICATION_ID_COLLECTOR, buildNotification(title, body))
    }

    private fun buildNotification(title: String, body: String) =
        NotificationCompat.Builder(this, CHANNEL_COLLECTOR)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(
                PendingIntent.getActivity(
                    this,
                    2,
                    Intent(this, MainActivity::class.java),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
            )
            .build()

    companion object {
        private const val TAG = "FosteraDataCollector"
        const val ACTION_START = "com.example.action.START_DATA_COLLECTOR"
        const val ACTION_STOP = "com.example.action.STOP_DATA_COLLECTOR"

        private const val CHANNEL_COLLECTOR = "fostera_collector_channel"
        private const val NOTIFICATION_ID_COLLECTOR = 4003
        private const val POLL_INTERVAL_MS = 15_000L

        private val _status = MutableStateFlow(DataCollectorStatus())
        val status: StateFlow<DataCollectorStatus> = _status.asStateFlow()

        fun start(context: Context) {
            val intent = Intent(context, DataCollectorService::class.java).apply {
                action = ACTION_START
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, DataCollectorService::class.java))
        }

        fun ensureChannel(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                val channel = NotificationChannel(
                    CHANNEL_COLLECTOR,
                    context.getString(R.string.collector_notification_channel_name),
                    NotificationManager.IMPORTANCE_LOW
                )
                nm.createNotificationChannel(channel)
            }
        }
    }
}
