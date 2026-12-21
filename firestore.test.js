const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_uid_123";
const ALICE_EMAIL = "alice@example.com";
const BOB_UID = "bob_uid_456";
const BOB_EMAIL = "bob@example.com";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function validPayload(email = ALICE_EMAIL, backupJson = '{"version":3}', offsetMs = -1000) {
  return {
    email,
    backupJson,
    lastUpdated: Date.now(),
    updatedAt: new Date(Date.now() + offsetMs),
  };
}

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

test("Unauthenticated user cannot read, list, create, update, or delete backups", async () => {
  await testEnv.withSecurityRulesDisabled(async (context) => {
    await context
      .firestore()
      .collection("csc_users")
      .doc(ALICE_UID)
      .set(validPayload());
  });

  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("csc_users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("csc_users").get());
  await assertFails(
    unauthDb.collection("csc_users").doc(ALICE_UID).set(validPayload())
  );
  await assertFails(
    unauthDb.collection("csc_users").doc(ALICE_UID).update({
      backupJson: '{"version":4}',
      lastUpdated: Date.now(),
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(unauthDb.collection("csc_users").doc(ALICE_UID).delete());
});

test("Authenticated owner can create, update, read, store v4 payload, and delete own backup", async () => {
  const aliceDb = testEnv
    .authenticatedContext(ALICE_UID, { email: ALICE_EMAIL, email_verified: true })
    .firestore();

  // Create
  await assertSucceeds(
    aliceDb.collection("csc_users").doc(ALICE_UID).set(validPayload())
  );

  // Get own doc
  await assertSucceeds(aliceDb.collection("csc_users").doc(ALICE_UID).get());

  // Full overwrite (.set without merge, matching CloudSyncManager.backupToCloud) with v4 payload
  const v4Payload = JSON.stringify({
    version: 4,
    displayName: "Alice Shop",
    monthlyBudget: 25000,
    subLedgers: [{ id: 1, name: "Home" }],
    expenses: [{ date: Date.now(), category: "Groceries", amount: 500, isIncome: false, subLedgerId: 1 }],
    transactions: [],
    templates: [],
  });
  await assertSucceeds(
    aliceDb
      .collection("csc_users")
      .doc(ALICE_UID)
      .set(validPayload(ALICE_EMAIL, v4Payload))
  );

  // Partial update
  await assertSucceeds(
    aliceDb.collection("csc_users").doc(ALICE_UID).update({
      backupJson: '{"version":4,"expenses":[]}',
      lastUpdated: Date.now(),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Exact 900,000-character boundary succeeds
  await assertSucceeds(
    aliceDb
      .collection("csc_users")
      .doc(ALICE_UID)
      .set(validPayload(ALICE_EMAIL, "x".repeat(900000)))
  );

  // Delete own backup
  await assertSucceeds(aliceDb.collection("csc_users").doc(ALICE_UID).delete());
});

test("Cross-user access and collection listing are strictly denied", async () => {
  await testEnv.withSecurityRulesDisabled(async (context) => {
    await context
      .firestore()
      .collection("csc_users")
      .doc(BOB_UID)
      .set(validPayload(BOB_EMAIL));
  });

  const aliceDb = testEnv
    .authenticatedContext(ALICE_UID, { email: ALICE_EMAIL, email_verified: true })
    .firestore();

  await assertFails(aliceDb.collection("csc_users").doc(BOB_UID).get());
  await assertFails(aliceDb.collection("csc_users").doc(BOB_UID).set(validPayload()));
  await assertFails(
    aliceDb.collection("csc_users").doc(BOB_UID).update({
      backupJson: '{"version":4}',
      lastUpdated: Date.now(),
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(aliceDb.collection("csc_users").doc(BOB_UID).delete());
  await assertFails(aliceDb.collection("csc_users").get());
  await assertFails(aliceDb.collection("other_collection").doc("doc1").get());
});

test("Rejects unexpected ghost fields, spoofed or unverified email, oversized/empty backup, invalid types/IDs, and future timestamps", async () => {
  const aliceDb = testEnv
    .authenticatedContext(ALICE_UID, { email: ALICE_EMAIL, email_verified: true })
    .firestore();

  // Ghost field injection on create
  await assertFails(
    aliceDb.collection("csc_users").doc(ALICE_UID).set({
      ...validPayload(),
      isAdmin: true,
    })
  );

  // Create valid doc first for partial-update injection test
  await assertSucceeds(
    aliceDb.collection("csc_users").doc(ALICE_UID).set(validPayload())
  );

  // Ghost field injection on update
  await assertFails(
    aliceDb.collection("csc_users").doc(ALICE_UID).update({
      backupJson: '{"version":4}',
      role: "admin",
    })
  );

  // Email spoofing (claiming another user's email)
  await assertFails(
    aliceDb
      .collection("csc_users")
      .doc(ALICE_UID)
      .set(validPayload("victim@example.com"))
  );

  // Unverified email claim rejected
  const unverifiedAliceDb = testEnv
    .authenticatedContext(ALICE_UID, { email: ALICE_EMAIL, email_verified: false })
    .firestore();
  await assertFails(
    unverifiedAliceDb.collection("csc_users").doc(ALICE_UID).set(validPayload())
  );

  // Missing email_verified claim rejected
  const missingVerifiedAliceDb = testEnv
    .authenticatedContext(ALICE_UID, { email: ALICE_EMAIL })
    .firestore();
  await assertFails(
    missingVerifiedAliceDb.collection("csc_users").doc(ALICE_UID).set(validPayload())
  );

  // Oversized backup payload (> 900,000 chars) rejected
  const oversizedJson = "x".repeat(900001);
  await assertFails(
    aliceDb
      .collection("csc_users")
      .doc(ALICE_UID)
      .set(validPayload(ALICE_EMAIL, oversizedJson))
  );

  // Empty / too-short backupJson rejected
  await assertFails(
    aliceDb.collection("csc_users").doc(ALICE_UID).set(validPayload(ALICE_EMAIL, ""))
  );
  await assertFails(
    aliceDb.collection("csc_users").doc(ALICE_UID).set(validPayload(ALICE_EMAIL, "{"))
  );

  // Invalid lastUpdated rejected
  await assertFails(
    aliceDb.collection("csc_users").doc(ALICE_UID).set({
      ...validPayload(),
      lastUpdated: 0,
    })
  );
  await assertFails(
    aliceDb.collection("csc_users").doc(ALICE_UID).set({
      ...validPayload(),
      lastUpdated: "invalid",
    })
  );

  // Future updatedAt timestamp and wrong type rejected
  await assertFails(
    aliceDb
      .collection("csc_users")
      .doc(ALICE_UID)
      .set(validPayload(ALICE_EMAIL, '{"version":4}', 60000))
  );
  await assertFails(
    aliceDb.collection("csc_users").doc(ALICE_UID).set({
      ...validPayload(),
      updatedAt: "2026-01-01T00:00:00Z",
    })
  );

  // Invalid doc ID rejected
  const badUid = "bad$uid!";
  const badUidDb = testEnv
    .authenticatedContext(badUid, { email: ALICE_EMAIL, email_verified: true })
    .firestore();
  await assertFails(
    badUidDb.collection("csc_users").doc(badUid).set(validPayload())
  );

  // Overly long doc ID (> 128 chars) rejected
  const longUid = "a".repeat(129);
  const longUidDb = testEnv
    .authenticatedContext(longUid, { email: ALICE_EMAIL, email_verified: true })
    .firestore();
  await assertFails(
    longUidDb.collection("csc_users").doc(longUid).set(validPayload())
  );
});
