const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_ceo_01";
const BOB_UID = "bob_rival_02";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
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

test("Unauthenticated users cannot read or write any business data", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("transactions").get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("transactions").doc("tx_1").set({
      userId: ALICE_UID,
      title: "Rogue Sale",
      txType: "INCOME",
      category: "Sales",
      amount: 100,
      status: "PAID",
      createdAt: new Date(Date.now() - 1000),
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

test("Cross-user isolation blocks Bob from reading or modifying Alice's data", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const ts = new Date(Date.now() - 5000);
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("products").doc("prod_1").set({
      userId: ALICE_UID,
      name: "Espresso Beans 1kg",
      sku: "ESP-1KG",
      category: "Beverages",
      supplier: "Highland Roasters",
      warehouse: "Harare Hub",
      costPrice: 12.5,
      sellPrice: 24.0,
      stockQty: 40,
      lowStockThreshold: 10,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("products").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("products").doc("prod_1").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("products").doc("prod_1").update({ stockQty: 0 }));
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("products").doc("prod_1").delete());
});

test("Owner CRUD succeeds with valid Kotlin payloads and rejects ghost fields or immutable edits", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 10000);

  // Business Profile
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      businessName: "Traxxion Roastery",
      currencySymbol: "$",
      taxRatePercent: 15.0,
      subscriptionTier: "PRO",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Transaction create + partial update
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("transactions").doc("tx_101").set({
      userId: ALICE_UID,
      title: "Wholesale Order #101",
      txType: "INVOICE",
      category: "B2B",
      amount: 1250.0,
      status: "PENDING",
      counterparty: "Savanna Cafe",
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("transactions").doc("tx_101").update({
      status: "PAID",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject ghost `id` field
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("transactions").doc("tx_102").set({
      id: "tx_102",
      userId: ALICE_UID,
      title: "Bad ID Field",
      txType: "INCOME",
      category: "Sales",
      amount: 50,
      status: "PAID",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Reject immutable createdAt mutation
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("transactions").doc("tx_101").update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject future timestamp
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("customers").doc("cust_1").set({
      userId: ALICE_UID,
      name: "Future Client",
      email: "client@example.com",
      phone: "+26377000000",
      loyaltyPoints: 10,
      totalSpent: 100.0,
      createdAt: new Date(Date.now() + 60000),
      updatedAt: new Date(Date.now() + 60000),
    })
  );

  // Valid customer, employee, alert + empty list query
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("customers").get());
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("employees").doc("emp_1").set({
      userId: ALICE_UID,
      name: "Tariro Moyo",
      role: "Operations Lead",
      salaryMonthly: 1800.0,
      shift: "08:00 - 17:00",
      attendanceStatus: "PRESENT",
      performanceScore: 94,
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("alerts").doc("alert_1").set({
      userId: ALICE_UID,
      title: "Low Stock Alert",
      message: "Arabica 500g is below threshold",
      alertType: "LOW_STOCK",
      readFlag: false,
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("alerts").doc("alert_1").update({
      readFlag: true,
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});
