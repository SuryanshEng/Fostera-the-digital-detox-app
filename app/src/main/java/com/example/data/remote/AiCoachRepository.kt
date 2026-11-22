package com.example.data.remote

import android.util.Log
import com.example.domain.ZoneAndDetoxEngine
import com.example.domain.model.AppUsageSummary
import com.example.domain.model.BlockRule
import com.example.domain.model.CoachMessage
import com.example.domain.model.CoachRole
import com.example.domain.model.NudgeType
import com.example.domain.model.ScreenTimeZone
import com.example.domain.model.UserProfile
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

data class GeneratedNudge(
    val type: NudgeType,
    val message: String
)

class AiCoachRepository {

    private val coachModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.8-flash",
            systemInstruction = content {
                text(
                    "You are Fostera AI Coach, a warm, evidence-based digital well-being and " +
                        "productivity coach inside the Fostera Android app. You receive the user's " +
                        "real-time device screen-time metrics, Screen-Time Zone (Green <2h, Blue 2-3h, " +
                        "Yellow 3-5h, Orange 5-7h, Red >7h), top apps, active blocking rules, and streaks. " +
                        "Give concise, practical, non-judgmental action steps tailored to their exact data. " +
                        "Suggest concrete Focus Mode durations, Gradual Detox caps, or schedule tweaks when helpful."
                )
            }
        )
    }

    private val nudgeSchema = Schema.obj(
        properties = mapOf(
            "nudgeType" to Schema.enumeration(
                values = listOf("ZONE_WARNING", "FOCUS_PROMPT", "STREAK_BOOST", "DETOX_TIP"),
                description = "Category of well-being nudge"
            ),
            "message" to Schema.string(
                description = "Concise, encouraging 1-2 sentence behavioral nudge under 220 characters"
            )
        )
    )

    private val nudgeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = nudgeSchema
            }
        )
    }

    fun streamCoachReply(
        userQuestion: String,
        history: List<CoachMessage>,
        profile: UserProfile,
        todayMinutes: Int,
        todayZone: ScreenTimeZone,
        topApps: List<AppUsageSummary>,
        rules: List<BlockRule>
    ): Flow<String> = flow {
        val contextSummary = buildString {
            append("REAL-TIME USER TELEMETRY:\n")
            append("- Current Zone: ${todayZone.label} (${todayZone.statusTag})\n")
            append("- Screen Time Today: ${ZoneAndDetoxEngine.formatMinutes(todayMinutes)} (Daily Target: ${ZoneAndDetoxEngine.formatMinutes(profile.targetDailyMinutes)})\n")
            append("- Current Streak: ${profile.currentStreak} days (Best: ${profile.bestStreak} days)\n")
            append("- Total Focus Minutes: ${profile.totalFocusMinutes}m | Blocked Distractions: ${profile.totalBlockedCount}\n")
            if (topApps.isNotEmpty()) {
                append("- Top Apps Today: ")
                append(topApps.take(5).joinToString(", ") { "${it.appName} (${it.foregroundMinutes}m)" })
                append("\n")
            } else {
                append("- Top Apps Today: No foreground usage recorded yet (or Usage Access pending).\n")
            }
            if (rules.isNotEmpty()) {
                append("- Active Rules: ")
                append(rules.filter { it.ruleEnabled }.take(6).joinToString(", ") { "${it.appName} [${it.ruleType}]" })
                append("\n")
            }
        }

        val chatHistory = history.takeLast(8).map { msg ->
            val role = if (msg.role == CoachRole.USER.name) "user" else "model"
            content(role) { text(msg.content) }
        }

        val accumulated = StringBuilder()
        try {
            withTimeout(60_000L) {
                val chat = coachModel.startChat(history = chatHistory)
                val prompt = "$contextSummary\nUSER QUESTION: $userQuestion"
                chat.sendMessageStream(prompt).collect { chunk ->
                    val chunkText = chunk.text.orEmpty()
                    if (chunkText.isNotEmpty()) {
                        accumulated.append(chunkText)
                        emit(accumulated.toString())
                    }
                }
            }
            if (accumulated.isBlank()) {
                throw IllegalStateException("AI Coach returned an empty response.")
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "AI Coach streaming timed out", e)
            throw IllegalStateException("AI Coach timed out after 60 seconds. Please try again.", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "AI Coach inference failed", e)
            throw e
        }
    }

    suspend fun generateSmartNudge(
        todayMinutes: Int,
        todayZone: ScreenTimeZone,
        topApp: AppUsageSummary?,
        streakDays: Int
    ): Result<GeneratedNudge> {
        return try {
            val prompt = buildString {
                append("Create one behavior-aware digital well-being nudge based on real user metrics: ")
                append("Zone=${todayZone.name}, TodayMinutes=$todayMinutes, Streak=$streakDays")
                if (topApp != null) {
                    append(", TopApp=${topApp.appName} (${topApp.foregroundMinutes}m)")
                }
                append(". Keep it actionable, positive, and under 200 characters.")
            }
            val response = withTimeout(45_000L) {
                nudgeModel.generateContent(prompt)
            }
            val raw = response.text ?: throw IllegalStateException("Empty nudge response.")
            val json = JSONObject(raw)
            val type = NudgeType.safeValueOf(json.optString("nudgeType"))
            val message = json.getString("message").take(380)
            Result.success(GeneratedNudge(type = type, message = message))
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Nudge generation timed out", e)
            Result.failure(e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Nudge generation failed", e)
            Result.failure(e)
        }
    }

    companion object {
        private const val TAG = "AiCoachRepo"
    }
}
