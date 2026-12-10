const path = require('node:path');
const express = require('express');
const { PLAN_CATALOG, getAdminEmail, isAdminEmail } = require('./plans');
const { AdminStore } = require('./store');

function createApp(options = {}) {
  const app = express();
  const store = options.store || new AdminStore(options);

  app.use(express.json({ limit: '256kb' }));

  // Security headers
  app.use((_req, res, next) => {
    res.setHeader('X-Content-Type-Options', 'nosniff');
    res.setHeader('X-Frame-Options', 'SAMEORIGIN');
    res.setHeader('Referrer-Policy', 'strict-origin-when-cross-origin');
    next();
  });

  function authenticate(req, res, next) {
    const authHeader = req.headers.authorization || '';
    const token = authHeader.startsWith('Bearer ') ? authHeader.slice(7).trim() : '';
    const session = store.verifyToken(token);
    if (!session) {
      return res.status(401).json({ error: 'Authentication required. Please sign in.' });
    }
    req.user = session;
    return next();
  }

  function requireSuperAdmin(req, res, next) {
    if (!req.user || !isAdminEmail(req.user.email)) {
      return res.status(403).json({
        error: `Admin access restricted to ${getAdminEmail()}.`
      });
    }
    return next();
  }

  app.get('/api/health', (_req, res) => {
    res.json({
      ok: true,
      service: 'pocketceo-web-admin',
      adminEmail: getAdminEmail(),
      supabaseConnected: Boolean(store.supabaseAdmin),
      timestamp: new Date().toISOString()
    });
  });

  app.get('/api/plans', (_req, res) => {
    res.json({
      adminEmail: getAdminEmail(),
      plans: Object.values(PLAN_CATALOG)
    });
  });

  app.post('/api/auth/signup', async (req, res) => {
    const { email, password, fullName } = req.body || {};
    const result = await store.signUp({ email, password, fullName });
    if (result.error) {
      return res.status(result.status || 400).json({ error: result.error });
    }
    return res.status(201).json(result);
  });

  app.post('/api/auth/login', async (req, res) => {
    const { email, password } = req.body || {};
    const result = await store.login({ email, password });
    if (result.error) {
      return res.status(result.status || 401).json({ error: result.error });
    }
    return res.status(200).json(result);
  });

  app.get('/api/auth/me', authenticate, async (req, res) => {
    const subscription = await store.getSubscriptionForEmail(req.user.email);
    res.json({
      user: {
        id: req.user.uid,
        email: req.user.email,
        fullName: req.user.fullName,
        isAdmin: isAdminEmail(req.user.email),
        adminEmail: getAdminEmail()
      },
      subscription
    });
  });

  app.get('/api/subscription', authenticate, async (req, res) => {
    const requestedEmail = String(req.query.email || req.user.email).trim().toLowerCase();
    if (requestedEmail !== req.user.email.toLowerCase() && !isAdminEmail(req.user.email)) {
      return res.status(403).json({ error: 'Cannot view another user subscription.' });
    }
    const subscription = await store.getSubscriptionForEmail(requestedEmail);
    return res.json({ subscription });
  });

  app.get('/api/admin/subscriptions', authenticate, requireSuperAdmin, async (_req, res) => {
    const items = await store.listAllSubscriptions();
    res.json({
      adminEmail: getAdminEmail(),
      total: items.length,
      subscriptions: items
    });
  });

  app.post('/api/admin/grant', authenticate, requireSuperAdmin, async (req, res) => {
    const { email, userId, fullName, tier, billingCycle, notes } = req.body || {};
    const result = await store.grantSubscription({
      adminEmail: req.user.email,
      targetEmail: email,
      userId,
      fullName,
      tier,
      billingCycle,
      notes
    });
    if (result.error) {
      return res.status(result.status || 400).json({ error: result.error });
    }
    return res.status(200).json(result);
  });

  app.post('/api/admin/revoke', authenticate, requireSuperAdmin, async (req, res) => {
    const { email, reason } = req.body || {};
    const result = await store.revokeSubscription({
      adminEmail: req.user.email,
      targetEmail: email,
      reason
    });
    if (result.error) {
      return res.status(result.status || 400).json({ error: result.error });
    }
    return res.status(200).json(result);
  });

  app.post('/api/admin/depreciate-expired', authenticate, requireSuperAdmin, async (_req, res) => {
    const sweep = await store.depreciateExpiredSubscriptions();
    res.json({ ok: true, ...sweep });
  });

  const publicDir = path.join(__dirname, '..', 'public');
  app.use(express.static(publicDir));
  app.get('*', (_req, res) => {
    res.sendFile(path.join(publicDir, 'index.html'));
  });

  return { app, store };
}

module.exports = { createApp };
