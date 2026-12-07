const { test } = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

test('dispatcher queue orders oldest reviews and counters first with waiting times', async () => {
  const elements = {};
  const byId = id => elements[id] ||= {
    innerHTML: '', textContent: '', value: '', hidden: false,
    addEventListener() {}, querySelectorAll: () => [], querySelector: () => ({ disabled: false }),
    classList: { toggle() {} }
  };
  const ago = minutes => new Date(Date.now() - minutes * 60000).toISOString();
  const future = new Date(Date.now() + 3600000).toISOString();
  const load = (id, age) => ({ id, origin: id, destination: 'Depot', description: 'Freight',
    pickupAt: future, deliverBy: future, createdAt: ago(age) });
  const data = {
    '/api/preferences': { theme: 'light', layout: 'comfortable' },
    '/api/backhaul/loads/review': [load('new', 10), load('old', 130)],
    '/api/backhaul/loads': [],
    '/api/backhaul/empty-legs': [],
    '/api/backhaul/rate-floors': [],
    '/api/backhaul/trucks': [],
    '/api/backhaul/offers': [
      { id: 'offered', status: 'OFFERED', offeredRate: 10, createdAt: ago(40), expiresAt: future },
      { id: 'counter', status: 'COUNTERED', offeredRate: 10, counterRate: 11,
        createdAt: ago(50), decidedAt: ago(20), expiresAt: future }
    ]
  };
  const pp = {
    byId,
    api: async url => {
      if (!(url in data)) throw new Error(`Unexpected request: ${url}`);
      return data[url];
    },
    requireRole: async () => ({ role: 'DISPATCHER', username: 'dispatcher' }),
    signOut() {}, escapeHtml: value => String(value ?? ''), setMessage() {}
  };
  const source = fs.readFileSync(path.join(__dirname, '../../main/resources/static/backhaul.js'), 'utf8');
  vm.runInNewContext(source, {
    PP: pp, window: {},
    document: { documentElement: { dataset: {} }, body: { classList: { toggle() {} } } },
    console, URLSearchParams
  });
  await new Promise(resolve => setImmediate(resolve));
  assert.ok(byId('pendingReviews').innerHTML.indexOf('old') < byId('pendingReviews').innerHTML.indexOf('new'));
  assert.match(byId('pendingReviews').innerHTML, /Waiting 2 hr 10 min/);
  assert.ok(byId('activeOffers').innerHTML.indexOf('counter') < byId('activeOffers').innerHTML.indexOf('offered'));
  assert.match(byId('activeOffers').innerHTML, /Waiting 20 min/);
});
