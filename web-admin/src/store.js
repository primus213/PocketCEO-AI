const fs = require('node:fs');
const path = require('node:path');
const crypto = require('node:crypto');
const { createClient } = require('@supabase/supabase-js');
const {
  VALID_TIERS,
  VALID_CYCLES,
  getAdminEmail,
  isAdminEmail,
  computeExpiryMillis,
  normalizeAndDepreciateGrant
} = require('./plans');

class AdminStore {
  constructor(options = {}) {
    this.dataFilePath =
      options.dataFilePath ||
      process.env.DATA_FILE_PATH ||
      (process.env.VERCEL
        ? '/tmp/pocketceo-admin-store.json'
        : path.join(__dirname, '..', 'data', 'admin-store.json'));

    this.authSecret =
      options.authSecret ||
      process.env.AUTH_SECRET ||
      crypto.randomBytes(32).toString('hex');

    if (!process.env.AUTH_SECRET && !options.authSecret) {
      console.warn(
        '[PocketCEO Web Admin] AUTH_SECRET is not set; using an ephemeral process secret. Set AUTH_SECRET in production.'
      );
    }

    this.supabaseUrl = (process.env.SUPABASE_URL || '').trim();
    this.supabaseAnonKey = (process.env.SUPABASE_ANON_KEY || '').trim();
    this.supabaseServiceKey = (process.env.SUPABASE_SERVICE_ROLE_KEY || '').trim();

    this.supabasePublic =
      this.supabaseUrl && this.supabaseAnonKey
        ? createClient(this.supabaseUrl, this.supabaseAnonKey, {
            auth: { autoRefreshToken: false, persistSession: false }
          })
        : null;

    this.supabaseAdmin =
      this.supabaseUrl && this.supabaseServiceKey
        ? createClient(this.supabaseUrl, this.supabaseServiceKey, {
            auth: { autoRefreshToken: false, persistSession: false }
          })
        : null;

    this.state = this._loadState();
  }

  _loadState() {
    try {
      if (fs.existsSync(this.dataFilePath)) {
        const raw = fs.readFileSync(this.dataFilePath, 'utf8');
        const parsed = JSON.parse(raw);
        return {
          users: parsed.users || {},
          grants: parsed.grants || {}
        };
      }
    } catch (err) {
      console.error('[AdminStore] Failed reading store file, starting clean:', err.message);
    }
    return { users: {}, grants: {} };
  }

  _saveState() {
    try {
      const dir = path.dirname(this.dataFilePath);
      fs.mkdirSync(dir, { recursive: true });
      fs.writeFileSync(this.dataFilePath, JSON.stringify(this.state, null, 2), 'utf8');
    } catch (err) {
      console.warn('[AdminStore] Could not persist to disk:', err.message);
    }
  }

  _hashPassword(password, salt = crypto.randomBytes(16).toString('hex')) {
    const derived = crypto.scryptSync(password, salt, 64).toString('hex');
    return `${salt}:${derived}`;
  }

  _verifyPassword(password, storedHash) {
    if (!storedHash || !storedHash.includes(':')) return false;
    const [salt, keyHex] = storedHash.split(':');
    const derived = crypto.scryptSync(password, salt, 64);
    const keyBuf = Buffer.from(keyHex, 'hex');
    if (derived.length !== keyBuf.length) return false;
    return crypto.timingSafeEqual(derived, keyBuf);
  }

  signToken(user) {
    const payload = {
      uid: user.id,
      email: user.email,
      fullName: user.fullName,
      isAdmin: isAdminEmail(user.email),
      iat: Date.now(),
      exp: Date.now() + 7 * 24 * 60 * 60 * 1000
    };
    const body = Buffer.from(JSON.stringify(payload), 'utf8').toString('base64url');
    const sig = crypto
      .createHmac('sha256', this.authSecret)
      .update(body)
      .digest('base64url');
    return `${body}.${sig}`;
  }

  verifyToken(token) {
    if (!token || typeof token !== 'string' || !token.includes('.')) return null;
    const [body, sig] = token.split('.');
    const expectedSig = crypto
      .createHmac('sha256', this.authSecret)
      .update(body)
      .digest('base64url');

    const sigBuf = Buffer.from(sig);
    const expectedBuf = Buffer.from(expectedSig);
    if (sigBuf.length !== expectedBuf.length) return null;
    if (!crypto.timingSafeEqual(sigBuf, expectedBuf)) return null;

    try {
      const parsed = JSON.parse(Buffer.from(body, 'base64url').toString('utf8'));
      if (!parsed.exp || Date.now() > parsed.exp) return null;
      return parsed;
    } catch {
      return null;
    }
  }

  async signUp({ email, password, fullName = '' }) {
    const normalized = String(email || '').trim().toLowerCase();
    if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(normalized)) {
      return { error: 'Please enter a valid email address.', status: 400 };
    }
    if (!password || String(password).length < 6) {
      return { error: 'Password must be at least 6 characters.', status: 400 };
    }

    let externalUserId = null;
    if (this.supabasePublic) {
      const { data, error } = await this.supabasePublic.auth.signUp({
        email: normalized,
        password: String(password),
        options: { data: { full_name: fullName.trim() } }
      });
      if (error && !/already registered/i.test(error.message || '')) {
        return { error: error.message || 'Supabase sign-up failed.', status: 400 };
      }
      externalUserId = data?.user?.id || null;
    }

    if (this.state.users[normalized]) {
      return { error: 'An account with this email already exists. Please sign in.', status: 409 };
    }

    const userRecord = {
      id: externalUserId || `user_${crypto.randomUUID()}`,
      email: normalized,
      fullName: String(fullName || '').trim() || normalized.split('@')[0],
      passwordHash: this._hashPassword(String(password)),
      createdAtMillis: Date.now()
    };
    this.state.users[normalized] = userRecord;

    if (!this.state.grants[normalized]) {
      this.state.grants[normalized] = {
        email: normalized,
        userId: userRecord.id,
        fullName: userRecord.fullName,
        tier: 'FREE',
        billingCycle: 'MONTHLY',
        startsAtMillis: Date.now(),
        expiresAtMillis: 0,
        status: 'FREE',
        grantedBy: getAdminEmail(),
        notes: 'Initial account registration',
        updatedAtMillis: Date.now()
      };
    }

    this._saveState();
    const token = this.signToken(userRecord);
    return {
      status: 201,
      token,
      user: {
        id: userRecord.id,
        email: userRecord.email,
        fullName: userRecord.fullName,
        isAdmin: isAdminEmail(userRecord.email),
        adminEmail: getAdminEmail()
      }
    };
  }

  async login({ email, password }) {
    const normalized = String(email || '').trim().toLowerCase();
    if (!normalized || !password) {
      return { error: 'Email and password are required.', status: 400 };
    }

    let userRecord = this.state.users[normalized];

    if (this.supabasePublic) {
      const { data, error } = await this.supabasePublic.auth.signInWithPassword({
        email: normalized,
        password: String(password)
      });
      if (!error && data?.user) {
        if (!userRecord) {
          userRecord = {
            id: data.user.id,
            email: normalized,
            fullName: data.user.user_metadata?.full_name || normalized.split('@')[0],
            passwordHash: this._hashPassword(String(password)),
            createdAtMillis: Date.now()
          };
          this.state.users[normalized] = userRecord;
          this._saveState();
        }
        const token = this.signToken(userRecord);
        return {
          status: 200,
          token,
          user: {
            id: userRecord.id,
            email: userRecord.email,
            fullName: userRecord.fullName,
            isAdmin: isAdminEmail(userRecord.email),
            adminEmail: getAdminEmail()
          }
        };
      }
      if (error && !userRecord) {
        return { error: error.message || 'Invalid credentials.', status: 401 };
      }
    }

    if (!userRecord || !this._verifyPassword(String(password), userRecord.passwordHash)) {
      return { error: 'Invalid email or password.', status: 401 };
    }

    const token = this.signToken(userRecord);
    return {
      status: 200,
      token,
      user: {
        id: userRecord.id,
        email: userRecord.email,
        fullName: userRecord.fullName,
        isAdmin: isAdminEmail(userRecord.email),
        adminEmail: getAdminEmail()
      }
    };
  }

  async depreciateExpiredSubscriptions(nowMillis = Date.now()) {
    let changedCount = 0;
    const depreciatedEmails = [];

    for (const key of Object.keys(this.state.grants)) {
      const raw = this.state.grants[key];
      const normalized = normalizeAndDepreciateGrant(raw, nowMillis);
      if (normalized.status === 'EXPIRED_DEPRECIATED' && raw.tier !== 'FREE') {
        this.state.grants[key] = {
          ...raw,
          previousTier: raw.tier,
          tier: 'FREE',
          status: 'EXPIRED_DEPRECIATED',
          depreciatedAtMillis: nowMillis,
          updatedAtMillis: nowMillis
        };
        changedCount += 1;
        depreciatedEmails.push(raw.email);
        await this._syncGrantToSupabase(this.state.grants[key]);
      }
    }

    if (changedCount > 0) {
      this._saveState();
    }

    return { changedCount, depreciatedEmails };
  }

  async getSubscriptionForEmail(email, nowMillis = Date.now()) {
    const normalized = String(email || '').trim().toLowerCase();
    if (!normalized) return null;

    await this.depreciateExpiredSubscriptions(nowMillis);

    let grant = this.state.grants[normalized];

    if (!grant && this.supabaseAdmin) {
      const { data } = await this.supabaseAdmin
        .from('pocketceo_subscriptions')
        .select('*')
        .eq('email', normalized)
        .maybeSingle();

      if (data) {
        grant = {
          email: data.email,
          userId: data.user_id || '',
          fullName: data.full_name || '',
          tier: data.tier || 'FREE',
          billingCycle: data.billing_cycle || 'MONTHLY',
          startsAtMillis: Number(data.starts_at_millis || 0),
          expiresAtMillis: Number(data.expires_at_millis || 0),
          status: data.status || 'ACTIVE',
          grantedBy: data.granted_by || getAdminEmail(),
          notes: data.notes || '',
          updatedAtMillis: Date.now()
        };
        this.state.grants[normalized] = grant;
        this._saveState();
      }
    }

    if (!grant) {
      return normalizeAndDepreciateGrant(
        {
          email: normalized,
          userId: this.state.users[normalized]?.id || '',
          fullName: this.state.users[normalized]?.fullName || '',
          tier: 'FREE',
          billingCycle: 'MONTHLY',
          startsAtMillis: 0,
          expiresAtMillis: 0,
          status: 'FREE',
          grantedBy: getAdminEmail(),
          notes: 'Default free tier',
          updatedAtMillis: nowMillis
        },
        nowMillis
      );
    }

    return normalizeAndDepreciateGrant(grant, nowMillis);
  }

  async listAllSubscriptions(nowMillis = Date.now()) {
    await this.depreciateExpiredSubscriptions(nowMillis);

    if (this.supabaseAdmin) {
      const { data } = await this.supabaseAdmin
        .from('pocketceo_subscriptions')
        .select('*')
        .order('updated_at', { ascending: false });

      if (Array.isArray(data)) {
        for (const row of data) {
          const email = String(row.email || '').trim().toLowerCase();
          if (email) {
            this.state.grants[email] = {
              email,
              userId: row.user_id || this.state.grants[email]?.userId || '',
              fullName: row.full_name || this.state.grants[email]?.fullName || '',
              tier: row.tier || 'FREE',
              billingCycle: row.billing_cycle || 'MONTHLY',
              startsAtMillis: Number(row.starts_at_millis || 0),
              expiresAtMillis: Number(row.expires_at_millis || 0),
              status: row.status || 'ACTIVE',
              grantedBy: row.granted_by || getAdminEmail(),
              notes: row.notes || '',
              updatedAtMillis: Date.now()
            };
          }
        }
        this._saveState();
      }
    }

    await this.depreciateExpiredSubscriptions(nowMillis);

    return Object.values(this.state.grants)
      .map((g) => normalizeAndDepreciateGrant(g, nowMillis))
      .sort((a, b) => (b.updatedAtMillis || 0) - (a.updatedAtMillis || 0));
  }

  async grantSubscription({
    adminEmail,
    targetEmail,
    userId = '',
    fullName = '',
    tier = 'STANDARD',
    billingCycle = 'MONTHLY',
    notes = '',
    nowMillis = Date.now()
  }) {
    if (!isAdminEmail(adminEmail)) {
      return { error: `Forbidden: only ${getAdminEmail()} can grant subscriptions.`, status: 403 };
    }

    const normalizedTarget = String(targetEmail || '').trim().toLowerCase();
    if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(normalizedTarget)) {
      return { error: 'Valid target user email is required.', status: 400 };
    }

    const upperTier = String(tier || 'FREE').trim().toUpperCase();
    const upperCycle = String(billingCycle || 'MONTHLY').trim().toUpperCase();

    if (!VALID_TIERS.includes(upperTier)) {
      return { error: `Invalid tier: ${upperTier}`, status: 400 };
    }
    if (!VALID_CYCLES.includes(upperCycle)) {
      return { error: `Invalid billing cycle: ${upperCycle}`, status: 400 };
    }

    const expiresAtMillis =
      upperTier === 'FREE' ? 0 : computeExpiryMillis(nowMillis, upperCycle);

    const existing = this.state.grants[normalizedTarget] || {};
    const record = {
      email: normalizedTarget,
      userId: String(userId || existing.userId || this.state.users[normalizedTarget]?.id || '').trim(),
      fullName: String(fullName || existing.fullName || this.state.users[normalizedTarget]?.fullName || '').trim(),
      tier: upperTier,
      billingCycle: upperCycle,
      startsAtMillis: nowMillis,
      expiresAtMillis,
      status: upperTier === 'FREE' ? 'FREE' : 'ACTIVE',
      grantedBy: getAdminEmail(),
      notes: String(notes || '').trim(),
      updatedAtMillis: nowMillis
    };

    this.state.grants[normalizedTarget] = record;
    this._saveState();

    const syncResult = await this._syncGrantToSupabase(record);

    return {
      status: 200,
      grant: normalizeAndDepreciateGrant(record, nowMillis),
      supabaseSynced: syncResult
    };
  }

  async revokeSubscription({ adminEmail, targetEmail, reason = 'Revoked by admin', nowMillis = Date.now() }) {
    if (!isAdminEmail(adminEmail)) {
      return { error: `Forbidden: only ${getAdminEmail()} can revoke subscriptions.`, status: 403 };
    }
    const normalizedTarget = String(targetEmail || '').trim().toLowerCase();
    if (!normalizedTarget) {
      return { error: 'Target email is required.', status: 400 };
    }

    const existing = this.state.grants[normalizedTarget] || { email: normalizedTarget };
    const record = {
      ...existing,
      email: normalizedTarget,
      previousTier: existing.tier || 'FREE',
      tier: 'FREE',
      billingCycle: 'MONTHLY',
      startsAtMillis: existing.startsAtMillis || nowMillis,
      expiresAtMillis: nowMillis - 1000,
      status: 'EXPIRED_DEPRECIATED',
      grantedBy: getAdminEmail(),
      notes: String(reason || 'Revoked and depreciated to FREE').trim(),
      updatedAtMillis: nowMillis
    };

    this.state.grants[normalizedTarget] = record;
    this._saveState();
    const syncResult = await this._syncGrantToSupabase(record);

    return {
      status: 200,
      grant: normalizeAndDepreciateGrant(record, nowMillis),
      supabaseSynced: syncResult
    };
  }

  async _syncGrantToSupabase(grant) {
    if (!this.supabaseAdmin) return false;
    try {
      const payload = {
        email: grant.email,
        user_id: grant.userId || null,
        full_name: grant.fullName || '',
        tier: grant.tier,
        billing_cycle: grant.billingCycle,
        starts_at_millis: grant.startsAtMillis || 0,
        expires_at_millis: grant.expiresAtMillis || 0,
        status: grant.status || 'ACTIVE',
        granted_by: getAdminEmail(),
        notes: grant.notes || '',
        updated_at: new Date().toISOString()
      };
      await this.supabaseAdmin
        .from('pocketceo_subscriptions')
        .upsert(payload, { onConflict: 'email' });

      if (grant.userId) {
        await this.supabaseAdmin
          .from('pocketceo_profiles')
          .update({
            subscription_tier: grant.tier,
            updated_at: new Date().toISOString()
          })
          .eq('user_id', grant.userId);
      }
      return true;
    } catch (err) {
      console.warn('[AdminStore] Supabase sync warning:', err.message);
      return false;
    }
  }
}

module.exports = { AdminStore };
