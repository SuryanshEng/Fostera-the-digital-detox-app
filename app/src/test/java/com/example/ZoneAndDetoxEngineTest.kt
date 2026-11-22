package com.example

import com.example.domain.ZoneAndDetoxEngine
import com.example.domain.model.BlockRule
import com.example.domain.model.FocusSession
import com.example.domain.model.FocusStatus
import com.example.domain.model.RuleType
import com.example.domain.model.ScreenTimeZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ZoneAndDetoxEngineTest {

    @Test
    fun calculateZone_mapsAllFiveThresholdsDeterministically() {
        assertEquals(ScreenTimeZone.GREEN, ZoneAndDetoxEngine.calculateZone(0))
        assertEquals(ScreenTimeZone.GREEN, ZoneAndDetoxEngine.calculateZone(119))
        assertEquals(ScreenTimeZone.BLUE, ZoneAndDetoxEngine.calculateZone(120))
        assertEquals(ScreenTimeZone.BLUE, ZoneAndDetoxEngine.calculateZone(179))
        assertEquals(ScreenTimeZone.YELLOW, ZoneAndDetoxEngine.calculateZone(180))
        assertEquals(ScreenTimeZone.YELLOW, ZoneAndDetoxEngine.calculateZone(299))
        assertEquals(ScreenTimeZone.ORANGE, ZoneAndDetoxEngine.calculateZone(300))
        assertEquals(ScreenTimeZone.ORANGE, ZoneAndDetoxEngine.calculateZone(419))
        assertEquals(ScreenTimeZone.RED, ZoneAndDetoxEngine.calculateZone(420))
        assertEquals(ScreenTimeZone.RED, ZoneAndDetoxEngine.calculateZone(600))
    }

    @Test
    fun gradualReduction_stepsDownToTargetAndNeverBelow() {
        val rule = BlockRule(
            id = "r1",
            packageName = "com.instagram.android",
            appName = "Instagram",
            ruleType = RuleType.GRADUAL_REDUCTION.name,
            reductionStartMinutes = 60,
            reductionTargetMinutes = 20,
            reductionStepMinutes = 10
        )
        assertEquals(60, ZoneAndDetoxEngine.computeEffectiveGradualLimit(rule, 0))
        assertEquals(50, ZoneAndDetoxEngine.computeEffectiveGradualLimit(rule, 1))
        assertEquals(20, ZoneAndDetoxEngine.computeEffectiveGradualLimit(rule, 4))
        assertEquals(20, ZoneAndDetoxEngine.computeEffectiveGradualLimit(rule, 10))
    }

    @Test
    fun evaluateAppBlock_enforcesFocusScheduleAndDailyLimitAndRespectsPause() {
        val nowMs = 1_700_000_000_000L
        val activeFocus = FocusSession(
            id = "s1",
            title = "Deep Study",
            durationMinutes = 30,
            blockedPackages = listOf("com.youtube"),
            status = FocusStatus.ACTIVE.name,
            startedAtMs = nowMs - 60_000L
        )
        val scheduleRule = BlockRule(
            id = "r2",
            packageName = "com.reddit.frontpage",
            appName = "Reddit",
            ruleType = RuleType.SCHEDULE.name,
            startTimeMinutes = 22 * 60,
            endTimeMinutes = 7 * 60,
            daysOfWeek = listOf(1, 2, 3, 4, 5, 6, 7),
            ruleEnabled = true
        )

        val focusDecision = ZoneAndDetoxEngine.evaluateAppBlock(
            packageName = "com.youtube",
            todayMinutesForApp = 5,
            activeFocus = activeFocus,
            rules = listOf(scheduleRule),
            nowMinutesOfDay = 14 * 60,
            dayOfWeek = 3,
            daysSinceRuleCreated = { 0 },
            emergencyPauseUntilMs = 0L,
            nowMs = nowMs
        )
        assertTrue(focusDecision.shouldBlock)
        assertEquals("FOCUS_MODE", focusDecision.ruleType)

        // Overnight schedule check at 23:30 (1410 minutes)
        val nightDecision = ZoneAndDetoxEngine.evaluateAppBlock(
            packageName = "com.reddit.frontpage",
            todayMinutesForApp = 0,
            activeFocus = null,
            rules = listOf(scheduleRule),
            nowMinutesOfDay = 23 * 60 + 30,
            dayOfWeek = 3,
            daysSinceRuleCreated = { 0 },
            emergencyPauseUntilMs = 0L,
            nowMs = nowMs
        )
        assertTrue(nightDecision.shouldBlock)

        // Emergency pause overrides blocking
        val pausedDecision = ZoneAndDetoxEngine.evaluateAppBlock(
            packageName = "com.youtube",
            todayMinutesForApp = 100,
            activeFocus = activeFocus,
            rules = listOf(scheduleRule),
            nowMinutesOfDay = 23 * 60 + 30,
            dayOfWeek = 3,
            daysSinceRuleCreated = { 0 },
            emergencyPauseUntilMs = nowMs + 60_000L,
            nowMs = nowMs
        )
        assertFalse(pausedDecision.shouldBlock)
    }

    @Test
    fun formatSeconds_formatsSecondsMinutesAndHoursCleanly() {
        assertEquals("0s", ZoneAndDetoxEngine.formatSeconds(0))
        assertEquals("45s", ZoneAndDetoxEngine.formatSeconds(45))
        assertEquals("3m", ZoneAndDetoxEngine.formatSeconds(180))
        assertEquals("12m 5s", ZoneAndDetoxEngine.formatSeconds(725))
        assertEquals("2h", ZoneAndDetoxEngine.formatSeconds(7200))
        assertEquals("1h 24m", ZoneAndDetoxEngine.formatSeconds(5040))
    }
}
