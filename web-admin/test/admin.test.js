const test = require('node:test');
const assert = require('node:assert/strict');
const os = require('node:os');
const path = require('node:path');
const fs = require('node:fs');
const { PLAN_CATALOG, DAY_MS, computeExpiryMillis, normalizeAndDepreciateGrant } = require('../src/plans');
const { AdminStore } = require('../src/store');

function tempStore() {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'pocketceo-admin-test-'));
  return new AdminStore({
    dataFilePath: path.join(dir, 'store.json'),
    authSecret: 'test-only-ephemeral-hmac-secret-1234567890'
  });
}

test('subscription catalog matches Standard $58 (save 2%), Pro $180, Premium $300', () => {
  assert.equal(PLAN_CATALOG.FREE.aiDailyLimit, 3);
  assert.equal(PLAN_CATALOG.FREE.aiMonthlyLimit, 18);
  assert.equal(PLAN_CATALOG.FREE.docExportsMonthly, 3);
  assert.equal(PLAN_CATALOG.STANDARD.monthlyPriceUsd, 5);
  assert.equal(PLAN_CATALOG.STANDARD.yearlyPriceUsd, 58);
  assert.equal(PLAN_CATALOG.PRO.yearlyPriceUsd, 15 * 12);
  assert.equal(PLAN_CATALOG.PREMIUM.yearlyPriceUsd, 25 * 12);
  assert.equal(PLAN_CATALOG.ENTERPRISE.maxWorkspaces, -1);
});

test('only traxxiontech@gmail.com can grant subscriptions', async () => {
  const store = tempStore();
  const nonAdminRes = await store.grantSubscription({
    adminEmail: 'intruder@example.com',
    targetEmail: 'client@example.com',
    tier: 'PREMIUM',
    billingCycle: 'MONTHLY'
  });
  assert.equal(nonAdminRes.status, 403);

  const adminRes = await store.grantSubscription({
    adminEmail: 'traxxiontech@gmail.com',
    targetEmail: 'client@example.com',
    tier: 'PRO',
    billingCycle: 'MONTHLY',
    nowMillis: 1_000_000
  });
  assert.equal(adminRes.status, 200);
  assert.equal(adminRes.grant.tier, 'PRO');
  assert.equal(adminRes.grant.status, 'ACTIVE');
  assert.equal(adminRes.grant.expiresAtMillis, computeExpiryMillis(1_000_000, 'MONTHLY'));
});

test('expired subscriptions automatically depreciate back to FREE', async () => {
  const store = tempStore();
  const start = 1_700_000_000_000;
  await store.grantSubscription({
    adminEmail: 'traxxiontech@gmail.com',
    targetEmail: 'founder@company.com',
    tier: 'PREMIUM',
    billingCycle: 'YEARLY',
    nowMillis: start
  });

  // 366 days later -> expired
  const afterExpiry = start + 366 * DAY_MS;
  const sub = await store.getSubscriptionForEmail('founder@company.com', afterExpiry);
  assert.equal(sub.tier, 'FREE');
  assert.equal(sub.status, 'EXPIRED_DEPRECIATED');
  assert.equal(sub.remainingDays, 0);

  const rawCheck = normalizeAndDepreciateGrant(
    { tier: 'STANDARD', billingCycle: 'MONTHLY', expiresAtMillis: start + 30 * DAY_MS },
    start + 31 * DAY_MS
  );
  assert.equal(rawCheck.tier, 'FREE');
  assert.equal(rawCheck.status, 'EXPIRED_DEPRECIATED');
});
