package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.local.BlockEventEntity
import com.example.domain.ZoneAndDetoxEngine
import com.example.domain.model.AppUsageMetric
import com.example.domain.model.AppUsageSummary
import com.example.domain.model.DeviceUsageSnapshot
import com.example.domain.model.Nudge
import com.example.domain.model.UserProfile
import com.example.system.DataCollectorStatus
import com.example.ui.UiState
import com.example.ui.components.PermissionReadinessCard
import com.example.ui.components.WeeklyZoneBarChart
import com.example.ui.components.ZoneHeroCard
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun DashboardScreen(
    deviceSnapshot: DeviceUsageSnapshot,
    profileState: UiState<UserProfile>,
    nudgesState: UiState<List<Nudge>>,
    appUsageMetricsState: UiState<List<AppUsageMetric>>,
    collectorStatus: DataCollectorStatus,
    recentBlocks: List<BlockEventEntity>,
    isSyncing: Boolean,
    onRefresh: () -> Unit,
    onToggleCollector: () -> Unit,
    onNavigateToFocus: () -> Unit,
    onQuickLimitApp: (AppUsageSummary) -> Unit,
    onGenerateNudge: () -> Unit,
    onActNudge: (String) -> Unit,
    onDismissNudge: (String) -> Unit
) {
    val context = LocalContext.current
    val profile = (profileState as? UiState.Success)?.data ?: UserProfile()
    val nudges = (nudgesState as? UiState.Success)?.data.orEmpty().filter { !it.dismissed }
    val cloudMetrics = (appUsageMetricsState as? UiState.Success)?.data.orEmpty()
    val effectiveBreakdown: List<AppUsageSummary> = remember(cloudMetrics, deviceSnapshot.todayAppBreakdown) {
        if (cloudMetrics.isNotEmpty()) {
            cloudMetrics.map { metric ->
                AppUsageSummary(
                    packageName = metric.packageName,
                    appName = metric.appName,
                    foregroundMinutes = metric.foregroundMinutes,
                    foregroundSeconds = metric.foregroundSeconds,
                    lastUsedTimestampMs = metric.lastUsedAtMs
                )
            }
        } else {
            deviceSnapshot.todayAppBreakdown
        }
    }
    val timeFormatter = remember { SimpleDateFormat("hh:mm:ss a", Locale.getDefault()) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 680.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Today's Rhythm",
                        style = MaterialTheme.typography.displayMedium
                    )
                    Text(
                        text = deviceSnapshot.todayZone.guidance,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = onRefresh,
                    modifier = Modifier.testTag("refresh_telemetry_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "Refresh device usage",
                        tint = if (isSyncing) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }

        // Real system permission readiness cards when needed
        if (!deviceSnapshot.hasUsagePermission || !deviceSnapshot.hasAccessibilityPermission) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 680.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (!deviceSnapshot.hasUsagePermission) {
                        PermissionReadinessCard(
                            title = "Usage Access Required",
                            subtitle = "Needed to read real app foreground time & calculate your Zone.",
                            granted = false,
                            buttonLabel = "Grant",
                            testTag = "grant_usage_access_button",
                            onActionClick = {
                                context.startActivity(
                                    Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).apply {
                                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    }
                                )
                            }
                        )
                    }
                    if (!deviceSnapshot.hasAccessibilityPermission) {
                        PermissionReadinessCard(
                            title = "Real-Time App Blocker",
                            subtitle = "Enable Fostera App Blocker in Accessibility to intercept blocked apps instantly.",
                            granted = false,
                            buttonLabel = "Enable",
                            testTag = "enable_accessibility_button",
                            onActionClick = {
                                context.startActivity(
                                    Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    }
                                )
                            }
                        )
                    }
                }
            }
        }

        // Zone Hero Card
        item {
            ZoneHeroCard(
                zone = deviceSnapshot.todayZone,
                todayMinutes = deviceSnapshot.todayTotalMinutes,
                targetMinutes = profile.targetDailyMinutes,
                streakDays = profile.currentStreak,
                hasUsagePermission = deviceSnapshot.hasUsagePermission,
                onStartFocusClick = onNavigateToFocus,
                modifier = Modifier.widthIn(max = 680.dp)
            )
        }

        // Real-Time Data Collector Service Card
        item {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 680.dp),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CloudDone,
                                contentDescription = null,
                                tint = if (collectorStatus.isRunning) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                            Text(
                                text = "Real-Time Data Collector",
                                style = MaterialTheme.typography.titleMedium
                            )
                        }
                        val statusLine = when {
                            !deviceSnapshot.hasUsagePermission -> "Waiting for Usage Access permission"
                            collectorStatus.isRunning && collectorStatus.lastSyncedAtMs > 0L ->
                                "Live • ${collectorStatus.trackedPackageCount} apps • Synced ${
                                    timeFormatter.format(Date(collectorStatus.lastSyncedAtMs))
                                }"
                            collectorStatus.isRunning -> "Live • Collecting UsageStats every 15s"
                            else -> "Paused • Tap Start to stream usage to Firestore"
                        }
                        Text(
                            text = statusLine,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (!collectorStatus.lastError.isNullOrBlank()) {
                            Text(
                                text = collectorStatus.lastError,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }

                    OutlinedButton(
                        onClick = onToggleCollector,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.testTag("toggle_collector_button")
                    ) {
                        Icon(
                            imageVector = if (collectorStatus.isRunning) {
                                Icons.Rounded.Pause
                            } else {
                                Icons.Rounded.PlayArrow
                            },
                            contentDescription = if (collectorStatus.isRunning) {
                                "Pause real-time collector"
                            } else {
                                "Start real-time collector"
                            },
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.size(6.dp))
                        Text(if (collectorStatus.isRunning) "Pause" else "Start")
                    }
                }
            }
        }

        // Firestore-Powered Usage Insights Card
        item {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 680.dp),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Insights,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Text("Dashboard Insights", style = MaterialTheme.typography.titleMedium)
                    }

                    when (appUsageMetricsState) {
                        is UiState.Loading -> {
                            Text(
                                text = "Syncing real-time app metrics from Firestore...",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        is UiState.Error -> {
                            Text(
                                text = appUsageMetricsState.message,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                        is UiState.Success -> {
                            val metrics = appUsageMetricsState.data
                            if (metrics.isEmpty()) {
                                Text(
                                    text = if (deviceSnapshot.hasUsagePermission) {
                                        "Collector active. Insights will populate automatically as apps are used."
                                    } else {
                                        "Grant Usage Access so Fostera can compute live Firestore usage insights."
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else {
                                val totalSeconds = metrics.sumOf { it.foregroundSeconds }.coerceAtLeast(1)
                                val topApp = metrics.first()
                                val topSharePct = ((topApp.foregroundSeconds * 100f) / totalSeconds).toInt()
                                val mostRecent = metrics.maxByOrNull { it.lastUsedAtMs } ?: topApp
                                val totalCloudMinutes = totalSeconds / 60
                                val remainingTarget = profile.targetDailyMinutes - totalCloudMinutes

                                InsightMetricRow(
                                    label = "Primary Screen Drain",
                                    value = "${topApp.appName} • ${
                                        ZoneAndDetoxEngine.formatSeconds(topApp.foregroundSeconds)
                                    } ($topSharePct%)"
                                )
                                InsightMetricRow(
                                    label = "Most Recent Active",
                                    value = "${mostRecent.appName} • ${metrics.size} apps tracked today"
                                )
                                InsightMetricRow(
                                    label = "Daily Target Budget",
                                    value = if (remainingTarget >= 0) {
                                        "${ZoneAndDetoxEngine.formatMinutes(remainingTarget)} left today"
                                    } else {
                                        "Over target by ${ZoneAndDetoxEngine.formatMinutes(-remainingTarget)}"
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }

        // Behavior-Aware Nudges
        item {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 680.dp),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.NotificationsActive,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary
                            )
                            Text("Behavior-Aware Nudges", style = MaterialTheme.typography.titleMedium)
                        }
                        OutlinedButton(
                            onClick = onGenerateNudge,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.testTag("generate_nudge_button")
                        ) {
                            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.size(6.dp))
                            Text("Get Nudge")
                        }
                    }

                    if (nudges.isEmpty()) {
                        Text(
                            text = "Tap 'Get Nudge' to generate personalized guidance from your live Screen-Time Zone.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        val latest = nudges.first()
                        Surface(
                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = latest.nudgeType,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.secondary
                                    )
                                    IconButton(
                                        onClick = { onDismissNudge(latest.id) },
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(Icons.Rounded.Close, contentDescription = "Dismiss nudge", modifier = Modifier.size(16.dp))
                                    }
                                }
                                Text(latest.message, style = MaterialTheme.typography.bodyLarge)
                                Spacer(Modifier.height(6.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    TextButton(onClick = {
                                        onActNudge(latest.id)
                                        onNavigateToFocus()
                                    }) {
                                        Text("Start Focus Session")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Weekly Trend Card
        item {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 680.dp),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("7-Day Zone Trend", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "Target: ${ZoneAndDetoxEngine.formatMinutes(profile.targetDailyMinutes)}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }
                    WeeklyZoneBarChart(
                        points = deviceSnapshot.weeklyTrend,
                        targetMinutes = profile.targetDailyMinutes
                    )
                }
            }
        }

        // Top Consuming Apps Header (Powered by Firestore appUsage)
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 680.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Top Apps Today", style = MaterialTheme.typography.titleLarge)
                Text(
                    text = "${effectiveBreakdown.size} tracked",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (!deviceSnapshot.hasUsagePermission && effectiveBreakdown.isEmpty()) {
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 680.dp),
                    shape = RoundedCornerShape(18.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("Waiting for Usage Access", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Fostera never uses fake or sample app usage data. Grant Usage Access above and tap Refresh to inspect real foreground screen time per app.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else if (effectiveBreakdown.isEmpty()) {
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 680.dp),
                    shape = RoundedCornerShape(18.dp)
                ) {
                    Text(
                        text = "No foreground app usage recorded yet today.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(18.dp)
                    )
                }
            }
        } else {
            val totalAppSecs = effectiveBreakdown.sumOf { it.foregroundSeconds }.coerceAtLeast(1)
            val maxAppSecs = effectiveBreakdown.maxOf { it.foregroundSeconds }.coerceAtLeast(1)
            items(effectiveBreakdown.take(12), key = { it.packageName }) { app ->
                val sharePct = ((app.foregroundSeconds * 100f) / totalAppSecs).toInt()
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 680.dp),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(app.appName, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = "${ZoneAndDetoxEngine.formatSeconds(app.foregroundSeconds)} • $sharePct%",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            Spacer(Modifier.height(6.dp))
                            LinearProgressIndicator(
                                progress = { (app.foregroundSeconds.toFloat() / maxAppSecs.toFloat()).coerceIn(0.04f, 1f) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(999.dp))
                            )
                        }
                        IconButton(
                            onClick = { onQuickLimitApp(app) },
                            modifier = Modifier.testTag("quick_limit_${app.packageName}")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = "Set limit for ${app.appName}"
                            )
                        }
                    }
                }
            }
        }

        // Recent Real-Time Interventions
        if (recentBlocks.isNotEmpty()) {
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 680.dp),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Rounded.Shield, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text("Recent Real-Time Blocks", style = MaterialTheme.typography.titleMedium)
                        }
                        recentBlocks.take(4).forEach { ev ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(ev.appName, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                Text(
                                    ev.ruleType,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.secondary
                                )
                            }
                        }
                    }
                }
            }
        }

        if (!deviceSnapshot.hasOverlayPermission) {
            item {
                PermissionReadinessCard(
                    title = "Optional: Overlay Backup",
                    subtitle = "Allows Fostera's Focus Service to show pause screen even if Accessibility is paused.",
                    granted = false,
                    buttonLabel = "Allow",
                    testTag = "grant_overlay_button",
                    onActionClick = {
                        val intent = Intent(
                            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:${context.packageName}")
                        ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                        context.startActivity(intent)
                    }
                )
            }
        }
    }
}

@Composable
private fun InsightMetricRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}
