const DAY_MS = 24 * 60 * 60 * 1000;

const PLAN_CATALOG = {
  FREE: {
    id: 'FREE',
    name: 'Free',
    monthlyPriceUsd: 0,
    yearlyPriceUsd: 0,
    yearlyLabel: '$0/yr',
    maxWorkspaces: 1,
    aiDailyLimit: 3,
    aiMonthlyLimit: 18,
    docExportsMonthly: 3,
    highlight: '1 workspace • 3 AI chats/day • 18 AI/mo • 3 doc exports/mo'
  },
  STANDARD: {
    id: 'STANDARD',
    name: 'Standard',
    monthlyPriceUsd: 5,
    yearlyPriceUsd: 58,
    yearlyLabel: '$58/yr (Save 2%)',
    maxWorkspaces: 2,
    aiDailyLimit: 5,
    aiMonthlyLimit: 35,
    docExportsMonthly: 9,
    highlight: '2 workspaces • 5 AI chats/day • 35 AI/mo • 9 doc exports/mo'
  },
  PRO: {
    id: 'PRO',
    name: 'Pro',
    monthlyPriceUsd: 15,
    yearlyPriceUsd: 180,
    yearlyLabel: '$180/yr ($15 × 12)',
    maxWorkspaces: 5,
    aiDailyLimit: 10,
    aiMonthlyLimit: 65,
    docExportsMonthly: 18,
    highlight: '5 workspaces • 10 AI chats/day • 65 AI/mo • 18 doc exports/mo'
  },
  PREMIUM: {
    id: 'PREMIUM',
    name: 'Premium',
    monthlyPriceUsd: 25,
    yearlyPriceUsd: 300,
    yearlyLabel: '$300/yr ($25 × 12)',
    maxWorkspaces: 10,
    aiDailyLimit: 20,
    aiMonthlyLimit: 150,
    docExportsMonthly: 28,
    highlight: '10 workspaces • 20 AI chats/day • 150 AI/mo • 28 doc exports/mo'
  },
  ENTERPRISE: {
    id: 'ENTERPRISE',
    name: 'Enterprise',
    monthlyPriceUsd: null,
    yearlyPriceUsd: null,
    yearlyLabel: 'Custom Annual Contract',
    maxWorkspaces: -1,
    aiDailyLimit: -1,
    aiMonthlyLimit: -1,
    docExportsMonthly: 50,
    highlight: 'Unlimited workspaces & AI chats • 50+ doc exports/mo'
  }
};

const VALID_TIERS = Object.keys(PLAN_CATALOG);
const VALID_CYCLES = ['MONTHLY', 'YEARLY'];

function getAdminEmail() {
  return (process.env.ADMIN_EMAIL || 'traxxiontech@gmail.com').trim().toLowerCase();
}

function isAdminEmail(email) {
  if (!email || typeof email !== 'string') return false;
  return email.trim().toLowerCase() === getAdminEmail();
}

function computeExpiryMillis(startsAtMillis, billingCycle) {
  const days = billingCycle === 'YEARLY' ? 365 : 30;
  return startsAtMillis + days * DAY_MS;
}

function normalizeAndDepreciateGrant(grant, nowMillis = Date.now()) {
  if (!grant) return null;
  const copy = { ...grant };
  const tier = VALID_TIERS.includes(copy.tier) ? copy.tier : 'FREE';
  copy.tier = tier;
  copy.plan = PLAN_CATALOG[tier];

  const isExpired =
    tier !== 'FREE' &&
    Number.isFinite(copy.expiresAtMillis) &&
    copy.expiresAtMillis > 0 &&
    nowMillis > copy.expiresAtMillis;

  if (isExpired) {
    copy.previousTier = tier;
    copy.tier = 'FREE';
    copy.plan = PLAN_CATALOG.FREE;
    copy.status = 'EXPIRED_DEPRECIATED';
    copy.depreciatedAtMillis = copy.depreciatedAtMillis || nowMillis;
    copy.remainingDays = 0;
  } else if (tier === 'FREE') {
    copy.status = copy.status === 'EXPIRED_DEPRECIATED' ? 'EXPIRED_DEPRECIATED' : 'FREE';
    copy.remainingDays = 0;
  } else {
    copy.status = 'ACTIVE';
    copy.remainingDays = Math.max(0, Math.ceil((copy.expiresAtMillis - nowMillis) / DAY_MS));
  }

  return copy;
}

module.exports = {
  DAY_MS,
  PLAN_CATALOG,
  VALID_TIERS,
  VALID_CYCLES,
  getAdminEmail,
  isAdminEmail,
  computeExpiryMillis,
  normalizeAndDepreciateGrant
};
