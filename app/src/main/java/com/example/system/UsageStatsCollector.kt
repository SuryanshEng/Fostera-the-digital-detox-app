package com.example.system

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Process
import android.provider.Settings
import android.text.TextUtils
import com.example.domain.ZoneAndDetoxEngine
import com.example.domain.model.AppUsageSummary
import com.example.domain.model.DailyUsagePoint
import com.example.domain.model.DeviceUsageSnapshot
import com.example.domain.model.InstalledAppInfo
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

object UsageStatsCollector {

    private val excludedSystemPackages = setOf(
        "com.android.systemui",
        "com.android.settings",
        "com.google.android.packageinstaller",
        "com.android.packageinstaller"
    )

    fun hasUsageStatsPermission(context: Context): Boolean {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager ?: return false
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName
            )
        } else {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName
            )
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }

    fun isAccessibilityServiceEnabled(context: Context): Boolean {
        val expectedComponent = ComponentName(context, FosteraBlockingService::class.java)
        val enabledServices = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false

        val splitter = TextUtils.SimpleStringSplitter(':')
        splitter.setString(enabledServices)
        while (splitter.hasNext()) {
            val componentString = splitter.next()
            val component = ComponentName.unflattenFromString(componentString)
            if (component != null && component == expectedComponent) {
                return true
            }
        }
        return false
    }

    fun canDrawOverlays(context: Context): Boolean = Settings.canDrawOverlays(context)

    fun getLaunchableApps(context: Context): List<InstalledAppInfo> {
        val pm = context.packageManager
        val mainIntent = Intent(Intent.ACTION_MAIN, null).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(mainIntent, PackageManager.ResolveInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(mainIntent, 0)
        }

        val myPkg = context.packageName
        return resolved
            .mapNotNull { info ->
                val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
                if (pkg == myPkg || pkg in excludedSystemPackages) return@mapNotNull null
                val label = info.loadLabel(pm)?.toString()?.takeIf { it.isNotBlank() } ?: pkg
                InstalledAppInfo(packageName = pkg, appName = label)
            }
            .distinctBy { it.packageName }
            .sortedBy { it.appName.lowercase(Locale.getDefault()) }
    }

    fun collectSnapshot(context: Context): DeviceUsageSnapshot {
        val hasUsage = hasUsageStatsPermission(context)
        val hasAccessibility = isAccessibilityServiceEnabled(context)
        val hasOverlay = canDrawOverlays(context)
        val nowMs = System.currentTimeMillis()

        if (!hasUsage) {
            val emptyWeek = buildEmptyWeek(nowMs)
            return DeviceUsageSnapshot(
                hasUsagePermission = false,
                hasAccessibilityPermission = hasAccessibility,
                hasOverlayPermission = hasOverlay,
                todayTotalMinutes = 0,
                todayZone = ZoneAndDetoxEngine.calculateZone(0),
                todayAppBreakdown = emptyList(),
                weeklyTrend = emptyWeek,
                collectedAtMs = nowMs
            )
        }

        val usageStatsManager =
            context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
        if (usageStatsManager == null) {
            val emptyWeek = buildEmptyWeek(nowMs)
            return DeviceUsageSnapshot(
                hasUsagePermission = false,
                hasAccessibilityPermission = hasAccessibility,
                hasOverlayPermission = hasOverlay,
                todayTotalMinutes = 0,
                todayZone = ZoneAndDetoxEngine.calculateZone(0),
                todayAppBreakdown = emptyList(),
                weeklyTrend = emptyWeek,
                collectedAtMs = nowMs
            )
        }

        val pm = context.packageManager
        val launchableMap = getLaunchableApps(context).associateBy { it.packageName }
        val todayStartMs = startOfDayMillis(nowMs, 0)
        val todayAppUsage = computeDayUsageFromEvents(
            usageStatsManager = usageStatsManager,
            pm = pm,
            launchableMap = launchableMap,
            ownPackage = context.packageName,
            startMs = todayStartMs,
            endMs = nowMs
        )
        val todayTotalMins = (todayAppUsage.sumOf { it.foregroundSeconds } / 60).coerceIn(0, 1440)
        val todayZone = ZoneAndDetoxEngine.calculateZone(todayTotalMins)

        val dateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val dayLabelFormat = SimpleDateFormat("EEE", Locale.US)

        val weeklyPoints = (6 downTo 0).map { daysAgo ->
            val dayStart = startOfDayMillis(nowMs, -daysAgo)
            val dayEnd = if (daysAgo == 0) nowMs else startOfDayMillis(nowMs, -daysAgo + 1) - 1L
            val dayTotal = if (daysAgo == 0) {
                todayTotalMins
            } else {
                (computeDayUsageFromEvents(
                    usageStatsManager = usageStatsManager,
                    pm = pm,
                    launchableMap = launchableMap,
                    ownPackage = context.packageName,
                    startMs = dayStart,
                    endMs = dayEnd
                ).sumOf { it.foregroundSeconds } / 60).coerceIn(0, 1440)
            }
            val dateObj = Date(dayStart)
            DailyUsagePoint(
                dateKey = dateFormat.format(dateObj),
                dayLabel = if (daysAgo == 0) "Today" else dayLabelFormat.format(dateObj),
                totalMinutes = dayTotal,
                zone = ZoneAndDetoxEngine.calculateZone(dayTotal)
            )
        }

        return DeviceUsageSnapshot(
            hasUsagePermission = true,
            hasAccessibilityPermission = hasAccessibility,
            hasOverlayPermission = hasOverlay,
            todayTotalMinutes = todayTotalMins,
            todayZone = todayZone,
            todayAppBreakdown = todayAppUsage,
            weeklyTrend = weeklyPoints,
            collectedAtMs = nowMs
        )
    }

    fun getCurrentForegroundPackage(context: Context): String? {
        if (!hasUsageStatsPermission(context)) return null
        val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager ?: return null
        val endMs = System.currentTimeMillis()
        val startMs = endMs - 60_000L
        val events = usm.queryEvents(startMs, endMs) ?: return null
        val event = UsageEvents.Event()
        var lastPkg: String? = null
        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            if (isResumedEvent(event.eventType) && !event.packageName.isNullOrBlank()) {
                lastPkg = event.packageName
            }
        }
        return lastPkg
    }

    private fun computeDayUsageFromEvents(
        usageStatsManager: UsageStatsManager,
        pm: PackageManager,
        launchableMap: Map<String, InstalledAppInfo>,
        ownPackage: String,
        startMs: Long,
        endMs: Long
    ): List<AppUsageSummary> {
        val events = usageStatsManager.queryEvents(startMs, endMs)
        val event = UsageEvents.Event()
        val activeStarts = mutableMapOf<String, Long>()
        val durationsMs = mutableMapOf<String, Long>()
        val lastUsedMs = mutableMapOf<String, Long>()

        while (events != null && events.hasNextEvent()) {
            events.getNextEvent(event)
            val pkg = event.packageName ?: continue
            if (pkg == ownPackage || pkg in excludedSystemPackages) continue
            if (!launchableMap.containsKey(pkg)) continue

            when {
                isResumedEvent(event.eventType) -> {
                    activeStarts[pkg] = event.timeStamp
                    lastUsedMs[pkg] = maxOf(lastUsedMs[pkg] ?: 0L, event.timeStamp)
                }
                isPausedEvent(event.eventType) -> {
                    val start = activeStarts.remove(pkg)
                    if (start != null && event.timeStamp > start) {
                        durationsMs[pkg] = (durationsMs[pkg] ?: 0L) + (event.timeStamp - start)
                    }
                    lastUsedMs[pkg] = maxOf(lastUsedMs[pkg] ?: 0L, event.timeStamp)
                }
            }
        }

        // Close any still-foreground app up to endMs
        activeStarts.forEach { (pkg, start) ->
            if (endMs > start) {
                durationsMs[pkg] = (durationsMs[pkg] ?: 0L) + (endMs - start)
            }
        }

        // Fallback to INTERVAL_DAILY stats if event stream was empty on OEM devices
        if (durationsMs.isEmpty()) {
            val stats = usageStatsManager.queryUsageStats(
                UsageStatsManager.INTERVAL_DAILY,
                startMs,
                endMs
            ).orEmpty()
            stats.forEach { stat ->
                val pkg = stat.packageName ?: return@forEach
                if (pkg == ownPackage || pkg in excludedSystemPackages) return@forEach
                if (!launchableMap.containsKey(pkg)) return@forEach
                if (stat.lastTimeUsed in startMs..endMs && stat.totalTimeInForeground >= 1000L) {
                    durationsMs[pkg] = maxOf(durationsMs[pkg] ?: 0L, stat.totalTimeInForeground)
                    lastUsedMs[pkg] = maxOf(lastUsedMs[pkg] ?: 0L, stat.lastTimeUsed)
                }
            }
        }

        return durationsMs.entries
            .mapNotNull { (pkg, totalMs) ->
                val seconds = (totalMs / 1000L).toInt().coerceIn(0, 86400)
                if (seconds < 1) return@mapNotNull null
                val minutes = (seconds / 60).coerceIn(0, 1440)
                val appName = launchableMap[pkg]?.appName ?: resolveLabel(pm, pkg)
                AppUsageSummary(
                    packageName = pkg,
                    appName = appName,
                    foregroundMinutes = minutes,
                    foregroundSeconds = seconds,
                    lastUsedTimestampMs = lastUsedMs[pkg] ?: endMs
                )
            }
            .sortedByDescending { it.foregroundSeconds }
    }

    private fun isResumedEvent(eventType: Int): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            eventType == UsageEvents.Event.ACTIVITY_RESUMED
        } else {
            @Suppress("DEPRECATION")
            eventType == UsageEvents.Event.MOVE_TO_FOREGROUND
        }
    }

    private fun isPausedEvent(eventType: Int): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            eventType == UsageEvents.Event.ACTIVITY_PAUSED
        } else {
            @Suppress("DEPRECATION")
            eventType == UsageEvents.Event.MOVE_TO_BACKGROUND
        }
    }

    private fun resolveLabel(pm: PackageManager, pkg: String): String {
        return runCatching {
            val appInfo = pm.getApplicationInfo(pkg, 0)
            pm.getApplicationLabel(appInfo).toString()
        }.getOrDefault(pkg)
    }

    private fun startOfDayMillis(referenceMs: Long, dayOffset: Int): Long {
        val cal = Calendar.getInstance().apply {
            timeInMillis = referenceMs
            add(Calendar.DAY_OF_YEAR, dayOffset)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return cal.timeInMillis
    }

    private fun buildEmptyWeek(nowMs: Long): List<DailyUsagePoint> {
        val dateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val dayLabelFormat = SimpleDateFormat("EEE", Locale.US)
        return (6 downTo 0).map { daysAgo ->
            val dayStart = startOfDayMillis(nowMs, -daysAgo)
            val dateObj = Date(dayStart)
            DailyUsagePoint(
                dateKey = dateFormat.format(dateObj),
                dayLabel = if (daysAgo == 0) "Today" else dayLabelFormat.format(dateObj),
                totalMinutes = 0,
                zone = ZoneAndDetoxEngine.calculateZone(0)
            )
        }
    }
}
