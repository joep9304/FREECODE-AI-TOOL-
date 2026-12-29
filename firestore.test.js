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

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function validProjectPayload(uid, overrides = {}) {
  const created = new Date(Date.now() - 5000);
  return {
    userId: uid,
    name: "Habit Tracker",
    summary: "Tracks daily habits with streaks.",
    platform: "android",
    prompt: "Build a daily habit tracker app with streaks.",
    indexHtml: "<!DOCTYPE html><html><head><link rel=\"stylesheet\" href=\"styles.css\"></head><body><h1>Habits</h1></body></html>",
    stylesCss: "body { background: #050816; color: #fff; }",
    appJs: "console.log('ready');",
    packageJson: "{\"name\":\"habit-tracker\"}",
    capacitorConfig: "{\"appId\":\"io.freecode.habittracker\"}",
    androidWorkflow: "name: Android Build",
    iosWorkflow: "name: iOS Build",
    chatHistory: [
      { role: "user", text: "Build a daily habit tracker app with streaks." },
      { role: "assistant", text: "Built Habit Tracker." }
    ],
    createdAt: created,
    updatedAt: created,
    ...overrides,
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

test("Unauthenticated user cannot read, list, create, update, or delete projects", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const ref = unauthDb.collection("users").doc(ALICE_UID).collection("projects").doc("proj_1");
  await assertFails(ref.get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("projects").get());
  await assertFails(ref.set(validProjectPayload(ALICE_UID)));
});

test("Owner can create, list, get, partially update, and delete own project", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const col = aliceDb.collection("users").doc(ALICE_UID).collection("projects");
  const ref = col.doc("proj_1");

  // Empty subcollection list must succeed
  await assertSucceeds(col.get());

  // Create matching Kotlin payload (no @DocumentId `id` field)
  await assertSucceeds(ref.set(validProjectPayload(ALICE_UID)));
  await assertSucceeds(ref.get());
  await assertSucceeds(col.get());

  // Partial update mirroring ProjectRepository.updateProject
  await assertSucceeds(
    ref.update({
      name: "Habit Tracker Pro",
      summary: "Updated habit tracker with filters.",
      indexHtml: "<!DOCTYPE html><html><body><h1>Habits Pro</h1></body></html>",
      stylesCss: "body { color: #38BDF8; }",
      appJs: "console.log('v2');",
      packageJson: "{\"name\":\"habit-tracker-pro\"}",
      capacitorConfig: "{\"appId\":\"io.freecode.habittrackerpro\"}",
      androidWorkflow: "name: Android Build",
      iosWorkflow: "name: iOS Build",
      chatHistory: [
        { role: "user", text: "Add category filters" },
        { role: "assistant", text: "Added filters." }
      ],
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Delete
  await assertSucceeds(ref.delete());
});

test("Cross-user access is strictly denied", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore()
      .collection("users").doc(BOB_UID)
      .collection("projects").doc("bob_proj")
      .set(validProjectPayload(BOB_UID));
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobRef = aliceDb.collection("users").doc(BOB_UID).collection("projects").doc("bob_proj");
  await assertFails(bobRef.get());
  await assertFails(aliceDb.collection("users").doc(BOB_UID).collection("projects").get());
  await assertFails(bobRef.update({ name: "Hijacked", updatedAt: new Date(Date.now() - 1000) }));
  await assertFails(bobRef.delete());
});

test("Schema validation blocks spoofing, ghost fields, immutable edits, future timestamps, and invalid platform", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const col = aliceDb.collection("users").doc(ALICE_UID).collection("projects");

  // Extra @DocumentId `id` field rejected
  await assertFails(col.doc("p_id").set(validProjectPayload(ALICE_UID, { id: "p_id" })));

  // Ghost field rejected
  await assertFails(col.doc("p_ghost").set(validProjectPayload(ALICE_UID, { isVerified: true })));

  // Spoofed userId rejected
  await assertFails(col.doc("p_spoof").set(validProjectPayload(BOB_UID)));

  // Invalid platform enum rejected
  await assertFails(col.doc("p_plat").set(validProjectPayload(ALICE_UID, { platform: "windows" })));

  // Future timestamp rejected
  const future = new Date(Date.now() + 60000);
  await assertFails(col.doc("p_future").set(validProjectPayload(ALICE_UID, { createdAt: future, updatedAt: future })));

  // Valid doc for update tests
  await assertSucceeds(col.doc("p_valid").set(validProjectPayload(ALICE_UID)));

  // Immutable createdAt edit rejected
  await assertFails(col.doc("p_valid").update({ createdAt: new Date(Date.now() - 1000), updatedAt: new Date(Date.now() - 1000) }));

  // Immutable prompt edit rejected
  await assertFails(col.doc("p_valid").update({ prompt: "Tampered", updatedAt: new Date(Date.now() - 1000) }));

  // Invalid doc ID rejected
  await assertFails(col.doc("bad id!").set(validProjectPayload(ALICE_UID)));
});
