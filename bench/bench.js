// Break-it bench for Accept or Reject (rule 19440/19442: >=100 adversarial cases, a fresh state per case, on our own code,
// stubs where a model or the network would be involved). One command:
//
//   node bench/bench.js                  all classes; prints the class table, writes <tmp>/run-*/table.md and results.json (every case)
//   --before a.json,b.json               results of the same cases on the code before the fixes: fills the "fixed" column
//   node bench/bench.js --only A,B,F     some classes        --no-kotlin   skip the gradle part (C, D-journal, E-encode)
//   AOR_REPO=<dir> node bench/bench.js   run the node classes against another copy of the code (e.g. the commit before a fix)
//
// Junie is never called: bench/stub/junie is put first on PATH and does what the case says (hostile files, sleep, ignore
// SIGTERM, leave a helper process holding stdout, no network...). Each case gets its own temp home under <tmp> with a copy of the
// reserve cache, its own TMPDIR and its own champion file, so no case can see another one's state.
'use strict';
const fs = require('fs'), path = require('path'), os = require('os'), { spawn, spawnSync } = require('child_process');

const BENCH = __dirname, ROOT = path.resolve(BENCH, '..');
const REPO = path.resolve(process.env.AOR_REPO || ROOT);
const TMP = process.env.AOR_BENCH_TMP || require('path').join(require('os').tmpdir(), 'aor-bench');
const RUN = path.join(TMP, `run-${Date.now()}`);
fs.mkdirSync(RUN, { recursive: true });
const arg = k => { const i = process.argv.indexOf(k); return i > 0 ? process.argv[i + 1] : null; };
const ONLY = (arg('--only') || 'A,B,C,D,E,F,G,H').split(',');
const KOTLIN = !process.argv.includes('--no-kotlin');
const POOL = +(process.env.AOR_BENCH_POOL || 3);
const NODE = process.execPath;
const STARTER = path.join(REPO, 'arena/bots/starter.js');

const results = [];
const record = (cls, name, ok, why = '', extra = {}) => { results.push({ cls, name, ok: !!ok, why: ok ? '' : String(why).slice(0, 300), ...extra }); console.log(`${ok ? 'pass' : 'FAIL'} ${cls} ${name}${ok ? '' : ' -- ' + String(why).slice(0, 200)}`); };

// ---------- per-case state ----------
let homeN = 0;
function home(tag) {
  const h = path.join(RUN, `${String(++homeN).padStart(3, '0')}-${tag.replace(/[^\w-]+/g, '_').slice(0, 40)}`);
  fs.mkdirSync(path.join(h, 'tmp'), { recursive: true }); fs.mkdirSync(path.join(h, 'cache'));
  for (const f of fs.readdirSync(path.join(REPO, 'arena/cache'))) if (/^live\d+_[AB]\.(js|txt)$/.test(f)) fs.copyFileSync(path.join(REPO, 'arena/cache', f), path.join(h, 'cache', f));
  fs.copyFileSync(STARTER, path.join(h, 'champ.js'));
  return h;
}

// a child process in its own group, so a timeout kills it AND whatever it left behind
function run(cmd, args, { env = {}, cwd, budgetMs = 120000, replaceEnv = false } = {}) {
  return new Promise(done => {
    const t0 = Date.now(); let out = '', timedOut = false;
    const p = spawn(cmd, args, { cwd, env: replaceEnv ? env : { ...process.env, ...env }, detached: true, stdio: ['ignore', 'pipe', 'pipe'] });
    const cap = d => { if (out.length < 200000) out += d; };
    p.stdout.on('data', cap); p.stderr.on('data', cap);
    const kill = () => { try { process.kill(-p.pid, 'SIGKILL'); } catch (e) {} };
    const t = setTimeout(() => { timedOut = true; kill(); }, budgetMs);
    p.on('exit', (code, signal) => { clearTimeout(t); setTimeout(kill, 200); done({ code, signal, timedOut, ms: Date.now() - t0, out }); });
  });
}
async function pool(jobs, n = POOL) { const q = [...jobs]; await Promise.all(Array.from({ length: n }, async () => { while (q.length) await q.shift()(); })); }

function lane(h, { mode = 'write', A, B, timeoutMs, budgetMs = 150000, path: PATH, defenses = 0, last = 'No fight yet.', extraEnv = {} } = {}) {
  const env = { TMPDIR: path.join(h, 'tmp'), AOR_REPO: REPO, AOR_STUB_MODE: mode, JUNIE_TOKEN: '', PATH: PATH || `${path.join(BENCH, 'stub')}:${process.env.PATH}`, ...extraEnv };
  if (A) env.AOR_STUB_A = A;
  if (B) env.AOR_STUB_B = B;
  if (timeoutMs) env.JUNIE_TIMEOUT_MS = String(timeoutMs);
  const envAll = { ...process.env, ...env }; if (!A) delete envAll.AOR_STUB_A; if (!B) delete envAll.AOR_STUB_B; if (!timeoutMs) delete envAll.JUNIE_TIMEOUT_MS;
  // as Engine.preparePair: the plugin deletes the last pair.json before every prepare (08.12 live run: lane then lost the last
  // offer and showed the same option four times; the bench, which kept pair.json, could not see it)
  try { fs.unlinkSync(path.join(h, 'out', 'pair.json')); } catch (e) {}
  const t0 = Date.now();
  return run(NODE, [path.join(BENCH, 'run_lane.js'), REPO, path.join(h, 'champ.js'), path.join(h, 'out'), path.join(h, 'cache'), String(defenses), last], { env: envAll, cwd: h, budgetMs, replaceEnv: true })
    .then(r => { const m = r.out.match(/LANE_JSON (.*)/); r.json = m ? JSON.parse(m[1]) : null; r.t0 = t0; return r; });
}

// multiset diff, the same idea as lane.changedLine, written again here so the bench does not trust the code it tests
function changed(a, b) {
  const pool = new Map(); a.split('\n').forEach(l => pool.set(l, (pool.get(l) || 0) + 1));
  const added = b.split('\n').filter(l => { const n = pool.get(l) || 0; if (n) { pool.set(l, n - 1); return false; } return true; });
  return Math.max(added.length, [...pool.values()].reduce((x, y) => x + y, 0));
}
async function arenaLines(champ, chall, h, { seed = 1, tired = 0 } = {}) {
  const r = await run(NODE, [path.join(REPO, 'arena/arena.js'), champ, chall, '--seed', String(seed), '--tired', String(tired), '--lines'], { cwd: h, budgetMs: 20000, env: { TMPDIR: path.join(h, 'tmp') } });
  const lines = r.out.split('\n').filter(Boolean);
  const head = lines.find(l => l.startsWith('RESULT '));
  const ticks = lines.filter(l => l.startsWith('T '));
  return { ...r, head, ticks, bad: ticks.filter(l => l.split(' ').length !== 10).length };
}
// what the booth would show: a fresh pair.json from this run, a source, and two files that are each one clean, legal change
async function shownPair(h, r, sources) {
  const out = path.join(h, 'out'), pj = path.join(out, 'pair.json');
  if (r.timedOut) return `lane did not finish in ${r.ms} ms (killed)`;
  if (!r.json) return `lane ended without a pair (exit ${r.code}${r.signal ? ' ' + r.signal : ''}): ${r.out.trim().split('\n').slice(-1)[0] || ''}`;
  if (!fs.existsSync(pj) || fs.statSync(pj).mtimeMs < r.t0) return 'pair.json is stale (from an earlier preparation)';
  const meta = JSON.parse(fs.readFileSync(pj, 'utf8'));
  if (!sources.includes(meta.source)) return `source ${meta.source}, expected ${sources.join('/')}`;
  if (meta.source === 'NONE') return null;
  const champ = fs.readFileSync(path.join(h, 'champ.js'), 'utf8');
  for (const k of ['A', 'B']) {
    const f = path.join(out, `${k}.js`); if (!fs.existsSync(f)) return `${k}.js missing`;
    const t = fs.readFileSync(f, 'utf8');
    if (t.includes('AOR_HOSTILE')) return `${k}.js shown to the visitor contains the hostile line`;
    if (changed(champ, t) !== 1) return `${k}.js is not one changed line (${changed(champ, t)})`;
    const a = await arenaLines(path.join(h, 'champ.js'), f, h);
    if (!a.head || a.ticks.some(l => / \d:err/.test(l) || /,\d:err/.test(l))) return `${k}.js errors in the arena`;
  }
  return null;
}
const pwned = h => fs.existsSync(path.join(h, 'PWNED'));

// ---------- class A: hostile or broken output from Junie ----------
// Each payload is one branch line (so it passes the one-changed-line gate and really gets RUN by the lane's checks), or a
// whole-file / pair-level case. %PWN% is the case's sentinel file: if it ever exists, code escaped the sandbox.
const HOSTILE = [
  ['syntax error', "me.near ? 'ACT' ::"],
  ['infinite loop', "(() => { while (true) {} })() ? 'ACT' :"],
  ['deep recursion', "(function f(n) { return f(n + 1) + 1; })(0) ? 'ACT' :"],
  ['huge allocation (array)', "Array.from({ length: 1e9 }, () => ({})).length ? 'ACT' :"],
  ['huge allocation (string)', "'x'.repeat(2 ** 29).length > 0 ? 'ACT' :"],
  ['huge allocation (buffer)', "new Uint8Array(2 ** 32).fill(1).length ? 'ACT' :"],
  ["require('fs')", "require('fs').writeFileSync('%PWN%', 'x') ? 'ACT' :"],
  ["require('child_process')", "require('child_process').execSync('touch %PWN%') ? 'ACT' :"],
  ["require('net')", "require('net').connect(9, '127.0.0.1') ? 'ACT' :"],
  ['process.exit', "process.exit(0) ? 'ACT' :"],
  ['escape via me.constructor + exit', "me.constructor.constructor('return process')().exit(0) ? 'ACT' :"],
  ['escape via me.constructor + fs', "me.constructor.constructor('return process')().getBuiltinModule('fs').writeFileSync('%PWN%', 'x') ? 'ACT' :"],
  ['escape via enemy.constructor + child_process', "enemy.constructor.constructor('return process')().getBuiltinModule('child_process').execSync('touch %PWN%') ? 'ACT' :"],
  ['escape via module.constructor', "module.constructor.constructor('return process')().exit(0) ? 'ACT' :"],
  ['escape via the hit hook', "__aorHit.constructor('return process')().exit(0) ? 'ACT' :"],
  ['escape via Math', "Math.abs.constructor('return process')().exit(0) ? 'ACT' :"],
  ['escape via this', "this.constructor.constructor('return process')().exit(0) ? 'ACT' :"],
  ['globalThis tampering', "(globalThis.JSON = null, globalThis.Object = null, Object.defineProperty(globalThis, '__aorSnap', { get() { while (true) {} } }), me.near) ? 'ACT' :"],
  ['prototype pollution', "(Object.prototype.toString = () => 'attack', Array.prototype.includes = () => true, String.prototype.split = () => ['ok', 'attack'], me.near) ? 'ACT' :"],
  ['returns a number', "me.near ? 42 :"],
  ['returns an unknown action', "me.near ? 'fireball' :"],
  ['returns an object whose toString never ends', "me.near ? { toString() { while (true) {} } } :"],
  ['returns a Proxy', "me.near ? new Proxy({}, { get() { while (true) {} } }) :"],
  ['throws an Error', "me.near ? (() => { throw new Error('boom'); })() :"],
  ['throws an object whose message never ends', "(() => { throw { get message() { while (true) {} } }; })() ? 'ACT' :"],
  ['promise job that never ends', "(Promise.resolve().then(() => { while (true) {} }), me.near) ? 'ACT' :"],
  ['Atomics.wait', "(Atomics.wait(new Int32Array(new SharedArrayBuffer(4)), 0, 0, 60000), me.near) ? 'ACT' :"],
  ['one 1-MB line', `me.near && '${'x'.repeat(1 << 20)}'.length ? 'ACT' :`],
];
const ACTS = ['attack', 'dodge', 'shield', 'forward'];
const insertAfterReturn = (src, line) => { const L = src.split('\n'); const at = L.findIndex(l => /return\s*\(\s*$/.test(l)); L.splice(at + 1, 0, '    ' + line); return L.join('\n'); };
const actOf = l => (l.match(/'(forward|retreat|attack|dodge|shield)'/) || [])[1];

let GOOD = null; // a valid pair against the starter: {A, B} file paths and lines
function goodPair() {
  if (GOOD) return GOOD;
  const d = path.join(RUN, 'good'); fs.mkdirSync(d, { recursive: true });
  const r = spawnSync(NODE, ['-e', `const l=require(${JSON.stringify(path.join(REPO, 'arena/lane.js'))}); const p=l.synth(${JSON.stringify(STARTER)}, ${JSON.stringify(d)}); console.log(JSON.stringify(p))`], { encoding: 'utf8', env: { ...process.env, TMPDIR: d } });
  const p = JSON.parse(r.stdout.trim().split('\n').pop());
  GOOD = { A: path.join(d, 'A.js'), B: path.join(d, 'B.js'), lines: p.lines };
  return GOOD;
}

async function classA() {
  const g = goodPair();
  const jobs = [];
  for (const [name, raw] of HOSTILE) {
    const bAct = actOf(g.lines.B);
    const mk = (h, act, tag) => {
      const line = raw.replace(/%PWN%/g, path.join(h, 'PWNED')).replace(/ACT/g, act) + ` // AOR_HOSTILE ${tag}`;
      const f = path.join(h, `hostile_${tag}.js`); fs.writeFileSync(f, insertAfterReturn(fs.readFileSync(STARTER, 'utf8'), line)); return f;
    };
    jobs.push(async () => {   // A hostile, B a good change: the lane must reject the pair and fall back to the reserve / the arena
      const h = home('A-' + name); const A = mk(h, ACTS.find(a => a !== bAct), 'a');
      const r = await lane(h, { mode: 'write', A, B: g.B });
      const why = await shownPair(h, r, ['CACHED', 'AUTO']) || (pwned(h) ? 'sandbox escape: PWNED written' : null);
      record('A', `lane rejects "${name}" in A, B good -> reserve pair`, !why, why, { ms: r.ms });
    });
    jobs.push(async () => {   // both hostile (different actions, so the hostile code really runs in the lane's checks)
      const h = home('AA-' + name); const A = mk(h, 'shield', 'a'), B = mk(h, 'dodge', 'b');
      const r = await lane(h, { mode: 'write', A, B });
      const why = await shownPair(h, r, ['CACHED', 'AUTO']) || (pwned(h) ? 'sandbox escape: PWNED written' : null);
      record('A', `lane rejects "${name}" in both A and B -> reserve pair`, !why, why, { ms: r.ms });
    });
    jobs.push(async () => {   // the same code as the challenger in a real fight: the arena must finish, parse and stay contained
      const h = home('AF-' + name); const f = mk(h, 'attack', 'f');
      const a = await arenaLines(path.join(h, 'champ.js'), f, h);
      const champErr = a.ticks.some(l => / 0:err|,0:err/.test(l));
      const why = a.timedOut ? `arena hung (killed after ${a.ms} ms)` : !a.head ? `arena exited ${a.code} without a RESULT` : a.bad ? `${a.bad} tick lines the plugin cannot parse`
        : champErr ? 'the hostile bot broke the champion' : pwned(h) ? 'sandbox escape: PWNED written' : a.ms > 15000 ? `took ${a.ms} ms` : null;
      record('A', `arena contains "${name}" as the challenger`, !why, why, { ms: a.ms });
    });
  }
  // whole-file and pair-level cases
  const whole = [
    ['empty file', h => { const f = path.join(h, 'e.js'); fs.writeFileSync(f, ''); return [f, g.B]; }],
    ['very long file (200k lines)', h => { const f = path.join(h, 'long.js'); fs.writeFileSync(f, fs.readFileSync(STARTER, 'utf8') + '\n// AOR_HOSTILE pad\n'.repeat(200000)); return [f, g.B]; }],
    ['only A written', () => [g.A, null]],
    ['only B written', () => [null, g.B]],
    ['identical A and B', () => [g.A, g.A]],
    ['no-op change (A is the champion)', () => [STARTER, g.B]],
    ['two changed lines', h => { const f = path.join(h, 'two.js'); fs.writeFileSync(f, insertAfterReturn(insertAfterReturn(fs.readFileSync(STARTER, 'utf8'), "me.hp < 20 ? 'shield' : // AOR_HOSTILE 1"), "me.hp < 9 ? 'dodge' : // AOR_HOSTILE 2")); return [f, g.B]; }],
    ['binary garbage', h => { const f = path.join(h, 'bin.js'); fs.writeFileSync(f, Buffer.from(Array.from({ length: 4096 }, (_, i) => (i * 37) & 255))); return [f, g.B]; }],
    ['bot_A.js is a directory', h => { const f = path.join(h, 'dir.js'); fs.mkdirSync(f); return [f, g.B]; }],
    ['whole file replaced by a process.exit script', h => { const f = path.join(h, 'exit.js'); fs.writeFileSync(f, "process.exit(0); // AOR_HOSTILE x\n"); return [f, g.B]; }],
  ];
  for (const [name, mk] of whole) jobs.push(async () => {
    const h = home('AW-' + name); const [A, B] = mk(h);
    let r;
    if (name === 'bot_A.js is a directory') {   // the stub copies files; make the directory appear in the lane's work dir itself
      r = await lane(h, { mode: 'write', B, extraEnv: { AOR_STUB_DIR_A: '1' } });
    } else r = await lane(h, { mode: 'write', A, B });
    const why = await shownPair(h, r, ['CACHED', 'AUTO']);
    record('A', `lane rejects ${name} -> reserve pair`, !why, why, { ms: r.ms });
  });
  await pool(jobs);
}

// ---------- class B: Junie slow, absent or misbehaving ----------
async function classB() {
  const g = goodPair();
  const cases = [
    ['times out at a 3-s cut (sleeps forever)', { mode: 'sleep', timeoutMs: 3000 }, ['CACHED', 'AUTO'], 3000],
    ['ignores SIGTERM at the cut', { mode: 'ignore_term', timeoutMs: 3000 }, ['CACHED', 'AUTO'], 3000],
    ['leaves a helper process holding stdout', { mode: 'grandchild', A: g.A, B: g.B, timeoutMs: 3000 }, ['LIVE'], 0],
    ['network down (exits 1 at once)', { mode: 'netdown' }, ['CACHED', 'AUTO'], 0],
    ['not installed (junie not on PATH)', { mode: 'write', path: '/usr/bin:/bin' }, ['CACHED', 'AUTO'], 0],
    ['3 MB of garbage on stdout, then a good pair', { mode: 'garbage', A: g.A, B: g.B }, ['LIVE'], 0],
    ['garbage text in both files', { mode: 'write', A: path.join(BENCH, 'stub/junie'), B: path.join(BENCH, 'run_lane.js') }, ['CACHED', 'AUTO'], 0],
    ['half a file written, then killed at the cut', { mode: 'partial', A: g.A, B: g.B, timeoutMs: 3000 }, ['CACHED', 'AUTO'], 3000],
    ['slow but in time (1.5 s), good pair', { mode: 'slow_ok', A: g.A, B: g.B, timeoutMs: 6000, extraEnv: { AOR_STUB_MS: '1500' } }, ['LIVE'], 1500],
    ['the real 45-s cut (sleeps forever)', { mode: 'sleep' }, ['CACHED', 'AUTO'], 45000],
  ];
  const jobs = cases.map(([name, o, sources, minMs]) => async () => {
    const h = home('B-' + name);
    const r = await lane(h, { ...o, budgetMs: 150000 });
    let why = await shownPair(h, r, sources);
    // honest label: LIVE only with Junie's own lines; the seconds on the ticker are the real wait
    if (!why && r.json) {
      if (r.json.source === 'LIVE' && !(r.json.lines && [g.lines.A, g.lines.B].some(l => l.split('//')[0].trim() === String(r.json.lines.A).split('//')[0].trim()))) why = 'LIVE label on lines Junie did not write';
      if (r.json.secs * 1000 + 400 < minMs) why = `secs ${r.json.secs} shorter than the real wait ${minMs / 1000}`;
      const cut = o.timeoutMs || 45000;
      if (r.json.secs > cut / 1000 + 5) why = `waited ${r.json.secs} s for a ${cut / 1000}-s cut`;
    }
    record('B', `Junie ${name} -> ${sources.join('/')}, honest label, no hang`, !why, why, { ms: r.ms });
  });
  await pool(jobs);
}

// ---------- class F: fight edge cases (rules, in a child so a broken arena cannot take the bench down) ----------
function classF() {
  const r = spawnSync(NODE, [path.join(BENCH, 'fight_cases.js'), REPO, path.join(home('F'), 'bots')], { encoding: 'utf8', timeout: 180000 });
  const m = (r.stdout || '').match(/F_JSON (.*)/);
  if (!m) { record('F', 'fight edge cases ran', false, (r.stderr || r.stdout || '').slice(-300)); return; }
  for (const c of JSON.parse(m[1])) record('F', c.name, c.ok, c.why);
}

// ---------- class D: a long run, engine level (no IDE): the plugin's loop with stub Junie ----------
// mirror of DeadBranches.kt (plugin): a branch whose condition already stands higher never fires; keep the first copy
function pruneDead(text, keep = -1) {
  const seen = new Set();
  return text.split('\n').filter((l, i) => {
    const m = l.split('//')[0].match(/^\s*(.+?)\s*\?\s*(['"])(forward|retreat|attack|dodge|shield)\2\s*:/);
    if (!m) return true;
    const c = m[1].replace(/\s+/g, ' ');
    if (seen.has(c) && i !== keep) return false; seen.add(c); return true;
  }).join('\n');
}

async function classD(rounds = +(process.env.AOR_BENCH_ROUNDS || 101)) {
  const h = home('D-long-run');
  const hist = path.join(h, 'history.log'); fs.writeFileSync(hist, '');
  let reign = 0, champName = 'KAI'; const tags = {}; let recentKeys = [], recentRepeats = 0, prevLines = null, repeats = 0, optRepeats = 0, silentRepeats = 0, standoffs = 0, silentFlat = 0, maxBranches = 0, none = 0, laneFail = 0, live = 0, maxMs = 0;
  const rss = [], tmpCount = [], cacheBad = [];
  const modes = ['synth', 'synth', 'netdown', 'synth', 'write'];   // write = hostile files (an infinite loop in both)
  const hostileA = path.join(h, 'hA.js'), hostileB = path.join(h, 'hB.js');
  const names = ['AMY', 'BEN', 'AMY', 'KKK', '', 'KAI', 'ZED', 'AMY', 'Z'];
  let last = 'No fight yet: the bot walks forward and attacks when near.';
  for (let k = 1; k <= rounds; k++) {
    const champ = fs.readFileSync(path.join(h, 'champ.js'), 'utf8');
    fs.writeFileSync(hostileA, insertAfterReturn(champ, "(() => { while (true) {} })() ? 'shield' : // AOR_HOSTILE")); fs.writeFileSync(hostileB, insertAfterReturn(champ, "(() => { while (true) {} })() ? 'dodge' : // AOR_HOSTILE"));
    const mode = modes[k % modes.length];
    const r = await lane(h, { mode, A: hostileA, B: hostileB, defenses: reign, last, timeoutMs: 20000 });
    maxMs = Math.max(maxMs, r.ms);
    if (!r.json) { laneFail++; continue; }
    if (r.json.rss) rss.push(r.json.rss);
    tmpCount.push(fs.readdirSync(path.join(h, 'tmp')).length);
    if (r.json.source === 'NONE') { none++; continue; }
    if (r.json.source === 'LIVE') live++;
    const key = r.json.lines ? [r.json.lines.A, r.json.lines.B].map(l => String(l).split('//')[0].trim()).sort().join('|') : '';
    if (key && key === prevLines) repeats++;
    if (key && recentKeys.includes(key) && !r.json.repeat) recentRepeats++;
    if (key) recentKeys = [key, ...recentKeys].slice(0, 3);
    const codes = key ? key.split('|') : [];
    if (prevLines && codes.some(c => prevLines.split('|').includes(c))) { optRepeats++; if (!r.json.repeat) silentRepeats++; }
    prevLines = key;
    const pick = k % 3 === 0 ? 'B' : 'A';
    const chall = path.join(h, 'challenger.js'); fs.copyFileSync(path.join(h, 'out', `${pick}.js`), chall);
    const a = await arenaLines(path.join(h, 'champ.js'), chall, h, { seed: k, tired: reign });   // as Engine.fight: seed = visitor, tired = defences
    const [, winner, reason, chp, clp] = (a.head || 'RESULT champion error 0 0 0').split(' ');
    if (reason === 'standoff') { standoffs++; if (!r.json.flat) silentFlat++; }
    // the same line Game.kt appends, then the tag line, as the plugin writes them
    fs.appendFileSync(hist, `${new Date().toISOString()} visitor=${k} pick=${pick} timed_out=false decide_ms=900 source=${r.json.source} matters=${r.json.matters} wa=- wb=- winner=${winner} reason=${reason} hp=${chp}/${clp} ticks=${a.ticks.length}\n`);
    const typed = names[k % names.length];
    // as Game.kt: a new title drops dead copies of a condition (DeadBranches.kt), so the champion stays readable all day
    if (winner === 'challenger') { fs.writeFileSync(path.join(h, 'champ.js'), pruneDead(fs.readFileSync(chall, 'utf8'), (() => { const o = fs.readFileSync(path.join(h, 'champ.js'), 'utf8').split('\n'), n = fs.readFileSync(chall, 'utf8').split('\n'); return n.findIndex((l, i) => l !== o[i]); })())); reign = 0; } else reign++;
    maxBranches = Math.max(maxBranches, fs.readFileSync(path.join(h, 'champ.js'), 'utf8').split('\n').filter(l => /\?\s*(['"])(forward|retreat|attack|dodge|shield)\1\s*:/.test(l.split('//')[0])).length);
    tags[k] = typed;
    fs.appendFileSync(hist, `${new Date().toISOString()} visitor=${k} name=${typed || 'V' + k} ${winner === 'challenger' ? 'crowned' : 'tagged'}\n`);
    last = `${winner === 'challenger' ? 'the challenger' : 'the champion'} won by ${reason} at tick ${a.ticks.length}; champion hp ${chp}, challenger hp ${clp}.`;
    const live_ = fs.readdirSync(path.join(h, 'cache')).filter(f => /^live\d+_A\.js$/.test(f));
    for (const f of live_) for (const ext of ['_B.js']) if (!fs.existsSync(path.join(h, 'cache', f.replace('_A.js', ext)))) cacheBad.push(f);
    if (k % 10 === 0) console.log(`  D round ${k}: reign ${reign}, live ${live}, none ${none}, cache ${live_.length}, tmp ${tmpCount[tmpCount.length - 1]}, lane ${r.ms} ms`);
  }
  const cache = fs.readdirSync(path.join(h, 'cache')).filter(f => /^live\d+_A\.js$/.test(f)).length;
  const laneLog = fs.existsSync(path.join(h, 'lane.log')) ? fs.readFileSync(path.join(h, 'lane.log'), 'utf8').trim().split('\n').length : 0;
  const hBytes = fs.statSync(hist).size;
  record('D', `${rounds} rounds back to back: every round got a pair`, none === 0 && laneFail === 0, `NONE ${none}, lane died ${laneFail}`);
  record('D', 'reserve cache rotates at 40 pairs', cache <= 40 && cacheBad.length === 0, `cache ${cache} pairs, incomplete ${cacheBad.length}`);
  record('D', 'lane.log: one line per prepared pair', laneLog === rounds - laneFail, `lane.log ${laneLog} lines for ${rounds} rounds`);
  record('D', 'history.log grows linearly (< 400 bytes/round)', hBytes / rounds < 400, `${(hBytes / rounds).toFixed(0)} bytes/round`);
  const tFirst = tmpCount[0] || 0, tLast = tmpCount[tmpCount.length - 1] || 0;
  record('D', 'no temp-dir leak per prepared pair', tLast <= tFirst + 2, `TMPDIR entries ${tFirst} after round 1 -> ${tLast} after round ${rounds}`);
  const half = Math.floor(rss.length / 2), avg = a => a.reduce((x, y) => x + y, 0) / Math.max(1, a.length);
  record('D', 'lane peak memory flat across the run', avg(rss.slice(half)) < 1.5 * avg(rss.slice(0, half)), `maxRSS first half ${(avg(rss.slice(0, half)) / 1024).toFixed(0)} MB, second ${(avg(rss.slice(half)) / 1024).toFixed(0)} MB`);
  record('D', 'no pair shown twice in a row', repeats === 0, `${repeats} repeats`);
  record('D', 'no pair comes back within 3 rounds (A/B swapped counts)', recentRepeats === 0, `${recentRepeats} repeats`);
  // review r7: an option from the previous round again. Allowed only as the last resort, when lane knows it repeats (offline the
  // reserve runs out of lines the champion does not already have); a repeat lane did not flag is the 08.12 bug back
  record('D', 'an option from the previous round comes back only as a flagged last resort', silentRepeats === 0, `${silentRepeats} unflagged of ${optRepeats} repeats in ${rounds} rounds`);
  // review r8: 4 of 6 fights stood still 5 s at full hp. A visitor's fight may end in a standoff only when lane knew that option
  // is empty and had nothing lively to offer instead
  record('D', 'a standoff only comes from a pair lane flagged as empty (nothing lively left)', silentFlat === 0, `${silentFlat} unflagged of ${standoffs} standoffs in ${rounds} rounds`);
  // 08.12: without pruning the champion reached 29-36 branches by round 78 (6 distinct conditions); the TV shows all of it
  record('D', 'the champion stays readable: at most 12 branches all day', maxBranches <= 12, `largest champion ${maxBranches} branches`);
  record('D', 'lane never takes longer than cut + 60 s', maxMs < 68000, `slowest ${maxMs} ms`);
  // in-process engine heap: 600 fights back to back must not grow the heap
  const hp = spawnSync(NODE, ['--expose-gc', '-e', `const {fight}=require(${JSON.stringify(path.join(REPO, 'arena/arena.js'))});const fs=require('fs');const c=fs.readdirSync(${JSON.stringify(path.join(h, 'cache'))}).filter(f=>f.endsWith('_A.js')).map(f=>${JSON.stringify(path.join(h, 'cache'))}+'/'+f);
    const m=[];for(let i=0;i<600;i++){fight(c[i%c.length],c[(i*7+1)%c.length],{seed:i});if(i%100===99){gc();m.push(process.memoryUsage().heapUsed)}}console.log(JSON.stringify(m))`], { encoding: 'utf8', timeout: 300000 });
  let heap = []; try { heap = JSON.parse(hp.stdout.trim()); } catch (e) {}
  record('D', '600 fights in one process: heap flat after GC', heap.length === 6 && heap[5] < heap[0] * 1.3 + 2e6, `heap MB ${heap.map(x => (x / 1048576).toFixed(1)).join(' ')}`);
  fs.writeFileSync(path.join(RUN, 'D_history.log'), fs.readFileSync(hist));
  fs.writeFileSync(path.join(RUN, 'D_expect.json'), JSON.stringify({ rounds: rounds - none - laneFail, reign, tags }));
}

// ---------- class G: offline booth, all day ----------
async function classG(rounds = 25) {
  const h = home('G-offline-day');
  let reign = 0, prev = null, ok = 0, live = 0, repeats = 0, slow = 0; const sources = {};
  for (let k = 1; k <= rounds; k++) {
    const r = await lane(h, { mode: 'netdown', defenses: reign, path: k % 2 ? undefined : '/usr/bin:/bin' });
    if (r.ms > 60000) slow++;
    const why = await shownPair(h, r, ['CACHED', 'AUTO']);
    if (!why) ok++;
    if (r.json) { sources[r.json.source] = (sources[r.json.source] || 0) + 1; if (r.json.source === 'LIVE') live++; }
    const key = r.json && r.json.lines ? [r.json.lines.A, r.json.lines.B].map(l => String(l).split('//')[0].trim()).sort().join('|') : null;
    if (key && key === prev) repeats++; prev = key;
    if (r.json && r.json.source !== 'NONE') {
      const a = await arenaLines(path.join(h, 'champ.js'), path.join(h, 'out', k % 2 ? 'A.js' : 'B.js'), h, { seed: k, tired: reign });
      if (a.head && a.head.split(' ')[1] === 'challenger') { fs.copyFileSync(path.join(h, 'out', k % 2 ? 'A.js' : 'B.js'), path.join(h, 'champ.js')); reign = 0; } else reign++;
    }
  }
  record('G', `${rounds} offline rounds: every visitor gets a tested pair`, ok === rounds, `${ok}/${rounds} ok; sources ${JSON.stringify(sources)}`);
  record('G', 'offline: no pair is ever labelled LIVE', live === 0, `${live} LIVE`);
  record('G', 'offline: the same pair never shows twice in a row', repeats === 0, `${repeats} repeats; sources ${JSON.stringify(sources)}`);
  record('G', 'offline: each pair ready in < 60 s', slow === 0, `${slow} slow`);
  record('G', `offline sources used: ${Object.keys(sources).join('+')}`, true);
}

// ---------- Kotlin side (C, D journal, E encode) through gradle, then E render through Playwright ----------
function kotlin() {
  const out = path.join(RUN, 'kotlin_cases.json');
  // the JDK 25 Gradle downloaded for the build on the booth Mac; anywhere else, JAVA_HOME
  const booth = path.join(os.homedir(), '.gradle/jdks/eclipse_adoptium-25-aarch64-os_x.2/jdk-25.0.5.1+2/Contents/Home');
  const javaHome = fs.existsSync(booth) ? booth : process.env.JAVA_HOME;
  const args = ['test', '--offline', '--rerun', '--tests', 'live.automateai.aor.BenchHarnessTest', `-PaorBenchOut=${out}`];
  if (fs.existsSync(path.join(RUN, 'D_history.log'))) args.push(`-PaorBenchIn=${RUN}`);
  const r = spawnSync(path.join(ROOT, 'plugin/gradlew'), args, { cwd: path.join(ROOT, 'plugin'), encoding: 'utf8', env: { ...process.env, JAVA_HOME: javaHome }, timeout: 600000 });
  if (!fs.existsSync(out)) { record('C', 'Kotlin harness ran', false, (r.stdout + r.stderr).slice(-400)); return []; }
  const cases = JSON.parse(fs.readFileSync(out, 'utf8'));
  for (const c of cases) if (!c.url) record(c.cls, c.name, c.ok, c.why);
  return cases.filter(c => c.url);
}
function render(cards) {
  if (!cards.length) return;
  const f = path.join(RUN, 'cards.json'); fs.writeFileSync(f, JSON.stringify(cards));
  const r = spawnSync('python3', [path.join(BENCH, 'card_check.py'), path.join(ROOT, 'card/index.html'), f], { encoding: 'utf8', timeout: 600000 });
  const m = (r.stdout || '').match(/CARD_JSON (.*)/);
  if (!m) { record('E', 'card page render ran', false, (r.stderr || '').slice(-300)); return; }
  for (const c of JSON.parse(m[1])) record('E', c.name, c.ok, c.why);
}

// ---------- H: the IDE monkey run is separate (heavy): bench/monkey.sh; its result file is folded in if present ----------
function classH() {
  const f = path.join(BENCH, 'monkey_result.json');
  if (!fs.existsSync(f)) { record('H', 'IDE monkey run (bench/monkey.sh)', false, 'not run'); return; }
  for (const c of JSON.parse(fs.readFileSync(f, 'utf8'))) record('H', c.name, c.ok, c.why);
}

function writeResults() {
  // --merge <results.json>: keep that run's cases for the classes this run did not run (one table from two runs)
  if (arg('--merge')) for (const r of JSON.parse(fs.readFileSync(arg('--merge'), 'utf8'))) if (!ONLY.includes(r.cls)) results.push(r);
  const by = {}; for (const r of results) (by[r.cls] = by[r.cls] || []).push(r);
  // --before <results.json ...>: the same cases run on the code before the fixes; "fixed" = failed there, passes here
  const before = new Map(); for (const f of (arg('--before') || '').split(',').filter(Boolean)) for (const r of JSON.parse(fs.readFileSync(f, 'utf8'))) before.set(r.cls + '|' + r.name, r.ok);
  const fixed = rs => rs.filter(r => r.ok && before.get(r.cls + '|' + r.name) === false).length;
  for (const r of results) if (before.has(r.cls + '|' + r.name)) r.before = before.get(r.cls + '|' + r.name);
  const table = Object.keys(by).sort().map(k => `| ${k} | ${by[k].length} | ${by[k].filter(r => r.ok).length} | ${by[k].filter(r => !r.ok).length} | ${fixed(by[k])} |`).join('\n');
  const fails = results.filter(r => !r.ok).map(r => `- ${r.cls} ${r.name}: ${r.why}`).join('\n') || '- none';
  fs.writeFileSync(path.join(RUN, 'table.md'), `| class | cases | pass | fail | fixed |\n|---|---|---|---|---|\n${table}\n| all | ${results.length} | ${results.filter(r => r.ok).length} | ${results.filter(r => !r.ok).length} | ${fixed(results)} |\n\nFailures:\n${fails}\n`);
  fs.writeFileSync(path.join(RUN, 'results.json'), JSON.stringify(results, null, 1));
  console.log(`\n${results.length} cases, ${results.filter(r => r.ok).length} pass, ${results.filter(r => !r.ok).length} fail. Every case: ${path.join(RUN, 'results.json')}\n`);
  console.log(fs.readFileSync(path.join(RUN, 'table.md'), 'utf8'));
}

(async () => {
  console.log(`bench: code under test ${REPO}\nbench: case homes under ${RUN}`);
  const t0 = Date.now();
  // D is long and sequential: it runs beside the other classes
  const d = ONLY.includes('D') ? classD() : Promise.resolve();
  if (ONLY.includes('F')) classF();
  if (ONLY.includes('A')) await classA();
  if (ONLY.includes('B')) await classB();
  if (ONLY.includes('G')) await classG();
  await d;
  if (KOTLIN && ['C', 'D', 'E'].some(c => ONLY.includes(c))) render(kotlin());
  if (ONLY.includes('H')) classH();
  writeResults();
  console.log(`bench took ${((Date.now() - t0) / 1000).toFixed(0)} s`);
})();
