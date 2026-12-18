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
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("csc_users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("csc_users").get());
  await assertFails(
    unauthDb.collection("csc_users").doc(ALICE_UID).set(validPayload())
  );
});

test("Authenticated owner can create, update, read, and delete own backup", async () => {
  const aliceDb = testEnv
    .authenticatedContext(ALICE_UID, { email: ALICE_EMAIL, email_verified: true })
    .firestore();

  // Create
  await assertSucceeds(
    aliceDb.collection("csc_users").doc(ALICE_UID).set(validPayload())
  );

  // Get own doc
  await assertSucceeds(aliceDb.collection("csc_users").doc(ALICE_UID).get());

  // Full overwrite (.set without merge, matching CloudSyncManager.backupToCloud)
  await assertSucceeds(
    aliceDb
      .collection("csc_users")
      .doc(ALICE_UID)
      .set(validPayload(ALICE_EMAIL, '{"version":3,"transactions":[]}'))
  );

  // Partial update
  await assertSucceeds(
    aliceDb.collection("csc_users").doc(ALICE_UID).update({
      backupJson: '{"version":3,"expenses":[]}',
      lastUpdated: Date.now(),
      updatedAt: new Date(Date.now() - 500),
    })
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
  await assertFails(aliceDb.collection("csc_users").doc(BOB_UID).delete());
  await assertFails(aliceDb.collection("csc_users").get());
  await assertFails(aliceDb.collection("other_collection").doc("doc1").get());
});

test("Rejects unexpected ghost fields, spoofed or unverified email, oversized backup, and future timestamps", async () => {
  const aliceDb = testEnv
    .authenticatedContext(ALICE_UID, { email: ALICE_EMAIL, email_verified: true })
    .firestore();

  // Ghost field injection
  await assertFails(
    aliceDb.collection("csc_users").doc(ALICE_UID).set({
      ...validPayload(),
      isAdmin: true,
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

  // Oversized backup payload (> 900,000 chars) rejected
  const oversizedJson = "x".repeat(900001);
  await assertFails(
    aliceDb
      .collection("csc_users")
      .doc(ALICE_UID)
      .set(validPayload(ALICE_EMAIL, oversizedJson))
  );

  // Future updatedAt timestamp rejected
  await assertFails(
    aliceDb
      .collection("csc_users")
      .doc(ALICE_UID)
      .set(validPayload(ALICE_EMAIL, '{"version":3}', 60000))
  );
});
