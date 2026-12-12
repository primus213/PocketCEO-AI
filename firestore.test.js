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
const ADMIN_UID = "admin_traxxion_01";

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
  await assertFails(unauthDb.collection("subscription_grants").doc("alice_at_example.com").get());
});

test("Regular users cannot self-upgrade subscriptionTier or write subscription_grants; only traxxiontech@gmail.com can", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, { email: "alice@example.com" }).firestore();
  const ts = new Date(Date.now() - 5000);

  // Regular user cannot self-create PRO profile
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      businessName: "Alice Hub",
      currencySymbol: "$",
      taxRatePercent: 15.0,
      subscriptionTier: "PRO",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Regular user can create FREE profile
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      ownerName: "Alice Founder",
      email: "alice@example.com",
      businessName: "Alice Hub",
      currencySymbol: "$",
      taxRatePercent: 15.0,
      subscriptionTier: "FREE",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Regular user cannot write subscription_grants
  await assertFails(
    aliceDb.collection("subscription_grants").doc("alice_example_com").set({
      email: "alice@example.com",
      userId: ALICE_UID,
      tier: "PREMIUM",
      billingCycle: "MONTHLY",
      startsAtMillis: Date.now() - 1000,
      expiresAtMillis: Date.now() + 86400000 * 30,
      grantedBy: "traxxiontech@gmail.com",
      updatedAt: ts,
    })
  );

  // Admin traxxiontech@gmail.com CAN grant PREMIUM subscription and read user profile
  const adminDb = testEnv.authenticatedContext(ADMIN_UID, { email: "traxxiontech@gmail.com" }).firestore();
  await assertSucceeds(
    adminDb.collection("subscription_grants").doc("alice_example_com").set({
      email: "alice@example.com",
      userId: ALICE_UID,
      tier: "PREMIUM",
      billingCycle: "MONTHLY",
      startsAtMillis: Date.now() - 1000,
      expiresAtMillis: Date.now() + 86400000 * 30,
      grantedBy: "traxxiontech@gmail.com",
      updatedAt: ts,
    })
  );

  // Alice can read her own grant, Bob cannot
  await assertSucceeds(aliceDb.collection("subscription_grants").doc("alice_example_com").get());
  const bobDb = testEnv.authenticatedContext(BOB_UID, { email: "bob@example.com" }).firestore();
  await assertFails(bobDb.collection("subscription_grants").doc("alice_example_com").get());
});

test("Workspace, Wallet, WalletTodo, and Transaction CRUD enforces ownership", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, { email: "alice@example.com" }).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID, { email: "bob@example.com" }).firestore();
  const created = new Date(Date.now() - 10000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("workspaces").doc("ws_business").set({
      userId: ALICE_UID,
      name: "Business",
      workspaceKind: "BUSINESS",
      categories: "Retail,SaaS",
      maxWallets: 2,
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("wallets").doc("wal_1").set({
      userId: ALICE_UID,
      workspaceId: "ws_business",
      name: "Main Company Wallet",
      walletType: "COMPANY",
      countryCode: "ZW",
      countryName: "Zimbabwe",
      currencyCode: "USD",
      currencySymbol: "$",
      openingCapital: 5000.0,
      openingIncome: 1200.0,
      openingExpenses: 400.0,
      targetReserve: 8000.0,
      closingCycleDays: 30,
      cycleStartMillis: Date.now() - 10000,
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("wallet_todos").doc("todo_1").set({
      userId: ALICE_UID,
      workspaceId: "ws_business",
      walletId: "wal_1",
      weekNumber: 1,
      title: "Audit top 3 expense categories",
      suggestion: "Cap non-essential expenses at 15% of revenue.",
      category: "Finance",
      status: "PENDING",
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("transactions").doc("tx_101").set({
      userId: ALICE_UID,
      walletId: "wal_1",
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
    aliceDb.collection("users").doc(ALICE_UID).collection("chat_messages").doc("msg_1").set({
      userId: ALICE_UID,
      isUser: false,
      roleLabel: "Fin · AI CEO",
      text: "[[PLAN|Growth|pending:Review margins]]",
      createdAtMillis: Date.now() - 5000,
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("chat_messages").doc("msg_1").update({
      text: "[[PLAN|Growth|done:Review margins]]",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("workspaces").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("wallets").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("wallet_todos").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("chat_messages").get());
});
