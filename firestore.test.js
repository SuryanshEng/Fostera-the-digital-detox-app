const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_123";
const BOB_UID = "bob_456";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: emulatorHost,
      port: emulatorPort,
    },
  });
});

after(async () => {
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

test("Unauthenticated access is denied across all collections", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const past = new Date(Date.now() - 2000);
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("leaderboard").get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice",
      targetDailyMinutes: 120,
      onboardingDone: true,
      nudgesEnabled: true,
      currentStreak: 0,
      bestStreak: 0,
      totalFocusMinutes: 0,
      totalBlockedCount: 0,
      unlockedBadges: [],
      createdAt: past,
      updatedAt: past,
    })
  );
});

test("UserProfile create, partial update, and cross-user isolation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const past = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice",
      targetDailyMinutes: 120,
      onboardingDone: true,
      nudgesEnabled: true,
      currentStreak: 3,
      bestStreak: 5,
      totalFocusMinutes: 90,
      totalBlockedCount: 4,
      unlockedBadges: ["first_focus"],
      createdAt: past,
      updatedAt: past,
    })
  );

  // Valid partial update
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      targetDailyMinutes: 90,
      currentStreak: 4,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject ghost field & future timestamp & immutable createdAt change
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      isAdmin: true,
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      targetDailyMinutes: 100,
      updatedAt: new Date(Date.now() + 60000),
    })
  );

  // Cross-user read/write denied
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).update({
      displayName: "Hijacked",
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("BlockRule CRUD and validation parity", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const past = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("blockRules")
      .doc("rule_1")
      .set({
        userId: ALICE_UID,
        packageName: "com.instagram.android",
        appName: "Instagram",
        ruleType: "GRADUAL_REDUCTION",
        startTimeMinutes: 1320,
        endTimeMinutes: 420,
        dailyLimitMinutes: 45,
        reductionStartMinutes: 60,
        reductionTargetMinutes: 20,
        reductionStepMinutes: 5,
        daysOfWeek: [1, 2, 3, 4, 5],
        ruleEnabled: true,
        createdAt: past,
        updatedAt: past,
      })
  );

  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("blockRules")
      .doc("rule_1")
      .update({
        ruleEnabled: false,
        dailyLimitMinutes: 40,
        updatedAt: new Date(Date.now() - 500),
      })
  );

  // Subcollection list succeeds for owner, fails for other user
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("blockRules").get()
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("blockRules").get()
  );

  // Reject invalid @DocumentId "id" key in body
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("blockRules")
      .doc("rule_2")
      .set({
        id: "rule_2",
        userId: ALICE_UID,
        packageName: "com.youtube",
        appName: "YouTube",
        ruleType: "DAILY_LIMIT",
        startTimeMinutes: 0,
        endTimeMinutes: 1439,
        dailyLimitMinutes: 30,
        reductionStartMinutes: 30,
        reductionTargetMinutes: 30,
        reductionStepMinutes: 0,
        daysOfWeek: [1, 2, 3, 4, 5, 6, 7],
        ruleEnabled: true,
        createdAt: past,
        updatedAt: past,
      })
  );
});

test("DailyProgress, FocusSession terminal state locking, Nudges, and CoachMessages", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const past = new Date(Date.now() - 5000);

  // DailyProgress with optional fields omitted
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("dailyProgress")
      .doc("2026-11-21")
      .set({
        userId: ALICE_UID,
        date: "2026-11-21",
        totalMinutes: 85,
        zone: "GREEN",
        streakDay: 4,
        focusMinutes: 50,
        blockedCount: 3,
        createdAt: past,
        updatedAt: past,
      })
  );

  // FocusSession active -> completed, then terminal lock
  const sessionRef = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("focusSessions")
    .doc("sess_1");

  await assertSucceeds(
    sessionRef.set({
      userId: ALICE_UID,
      title: "Deep Study",
      durationMinutes: 45,
      blockedPackages: ["com.instagram.android"],
      blockedCount: 0,
      status: "ACTIVE",
      startedAtMs: Date.now() - 10000,
      createdAt: past,
      updatedAt: past,
    })
  );

  await assertSucceeds(
    sessionRef.update({
      blockedCount: 2,
      status: "COMPLETED",
      endedAtMs: Date.now(),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Terminal state cannot be modified again
  await assertFails(
    sessionRef.update({
      status: "ACTIVE",
      updatedAt: new Date(Date.now() - 200),
    })
  );

  // Nudge create & actedOn update
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("nudges")
      .doc("nudge_1")
      .set({
        userId: ALICE_UID,
        nudgeType: "ZONE_WARNING",
        message: "You are approaching 2 hours today. Start a 25m Focus Session?",
        actedOn: false,
        dismissed: false,
        createdAt: past,
        updatedAt: past,
      })
  );

  // CoachMessage create (updates blocked)
  const msgRef = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("coachMessages")
    .doc("msg_1");
  await assertSucceeds(
    msgRef.set({
      userId: ALICE_UID,
      role: "USER",
      content: "How can I cut evening scrolling?",
      zoneSnapshot: "BLUE",
      createdAt: past,
      updatedAt: past,
    })
  );
  await assertFails(
    msgRef.update({
      content: "Tampered",
      updatedAt: new Date(Date.now() - 100),
    })
  );
});

test("Leaderboard allows authenticated read, restricts write to owner and bounds score", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const past = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection("leaderboard").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice",
      score: 420,
      streakDays: 6,
      zone: "GREEN",
      focusMinutes: 180,
      createdAt: past,
      updatedAt: past,
    })
  );

  // Signed-in Bob can read leaderboard
  await assertSucceeds(bobDb.collection("leaderboard").get());

  // Bob cannot overwrite Alice's score or forge absurd score
  await assertFails(
    bobDb.collection("leaderboard").doc(ALICE_UID).update({
      score: 10,
      updatedAt: new Date(Date.now() - 100),
    })
  );
  await assertFails(
    bobDb.collection("leaderboard").doc(BOB_UID).set({
      userId: BOB_UID,
      displayName: "Bob",
      score: 999999,
      streakDays: 1,
      zone: "GREEN",
      focusMinutes: 10,
      createdAt: past,
      updatedAt: past,
    })
  );
});

test("AppUsageMetric allows owner create, partial update, date query, and denies cross-user access", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const past = new Date(Date.now() - 5000);
  const docId = "2026-11-21_com_instagram_android";

  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("appUsage")
      .doc(docId)
      .set({
        userId: ALICE_UID,
        date: "2026-11-21",
        packageName: "com.instagram.android",
        appName: "Instagram",
        foregroundMinutes: 24,
        foregroundSeconds: 1455,
        lastUsedAtMs: Date.now() - 1000,
        createdAt: past,
        updatedAt: past,
      })
  );

  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("appUsage")
      .doc(docId)
      .update({
        appName: "Instagram",
        foregroundMinutes: 26,
        foregroundSeconds: 1580,
        lastUsedAtMs: Date.now(),
        updatedAt: new Date(Date.now() - 200),
      })
  );

  // Filtered query by date matching Kotlin repository
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("appUsage")
      .where("date", "==", "2026-11-21")
      .get()
  );

  // Cross-user read & immutable packageName tampering rejected
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("appUsage").get()
  );
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("appUsage")
      .doc(docId)
      .update({
        packageName: "com.other.app",
        updatedAt: new Date(Date.now() - 100),
      })
  );
});

