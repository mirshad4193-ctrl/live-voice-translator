const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_host_123";
const BOB_UID = "bob_guest_456";
const EVE_UID = "eve_intruder_789";
const ROOM_ID = "K7P9QM";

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

function pastDate(msAgo = 5000) {
  return new Date(Date.now() - msAgo);
}

test("Unauthenticated user cannot read or write call_rooms, candidates, or turns", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("call_rooms").doc(ROOM_ID).get());
  await assertFails(unauthDb.collection("call_rooms").get());
  await assertFails(
    unauthDb.collection("call_rooms").doc(ROOM_ID).set({
      hostUid: ALICE_UID,
      participantUids: [ALICE_UID],
      hostLanguage: "en-US",
      status: "waiting",
      createdAt: pastDate(),
      updatedAt: pastDate(),
    })
  );
});

test("Host creates waiting room, guest joins, SDP signaling succeeds, and ended locks room", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const eveDb = testEnv.authenticatedContext(EVE_UID).firestore();
  const created = pastDate(10000);

  // Host creates room (no @DocumentId `id` field)
  await assertSucceeds(
    aliceDb.collection("call_rooms").doc(ROOM_ID).set({
      hostUid: ALICE_UID,
      participantUids: [ALICE_UID],
      hostLanguage: "en-US",
      status: "waiting",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Guest can fetch waiting room by exact code
  await assertSucceeds(bobDb.collection("call_rooms").doc(ROOM_ID).get());

  // Guest joins room -> status becomes connecting, participantUids has both
  await assertSucceeds(
    bobDb.collection("call_rooms").doc(ROOM_ID).update({
      guestUid: BOB_UID,
      guestLanguage: "es-ES",
      participantUids: [ALICE_UID, BOB_UID],
      status: "connecting",
      updatedAt: pastDate(4000),
    })
  );

  // Intruder cannot read active/connecting room
  await assertFails(eveDb.collection("call_rooms").doc(ROOM_ID).get());

  // Intruder cannot modify room
  await assertFails(
    eveDb.collection("call_rooms").doc(ROOM_ID).update({
      status: "ended",
      updatedAt: pastDate(3000),
    })
  );

  // Host writes SDP offer
  await assertSucceeds(
    aliceDb.collection("call_rooms").doc(ROOM_ID).update({
      offerSdp: "v=0\r\no=- 123 2 IN IP4 127.0.0.1\r\n",
      offerType: "offer",
      updatedAt: pastDate(2500),
    })
  );

  // Guest writes SDP answer and marks active
  await assertSucceeds(
    bobDb.collection("call_rooms").doc(ROOM_ID).update({
      answerSdp: "v=0\r\no=- 456 2 IN IP4 127.0.0.1\r\n",
      answerType: "answer",
      status: "active",
      updatedAt: pastDate(2000),
    })
  );

  // Participant writes ICE candidate and translated turn
  await assertSucceeds(
    aliceDb
      .collection("call_rooms")
      .doc(ROOM_ID)
      .collection("candidates")
      .doc("cand_1")
      .set({
        senderUid: ALICE_UID,
        role: "offer",
        participantUids: [ALICE_UID, BOB_UID],
        sdpMid: "0",
        sdpMLineIndex: 0,
        candidate: "candidate:1 1 udp 2122260223 192.168.1.5 54321 typ host",
        createdAt: pastDate(1500),
      })
  );

  await assertSucceeds(
    aliceDb
      .collection("call_rooms")
      .doc(ROOM_ID)
      .collection("turns")
      .doc("turn_1")
      .set({
        senderUid: ALICE_UID,
        participantUids: [ALICE_UID, BOB_UID],
        sourceLanguage: "en-US",
        targetLanguage: "es-ES",
        originalText: "Hello, how are you?",
        translatedText: "Hola, ¿cómo estás?",
        createdAt: pastDate(1200),
      })
  );

  // Aligned list queries succeed; unfiltered queries fail
  await assertSucceeds(
    aliceDb
      .collection("call_rooms")
      .where("participantUids", "array-contains", ALICE_UID)
      .get()
  );
  await assertFails(aliceDb.collection("call_rooms").get());

  await assertSucceeds(
    bobDb
      .collection("call_rooms")
      .doc(ROOM_ID)
      .collection("turns")
      .where("participantUids", "array-contains", BOB_UID)
      .get()
  );
  await assertFails(
    bobDb.collection("call_rooms").doc(ROOM_ID).collection("turns").get()
  );

  // Intruder cannot write candidate or turn
  await assertFails(
    eveDb
      .collection("call_rooms")
      .doc(ROOM_ID)
      .collection("turns")
      .doc("turn_evil")
      .set({
        senderUid: EVE_UID,
        participantUids: [ALICE_UID, EVE_UID],
        sourceLanguage: "en-US",
        targetLanguage: "es-ES",
        originalText: "Spoof",
        translatedText: "Spoof",
        createdAt: pastDate(1000),
      })
  );

  // Host ends call; terminal state locks subsequent updates
  await assertSucceeds(
    aliceDb.collection("call_rooms").doc(ROOM_ID).update({
      status: "ended",
      updatedAt: pastDate(500),
    })
  );
  await assertFails(
    bobDb.collection("call_rooms").doc(ROOM_ID).update({
      status: "active",
      updatedAt: pastDate(100),
    })
  );
});

test("Rejects shadow fields, @DocumentId key, and future timestamps", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = pastDate(5000);

  // Reject `id` field
  await assertFails(
    aliceDb.collection("call_rooms").doc("ROOM01").set({
      id: "ROOM01",
      hostUid: ALICE_UID,
      participantUids: [ALICE_UID],
      hostLanguage: "en-US",
      status: "waiting",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Reject shadow field
  await assertFails(
    aliceDb.collection("call_rooms").doc("ROOM02").set({
      hostUid: ALICE_UID,
      participantUids: [ALICE_UID],
      hostLanguage: "en-US",
      status: "waiting",
      isAdmin: true,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Reject future timestamp
  await assertFails(
    aliceDb.collection("call_rooms").doc("ROOM03").set({
      hostUid: ALICE_UID,
      participantUids: [ALICE_UID],
      hostLanguage: "en-US",
      status: "waiting",
      createdAt: new Date(Date.now() + 60000),
      updatedAt: new Date(Date.now() + 60000),
    })
  );
});
