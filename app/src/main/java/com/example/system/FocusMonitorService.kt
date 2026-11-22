package com.example.system

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.local.BlockEventEntity
import com.example.data.local.BlockingEngineCache
import com.example.data.local.FosteraDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class FocusMonitorService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var monitorJob: Job? = null
    private var lastAlertPkg: String? = null
    private var lastAlertAtMs: Long = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }

        ensureChannels(this)
        val title = intent?.getStringExtra(EXTRA_SESSION_TITLE) ?: "Focus Mode Active"
        val durationMin = intent?.getIntExtra(EXTRA_DURATION_MIN, 25) ?: 25

        startForeground(
            NOTIFICATION_ID_FOCUS,
            buildFocusNotification(title, "$durationMin min deep focus active")
        )

        monitorJob?.cancel()
        monitorJob = scope.launch {
            while (isActive) {
                val activeFocus = BlockingEngineCache.getActiveFocusSnapshot(applicationContext)
                if (activeFocus == null) {
                    stopSelf()
                    break
                }
                val endMs = activeFocus.startedAtMs + activeFocus.durationMinutes * 60_000L
                val remainingMs = endMs - System.currentTimeMillis()
                if (remainingMs <= 0L) {
                    BlockingEngineCache.saveActiveFocus(applicationContext, null)
                    stopSelf()
                    break
                }

                val minsLeft = (remainingMs / 60_000L).toInt()
                val secsLeft = ((remainingMs % 60_000L) / 1000L).toInt()
                val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                nm.notify(
                    NOTIFICATION_ID_FOCUS,
                    buildFocusNotification(
                        activeFocus.title,
                        "%02d:%02d remaining • %d apps shielded".format(
                            minsLeft,
                            secsLeft,
                            activeFocus.blockedPackages.size
                        )
                    )
                )

                // Backup foreground check via UsageStatsManager if AccessibilityService is off
                if (!UsageStatsCollector.isAccessibilityServiceEnabled(applicationContext)) {
                    val fgPkg = UsageStatsCollector.getCurrentForegroundPackage(applicationContext)
                    if (fgPkg != null && fgPkg != packageName) {
                        val decision = BlockingEngineCache.evaluateForegroundPackage(applicationContext, fgPkg)
                        val now = System.currentTimeMillis()
                        if (decision.shouldBlock && (fgPkg != lastAlertPkg || now - lastAlertAtMs > 8_000L)) {
                            lastAlertPkg = fgPkg
                            lastAlertAtMs = now
                            BlockingEngineCache.incrementInterceptedCount(applicationContext)
                            FosteraDatabase.getInstance(applicationContext)
                                .fosteraDao()
                                .insertBlockEvent(
                                    BlockEventEntity(
                                        packageName = fgPkg,
                                        appName = fgPkg,
                                        ruleType = decision.ruleType,
                                        reasonDetail = decision.reasonDetail,
                                        timestampMs = now
                                    )
                                )
                            if (UsageStatsCollector.canDrawOverlays(applicationContext)) {
                                val blockIntent = Intent(applicationContext, BlockedInterventionActivity::class.java).apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                                    putExtra(BlockedInterventionActivity.EXTRA_APP_NAME, fgPkg)
                                    putExtra(BlockedInterventionActivity.EXTRA_PACKAGE_NAME, fgPkg)
                                    putExtra(BlockedInterventionActivity.EXTRA_REASON_TITLE, decision.reasonTitle)
                                    putExtra(BlockedInterventionActivity.EXTRA_REASON_DETAIL, decision.reasonDetail)
                                    putExtra(BlockedInterventionActivity.EXTRA_RULE_TYPE, decision.ruleType)
                                }
                                startActivity(blockIntent)
                            } else {
                                postNudgeNotification(
                                    applicationContext,
                                    "Stay in ${activeFocus.title}",
                                    "Distracting app detected. Return to Fostera to keep your streak."
                                )
                            }
                        }
                    }
                }
                delay(2_000L)
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        monitorJob?.cancel()
        scope.cancel()
        super.onDestroy()
    }

    private fun buildFocusNotification(title: String, body: String) =
        NotificationCompat.Builder(this, CHANNEL_FOCUS)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(
                PendingIntent.getActivity(
                    this,
                    0,
                    Intent(this, MainActivity::class.java),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
            )
            .build()

    companion object {
        const val ACTION_START = "com.example.action.START_FOCUS"
        const val ACTION_STOP = "com.example.action.STOP_FOCUS"
        const val EXTRA_SESSION_TITLE = "extra_session_title"
        const val EXTRA_DURATION_MIN = "extra_duration_min"

        private const val CHANNEL_FOCUS = "fostera_focus_channel"
        private const val CHANNEL_NUDGE = "fostera_nudge_channel"
        private const val NOTIFICATION_ID_FOCUS = 4001
        private const val NOTIFICATION_ID_NUDGE = 4002

        fun start(context: Context, title: String, durationMinutes: Int) {
            val intent = Intent(context, FocusMonitorService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_SESSION_TITLE, title)
                putExtra(EXTRA_DURATION_MIN, durationMinutes)
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, FocusMonitorService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }

        fun ensureChannels(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                val focusChannel = NotificationChannel(
                    CHANNEL_FOCUS,
                    context.getString(R.string.focus_notification_channel_name),
                    NotificationManager.IMPORTANCE_LOW
                )
                val nudgeChannel = NotificationChannel(
                    CHANNEL_NUDGE,
                    context.getString(R.string.nudge_notification_channel_name),
                    NotificationManager.IMPORTANCE_DEFAULT
                )
                nm.createNotificationChannel(focusChannel)
                nm.createNotificationChannel(nudgeChannel)
            }
        }

        fun postNudgeNotification(context: Context, title: String, message: String) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) {
                return
            }
            ensureChannels(context)
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val notification = NotificationCompat.Builder(context, CHANNEL_NUDGE)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle(title)
                .setContentText(message)
                .setStyle(NotificationCompat.BigTextStyle().bigText(message))
                .setAutoCancel(true)
                .setContentIntent(
                    PendingIntent.getActivity(
                        context,
                        1,
                        Intent(context, MainActivity::class.java),
                        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                    )
                )
                .build()
            nm.notify(NOTIFICATION_ID_NUDGE, notification)
        }
    }
}
