// A booth without a network: the pair comes from the tested reserve at once, not after Junie's 45-s limit.
// usage: node offline_test.js   (no network and no Junie needed; exits 1 on a failure)
'use strict';
const fs = require('fs'), os = require('os'), path = require('path'), net = require('net'), assert = require('assert');
const work = fs.mkdtempSync(path.join(os.tmpdir(), 'aor-offline-'));
process.env.JUNIE_TOKEN = 'test-token';
for (const k of ['HTTPS_PROXY', 'https_proxy', 'ALL_PROXY', 'all_proxy']) delete process.env[k];
process.env.AOR_NET_HOSTS = 'no-such-host.invalid:443';
// a stand-in junie on the PATH that leaves a mark: offline it must not be started at all
fs.writeFileSync(path.join(work, 'junie'), `#!/bin/sh\ntouch "${work}/asked"\n`, { mode: 0o755 });
process.env.PATH = work + path.delimiter + process.env.PATH;
const lane = require('./lane.js');
const rows = out => fs.readFileSync(path.join(out, 'session.jsonl'), 'utf8').trim().split('\n').map(l => JSON.parse(l).say);

(async () => {
  const srv = net.createServer(() => {}).listen(0, '127.0.0.1'); await new Promise(r => srv.on('listening', r));
  const open = `127.0.0.1:${srv.address().port}`, dead = 'no-such-host.invalid:443';
  assert.strictEqual(await lane.hasNetwork([dead, open]), true, 'one host that answers is a network');
  assert.strictEqual(await lane.hasNetwork([dead, dead]), false, 'no host answers: offline');
  assert.strictEqual(await lane.hasNetwork([dead], 2500, { HTTPS_PROXY: 'http://proxy:3128' }), true, 'behind a proxy Junie is always asked');
  await new Promise(r => srv.close(r));
  assert.strictEqual(await lane.hasNetwork([open]), true, 'a refused connection still means a network');
  const t0 = Date.now(); assert.strictEqual(await lane.hasNetwork(['192.0.2.1:443'], 300), false, 'silence is offline'); assert(Date.now() - t0 < 1500);

  const out = path.join(work, 'next'), cache = path.join(work, 'cache'); fs.cpSync(path.join(__dirname, 'cache'), cache, { recursive: true });
  const t1 = Date.now(), m = await lane.prepare(path.join(__dirname, 'bots/starter.js'), 'No fight yet.', out, 2, cache), secs = (Date.now() - t1) / 1000;
  assert.strictEqual(m.source, 'CACHED'); assert(rows(out).some(s => s.startsWith('no network')), rows(out).join(' | '));
  assert(!rows(out).some(s => s.startsWith('asked Junie'))); assert(!fs.existsSync(path.join(work, 'asked')), 'Junie was started offline');
  assert(secs < 40, `took ${secs} s`);
  fs.rmSync(work, { recursive: true, force: true });
  console.log(`offline_test ok: reserve pair in ${secs.toFixed(1)} s`);
})().catch(e => { console.error(e); process.exit(1); });
