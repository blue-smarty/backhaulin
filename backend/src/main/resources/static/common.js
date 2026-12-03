window.PP = (() => {
  const key = 'backhaulin.session';
  const byId = id => document.getElementById(id);
  const session = {
    get() {
      try { return JSON.parse(sessionStorage.getItem(key) || 'null'); }
      catch (_) { return null; }
    },
    set(value) { sessionStorage.setItem(key, JSON.stringify(value)); },
    clear() { sessionStorage.removeItem(key); }
  };
  const basicAuthorization = (username, password) =>
    `Basic ${btoa(Array.from(new TextEncoder().encode(`${username}:${password}`),
      byte => String.fromCharCode(byte)).join(''))}`;
  const escapeHtml = value => String(value ?? '').replace(/[&<>"']/g, char => ({
    '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;'
  })[char]);
  function setMessage(id, message, kind = '') {
    const element = byId(id);
    element.textContent = message;
    element.className = `form-message ${kind}`;
  }
  function signOut() {
    session.clear();
    window.location.href = '/login.html';
  }
  async function api(path, options = {}) {
    const method = (options.method || 'GET').toUpperCase();
    const headers = new Headers(options.headers || {});
    const current = session.get();
    if (current?.authorization) headers.set('Authorization', current.authorization);
    if (options.body) headers.set('Content-Type', 'application/json');
    if (!['GET', 'HEAD'].includes(method)) {
      const response = await fetch('/api/csrf', { credentials: 'same-origin', cache: 'no-store' });
      if (!response.ok) throw new Error(`Could not obtain security token (HTTP ${response.status}).`);
      headers.set('X-XSRF-TOKEN', (await response.json()).token);
    }
    const response = await fetch(path, { ...options, method, headers, credentials: 'same-origin' });
    if (!response.ok) {
      let message = `Request failed (HTTP ${response.status}).`;
      try { const body = await response.json(); message = body.error || body.message || message; } catch (_) {}
      const error = new Error(message);
      error.status = response.status;
      throw error;
    }
    return response.status === 204 ? null : response.json();
  }
  async function requireRole(roles) {
    if (!session.get()) { window.location.replace('/login.html'); return null; }
    try {
      const identity = await api('/api/auth/me');
      if (!roles.includes(identity.role)) throw new Error('Unsupported account role.');
      return identity;
    } catch (error) {
      if (error.status === 401) { signOut(); return null; }
      throw error;
    }
  }
  return { byId, session, basicAuthorization, escapeHtml, setMessage, signOut, api, requireRole };
})();

window.applySiteConfiguration = configuration => {
  document.querySelectorAll('.brand').forEach(brand => {
    const mark = brand.querySelector('.brand-mark');
    const label = brand.querySelector('span:not(.brand-mark)');
    if (label) label.textContent = configuration.brandName;
    if (mark) {
      mark.replaceChildren();
      if (/^https?:\/\/\S+$/i.test(configuration.logoUrl || '')) {
        const image = document.createElement('img');
        image.src = configuration.logoUrl;
        image.alt = '';
        mark.append(image);
      } else {
        mark.textContent = (configuration.brandName || 'B').trim().charAt(0).toUpperCase();
      }
    }
    brand.setAttribute('aria-label', `${configuration.brandName} home`);
  });
  document.querySelectorAll('[data-site-text]').forEach(element => {
    const value = configuration[element.dataset.siteText];
    if (typeof value === 'string') element.textContent = value;
  });
  if (/^#[0-9a-f]{6}$/i.test(configuration.accentColor || '')) {
    document.documentElement.style.setProperty('--teal', configuration.accentColor);
    document.documentElement.style.setProperty('--teal-dark', configuration.accentColor);
  }
  if (['standard', 'wide', 'narrow'].includes(configuration.layoutWidth)) {
    document.documentElement.dataset.layoutWidth = configuration.layoutWidth;
  }
  document.title = document.title.replace(/^Backhaulin\b/, configuration.brandName);
};

window.siteConfigurationReady = fetch('/api/site-config', { cache: 'no-store' })
  .then(response => {
    if (!response.ok) throw new Error(`Could not load site settings (HTTP ${response.status}).`);
    return response.json();
  })
  .then(configuration => {
    window.applySiteConfiguration(configuration);
    return configuration;
  })
  .catch(error => {
    console.error('Site customization could not be loaded.', error);
    return null;
  });
