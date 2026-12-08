const assert = require('node:assert/strict');
const fs = require('node:fs');
const Module = require('node:module');
const path = require('node:path');
const test = require('node:test');
const ts = require('typescript');

const filename = path.resolve(__dirname, '../src/api.ts');
const javascript = ts.transpileModule(fs.readFileSync(filename, 'utf8'), {
  compilerOptions: { module: ts.ModuleKind.CommonJS },
}).outputText;
const apiModule = new Module(filename, module);
apiModule.filename = filename;
apiModule.paths = module.paths;
apiModule._compile(javascript, filename);
const { BackhaulinApi } = apiModule.exports;

test('identity requires a supported role and nonempty username', async (t) => {
  const originalFetch = global.fetch;
  t.after(() => { global.fetch = originalFetch; });
  let body = { username: 'driver', name: 'Driver', role: 'COURIER' };
  global.fetch = async () => ({ ok: true, status: 200, json: async () => body });
  const client = new BackhaulinApi('https://example.test', { username: 'driver', password: 'password' });

  assert.deepEqual(await client.getIdentity(), body);
  for (const invalid of [{ role: 'COURIER' }, { username: '', name: '', role: 'CUSTOMER' },
    { username: 'user', name: 'User', role: 'OTHER' }, null]) {
    body = invalid;
    await assert.rejects(client.getIdentity(), /invalid account response/);
  }
});
