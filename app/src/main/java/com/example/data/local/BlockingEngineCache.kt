package com.example.data.local

import android.content.Context
import com.example.domain.ZoneAndDetoxEngine
import com.example.domain.model.AppUsageSummary
import com.example.domain.model.BlockRule
import com.example.domain.model.BlockingDecision
import com.example.domain.model.FocusSession
import com.example.domain.model.FocusStatus
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar
import java.util.concurrent.TimeUnit

/**
 * Synchronous, ultra-low-latency local cache (<5ms) used by FosteraBlockingService
 * (AccessibilityService) and FocusMonitorService to evaluate blocking rules in real time
 * without network calls or blocking threads.
 */
object BlockingEngineCache {

    private const val PREFS_NAME = "fostera_blocking_cache"
    private const val KEY_RULES_JSON = "rules_json"
    private const val KEY_FOCUS_JSON = "active_focus_json"
    private const val KEY_USAGE_JSON = "today_usage_json"
    private const val KEY_PAUSE_UNTIL_MS = "emergency_pause_until_ms"
    private const val KEY_INTERCEPTED_DELTA = "intercepted_delta"

    fun saveRules(context: Context, rules: List<BlockRule>) {
        val array = JSONArray()
        rules.forEach { rule ->
            val obj = JSONObject().apply {
                put("id", rule.id)
                put("userId", rule.userId)
                put("packageName", rule.packageName)
                put("appName", rule.appName)
                put("ruleType", rule.ruleType)
                put("startTimeMinutes", rule.startTimeMinutes)
                put("endTimeMinutes", rule.endTimeMinutes)
                put("dailyLimitMinutes", rule.dailyLimitMinutes)
                put("reductionStartMinutes", rule.reductionStartMinutes)
                put("reductionTargetMinutes", rule.reductionTargetMinutes)
                put("reductionStepMinutes", rule.reductionStepMinutes)
                put("ruleEnabled", rule.ruleEnabled)
                put("createdAtMs", rule.createdAt?.toDate()?.time ?: System.currentTimeMillis())
                put("daysOfWeek", JSONArray(rule.daysOfWeek))
            }
            array.put(obj)
        }
        prefs(context).edit().putString(KEY_RULES_JSON, array.toString()).apply()
    }

    fun saveActiveFocus(context: Context, focus: FocusSession?) {
        if (focus == null || focus.status != FocusStatus.ACTIVE.name) {
            prefs(context).edit().remove(KEY_FOCUS_JSON).apply()
            return
        }
        val obj = JSONObject().apply {
            put("id", focus.id)
            put("userId", focus.userId)
            put("title", focus.title)
            put("durationMinutes", focus.durationMinutes)
            put("status", focus.status)
            put("startedAtMs", focus.startedAtMs)
            put("blockedCount", focus.blockedCount)
            put("blockedPackages", JSONArray(focus.blockedPackages))
        }
        prefs(context).edit().putString(KEY_FOCUS_JSON, obj.toString()).apply()
    }

    fun saveTodayUsage(context: Context, items: List<AppUsageSummary>) {
        val obj = JSONObject()
        items.forEach { item ->
            obj.put(item.packageName, item.foregroundMinutes)
        }
        prefs(context).edit().putString(KEY_USAGE_JSON, obj.toString()).apply()
    }

    fun setEmergencyPause(context: Context, durationMinutes: Int) {
        val until = System.currentTimeMillis() + durationMinutes * 60_000L
        prefs(context).edit().putLong(KEY_PAUSE_UNTIL_MS, until).apply()
    }

    fun clearEmergencyPause(context: Context) {
        prefs(context).edit().remove(KEY_PAUSE_UNTIL_MS).apply()
    }

    fun getEmergencyPauseUntilMs(context: Context): Long =
        prefs(context).getLong(KEY_PAUSE_UNTIL_MS, 0L)

    fun incrementInterceptedCount(context: Context): Int {
        val p = prefs(context)
        val next = p.getInt(KEY_INTERCEPTED_DELTA, 0) + 1
        p.edit().putInt(KEY_INTERCEPTED_DELTA, next).commit()
        return next
    }

    fun consumeInterceptedDelta(context: Context): Int {
        val p = prefs(context)
        val delta = p.getInt(KEY_INTERCEPTED_DELTA, 0)
        if (delta > 0) {
            p.edit().putInt(KEY_INTERCEPTED_DELTA, 0).apply()
        }
        return delta
    }

    fun getActiveFocusSnapshot(context: Context): FocusSession? {
        val raw = prefs(context).getString(KEY_FOCUS_JSON, null) ?: return null
        return runCatching {
            val obj = JSONObject(raw)
            val pkgsArr = obj.optJSONArray("blockedPackages") ?: JSONArray()
            val pkgs = (0 until pkgsArr.length()).map { pkgsArr.getString(it) }
            FocusSession(
                id = obj.optString("id"),
                userId = obj.optString("userId"),
                title = obj.optString("title", "Focus Mode"),
                durationMinutes = obj.optInt("durationMinutes", 25),
                blockedPackages = pkgs,
                blockedCount = obj.optInt("blockedCount", 0),
                status = obj.optString("status", FocusStatus.ACTIVE.name),
                startedAtMs = obj.optLong("startedAtMs", 0L)
            )
        }.getOrNull()
    }

    fun evaluateForegroundPackage(context: Context, packageName: String): BlockingDecision {
        val nowMs = System.currentTimeMillis()
        val pauseUntil = getEmergencyPauseUntilMs(context)
        val activeFocus = getActiveFocusSnapshot(context)
        val usageMap = loadUsageMap(context)
        val (rules, createdMap) = loadRules(context)

        val cal = Calendar.getInstance()
        val nowMinutesOfDay = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        // Map Calendar.DAY_OF_WEEK (Sun=1..Sat=7) -> ISO 1=Mon..7=Sun
        val isoDay = when (cal.get(Calendar.DAY_OF_WEEK)) {
            Calendar.MONDAY -> 1
            Calendar.TUESDAY -> 2
            Calendar.WEDNESDAY -> 3
            Calendar.THURSDAY -> 4
            Calendar.FRIDAY -> 5
            Calendar.SATURDAY -> 6
            else -> 7
        }

        return ZoneAndDetoxEngine.evaluateAppBlock(
            packageName = packageName,
            todayMinutesForApp = usageMap[packageName] ?: 0,
            activeFocus = activeFocus,
            rules = rules,
            nowMinutesOfDay = nowMinutesOfDay,
            dayOfWeek = isoDay,
            daysSinceRuleCreated = { rule ->
                val createdMs = createdMap[rule.id] ?: nowMs
                TimeUnit.MILLISECONDS.toDays((nowMs - createdMs).coerceAtLeast(0L)).toInt()
            },
            emergencyPauseUntilMs = pauseUntil,
            nowMs = nowMs
        )
    }

    private fun loadUsageMap(context: Context): Map<String, Int> {
        val raw = prefs(context).getString(KEY_USAGE_JSON, null) ?: return emptyMap()
        return runCatching {
            val obj = JSONObject(raw)
            val result = mutableMapOf<String, Int>()
            obj.keys().forEach { key -> result[key] = obj.optInt(key, 0) }
            result
        }.getOrDefault(emptyMap())
    }

    private fun loadRules(context: Context): Pair<List<BlockRule>, Map<String, Long>> {
        val raw = prefs(context).getString(KEY_RULES_JSON, null) ?: return emptyList<BlockRule>() to emptyMap()
        return runCatching {
            val array = JSONArray(raw)
            val list = mutableListOf<BlockRule>()
            val createdMap = mutableMapOf<String, Long>()
            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                val id = obj.optString("id")
                val daysArr = obj.optJSONArray("daysOfWeek") ?: JSONArray()
                val days = (0 until daysArr.length()).map { daysArr.getInt(it) }
                list.add(
                    BlockRule(
                        id = id,
                        userId = obj.optString("userId"),
                        packageName = obj.optString("packageName"),
                        appName = obj.optString("appName"),
                        ruleType = obj.optString("ruleType"),
                        startTimeMinutes = obj.optInt("startTimeMinutes", 0),
                        endTimeMinutes = obj.optInt("endTimeMinutes", 0),
                        dailyLimitMinutes = obj.optInt("dailyLimitMinutes", 30),
                        reductionStartMinutes = obj.optInt("reductionStartMinutes", 60),
                        reductionTargetMinutes = obj.optInt("reductionTargetMinutes", 20),
                        reductionStepMinutes = obj.optInt("reductionStepMinutes", 5),
                        daysOfWeek = days,
                        ruleEnabled = obj.optBoolean("ruleEnabled", true)
                    )
                )
                createdMap[id] = obj.optLong("createdAtMs", System.currentTimeMillis())
            }
            list to createdMap
        }.getOrDefault(emptyList<BlockRule>() to emptyMap())
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
}
