package com.example.domain

import com.example.domain.model.BadgeDefinition
import com.example.domain.model.BlockRule
import com.example.domain.model.BlockingDecision
import com.example.domain.model.FocusSession
import com.example.domain.model.FocusStatus
import com.example.domain.model.RuleType
import com.example.domain.model.ScreenTimeZone
import kotlin.math.max

object ZoneAndDetoxEngine {

    /**
     * Deterministic Screen-Time Zone calculation per Fostera UX Model:
     * GREEN: < 2 hrs (< 120m)
     * BLUE: 2–3 hrs (120..179m)
     * YELLOW: 3–5 hrs (180..299m)
     * ORANGE: 5–7 hrs (300..419m)
     * RED: >= 7 hrs (>= 420m)
     */
    fun calculateZone(totalMinutes: Int): ScreenTimeZone {
        val clamped = max(0, totalMinutes)
        return when {
            clamped < 120 -> ScreenTimeZone.GREEN
            clamped < 180 -> ScreenTimeZone.BLUE
            clamped < 300 -> ScreenTimeZone.YELLOW
            clamped < 420 -> ScreenTimeZone.ORANGE
            else -> ScreenTimeZone.RED
        }
    }

    /**
     * Gradual Reduction ("Digital Detox") algorithm:
     * Reduces daily allowance by `reductionStepMinutes` per day from
     * `reductionStartMinutes` down to `reductionTargetMinutes`.
     */
    fun computeEffectiveGradualLimit(rule: BlockRule, daysSinceCreated: Int): Int {
        val elapsedDays = max(0, daysSinceCreated)
        val reduced = rule.reductionStartMinutes - (elapsedDays * rule.reductionStepMinutes)
        return max(rule.reductionTargetMinutes, reduced)
    }

    /**
     * Checks whether current minute of day [0..1439] falls inside a schedule window.
     * Handles overnight schedules such as 22:00 (1320) -> 07:00 (420).
     */
    fun isWithinScheduleWindow(
        nowMinutesOfDay: Int,
        startMinutes: Int,
        endMinutes: Int
    ): Boolean {
        return if (startMinutes <= endMinutes) {
            nowMinutesOfDay in startMinutes..endMinutes
        } else {
            nowMinutesOfDay >= startMinutes || nowMinutesOfDay <= endMinutes
        }
    }

    /**
     * Evaluates whether `packageName` should be blocked right now based on:
     * 1. Emergency pause window
     * 2. Active Focus Mode session
     * 3. Scheduled Block rules
     * 4. Custom Daily Limit rules
     * 5. Gradual Reduction rules
     */
    fun evaluateAppBlock(
        packageName: String,
        todayMinutesForApp: Int,
        activeFocus: FocusSession?,
        rules: List<BlockRule>,
        nowMinutesOfDay: Int,
        dayOfWeek: Int,
        daysSinceRuleCreated: (BlockRule) -> Int,
        emergencyPauseUntilMs: Long,
        nowMs: Long
    ): BlockingDecision {
        if (emergencyPauseUntilMs > nowMs) {
            return BlockingDecision(
                shouldBlock = false,
                reasonTitle = "Paused",
                reasonDetail = "Blocking temporarily paused",
                ruleType = "PAUSED"
            )
        }

        if (activeFocus != null &&
            activeFocus.status == FocusStatus.ACTIVE.name &&
            activeFocus.blockedPackages.contains(packageName)
        ) {
            val endMs = activeFocus.startedAtMs + activeFocus.durationMinutes * 60_000L
            if (nowMs < endMs) {
                val remainingMins = max(1, ((endMs - nowMs) / 60_000L).toInt())
                return BlockingDecision(
                    shouldBlock = true,
                    reasonTitle = "Focus Mode Active",
                    reasonDetail = "${activeFocus.title} • ${remainingMins}m remaining",
                    ruleType = "FOCUS_MODE",
                    remainingAllowanceMinutes = 0
                )
            }
        }

        val matchingRules = rules.filter { it.ruleEnabled && it.packageName == packageName }
        for (rule in matchingRules) {
            when (RuleType.safeValueOf(rule.ruleType)) {
                RuleType.SCHEDULE -> {
                    val dayMatches = rule.daysOfWeek.isEmpty() || rule.daysOfWeek.contains(dayOfWeek)
                    if (dayMatches && isWithinScheduleWindow(nowMinutesOfDay, rule.startTimeMinutes, rule.endTimeMinutes)) {
                        return BlockingDecision(
                            shouldBlock = true,
                            reasonTitle = "Scheduled Block",
                            reasonDetail = "${formatTimeMinutes(rule.startTimeMinutes)} – ${formatTimeMinutes(rule.endTimeMinutes)} routine",
                            ruleType = RuleType.SCHEDULE.name,
                            remainingAllowanceMinutes = 0
                        )
                    }
                }
                RuleType.DAILY_LIMIT -> {
                    if (todayMinutesForApp >= rule.dailyLimitMinutes) {
                        return BlockingDecision(
                            shouldBlock = true,
                            reasonTitle = "Daily Limit Reached",
                            reasonDetail = "Used ${todayMinutesForApp}m of ${rule.dailyLimitMinutes}m daily cap",
                            ruleType = RuleType.DAILY_LIMIT.name,
                            remainingAllowanceMinutes = 0
                        )
                    }
                }
                RuleType.GRADUAL_REDUCTION -> {
                    val effectiveCap = computeEffectiveGradualLimit(rule, daysSinceRuleCreated(rule))
                    if (todayMinutesForApp >= effectiveCap) {
                        return BlockingDecision(
                            shouldBlock = true,
                            reasonTitle = "Gradual Detox Cap",
                            reasonDetail = "Today's step-down allowance (${effectiveCap}m) reached",
                            ruleType = RuleType.GRADUAL_REDUCTION.name,
                            remainingAllowanceMinutes = 0
                        )
                    }
                }
            }
        }

        return BlockingDecision(
            shouldBlock = false,
            reasonTitle = "Allowed",
            reasonDetail = "Within limits",
            ruleType = "NONE"
        )
    }

    fun calculateFocusScore(
        streakDays: Int,
        totalFocusMinutes: Int,
        zone: ScreenTimeZone,
        blockedCount: Int
    ): Int {
        val zoneBonus = when (zone) {
            ScreenTimeZone.GREEN -> 150
            ScreenTimeZone.BLUE -> 100
            ScreenTimeZone.YELLOW -> 50
            ScreenTimeZone.ORANGE -> 20
            ScreenTimeZone.RED -> 0
        }
        val raw = (streakDays * 40) + (totalFocusMinutes * 2) + (blockedCount * 5) + zoneBonus
        return raw.coerceIn(0, 50_000)
    }

    fun evaluateUnlockedBadges(
        streakDays: Int,
        totalFocusMinutes: Int,
        totalBlockedCount: Int,
        hasGradualRule: Boolean,
        zone: ScreenTimeZone
    ): List<String> {
        val badges = mutableListOf<String>()
        if (totalFocusMinutes >= 15) badges.add("first_focus")
        if (totalFocusMinutes >= 180) badges.add("deep_work_3h")
        if (streakDays >= 3) badges.add("streak_3")
        if (streakDays >= 7) badges.add("streak_7")
        if (streakDays >= 14) badges.add("streak_14")
        if (streakDays >= 21) badges.add("habit_21")
        if (totalBlockedCount >= 5) badges.add("shield_5")
        if (hasGradualRule) badges.add("detox_starter")
        if (zone == ScreenTimeZone.GREEN) badges.add("green_guardian")
        return badges
    }

    fun allBadges(unlockedIds: List<String>): List<BadgeDefinition> {
        val unlockedSet = unlockedIds.toSet()
        return listOf(
            BadgeDefinition("first_focus", "First Focus", "Complete 15+ mins of Focus Mode", "first_focus" in unlockedSet),
            BadgeDefinition("green_guardian", "Green Guardian", "Keep daily screen time under 2 hours", "green_guardian" in unlockedSet),
            BadgeDefinition("streak_3", "3-Day Spark", "Stay on target for 3 days straight", "streak_3" in unlockedSet),
            BadgeDefinition("streak_7", "7-Day Rhythm", "Complete a full week inside your target", "streak_7" in unlockedSet),
            BadgeDefinition("streak_14", "14-Day Momentum", "Two consecutive weeks of mindful screen time", "streak_14" in unlockedSet),
            BadgeDefinition("habit_21", "21-Day Habit", "Master the 21-day digital well-being loop", "habit_21" in unlockedSet),
            BadgeDefinition("deep_work_3h", "Deep Work 3H", "Log 180+ total minutes of Focus sessions", "deep_work_3h" in unlockedSet),
            BadgeDefinition("shield_5", "Distraction Shield", "Intercept 5+ distracting app launches", "shield_5" in unlockedSet),
            BadgeDefinition("detox_starter", "Digital Detoxer", "Activate a Gradual Reduction rule", "detox_starter" in unlockedSet)
        )
    }

    fun formatMinutes(minutes: Int): String {
        val safe = max(0, minutes)
        val hrs = safe / 60
        val mins = safe % 60
        return when {
            hrs > 0 && mins > 0 -> "${hrs}h ${mins}m"
            hrs > 0 -> "${hrs}h"
            else -> "${mins}m"
        }
    }

    fun formatSeconds(seconds: Int): String {
        val safe = max(0, seconds)
        val hrs = safe / 3600
        val mins = (safe % 3600) / 60
        val secs = safe % 60
        return when {
            hrs > 0 && mins > 0 -> "${hrs}h ${mins}m"
            hrs > 0 -> "${hrs}h"
            mins > 0 && secs > 0 -> "${mins}m ${secs}s"
            mins > 0 -> "${mins}m"
            else -> "${secs}s"
        }
    }

    fun formatTimeMinutes(minutesOfDay: Int): String {
        val safe = minutesOfDay.coerceIn(0, 1439)
        val h = safe / 60
        val m = safe % 60
        val period = if (h >= 12) "PM" else "AM"
        val h12 = when {
            h == 0 -> 12
            h > 12 -> h - 12
            else -> h
        }
        return "%d:%02d %s".format(h12, m, period)
    }
}
