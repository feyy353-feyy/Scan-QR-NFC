const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_santri_admin";
const BOB_UID = "bob_other_admin";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function validSantriPayload(uid, overrides = {}) {
  const now = new Date(Date.now() - 2000);
  return {
    userId: uid,
    nama: "Ahmad Fauzi",
    nis: "2026001",
    kelas: "XII IPA 1 / Asrama Al-Falah",
    qrCode: "",
    nfcUid: "",
    nfcPayload: "",
    nfcTech: "",
    catatan: "",
    sheetRowNumber: 0,
    createdAt: now,
    updatedAt: now,
    ...overrides,
  };
}

function validSheetConfigPayload(uid, overrides = {}) {
  const now = new Date(Date.now() - 2000);
  return {
    userId: uid,
    spreadsheetId: "1BxiMVs0XRA5nFMdKvBdBZjgmUUqptlbs74OgvE2upms",
    spreadsheetTitle: "Daftar Santri 2026",
    sheetName: "Sheet1",
    nameColIndex: 1,
    nisColIndex: 2,
    kelasColIndex: 3,
    qrColIndex: 4,
    nfcUidColIndex: 5,
    nfcPayloadColIndex: 6,
    autoSyncOnScan: true,
    createdAt: now,
    updatedAt: now,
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

test("Unauthenticated user cannot read, list, or write santri or sheetConfig", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection(`users/${ALICE_UID}/santri`).get());
  await assertFails(
    unauthDb.collection(`users/${ALICE_UID}/santri`).doc("santri_1").set(validSantriPayload(ALICE_UID))
  );
  await assertFails(
    unauthDb.collection(`users/${ALICE_UID}/sheetConfig`).doc("active").set(validSheetConfigPayload(ALICE_UID))
  );
});

test("Owner can create, list, update QR/NFC/sheetRow/profile, and delete santri records", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const ref = aliceDb.collection(`users/${ALICE_UID}/santri`).doc("santri_001");

  await assertSucceeds(ref.set(validSantriPayload(ALICE_UID)));
  await assertSucceeds(aliceDb.collection(`users/${ALICE_UID}/santri`).get());

  await assertSucceeds(
    ref.update({
      qrCode: "SANTRI-2026001-AHMAD",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  await assertSucceeds(
    ref.update({
      nfcUid: "04:A2:3F:1B:9C:5E:80",
      nfcPayload: "NIS:2026001",
      nfcTech: "NfcA, MifareUltralight, Ndef",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  await assertSucceeds(
    ref.update({
      sheetRowNumber: 4,
      updatedAt: new Date(Date.now() - 300),
    })
  );

  await assertSucceeds(ref.delete());
});

test("Owner can manage sheetConfig and cross-user access is denied", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const cfgRef = aliceDb.collection(`users/${ALICE_UID}/sheetConfig`).doc("active");

  await assertSucceeds(cfgRef.set(validSheetConfigPayload(ALICE_UID)));
  await assertSucceeds(
    cfgRef.update({
      sheetName: "Santri Putra",
      autoSyncOnScan: false,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Cross-user read/write denied
  await assertFails(bobDb.collection(`users/${ALICE_UID}/sheetConfig`).doc("active").get());
  await assertFails(
    bobDb.collection(`users/${ALICE_UID}/sheetConfig`).doc("active").update({
      autoSyncOnScan: true,
      updatedAt: new Date(Date.now() - 200),
    })
  );

  // Invalid spreadsheetId rejected
  await assertFails(
    aliceDb.collection(`users/${ALICE_UID}/sheetConfig`).doc("bad_id").set(
      validSheetConfigPayload(ALICE_UID, { spreadsheetId: "../etc/passwd" })
    )
  );
});

test("Rejects shadow fields, @DocumentId id key, immutable tampering, and invalid bounds", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();

  await assertFails(
    aliceDb.collection(`users/${ALICE_UID}/santri`).doc("santri_extra_id").set({
      id: "santri_extra_id",
      ...validSantriPayload(ALICE_UID),
    })
  );

  await assertFails(
    aliceDb.collection(`users/${ALICE_UID}/santri`).doc("santri_ghost").set({
      ...validSantriPayload(ALICE_UID),
      isAdmin: true,
    })
  );

  await assertFails(
    aliceDb.collection(`users/${ALICE_UID}/santri`).doc("santri_bad_row").set(
      validSantriPayload(ALICE_UID, { sheetRowNumber: -1 })
    )
  );

  const ref = aliceDb.collection(`users/${ALICE_UID}/santri`).doc("santri_imm");
  await assertSucceeds(ref.set(validSantriPayload(ALICE_UID)));
  await assertFails(
    ref.update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );
});
