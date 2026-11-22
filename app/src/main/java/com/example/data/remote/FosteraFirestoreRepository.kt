package com.example.data.remote

import android.content.Context
import com.example.R
import com.example.domain.ZoneAndDetoxEngine
import com.example.domain.model.AppUsageMetric
import com.example.domain.model.AppUsageSummary
import com.example.domain.model.BlockRule
import com.example.domain.model.CoachMessage
import com.example.domain.model.CoachRole
import com.example.domain.model.DailyProgress
import com.example.domain.model.FocusSession
import com.example.domain.model.FocusStatus
import com.example.domain.model.LeaderboardEntry
import com.example.domain.model.Nudge
import com.example.domain.model.NudgeType
import com.example.domain.model.ScreenTimeZone
import com.example.domain.model.UserProfile
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class FosteraFirestoreRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
    }

    private fun <T> safeSnapshotFlow(
        uid: String,
        path: String,
        operationType: OperationType,
        upstream: Flow<T>
    ): Flow<T> = flow {
        require(uid.isNotBlank()) { "Authenticated UID required." }
        emitAll(
            upstream.catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val exceptionToLog = firestoreError ?: (error as? Exception)
                if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                    handleFirestoreError(exceptionToLog, operationType, path)
                }
                throw error
            }
        )
    }

    fun observeUserProfile(uid: String): Flow<UserProfile?> =
        safeSnapshotFlow(
            uid = uid,
            path = "users/$uid",
            operationType = OperationType.GET,
            upstream = db.collection("users").document(uid)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObject(
                        UserProfile::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
        )

    fun observeBlockRules(uid: String): Flow<List<BlockRule>> =
        safeSnapshotFlow(
            uid = uid,
            path = "users/$uid/blockRules",
            operationType = OperationType.LIST,
            upstream = db.collection("users").document(uid).collection("blockRules")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        BlockRule::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
        )

    fun observeFocusSessions(uid: String): Flow<List<FocusSession>> =
        safeSnapshotFlow(
            uid = uid,
            path = "users/$uid/focusSessions",
            operationType = OperationType.LIST,
            upstream = db.collection("users").document(uid).collection("focusSessions")
                .orderBy("startedAtMs", Query.Direction.DESCENDING)
                .limit(20)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        FocusSession::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
        )

    fun observeDailyProgressHistory(uid: String): Flow<List<DailyProgress>> =
        safeSnapshotFlow(
            uid = uid,
            path = "users/$uid/dailyProgress",
            operationType = OperationType.LIST,
            upstream = db.collection("users").document(uid).collection("dailyProgress")
                .orderBy("date", Query.Direction.DESCENDING)
                .limit(21)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        DailyProgress::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
        )

    fun observeNudges(uid: String): Flow<List<Nudge>> =
        safeSnapshotFlow(
            uid = uid,
            path = "users/$uid/nudges",
            operationType = OperationType.LIST,
            upstream = db.collection("users").document(uid).collection("nudges")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(15)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        Nudge::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
        )

    fun observeCoachMessages(uid: String): Flow<List<CoachMessage>> =
        safeSnapshotFlow(
            uid = uid,
            path = "users/$uid/coachMessages",
            operationType = OperationType.LIST,
            upstream = db.collection("users").document(uid).collection("coachMessages")
                .orderBy("createdAt", Query.Direction.ASCENDING)
                .limit(60)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        CoachMessage::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
        )

    fun observeLeaderboard(uid: String): Flow<List<LeaderboardEntry>> =
        safeSnapshotFlow(
            uid = uid,
            path = "leaderboard",
            operationType = OperationType.LIST,
            upstream = db.collection("leaderboard")
                .orderBy("score", Query.Direction.DESCENDING)
                .limit(25)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        LeaderboardEntry::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
        )

    fun observeTodayAppUsage(uid: String, dateKey: String): Flow<List<AppUsageMetric>> =
        safeSnapshotFlow(
            uid = uid,
            path = "users/$uid/appUsage",
            operationType = OperationType.LIST,
            upstream = db.collection("users").document(uid).collection("appUsage")
                .whereEqualTo("date", dateKey)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        AppUsageMetric::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.foregroundSeconds }
                }
        )

    suspend fun upsertDailyAppUsageMetrics(
        uid: String,
        dateKey: String,
        items: List<AppUsageSummary>
    ): Result<Unit> {
        val path = "users/$uid/appUsage"
        if (items.isEmpty()) return Result.success(Unit)
        return try {
            appUsageSyncMutex.withLock {
                val activeUid = requireUserId()
                require(activeUid == uid) { "UID mismatch during appUsage sync." }
                require(DATE_KEY_REGEX.matches(dateKey)) { "Invalid dateKey format." }

                val col = db.collection("users").document(activeUid).collection("appUsage")
                val existingSnap = try {
                    col.whereEqualTo("date", dateKey).get(Source.SERVER).await()
                } catch (_: Exception) {
                    col.whereEqualTo("date", dateKey).get().await()
                }
                val existingById = existingSnap.documents.associateBy { it.id }

                val dedupedByDocId = linkedMapOf<String, AppUsageSummary>()
                for (item in items) {
                    if (dedupedByDocId.size >= 50) break
                    val safePkg = item.packageName.trim().ifBlank { "unknown.app" }.take(160)
                    val sanitizedPkg = safePkg.replace(ID_SANITIZE_REGEX, "_")
                    val docId = "${dateKey}_${sanitizedPkg}".take(128)
                    if (!dedupedByDocId.containsKey(docId)) {
                        dedupedByDocId[docId] = item
                    }
                }

                val batch = db.batch()
                var writeCount = 0
                dedupedByDocId.forEach { (docId, item) ->
                    val docRef = col.document(docId)
                    val safePkg = item.packageName.trim().ifBlank { "unknown.app" }.take(160)
                    val safeApp = item.appName.trim().ifBlank { safePkg }.take(100)
                    val safeMins = item.foregroundMinutes.coerceIn(0, 1440)
                    val safeSecs = item.foregroundSeconds.coerceIn(0, 86400)
                    val safeLastUsed = item.lastUsedTimestampMs.coerceAtLeast(0L)

                    val existingDoc = existingById[docId]
                    if (existingDoc != null) {
                        val prevApp = existingDoc.getString("appName")
                        val prevMins = existingDoc.getLong("foregroundMinutes")?.toInt()
                        val prevSecs = existingDoc.getLong("foregroundSeconds")?.toInt()
                        val prevLast = existingDoc.getLong("lastUsedAtMs")
                        if (prevApp != safeApp ||
                            prevMins != safeMins ||
                            prevSecs != safeSecs ||
                            prevLast != safeLastUsed
                        ) {
                            batch.update(
                                docRef,
                                mapOf(
                                    "appName" to safeApp,
                                    "foregroundMinutes" to safeMins,
                                    "foregroundSeconds" to safeSecs,
                                    "lastUsedAtMs" to safeLastUsed,
                                    "updatedAt" to FieldValue.serverTimestamp()
                                )
                            )
                            writeCount++
                        }
                    } else {
                        batch.set(
                            docRef,
                            mapOf(
                                "userId" to activeUid,
                                "date" to dateKey,
                                "packageName" to safePkg,
                                "appName" to safeApp,
                                "foregroundMinutes" to safeMins,
                                "foregroundSeconds" to safeSecs,
                                "lastUsedAtMs" to safeLastUsed,
                                "createdAt" to FieldValue.serverTimestamp(),
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        )
                        writeCount++
                    }
                }
                if (writeCount > 0) {
                    batch.commit().await()
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun ensureUserProfile(displayNameHint: String?): Result<Unit> {
        val uid = auth.currentUser?.uid
        val path = "users/${uid ?: "unauthenticated"}"
        return try {
            val activeUid = requireUserId()
            val docRef = db.collection("users").document(activeUid)
            val existing = docRef.get().await()
            if (!existing.exists()) {
                val safeName = (displayNameHint?.trim().takeIf { !it.isNullOrBlank() }
                    ?: "Fostera User").take(60)
                val payload = mapOf(
                    "userId" to activeUid,
                    "displayName" to safeName,
                    "targetDailyMinutes" to 120,
                    "onboardingDone" to true,
                    "nudgesEnabled" to true,
                    "currentStreak" to 0,
                    "bestStreak" to 0,
                    "totalFocusMinutes" to 0,
                    "totalBlockedCount" to 0,
                    "unlockedBadges" to emptyList<String>(),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(payload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateUserSettings(
        displayName: String,
        targetDailyMinutes: Int,
        nudgesEnabled: Boolean
    ): Result<Unit> {
        val uidHint = auth.currentUser?.uid ?: "unauthenticated"
        val path = "users/$uidHint"
        return try {
            val uid = requireUserId()
            val safeName = displayName.trim().ifBlank { "Fostera User" }.take(60)
            val safeTarget = targetDailyMinutes.coerceIn(30, 720)
            db.collection("users").document(uid).update(
                mapOf(
                    "displayName" to safeName,
                    "targetDailyMinutes" to safeTarget,
                    "nudgesEnabled" to nudgesEnabled,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun syncTodayMetricsAndLeaderboard(
        profile: UserProfile,
        todayMinutes: Int,
        todayZone: ScreenTimeZone,
        topAppPackage: String?,
        topAppName: String?,
        topAppMinutes: Int?,
        deltaBlockedCount: Int,
        hasGradualRule: Boolean
    ): Result<Unit> {
        val uidHint = auth.currentUser?.uid ?: "unauthenticated"
        val dateKey = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        val progressPath = "users/$uidHint/dailyProgress/$dateKey"
        return try {
            progressSyncMutex.withLock {
                val uid = requireUserId()
                val clampedMinutes = todayMinutes.coerceIn(0, 1440)
                val progressRef = db.collection("users").document(uid)
                    .collection("dailyProgress").document(dateKey)
                val existingProgress = try {
                    progressRef.get(Source.SERVER).await()
                } catch (_: Exception) {
                    progressRef.get().await()
                }

                val prevFocusMins = (existingProgress.getLong("focusMinutes") ?: 0L).toInt()
                val prevBlocked = (existingProgress.getLong("blockedCount") ?: 0L).toInt()
                val newBlockedToday = (prevBlocked + deltaBlockedCount).coerceIn(0, 10_000)

                val withinTarget = clampedMinutes <= profile.targetDailyMinutes
                val streakDay = if (withinTarget) maxOf(1, profile.currentStreak) else 0
                val bestStreak = maxOf(profile.bestStreak, streakDay)
                val newTotalBlocked = (profile.totalBlockedCount + deltaBlockedCount).coerceIn(0, 1_000_000)

                val progressPayload = mutableMapOf<String, Any>(
                    "userId" to uid,
                    "date" to dateKey,
                    "totalMinutes" to clampedMinutes,
                    "zone" to todayZone.name,
                    "streakDay" to streakDay,
                    "focusMinutes" to prevFocusMins,
                    "blockedCount" to newBlockedToday,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (!topAppPackage.isNullOrBlank()) progressPayload["topAppPackage"] = topAppPackage.take(160)
                if (!topAppName.isNullOrBlank()) progressPayload["topAppName"] = topAppName.take(100)
                if (topAppMinutes != null) progressPayload["topAppMinutes"] = topAppMinutes.coerceIn(0, 1440)

                if (existingProgress.exists()) {
                    progressPayload.remove("userId")
                    progressPayload.remove("date")
                    progressRef.update(progressPayload).await()
                } else {
                    progressPayload["createdAt"] = FieldValue.serverTimestamp()
                    progressRef.set(progressPayload).await()
                }

                val badges = ZoneAndDetoxEngine.evaluateUnlockedBadges(
                    streakDays = streakDay,
                    totalFocusMinutes = profile.totalFocusMinutes,
                    totalBlockedCount = newTotalBlocked,
                    hasGradualRule = hasGradualRule,
                    zone = todayZone
                )

                db.collection("users").document(uid).update(
                    mapOf(
                        "currentStreak" to streakDay,
                        "bestStreak" to bestStreak,
                        "totalBlockedCount" to newTotalBlocked,
                        "unlockedBadges" to badges.take(20),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()

                val score = ZoneAndDetoxEngine.calculateFocusScore(
                    streakDays = streakDay,
                    totalFocusMinutes = profile.totalFocusMinutes,
                    zone = todayZone,
                    blockedCount = newTotalBlocked
                )
                val lbRef = db.collection("leaderboard").document(uid)
                val existingLb = try {
                    lbRef.get(Source.SERVER).await()
                } catch (_: Exception) {
                    lbRef.get().await()
                }
                val safeName = profile.displayName.trim().ifBlank { "Fostera User" }.take(60)
                if (existingLb.exists()) {
                    lbRef.update(
                        mapOf(
                            "displayName" to safeName,
                            "score" to score,
                            "streakDays" to streakDay,
                            "zone" to todayZone.name,
                            "focusMinutes" to profile.totalFocusMinutes.coerceIn(0, 100_000),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                } else {
                    lbRef.set(
                        mapOf(
                            "userId" to uid,
                            "displayName" to safeName,
                            "score" to score,
                            "streakDays" to streakDay,
                            "zone" to todayZone.name,
                            "focusMinutes" to profile.totalFocusMinutes.coerceIn(0, 100_000),
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, progressPath)
            Result.failure(e)
        }
    }

    suspend fun saveBlockRule(rule: BlockRule): Result<Unit> {
        val uidHint = auth.currentUser?.uid ?: "unauthenticated"
        val path = "users/$uidHint/blockRules"
        return try {
            val uid = requireUserId()
            val col = db.collection("users").document(uid).collection("blockRules")
            val docRef = if (rule.id.isNotBlank()) col.document(rule.id) else col.document()
            val safeDays = rule.daysOfWeek.filter { it in 1..7 }.distinct().take(7)

            if (rule.id.isNotBlank()) {
                docRef.update(
                    mapOf(
                        "packageName" to rule.packageName.take(160),
                        "appName" to rule.appName.take(100),
                        "ruleType" to rule.ruleType,
                        "startTimeMinutes" to rule.startTimeMinutes.coerceIn(0, 1439),
                        "endTimeMinutes" to rule.endTimeMinutes.coerceIn(0, 1439),
                        "dailyLimitMinutes" to rule.dailyLimitMinutes.coerceIn(1, 720),
                        "reductionStartMinutes" to rule.reductionStartMinutes.coerceIn(1, 720),
                        "reductionTargetMinutes" to rule.reductionTargetMinutes.coerceIn(0, 720),
                        "reductionStepMinutes" to rule.reductionStepMinutes.coerceIn(0, 60),
                        "daysOfWeek" to safeDays,
                        "ruleEnabled" to rule.ruleEnabled,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                docRef.set(
                    mapOf(
                        "userId" to uid,
                        "packageName" to rule.packageName.take(160),
                        "appName" to rule.appName.take(100),
                        "ruleType" to rule.ruleType,
                        "startTimeMinutes" to rule.startTimeMinutes.coerceIn(0, 1439),
                        "endTimeMinutes" to rule.endTimeMinutes.coerceIn(0, 1439),
                        "dailyLimitMinutes" to rule.dailyLimitMinutes.coerceIn(1, 720),
                        "reductionStartMinutes" to rule.reductionStartMinutes.coerceIn(1, 720),
                        "reductionTargetMinutes" to rule.reductionTargetMinutes.coerceIn(0, 720),
                        "reductionStepMinutes" to rule.reductionStepMinutes.coerceIn(0, 60),
                        "daysOfWeek" to safeDays,
                        "ruleEnabled" to rule.ruleEnabled,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun toggleBlockRule(ruleId: String, enabled: Boolean): Result<Unit> {
        val uidHint = auth.currentUser?.uid ?: "unauthenticated"
        val path = "users/$uidHint/blockRules/$ruleId"
        return try {
            val uid = requireUserId()
            require(ruleId.isNotBlank())
            db.collection("users").document(uid).collection("blockRules").document(ruleId)
                .update(
                    mapOf(
                        "ruleEnabled" to enabled,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteBlockRule(ruleId: String): Result<Unit> {
        val uidHint = auth.currentUser?.uid ?: "unauthenticated"
        val path = "users/$uidHint/blockRules/$ruleId"
        return try {
            val uid = requireUserId()
            require(ruleId.isNotBlank())
            db.collection("users").document(uid).collection("blockRules").document(ruleId)
                .delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun startFocusSession(
        title: String,
        durationMinutes: Int,
        blockedPackages: List<String>
    ): Result<FocusSession> {
        val uidHint = auth.currentUser?.uid ?: "unauthenticated"
        val path = "users/$uidHint/focusSessions"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid).collection("focusSessions").document()
            val nowMs = System.currentTimeMillis()
            val safeTitle = title.trim().ifBlank { "Deep Focus" }.take(80)
            val safeDuration = durationMinutes.coerceIn(1, 480)
            val safePackages = blockedPackages.distinct().take(50)

            docRef.set(
                mapOf(
                    "userId" to uid,
                    "title" to safeTitle,
                    "durationMinutes" to safeDuration,
                    "blockedPackages" to safePackages,
                    "blockedCount" to 0,
                    "status" to FocusStatus.ACTIVE.name,
                    "startedAtMs" to nowMs,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            Result.success(
                FocusSession(
                    id = docRef.id,
                    userId = uid,
                    title = safeTitle,
                    durationMinutes = safeDuration,
                    blockedPackages = safePackages,
                    blockedCount = 0,
                    status = FocusStatus.ACTIVE.name,
                    startedAtMs = nowMs
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun finishFocusSession(
        session: FocusSession,
        targetStatus: FocusStatus,
        blockedCount: Int,
        profile: UserProfile
    ): Result<Unit> {
        val uidHint = auth.currentUser?.uid ?: "unauthenticated"
        val path = "users/$uidHint/focusSessions/${session.id}"
        return try {
            val uid = requireUserId()
            require(session.id.isNotBlank())
            val endedAtMs = maxOf(session.startedAtMs, System.currentTimeMillis())
            db.collection("users").document(uid).collection("focusSessions").document(session.id)
                .update(
                    mapOf(
                        "blockedCount" to blockedCount.coerceIn(0, 10_000),
                        "status" to targetStatus.name,
                        "endedAtMs" to endedAtMs,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()

            if (targetStatus == FocusStatus.COMPLETED) {
                val actualMins = (((endedAtMs - session.startedAtMs) / 60_000L).toInt())
                    .coerceIn(1, session.durationMinutes)
                val newTotalFocus = (profile.totalFocusMinutes + actualMins).coerceIn(0, 1_000_000)
                val dateKey = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
                val progressRef = db.collection("users").document(uid)
                    .collection("dailyProgress").document(dateKey)
                val progressSnap = progressRef.get().await()
                if (progressSnap.exists()) {
                    val existingFocus = (progressSnap.getLong("focusMinutes") ?: 0L).toInt()
                    progressRef.update(
                        mapOf(
                            "focusMinutes" to (existingFocus + actualMins).coerceIn(0, 1440),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                }
                db.collection("users").document(uid).update(
                    mapOf(
                        "totalFocusMinutes" to newTotalFocus,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun createNudge(nudgeType: NudgeType, message: String): Result<Unit> {
        val uidHint = auth.currentUser?.uid ?: "unauthenticated"
        val path = "users/$uidHint/nudges"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid).collection("nudges").document()
            docRef.set(
                mapOf(
                    "userId" to uid,
                    "nudgeType" to nudgeType.name,
                    "message" to message.trim().take(400),
                    "actedOn" to false,
                    "dismissed" to false,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateNudgeState(nudgeId: String, actedOn: Boolean, dismissed: Boolean): Result<Unit> {
        val uidHint = auth.currentUser?.uid ?: "unauthenticated"
        val path = "users/$uidHint/nudges/$nudgeId"
        return try {
            val uid = requireUserId()
            require(nudgeId.isNotBlank())
            db.collection("users").document(uid).collection("nudges").document(nudgeId)
                .update(
                    mapOf(
                        "actedOn" to actedOn,
                        "dismissed" to dismissed,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun saveCoachMessage(
        role: CoachRole,
        content: String,
        zoneSnapshot: ScreenTimeZone
    ): Result<Unit> {
        val uidHint = auth.currentUser?.uid ?: "unauthenticated"
        val path = "users/$uidHint/coachMessages"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid).collection("coachMessages").document()
            docRef.set(
                mapOf(
                    "userId" to uid,
                    "role" to role.name,
                    "content" to content.trim().take(8000),
                    "zoneSnapshot" to zoneSnapshot.name,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun clearCoachHistory(): Result<Unit> {
        val uidHint = auth.currentUser?.uid ?: "unauthenticated"
        val path = "users/$uidHint/coachMessages"
        return try {
            val uid = requireUserId()
            val docs = db.collection("users").document(uid).collection("coachMessages").get().await()
            val batch = db.batch()
            docs.documents.forEach { batch.delete(it.reference) }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    companion object {
        private val DATE_KEY_REGEX = Regex("^[0-9]{4}-[0-9]{2}-[0-9]{2}$")
        private val ID_SANITIZE_REGEX = Regex("[^a-zA-Z0-9_\\-]")
        private val appUsageSyncMutex = Mutex()
        private val progressSyncMutex = Mutex()
    }
}
