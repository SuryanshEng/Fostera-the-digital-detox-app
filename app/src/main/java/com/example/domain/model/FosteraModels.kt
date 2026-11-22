package com.example.domain.model

import androidx.annotation.Keep
import androidx.compose.ui.graphics.Color
import com.example.ui.theme.ZoneBlueBg
import com.example.ui.theme.ZoneBlueColor
import com.example.ui.theme.ZoneGreenBg
import com.example.ui.theme.ZoneGreenColor
import com.example.ui.theme.ZoneOrangeBg
import com.example.ui.theme.ZoneOrangeColor
import com.example.ui.theme.ZoneRedBg
import com.example.ui.theme.ZoneRedColor
import com.example.ui.theme.ZoneYellowBg
import com.example.ui.theme.ZoneYellowColor
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class ScreenTimeZone(
    val label: String,
    val statusTag: String,
    val rangeLabel: String,
    val accentColor: Color,
    val softBgColor: Color,
    val guidance: String
) {
    GREEN(
        label = "Green Zone",
        statusTag = "Ideal",
        rangeLabel = "Under 2 hrs",
        accentColor = ZoneGreenColor,
        softBgColor = ZoneGreenBg,
        guidance = "Optimal digital balance. Keep protecting your focus blocks."
    ),
    BLUE(
        label = "Blue Zone",
        statusTag = "Good",
        rangeLabel = "2–3 hrs",
        accentColor = ZoneBlueColor,
        softBgColor = ZoneBlueBg,
        guidance = "Healthy daily usage. Stay mindful during evening hours."
    ),
    YELLOW(
        label = "Yellow Zone",
        statusTag = "Awareness",
        rangeLabel = "3–5 hrs",
        accentColor = ZoneYellowColor,
        softBgColor = ZoneYellowBg,
        guidance = "Attention drifting. A 25-minute Focus session can reset momentum."
    ),
    ORANGE(
        label = "Orange Zone",
        statusTag = "Warning",
        rangeLabel = "5–7 hrs",
        accentColor = ZoneOrangeColor,
        softBgColor = ZoneOrangeBg,
        guidance = "High screen exposure. Enable app limits or gradual detox now."
    ),
    RED(
        label = "Red Zone",
        statusTag = "Action Required",
        rangeLabel = "Above 7 hrs",
        accentColor = ZoneRedColor,
        softBgColor = ZoneRedBg,
        guidance = "Heavy usage threshold crossed. Pause distracting apps immediately."
    );

    companion object {
        fun safeValueOf(raw: String?): ScreenTimeZone =
            entries.firstOrNull { it.name == raw } ?: GREEN
    }
}

enum class RuleType(val label: String) {
    SCHEDULE("Schedule"),
    DAILY_LIMIT("Daily Limit"),
    GRADUAL_REDUCTION("Gradual Detox");

    companion object {
        fun safeValueOf(raw: String?): RuleType =
            entries.firstOrNull { it.name == raw } ?: DAILY_LIMIT
    }
}

enum class FocusStatus {
    ACTIVE,
    COMPLETED,
    CANCELLED;

    companion object {
        fun safeValueOf(raw: String?): FocusStatus =
            entries.firstOrNull { it.name == raw } ?: ACTIVE
    }
}

enum class NudgeType(val label: String) {
    ZONE_WARNING("Zone Alert"),
    FOCUS_PROMPT("Focus Prompt"),
    STREAK_BOOST("Streak Boost"),
    DETOX_TIP("Detox Tip");

    companion object {
        fun safeValueOf(raw: String?): NudgeType =
            entries.firstOrNull { it.name == raw } ?: DETOX_TIP
    }
}

enum class CoachRole {
    USER,
    MODEL;

    companion object {
        fun safeValueOf(raw: String?): CoachRole =
            entries.firstOrNull { it.name == raw } ?: MODEL
    }
}

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "Fostera User",
    val targetDailyMinutes: Int = 120,
    val onboardingDone: Boolean = false,
    val nudgesEnabled: Boolean = true,
    val currentStreak: Int = 0,
    val bestStreak: Int = 0,
    val totalFocusMinutes: Int = 0,
    val totalBlockedCount: Int = 0,
    val unlockedBadges: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class BlockRule(
    @DocumentId val id: String = "",
    val userId: String = "",
    val packageName: String = "",
    val appName: String = "",
    val ruleType: String = RuleType.DAILY_LIMIT.name,
    val startTimeMinutes: Int = 22 * 60,
    val endTimeMinutes: Int = 7 * 60,
    val dailyLimitMinutes: Int = 30,
    val reductionStartMinutes: Int = 60,
    val reductionTargetMinutes: Int = 20,
    val reductionStepMinutes: Int = 5,
    val daysOfWeek: List<Int> = listOf(1, 2, 3, 4, 5, 6, 7),
    val ruleEnabled: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class DailyProgress(
    @DocumentId val id: String = "",
    val userId: String = "",
    val date: String = "",
    val totalMinutes: Int = 0,
    val zone: String = ScreenTimeZone.GREEN.name,
    val streakDay: Int = 0,
    val focusMinutes: Int = 0,
    val blockedCount: Int = 0,
    val topAppPackage: String? = null,
    val topAppName: String? = null,
    val topAppMinutes: Int? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class FocusSession(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "Deep Focus",
    val durationMinutes: Int = 25,
    val blockedPackages: List<String> = emptyList(),
    val blockedCount: Int = 0,
    val status: String = FocusStatus.ACTIVE.name,
    val startedAtMs: Long = 0L,
    val endedAtMs: Long? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class Nudge(
    @DocumentId val id: String = "",
    val userId: String = "",
    val nudgeType: String = NudgeType.DETOX_TIP.name,
    val message: String = "",
    val actedOn: Boolean = false,
    val dismissed: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class LeaderboardEntry(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val score: Int = 0,
    val streakDays: Int = 0,
    val zone: String = ScreenTimeZone.GREEN.name,
    val focusMinutes: Int = 0,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CoachMessage(
    @DocumentId val id: String = "",
    val userId: String = "",
    val role: String = CoachRole.USER.name,
    val content: String = "",
    val zoneSnapshot: String = ScreenTimeZone.GREEN.name,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class AppUsageMetric(
    @DocumentId val id: String = "",
    val userId: String = "",
    val date: String = "",
    val packageName: String = "",
    val appName: String = "",
    val foregroundMinutes: Int = 0,
    val foregroundSeconds: Int = 0,
    val lastUsedAtMs: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

data class InstalledAppInfo(
    val packageName: String,
    val appName: String
)

data class AppUsageSummary(
    val packageName: String,
    val appName: String,
    val foregroundMinutes: Int,
    val foregroundSeconds: Int = foregroundMinutes * 60,
    val lastUsedTimestampMs: Long
)

data class DailyUsagePoint(
    val dateKey: String,
    val dayLabel: String,
    val totalMinutes: Int,
    val zone: ScreenTimeZone
)

data class DeviceUsageSnapshot(
    val hasUsagePermission: Boolean,
    val hasAccessibilityPermission: Boolean,
    val hasOverlayPermission: Boolean,
    val todayTotalMinutes: Int,
    val todayZone: ScreenTimeZone,
    val todayAppBreakdown: List<AppUsageSummary>,
    val weeklyTrend: List<DailyUsagePoint>,
    val collectedAtMs: Long
)

data class BlockingDecision(
    val shouldBlock: Boolean,
    val reasonTitle: String,
    val reasonDetail: String,
    val ruleType: String,
    val remainingAllowanceMinutes: Int? = null
)

data class BadgeDefinition(
    val id: String,
    val title: String,
    val subtitle: String,
    val unlocked: Boolean
)
