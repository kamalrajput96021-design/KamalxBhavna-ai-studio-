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

function validProfilePayload(uid, now) {
  return {
    userId: uid,
    firstName: "Kamal",
    lastName: "Rajput",
    email: "kamal@example.com",
    voiceId: "PUCK",
    orbColor: "EMERALD_PULSE",
    languageId: "AUTO",
    memoryText: "Always reply concisely.",
    screenReadingEnabled: false,
    screenControlEnabled: false,
    heyBhavnaEnabled: true,
    bubbleOnHeyBhavnaEnabled: true,
    callAssistantEnabled: false,
    notificationAccessEnabled: false,
    continuousListeningEnabled: false,
    floatingPanelEnabled: false,
    createdAt: now,
    updatedAt: now,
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

test("Unauthenticated user cannot read or write any user data", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const past = new Date(Date.now() - 2000);
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).set(validProfilePayload(ALICE_UID, past))
  );
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("memories").get()
  );
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("reminders").get()
  );
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("routines").get()
  );
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("chats").get()
  );
});

test("Authenticated owner can create, read, and partially update own profile", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 10000);
  const profileRef = aliceDb.collection("users").doc(ALICE_UID);

  await assertSucceeds(profileRef.set(validProfilePayload(ALICE_UID, created)));
  await assertSucceeds(profileRef.get());

  await assertSucceeds(
    profileRef.update({
      orbColor: "CYBER_NEON",
      voiceId: "KORE",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject immutable createdAt modification
  await assertFails(
    profileRef.update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject ghost field
  await assertFails(
    profileRef.update({
      isAdmin: true,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject invalid enum
  await assertFails(
    profileRef.update({
      orbColor: "INVALID_COLOR",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject future timestamp
  await assertFails(
    profileRef.update({
      firstName: "Future",
      updatedAt: new Date(Date.now() + 60000),
    })
  );

  // Reject non-string email
  await assertFails(
    profileRef.update({
      email: 12345,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Accept supported regional language and service toggles
  await assertSucceeds(
    profileRef.update({
      languageId: "MARWADI",
      continuousListeningEnabled: true,
      floatingPanelEnabled: true,
      updatedAt: new Date(Date.now() - 200),
    })
  );

  // Reject unsupported languageId
  await assertFails(
    profileRef.update({
      languageId: "KLINGON",
      updatedAt: new Date(Date.now() - 100),
    })
  );
});

test("Cross-user access to profile, memories, reminders, routines, and chats is denied", async () => {
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const past = new Date(Date.now() - 10000);

  await assertSucceeds(
    bobDb.collection("users").doc(BOB_UID).set(validProfilePayload(BOB_UID, past))
  );
  await assertSucceeds(
    bobDb
      .collection("users")
      .doc(BOB_UID)
      .collection("memories")
      .doc("mem_1")
      .set({
        userId: BOB_UID,
        content: "The user wants to call me Bhavna",
        source: "assistant",
        createdAt: past,
        updatedAt: past,
      })
  );
  await assertSucceeds(
    bobDb
      .collection("users")
      .doc(BOB_UID)
      .collection("chats")
      .doc("chat_1")
      .set({
        userId: BOB_UID,
        title: "Private Chat",
        lastMessagePreview: "Hi",
        createdAt: past,
        updatedAt: past,
      })
  );

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  await assertFails(aliceDb.collection("users").doc(BOB_UID).get());
  await assertFails(
    aliceDb.collection("users").doc(BOB_UID).update({
      firstName: "Hijacked",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(BOB_UID).collection("memories").get()
  );
  await assertFails(
    aliceDb
      .collection("users")
      .doc(BOB_UID)
      .collection("memories")
      .doc("mem_1")
      .delete()
  );
  await assertFails(
    aliceDb.collection("users").doc(BOB_UID).collection("chats").get()
  );
  await assertFails(
    aliceDb
      .collection("users")
      .doc(BOB_UID)
      .collection("chats")
      .doc("chat_1")
      .collection("messages")
      .get()
  );
});

test("Owner can CRUD memories, reminders, routines, and chats matching Kotlin payloads", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 10000);
  const updated = new Date(Date.now() - 1000);

  // Memories
  const memRef = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("memories")
    .doc("mem_1");
  await assertSucceeds(
    memRef.set({
      userId: ALICE_UID,
      content: "Hello Bhavna",
      source: "assistant",
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("memories").get()
  );
  await assertSucceeds(
    memRef.update({
      content: "Updated memory",
      source: "user",
      updatedAt: updated,
    })
  );
  // Reject @DocumentId "id" key injection
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("memories")
      .doc("mem_2")
      .set({
        id: "mem_2",
        userId: ALICE_UID,
        content: "Bad",
        source: "user",
        createdAt: created,
        updatedAt: created,
      })
  );
  await assertSucceeds(memRef.delete());

  // Reminders
  const remRef = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("reminders")
    .doc("rem_1");
  await assertSucceeds(
    remRef.set({
      userId: ALICE_UID,
      title: "Call mom",
      triggerTimeLabel: "Tonight 8:00 PM",
      completed: false,
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("reminders").get()
  );
  await assertSucceeds(
    remRef.update({
      completed: true,
      updatedAt: updated,
    })
  );
  await assertSucceeds(remRef.delete());

  // Routines
  const routineRef = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("routines")
    .doc("routine_1");
  await assertSucceeds(
    routineRef.set({
      userId: ALICE_UID,
      title: "Good morning",
      steps: ["weather", "memory_dates", "web_search"],
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("routines").get()
  );
  await assertSucceeds(routineRef.delete());

  // Chats & Messages
  const chatRef = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("chats")
    .doc("chat_1");
  await assertSucceeds(
    chatRef.set({
      userId: ALICE_UID,
      title: "Kotlin Help",
      lastMessagePreview: "How does Compose work?",
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("chats").get()
  );
  const msgRef = chatRef.collection("messages").doc("msg_1");
  await assertSucceeds(
    msgRef.set({
      userId: ALICE_UID,
      chatId: "chat_1",
      role: "user",
      text: "Explain this screenshot",
      imageUri: "file:///data/user/0/com.aistudio.bhavna.krmxpt/files/chat_images/img_1.jpg",
      hasImage: true,
      deviceActionNote: "",
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertSucceeds(chatRef.collection("messages").get());
  await assertSucceeds(
    msgRef.update({
      text: "Updated prompt",
      deviceActionNote: "Done",
      updatedAt: updated,
    })
  );
  // Reject invalid role
  await assertFails(
    chatRef.collection("messages").doc("msg_bad").set({
      userId: ALICE_UID,
      chatId: "chat_1",
      role: "system",
      text: "Bad role",
      hasImage: false,
      deviceActionNote: "",
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertSucceeds(msgRef.delete());
  await assertSucceeds(chatRef.delete());
});
