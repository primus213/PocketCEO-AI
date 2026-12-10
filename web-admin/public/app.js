(function () {
  const TOKEN_KEY = 'pocketceo_admin_token';
  let authMode = 'signin';
  let allSubscriptions = [];

  const sessionPill = document.getElementById('sessionPill');
  const authSection = document.getElementById('authSection');
  const portalSection = document.getElementById('portalSection');
  const tabSignIn = document.getElementById('tabSignIn');
  const tabSignUp = document.getElementById('tabSignUp');
  const fullNameWrap = document.getElementById('fullNameWrap');
  const authForm = document.getElementById('authForm');
  const authSubmitBtn = document.getElementById('authSubmitBtn');
  const authFeedback = document.getElementById('authFeedback');
  const roleBadge = document.getElementById('roleBadge');
  const activeUserEmail = document.getElementById('activeUserEmail');
  const myPlanSummary = document.getElementById('myPlanSummary');
  const adminStudio = document.getElementById('adminStudio');
  const planCatalogGrid = document.getElementById('planCatalogGrid');
  const grantForm = document.getElementById('grantForm');
  const grantFeedback = document.getElementById('grantFeedback');
  const accountsTableBody = document.getElementById('accountsTableBody');
  const searchAccounts = document.getElementById('searchAccounts');

  function getToken() {
    return window.localStorage.getItem(TOKEN_KEY) || '';
  }

  function setToken(token) {
    if (token) {
      window.localStorage.setItem(TOKEN_KEY, token);
    } else {
      window.localStorage.removeItem(TOKEN_KEY);
    }
  }

  async function api(url, options = {}) {
    const token = getToken();
    const headers = { 'Content-Type': 'application/json', ...(options.headers || {}) };
    if (token) headers.Authorization = 'Bearer ' + token;

    const response = await fetch(url, { ...options, headers });
    const data = await response.json().catch(() => ({}));
    if (!response.ok) {
      throw new Error(data.error || 'Request failed (' + response.status + ')');
    }
    return data;
  }

  function setAuthMode(mode) {
    authMode = mode;
    tabSignIn.classList.toggle('active', mode === 'signin');
    tabSignUp.classList.toggle('active', mode === 'signup');
    fullNameWrap.classList.toggle('hidden', mode === 'signin');
    authSubmitBtn.textContent = mode === 'signin' ? 'Sign In' : 'Create Account';
    authFeedback.textContent = '';
  }

  tabSignIn.addEventListener('click', () => setAuthMode('signin'));
  tabSignUp.addEventListener('click', () => setAuthMode('signup'));

  authForm.addEventListener('submit', async (e) => {
    e.preventDefault();
    authFeedback.className = 'feedback';
    authFeedback.textContent = 'Authenticating...';

    const email = document.getElementById('authEmail').value.trim();
    const password = document.getElementById('authPassword').value;
    const fullName = document.getElementById('authFullName').value.trim();

    try {
      const endpoint = authMode === 'signin' ? '/api/auth/login' : '/api/auth/signup';
      const body = authMode === 'signin' ? { email, password } : { email, password, fullName };
      const res = await api(endpoint, { method: 'POST', body: JSON.stringify(body) });
      setToken(res.token);
      authFeedback.textContent = '';
      await loadPortal();
    } catch (err) {
      authFeedback.className = 'feedback error';
      authFeedback.textContent = err.message;
    }
  });

  document.getElementById('signOutBtn').addEventListener('click', () => {
    setToken('');
    portalSection.classList.add('hidden');
    authSection.classList.remove('hidden');
    sessionPill.textContent = 'Not signed in';
  });

  document.getElementById('refreshBtn').addEventListener('click', loadPortal);

  grantForm.addEventListener('submit', async (e) => {
    e.preventDefault();
    grantFeedback.className = 'feedback';
    grantFeedback.textContent = 'Applying subscription grant...';
    try {
      const payload = {
        email: document.getElementById('grantEmail').value.trim(),
        userId: document.getElementById('grantUserId').value.trim(),
        fullName: document.getElementById('grantFullName').value.trim(),
        tier: document.getElementById('grantTier').value,
        billingCycle: document.getElementById('grantCycle').value,
        notes: document.getElementById('grantNotes').value.trim()
      };
      const res = await api('/api/admin/grant', {
        method: 'POST',
        body: JSON.stringify(payload)
      });
      grantFeedback.className = 'feedback ok';
      grantFeedback.textContent =
        'Granted ' +
        res.grant.tier +
        ' (' +
        res.grant.billingCycle +
        ') to ' +
        res.grant.email +
        (res.supabaseSynced ? ' & synced to Supabase.' : ' (saved locally; add Supabase service key to push remotely).');
      await loadAdminSubscriptions();
    } catch (err) {
      grantFeedback.className = 'feedback error';
      grantFeedback.textContent = err.message;
    }
  });

  document.getElementById('sweepExpiredBtn').addEventListener('click', async () => {
    grantFeedback.className = 'feedback';
    try {
      const res = await api('/api/admin/depreciate-expired', { method: 'POST' });
      grantFeedback.className = 'feedback ok';
      grantFeedback.textContent =
        'Expiry sweep completed: ' + res.changedCount + ' expired account(s) depreciated to FREE.';
      await loadAdminSubscriptions();
    } catch (err) {
      grantFeedback.className = 'feedback error';
      grantFeedback.textContent = err.message;
    }
  });

  searchAccounts.addEventListener('input', () => renderTable(allSubscriptions));

  function formatDate(ms) {
    if (!ms || ms <= 0) return 'Never expires (Base Free)';
    return new Date(ms).toLocaleDateString(undefined, {
      year: 'numeric',
      month: 'short',
      day: 'numeric'
    });
  }

  function renderPlanCatalog(plans) {
    planCatalogGrid.replaceChildren();
    plans.forEach((p) => {
      const card = document.createElement('div');
      card.className = 'catalog-item';

      const top = document.createElement('div');
      top.className = 'catalog-item-top';
      const title = document.createElement('span');
      title.textContent = p.name;
      const price = document.createElement('span');
      price.textContent =
        p.monthlyPriceUsd === null
          ? 'Custom'
          : p.monthlyPriceUsd === 0
            ? 'Free'
            : '$' + p.monthlyPriceUsd + '/mo • ' + p.yearlyLabel;
      top.append(title, price);

      const sub = document.createElement('div');
      sub.className = 'catalog-item-sub';
      sub.textContent = p.highlight;

      card.append(top, sub);
      planCatalogGrid.appendChild(card);
    });
  }

  function renderMyPlan(sub) {
    myPlanSummary.replaceChildren();
    const left = document.createElement('div');
    const title = document.createElement('strong');
    title.textContent = sub.tier + ' (' + sub.billingCycle + ')';
    const detail = document.createElement('div');
    detail.className = 'catalog-item-sub';
    detail.textContent =
      sub.plan?.highlight +
      (sub.expiresAtMillis > 0 ? ' • Valid until ' + formatDate(sub.expiresAtMillis) : '');
    left.append(title, detail);

    const badge = document.createElement('span');
    badge.className = 'badge' + (sub.status === 'EXPIRED_DEPRECIATED' ? ' expired' : ' admin');
    badge.textContent = sub.status;

    myPlanSummary.append(left, badge);
  }

  function renderTable(list) {
    const q = searchAccounts.value.trim().toLowerCase();
    const filtered = list.filter((item) => {
      if (!q) return true;
      return (
        (item.email || '').toLowerCase().includes(q) ||
        (item.fullName || '').toLowerCase().includes(q) ||
        (item.tier || '').toLowerCase().includes(q)
      );
    });

    accountsTableBody.replaceChildren();
    if (filtered.length === 0) {
      const row = document.createElement('tr');
      const cell = document.createElement('td');
      cell.colSpan = 6;
      cell.textContent = 'No accounts found yet.';
      row.appendChild(cell);
      accountsTableBody.appendChild(row);
      return;
    }

    filtered.forEach((item) => {
      const row = document.createElement('tr');

      const userCell = document.createElement('td');
      const emailStrong = document.createElement('strong');
      emailStrong.textContent = item.email;
      const subName = document.createElement('div');
      subName.className = 'catalog-item-sub';
      subName.textContent = item.fullName || item.userId || 'Pending app sign-in';
      userCell.append(emailStrong, subName);

      const tierCell = document.createElement('td');
      tierCell.textContent = item.tier;

      const cycleCell = document.createElement('td');
      cycleCell.textContent = item.billingCycle || 'MONTHLY';

      const statusCell = document.createElement('td');
      const statusBadge = document.createElement('span');
      statusBadge.className =
        'badge' +
        (item.status === 'EXPIRED_DEPRECIATED' ? ' expired' : item.status === 'ACTIVE' ? ' admin' : '');
      statusBadge.textContent = item.status;
      statusCell.appendChild(statusBadge);

      const expiryCell = document.createElement('td');
      expiryCell.textContent =
        item.expiresAtMillis > 0
          ? formatDate(item.expiresAtMillis) + ' (' + (item.remainingDays || 0) + 'd left)'
          : 'Base Tier';

      const actionCell = document.createElement('td');
      const revokeBtn = document.createElement('button');
      revokeBtn.type = 'button';
      revokeBtn.className = 'btn btn-danger-outline btn-sm';
      revokeBtn.textContent = 'Depreciate to FREE';
      revokeBtn.addEventListener('click', async () => {
        try {
          await api('/api/admin/revoke', {
            method: 'POST',
            body: JSON.stringify({ email: item.email, reason: 'Manual admin depreciation' })
          });
          await loadAdminSubscriptions();
        } catch (err) {
          grantFeedback.className = 'feedback error';
          grantFeedback.textContent = err.message;
        }
      });
      actionCell.appendChild(revokeBtn);

      row.append(userCell, tierCell, cycleCell, statusCell, expiryCell, actionCell);
      accountsTableBody.appendChild(row);
    });
  }

  async function loadAdminSubscriptions() {
    const data = await api('/api/admin/subscriptions');
    allSubscriptions = data.subscriptions || [];
    renderTable(allSubscriptions);
  }

  async function loadPortal() {
    if (!getToken()) return;
    try {
      const [me, catalog] = await Promise.all([api('/api/auth/me'), api('/api/plans')]);
      authSection.classList.add('hidden');
      portalSection.classList.remove('hidden');

      sessionPill.textContent = me.user.email + (me.user.isAdmin ? ' (Admin)' : '');
      activeUserEmail.textContent = me.user.email;
      roleBadge.textContent = me.user.isAdmin ? 'SUPER ADMIN' : 'MEMBER';
      roleBadge.className = 'badge' + (me.user.isAdmin ? ' admin' : '');

      renderMyPlan(me.subscription);
      renderPlanCatalog(catalog.plans || []);

      if (me.user.isAdmin) {
        adminStudio.classList.remove('hidden');
        await loadAdminSubscriptions();
      } else {
        adminStudio.classList.add('hidden');
      }
    } catch (_err) {
      setToken('');
      portalSection.classList.add('hidden');
      authSection.classList.remove('hidden');
      sessionPill.textContent = 'Not signed in';
    }
  }

  loadPortal();
})();
