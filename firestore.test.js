const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_owner_123";
const BOB_UID = "bob_other_456";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function validProductPayload(uid, overrides = {}) {
  const past = new Date(Date.now() - 5000);
  return {
    userId: uid,
    fruitName: "Honeycrisp Apples",
    category: "Orchard",
    unit: "per kg",
    dailyPrice: 3.8,
    stockQty: 25,
    stockStatus: "IN_STOCK",
    notes: "Picked fresh today",
    lastUpdated: "2026-11-30",
    createdAt: past,
    updatedAt: past,
    ...overrides,
  };
}

function validOrderPayload(uid, overrides = {}) {
  const past = new Date(Date.now() - 5000);
  return {
    userId: uid,
    customerName: "Priya Sharma",
    customerPhone: "+15551234567",
    fulfillmentType: "Market Pickup",
    addressOrTime: "Today 5:30 PM",
    notes: "Slightly firm mangoes",
    itemsSummary: "Honeycrisp Apples x2",
    totalAmount: 7.6,
    channel: "Telegram",
    status: "NEW",
    createdAt: past,
    updatedAt: past,
    ...overrides,
  };
}

function validConfigPayload(uid, overrides = {}) {
  const past = new Date(Date.now() - 5000);
  return {
    userId: uid,
    storeName: "Orchard Fresh Market",
    googleSheetUrl: "https://docs.google.com/spreadsheets/d/abc12345678901234/edit",
    sheetTabName: "Products",
    ownerEmail: "owner@orchardfresh.local",
    telegramUsername: "orchardowner",
    telegramBotToken: "",
    telegramChatId: "",
    appsScriptWebhookUrl: "",
    lastSyncedAt: "Cloud-synced daily board",
    currencySymbol: "$",
    createdAt: past,
    updatedAt: past,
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

test("Unauthenticated users are denied reads and writes on all collections", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("products").get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("products").doc("FRT-001").set(validProductPayload(ALICE_UID))
  );
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("orders").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("config").doc("market").get());
});

test("Owner can list empty collections, create, update, and delete products mirroring Kotlin payloads", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const productsCol = aliceDb.collection("users").doc(ALICE_UID).collection("products");

  // Empty subcollection list must succeed
  await assertSucceeds(productsCol.get());

  // Valid create (no @DocumentId productId key in body)
  await assertSucceeds(productsCol.doc("FRT-001").set(validProductPayload(ALICE_UID)));

  // Valid partial stock update (immutable createdAt & userId preserved)
  await assertSucceeds(
    productsCol.doc("FRT-001").update({
      stockQty: 4,
      stockStatus: "LOW_STOCK",
      lastUpdated: "2026-11-30",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject ghost field / @DocumentId field inside body
  await assertFails(
    productsCol.doc("FRT-002").set(validProductPayload(ALICE_UID, { productId: "FRT-002" }))
  );

  // Reject tampered future timestamp
  await assertFails(
    productsCol.doc("FRT-003").set(validProductPayload(ALICE_UID, { createdAt: new Date(Date.now() + 60000) }))
  );

  // Reject immutable createdAt mutation on update
  await assertFails(
    productsCol.doc("FRT-001").update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject invalid category enum
  await assertFails(
    productsCol.doc("FRT-004").set(validProductPayload(ALICE_UID, { category: "Electronics" }))
  );

  // Delete allowed for owner
  await assertSucceeds(productsCol.doc("FRT-001").delete());
});

test("Cross-user isolation blocks Bob from reading or modifying Alice's products, orders, and config", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("users").doc(ALICE_UID).collection("products").doc("FRT-001").set(validProductPayload(ALICE_UID));
    await db.collection("users").doc(ALICE_UID).collection("orders").doc("ORD-001").set(validOrderPayload(ALICE_UID));
    await db.collection("users").doc(ALICE_UID).collection("config").doc("market").set(validConfigPayload(ALICE_UID));
  });

  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("products").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("products").doc("FRT-001").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("products").doc("FRT-001").update({ dailyPrice: 0.01 }));
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("orders").doc("ORD-001").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("config").doc("market").get());
});

test("Orders enforce NEW creation, linear NEW -> READY -> COMPLETED workflow, and terminal COMPLETED lock", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const ordersCol = aliceDb.collection("users").doc(ALICE_UID).collection("orders");

  await assertSucceeds(ordersCol.get());

  // Cannot create directly as COMPLETED
  await assertFails(ordersCol.doc("ORD-BAD").set(validOrderPayload(ALICE_UID, { status: "COMPLETED" })));

  // Valid create as NEW
  await assertSucceeds(ordersCol.doc("ORD-101").set(validOrderPayload(ALICE_UID)));

  // Cannot skip NEW -> COMPLETED
  await assertFails(
    ordersCol.doc("ORD-101").update({ status: "COMPLETED", updatedAt: new Date(Date.now() - 1000) })
  );

  // Valid NEW -> READY
  await assertSucceeds(
    ordersCol.doc("ORD-101").update({ status: "READY", updatedAt: new Date(Date.now() - 1000) })
  );

  // Valid READY -> COMPLETED
  await assertSucceeds(
    ordersCol.doc("ORD-101").update({ status: "COMPLETED", updatedAt: new Date(Date.now() - 500) })
  );

  // Terminal state lock: COMPLETED cannot be modified or deleted
  await assertFails(
    ordersCol.doc("ORD-101").update({ status: "NEW", updatedAt: new Date(Date.now() - 100) })
  );
  await assertFails(ordersCol.doc("ORD-101").delete());
});

test("Market config enforces fixed 'market' doc ID, owner access, and schema validation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const configCol = aliceDb.collection("users").doc(ALICE_UID).collection("config");

  // List forbidden on config collection
  await assertFails(configCol.get());
  // Arbitrary doc ID forbidden
  await assertFails(configCol.doc("other").set(validConfigPayload(ALICE_UID)));

  // Valid create & update on config/market
  await assertSucceeds(configCol.doc("market").set(validConfigPayload(ALICE_UID)));
  await assertSucceeds(
    configCol.doc("market").update({
      ownerEmail: "fresh@orchard.local",
      telegramUsername: "freshmarket",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Shadow update with ghost field rejected
  await assertFails(
    configCol.doc("market").update({
      isAdmin: true,
      updatedAt: new Date(Date.now() - 500),
    })
  );
});
