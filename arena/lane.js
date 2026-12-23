// Junie lane: prepares the next pair of one-line changes for the booth.
// The plugin calls this while the current fight is playing, so the next visitor never waits.
//
// usage: node lane.js prepare <champion.js> "<last fight sentence>" <outdir> [--tries 2]
// writes <outdir>/A.js, <outdir>/B.js, <outdir>/pair.json
//   pair.json: { source: "LIVE"|"CACHED", secs, tries, winrate: {A, B}, matters, lines: {A, B} }
// A pair is only shown if the two changes lead to different results against the champion
// (pre-check over 5 seeds). Otherwise Junie is asked again; after that a cached pair is used.
'use strict';
const { fight: arenaFight, tiredHp } = require('./arena');
let RULES = {}; // set by prepare(): the champion's hp after its defenses
const fight = (a, b, r = {}) => arenaFight(a, b, { ...RULES, ...r });
const fs = require('fs'), path = require('path'), os = require('os'), net = require('net'), { spawn } = require('child_process');
// every temp dir a preparation makes is removed when it ends (08.12 bench: 5 dirs and ~35 files left in TMPDIR per visitor)
const temps = [];
const tempDir = prefix => { const d = fs.mkdtempSync(path.join(os.tmpdir(), prefix)); temps.push(d); return d; };
const cleanTemps = () => { for (const d of temps.splice(0)) try { fs.rmSync(d, { recursive: true, force: true }); } catch (e) { /* best effort */ } };

// Junie's session on the booth screen (review r8 ADV-01-3: "Junie is a status-bar sentence; nobody sees it work"). Every step
// of a preparation, as it happens, goes to <out>/session.jsonl as {t: seconds since the start, say: one plain line}; the plugin
// shows it on the ready screen. No A/B in these lines: the sides are shuffled at the end, and which one wins is not told.
let SESSION = null;
let HABIT = null, CHAMP = null;   // the champion's habit for this preparation (READ THE CHAMP), written into pair.json
// the Junie runs still going; a run whose pair is ready stops the others (09.12 live: run 2 was done in 14.7 s, the booth
// waited for run 1 to hit the 45-s cut and showed the pair at 50 s)
const RUNS = new Set();
const stopRuns = () => { for (const stop of [...RUNS]) stop(); };
const say = text => { if (!SESSION) return; try { fs.appendFileSync(SESSION.file, JSON.stringify({ t: +((Date.now() - SESSION.t0) / 1000).toFixed(1), say: text }) + '\n'); } catch (e) { /* best effort */ } };

const SEEDS = [11, 12, 13, 14, 15];
const MATTERS = 0.4 - 1e-9;   // 2 of 5 fights; 0.6 - 0.2 is 0.39999999999999997, so 3 wins against 1 was refused until 22.12 (found by Junie)
const JUNIE_TIMEOUT_MS = +(process.env.JUNIE_TIMEOUT_MS || 45000);   // 07.12 bench 13–21 s; 08.12 the same task took 20–36 s (3/3 ok) and 25 s cut most runs → every pair CACHED. The pair is prepared during the fight + 6-s result, so 45 s rarely shows; the cache still covers a miss
const RETRY_IF_UNDER_S = 25;       // a second try only if the first one came back quickly

const TASK = (last, scout) => `Arena bot duel. Last fight: ${last} Scouting report on the champion: ${scout} Create two files, bot_A.js and bot_B.js. Inside return ( ... ), every branch is one line of the form  cond ? 'action' :  and the last line is the default action. Each file is a copy of bot.js with exactly ONE line changed or exactly ONE new branch line inserted (anywhere above the default line); every other line stays byte-identical. Keep the code part of each line at most 60 characters, and end the one changed line with a comment // <plain-English sentence, max 12 words, what the bot now does, for a visitor who does not code: only the action and its condition, never a purpose or result such as 'to counterattack harder' or 'to overwhelm'>. Offer two DIFFERENT tactics that return DIFFERENT actions in their changed line (e.g. one shield, the other dodge); both bots must keep trading blows, never a plan that only runs away or only blocks: the LOSING change must lose by taking hits in a real exchange (for example it attacks at a bad moment), never by waiting, because a shield or dodge against a champion that also waits means nobody strikes and the visitor sees nothing; at least one must directly counter what the scouting report says the champion does most, and at least one must answer the numbers above. Fields on me and enemy: hp, x, near (true when within striking distance), cooldown (ticks until attack is ready), dodgeCooldown, guardBroken (true when that bot has held its shield too long and it no longer blocks), distance. Actions: forward, retreat, attack, dodge (evades one attack, then your next attack hits harder), shield (blocks most damage and stalls the attacker). Conditions must be ranges or comparisons, never exact hp values. The bot must not keep state between calls. Never offer a line whose code is already in bot.js (moving or copying an existing line is not a new idea). Do not modify bot.js. Do not run anything. Be fast.`;

const decides = (wa, wb) => Math.abs(wa - wb) >= MATTERS;
const winrate = (champ, f) => SEEDS.filter(seed => fight(champ, f, { seed }).winner === 'challenger').length / SEEDS.length;

// One line of the reserve sits in many pairs, and the reserve is walked twice (clean pairs, then repeats): against a strong champion
// that was 43 s of the same fights over and over (21.12, 44 pairs, champion JAY). Fights are deterministic, so an option's result is
// kept by its code, the champion's code and the champion's hp. Comments are dropped from the key only where no quote is open.
const KNOWN = new Map();
const bare = l => { const i = l.indexOf('//'); return i >= 0 && ["'", '"', '`'].every(q => l.slice(0, i).split(q).length % 2) ? l.slice(0, i).trimEnd() : l; };
const codeKey = f => fs.readFileSync(f, 'utf8').split('\n').map(bare).join('\n');
function known(kind, files, run) {
  const key = [kind, RULES.champHp, ...files.map(codeKey)].join('\0');
  if (!KNOWN.has(key)) { if (KNOWN.size > 2000) KNOWN.clear(); KNOWN.set(key, run()); }
  return KNOWN.get(key);
}

const legal = f => known('legal', [f], () => legalNow(f));
function legalNow(f) {
  // a variant that errors or times out in any of the seeds is rejected
  const r = fight(f, f, { seed: 1 });
  return !r.trace.some(t => t.ev.some(e => e.includes('err')));
}

// lines added vs removed as multisets, so inserting one branch counts as one change, not a shift of every line below it
function changedLine(champ, f) {
  const a = fs.readFileSync(champ, 'utf8').split('\n'), b = fs.readFileSync(f, 'utf8').split('\n');
  const pool = new Map(); a.forEach(l => pool.set(l, (pool.get(l) || 0) + 1));
  const added = b.filter(l => { const n = pool.get(l) || 0; if (n) { pool.set(l, n - 1); return false; } return true; });
  const removed = [...pool.values()].reduce((x, y) => x + y, 0);
  return { count: Math.max(added.length, removed), line: (added[0] || '').trim() };
}

// How the champion actually behaves: fight it against itself and a plain attacker, count actions and the lines that fired.
function scout(champ) {
  const acts = {}, lines = {}; let n = 0;
  for (const opp of [champ, path.join(__dirname, 'bots/starter.js')]) for (const seed of [21, 22]) {
    for (const t of fight(champ, opp, { seed }).trace) { n++; acts[t.a.act] = (acts[t.a.act] || 0) + 1; if (t.a.line) { const l = t.a.line.split(':')[0]; lines[l] = (lines[l] || 0) + 1; } }
  }
  // largest remainder, so the shares never add up past 100 (review r10 F-15: "attack 88%, forward 13%")
  const pct = Object.fromEntries(Object.entries(acts).map(([a, c]) => [a, Math.floor(100 * c / n)]));
  let spare = 100 - Object.values(pct).reduce((x, y) => x + y, 0);
  for (const [a] of Object.entries(acts).sort((x, y) => (100 * y[1] / n % 1) - (100 * x[1] / n % 1))) if (spare-- > 0) pct[a]++;
  const top = Object.entries(acts).sort((a, b) => b[1] - a[1]).slice(0, 3).map(([a]) => `${a} ${pct[a]}%`).join(', ');
  say(`scouted the champion: ${top}`);
  const src = fs.readFileSync(champ, 'utf8').split('\n');
  const [l] = Object.entries(lines).sort((a, b) => b[1] - a[1])[0] || [];
  // branch lines that never fired in these fights: dead code, so Junie does not waste its one change below them
  const dead = src.map((x, i) => i + 1).filter(n => /\?\s*'\w+'\s*:/.test(src[n - 1]) && !lines[n]);
  const deadNote = dead.length ? ` Lines ${dead.join(', ')} never fire (dead code, earlier lines catch every case first): a change placed there does nothing, put yours above them.` : '';
  return `it chooses ${top} of the time; its busiest line is line ${l}: ${(src[l - 1] || '').trim().replace(/\s*\/\/.*$/, '')}.${deadNote}`;
}

// r10 "LIVE 5 of 9": Junie's session log (JUNIE_HOME/sessions/*/events.jsonl) shows a stalled run as one model request that
// never returns. Runs that wrote a pair went quiet for at most 13.9 s (93 sessions on 19.12, 90 % under 7.3 s; bench/junie_quiet.py,
// output in bench/junie_quiet_2026-12-19.txt), so a run quiet for STALL_MS (16 s, above that) with a pair unwritten is started again
// once, if at least STALL_LEFT_MS of the limit is left.
const JUNIE_HOME = process.env.JUNIE_HOME || path.join(os.homedir(), '.junie');
const STALL_MS = +(process.env.AOR_STALL_MS || 16000), STALL_LEFT_MS = 17000;
function junieSession(work, since) {
  let real; try { real = fs.realpathSync(work); } catch (e) { return null; }
  const root = path.join(JUNIE_HOME, 'sessions');
  let names = []; try { names = fs.readdirSync(root); } catch (e) { return null; }
  let best = null;
  for (const d of names) {
    const dir = path.join(root, d);
    try {
      if (fs.statSync(dir).mtimeMs < since - 2000) continue;
      const sm = JSON.parse(fs.readFileSync(path.join(dir, 'summary.json'), 'utf8'));
      if (sm.projectDir === real && sm.createdAt >= since - 2000 && (!best || sm.createdAt > best.at)) best = { at: sm.createdAt, ev: path.join(dir, 'events.jsonl') };
    } catch (e) { /* a session being written */ }
  }
  return best && best.ev;
}

// 21.12, an IDE with its network cut: Junie cannot answer, but both runs still held the booth until the 45-s cut, and the pair came at
// 103 s. So before asking, open a plain TCP connection to three well-known hosts at once: the first answer means there is a network
// (a refusal is an answer too), and only when every one fails inside NET_MS is Junie skipped and the tested reserve used at once. Asked
// again for every pair, so live pairs come back with the Wi-Fi. A proxy hides the network from a plain socket, so with one set nothing is
// skipped. AOR_NET_HOSTS (comma-separated host:port) replaces the list, for the test.
const NO_NET = 'no network here · Junie is offline · tested reserve';   // the plugin reads its first two words (JunieSession.offline)
const NET_MS = 2500, NET_HOSTS = (process.env.AOR_NET_HOSTS || 'www.jetbrains.com:443,1.1.1.1:443,8.8.8.8:443').split(',');
function hasNetwork(hosts = NET_HOSTS, ms = NET_MS, env = process.env) {
  if (['HTTPS_PROXY', 'https_proxy', 'ALL_PROXY', 'all_proxy'].some(k => env[k])) return Promise.resolve(true);
  return new Promise(done => {
    const socks = []; let left = hosts.length, timer = null;
    const end = yes => { clearTimeout(timer); for (const k of socks) k.destroy(); done(yes); };
    timer = setTimeout(() => end(false), ms);
    for (const h of hosts) {
      const at = h.lastIndexOf(':'), k = net.connect({ host: h.slice(0, at), port: +h.slice(at + 1) });
      socks.push(k);
      k.on('connect', () => end(true));
      k.on('error', e => { if (e.code === 'ECONNREFUSED' || e.code === 'ECONNRESET') end(true); else if (--left === 0) end(false); });
    }
  });
}

function askJunie(champ, last, report, run = 1) {
  // without a token Junie exits at once and every pair falls back to the cache, which looked like "missing file" (08.12 r5 runs)
  if (!process.env.JUNIE_TOKEN) console.error('AOR lane: JUNIE_TOKEN is not set; Junie cannot write live pairs');
  const work = tempDir('aor-');
  fs.copyFileSync(champ, path.join(work, 'bot.js'));
  const t0 = Date.now();
  // default: the fastest model that kept the pair valid in the 07.12 bench (our build notes); 'default' = Junie's own choice
  const model = process.env.JUNIE_MODEL || 'gemini-3.8-flash', effort = process.env.JUNIE_EFFORT || 'low';
  const pick = model === 'default' ? [] : [`--model=${model}`, `--effort=${effort}`];
  // judged by the files, never by the exit code or the output. 08.12 bench: execFile waited for stdout to CLOSE, so a helper
  // process Junie left behind (or a Junie that ignores SIGTERM at the cut) held the lane past the cut forever, and more than
  // 1 MB of output killed a run that had written a good pair. Now: no pipes, SIGKILL to Junie's whole group at the cut.
  return new Promise(done => {
    let p, end = false, cut = false, missing = false, early = false;
    // the two files as they appear in Junie's folder: the booth screen shows "wrote bot_A.js" the moment it exists
    const seen = new Set();
    // review r8 ADV-13-3: the crowd should watch Junie write. Junie's CLI reports steps, not tokens (json-stream checked
    // 09.12: one "Edited files" event per file), so each file is shown the moment it is written: its one new line, once the
    // file has stopped growing for one tick. The booth strip shows the newest of these rows during the fight.
    const sizes = {}, shown = new Map(), base = new Set(fs.readFileSync(champ, 'utf8').split('\n'));
    const look = () => {
      for (const f of ['bot_A.js', 'bot_B.js']) {
        const fp = path.join(work, f); if (!fs.existsSync(fp)) continue;
        seen.add(f);
        let size = -1; try { size = fs.statSync(fp).size; } catch (e) {}
        // 09.12 live run: Junie wrote bot_B.js at 21.5 s and rewrote its line before it finished, so a file is shown again
        // whenever its new line changes (the strip always carries Junie's latest version, the one the tests will judge)
        let mtime = 0; try { mtime = fs.statSync(fp).mtimeMs; } catch (e) {}
        const stamp = `${size}:${mtime}`;
        if (size > 0 && sizes[f] === stamp && shown.get(f + '@') !== stamp) {
          shown.set(f + '@', stamp);
          let line = ''; try { line = fs.readFileSync(fp, 'utf8').split('\n').find(l => l.trim() && !base.has(l)) || ''; } catch (e) {}
          const code = codeOf(line).slice(0, 60);
          if (code && shown.get(f) !== code) { shown.set(f, code); say(`run ${run} · ${f}: ${code}`); }
        }
        sizes[f] = stamp;
      }
      if (shown.has('bot_A.js') && shown.has('bot_B.js') && !seen.told) { seen.told = true; say(`run ${run} · wrote bot_A.js and bot_B.js`); }
    };
    const watch = setInterval(look, 250);
    const finish = () => {
      if (end) return; end = true; RUNS.delete(stopEarly); clearTimeout(timer); clearInterval(watch); clearInterval(guard); try { if (p) process.kill(-p.pid, 'SIGKILL'); } catch (e) {}
      look();
      const secs = (Date.now() - t0) / 1000;
      if (process.env.JUNIE_TOKEN) say(missing ? `run ${run} · Junie is not installed here` : early ? `run ${run} · stopped: a pair is ready` : cut ? `run ${run} · stopped at the ${JUNIE_TIMEOUT_MS / 1000}-s limit` : `run ${run} · Junie finished in ${secs.toFixed(1)} s`);
      done({ work, secs });
    };
    let since = t0, sess = null, again = false;
    const guard = setInterval(() => {
      if (end || again || (seen.has('bot_A.js') && seen.has('bot_B.js')) || !p) return;
      sess = sess || junieSession(work, since); if (!sess) return;
      let m = 0; try { m = fs.statSync(sess).mtimeMs; } catch (e) { return; }
      const now = Date.now();
      if (now - m < STALL_MS || now - t0 > JUNIE_TIMEOUT_MS - STALL_LEFT_MS) return;
      again = true; since = now; sess = null;
      say(`run ${run} · Junie waited ${Math.round((now - m) / 1000)} s on one request · started again`);
      const old = p; p = null; try { process.kill(-old.pid, 'SIGKILL'); } catch (e) {}
      launch();
    }, 1000);
    const timer = setTimeout(() => { cut = true; finish(); }, JUNIE_TIMEOUT_MS);
    const stopEarly = () => { early = true; finish(); };
    RUNS.add(stopEarly);
    const launch = () => { try {
      // the token goes in Junie's own JUNIE_API_KEY, not in argv, where any `ps` on the booth machine could read it (review r10 P1;
      // checked 19.12: the CLI authenticates from JUNIE_API_KEY alone and asks for it when it is unset)
      p = spawn('junie', ['--trust-project', '--max-steps=6', ...pick, '--task', TASK(last, report)],
        // low effort in the environment as well as the flag (r10 "LIVE 5 of 9, missing file"). Bench 19.12, same champion,
        // interleaved: with --effort=low alone 0 of 4 preparations ended inside 45 s (6 of 8 runs stalled after reading bot.js);
        // with JUNIE_EFFORT=low added, 3 of 4 did, in 18-20 s, 2 LIVE (n = 4 + 4).
        { cwd: work, stdio: 'ignore', detached: true, env: { ...process.env, JUNIE_API_KEY: process.env.JUNIE_TOKEN, JUNIE_EFFORT: process.env.JUNIE_EFFORT || 'low' } });
      // a killed stalled run's exit must not end the run that replaced it
      const me = p; p.on('exit', () => { if (p === me) finish(); }); p.on('error', () => { if (p === me) { missing = true; finish(); } });   // error: not installed
    } catch (e) { missing = true; finish(); } };
    launch();
  });
}

// a file the checks cannot even read (a directory, a 500-MB file) is a rejected attempt, not a crashed lane (08.12 bench)
// READ THE CHAMP (review r9 P0 "the pick is a guess"): the champion's habit, as the fan can see it on a short tape and read in
// one line. A moment is the CHALLENGER's state (the fan's bot): up close and ready to swing, up close and recovering, far.
// The habit is the moment where the champion most clearly does one thing, near moments first (far is nearly always "steps in").
// {who} is filled in by the booth with the champion's name. null when no moment is clear (share < 0.6 or too few ticks).
const MOMENTS = [
  { when: 'ready', test: s => s.near && s.cd[1] < 1, words: "WHEN YOU'RE CLOSE AND READY TO SWING" },
  { when: 'recovering', test: s => s.near && s.cd[1] > 0, words: 'WHILE YOU RECOVER FROM A SWING' },
  { when: 'far', test: s => !s.near, words: "WHILE YOU'RE STILL FAR AWAY" },
];
const VERB = { attack: 'SWINGS', dodge: 'DODGES', shield: 'SHIELDS', forward: 'STEPS IN', retreat: 'BACKS OFF', idle: 'WAITS' };
const HABIT_MIN_SHARE = 0.6, HABIT_MIN_TICKS = 8;
function habit(champ, opps = [champ, path.join(__dirname, 'bots/starter.js')], seeds = [21, 22]) {
  const by = MOMENTS.map(() => ({}));
  for (const opp of opps) for (const seed of seeds) for (const t of fight(champ, opp, { seed }).trace) {
    // sudden death drives both bots forward: from then on the moves are the arena's, not the champion's habit
    if (t.ev.includes('suddendeath')) break;
    if (!t.seen) continue;
    const i = MOMENTS.findIndex(m => m.test(t.seen));
    if (i >= 0) by[i][t.a.act] = (by[i][t.a.act] || 0) + 1;
  }
  return habitFrom(by);
}
// by: one {act: ticks} per MOMENTS entry, in order
function habitFrom(by) {
  const top = by.map(m => {
    const n = Object.values(m).reduce((a, b) => a + b, 0);
    if (n < HABIT_MIN_TICKS) return null;
    const [act, c] = Object.entries(m).sort((a, b) => b[1] - a[1])[0];
    return c / n >= HABIT_MIN_SHARE ? { act, share: c / n, n } : null;
  });
  // stepping in while far is what every bot does: it tells the fan nothing, so it is never the habit on its own
  const FAR = MOMENTS.findIndex(m => m.when === 'far');
  if (top[FAR] && top[FAR].act === 'forward' && !top.some((x, i) => i !== FAR && x)) return null;
  const out = (when, t, words) => ({ when, act: t.act, share: +t.share.toFixed(2), ticks: t.n, text: `{who} ${VERB[t.act] || t.act.toUpperCase()} ${words}` });
  // one thing in every moment it was seen in: "always", not one narrow moment (a bot that only backs off read as
  // "backs off while you recover", habit_test)
  const seen = by.map((m, i) => ({ i, n: Object.values(m).reduce((a, b) => a + b, 0) })).filter(x => x.n >= HABIT_MIN_TICKS);
  if (seen.length >= 2 && seen.every(x => top[x.i] && top[x.i].act === top[seen[0].i].act)) {
    const nn = seen.reduce((a, x) => a + top[x.i].n, 0);
    return out('always', { act: top[seen[0].i].act, share: seen.reduce((a, x) => a + top[x.i].share * top[x.i].n, 0) / nn, n: nn }, 'NO MATTER WHAT YOU DO');
  }
  // the same thing whether the fan is ready or recovering: say "whenever you're close", not a narrower moment (starter swings
  // every time it is near; "swings when you're ready to swing" would be true but would hide half of it)
  if (top[0] && top[1] && top[0].act === top[1].act)
    return out('close', { act: top[0].act, share: (top[0].share * top[0].n + top[1].share * top[1].n) / (top[0].n + top[1].n), n: top[0].n + top[1].n }, "WHENEVER YOU'RE CLOSE");
  // two near moments with different habits: the unusual one is what the fan can use (a turtle that "swings when you're ready"
  // and "shields while you recover" is read by its shield; swinging up close is what every bot does), then the clearer one
  const near = [0, 1].filter(i => top[i]).sort((a, b) => (top[a].act === 'attack') - (top[b].act === 'attack') || top[b].share - top[a].share);
  if (near.length) return out(MOMENTS[near[0]].when, top[near[0]], MOMENTS[near[0]].words);
  if (top[FAR] && top[FAR].act !== 'forward') return out('far', top[FAR], MOMENTS[FAR].words);
  return null;
}

// What each option does in the champion's habit moments (READ THE CHAMP step 3): both tags have the same form, so a tag never
// says which one wins ("never IGNORES IT", r9). Measured in the option's own fights, at the ticks where the champion did its
// habit: "WHEN {who} SWINGS: YOU DODGE". Two options doing the same thing there get null (the booth then shows their sentences).
const YOU = { attack: 'SWING', dodge: 'DODGE', shield: 'SHIELD', forward: 'STEP IN', retreat: 'BACK OFF', idle: 'WAIT' };
// The option's own changed line: its 1-based number in f and the action it returns (null when there is no single new line).
function ownLine(champ, f) {
  const a = fs.readFileSync(champ, 'utf8').split('\n'), b = fs.readFileSync(f, 'utf8').split('\n');
  const pool = new Map(); a.forEach(l => pool.set(l, (pool.get(l) || 0) + 1));
  const idx = b.findIndex(l => { const n = pool.get(l) || 0; if (n) { pool.set(l, n - 1); return false; } return true; });
  if (idx < 0) return null;
  const acts = [...b[idx].split('//')[0].matchAll(/(['"])(forward|retreat|attack|dodge|shield|idle)\1/g)].map(x => x[2]);
  return acts.length ? { no: idx + 1, act: acts[acts.length - 1] } : null;
}
// r10 P0-1 (11/11 seats): the tag was what the bot did at the habit moments, even when another, old line did it, so an attack
// line read "YOU SHIELD" (10_offer A, 24_offer B, card_12 a=ss). Now the tag is the changed line's own action, and only when
// that line is what answers the habit: it is the most common answer there AND it fired on at least OWN_SHARE of those ticks.
// Otherwise null, and the booth shows the two sentences instead of a tag that contradicts the line under it.
const OWN_SHARE = 0.25;
function tagFor(champ, f, h, seeds = SEEDS) {
  const m = MOMENTS.find(x => x.when === h.when);
  const inMoment = h.when === 'always' ? () => true : h.when === 'close' ? s => s.near : m.test;
  const own = ownLine(champ, f);
  if (!own) return null;
  const acts = {}; let n = 0, mine = 0;
  for (const seed of seeds) for (const t of fight(champ, f, { seed }).trace) {
    if (t.ev.includes('suddendeath')) break;
    // a swing counts only when it is a real one (champion's attack ready): starter "attacks" every tick up close, and on the
    // cooldown ticks both options swing too, which hid the difference (18.12: dodge vs step-in both read "YOU SWING")
    if (t.seen && inMoment(t.seen) && t.a.act === h.act && (h.act !== 'attack' || t.seen.cd[0] < 1)) {
      acts[t.b.act] = (acts[t.b.act] || 0) + 1; n++;
      if (t.b.line && +t.b.line.split(':')[0] === own.no) mine++;
    }
  }
  const top = Object.entries(acts).sort((a, b) => b[1] - a[1])[0];
  if (!top || top[0] !== own.act || mine < OWN_SHARE * n) return null;
  return own.act;
}
function tags(champ, out, h) {
  if (!h) return null;
  const A = path.join(out, 'A.js'), B = path.join(out, 'B.js');
  if (!fs.existsSync(A) || !fs.existsSync(B)) return null;
  const a = tagFor(champ, A, h), b = tagFor(champ, B, h);
  if (!a || !b || a === b) return null;
  const head = `WHEN {who} ${VERB[h.act] || h.act.toUpperCase()}`;
  return { A: `${head}: YOU ${YOU[a] || a.toUpperCase()}`, B: `${head}: YOU ${YOU[b] || b.toUpperCase()}` };
}

// r10b (05 ADV-05-4, 03 ADV-03-5): both tags often "answer" the habit (YOU DODGE / YOU SHIELD) and the thing that decides the
// fight is the condition, in small code: where the conditions differed, the line keyed on the champion being ready won 4 of 5. The
// condition of the changed line in plain words ("{who} CAN HIT", "YOU CAN HIT"), only when the two differ, so the booth can show
// it as big as the tag. me.near is in nearly every line and says nothing; an unknown condition gives null (the booth shows tags).
function condOf(line) {
  const c = (line || '').split('//')[0].split('?')[0];
  const out = [];
  for (const m of c.matchAll(/(!?)\b(me|enemy)\.(cooldown|dodgeCooldown|hp|guardBroken)\b\s*(<=|>=|<|>|===|==)?\s*(\d+(?:\.\d+)?)?/g)) {
    const [, not, who0, k, op, nn] = m, who = who0 === 'me' ? 'YOU' : '{who}', n = nn === undefined ? null : +nn;
    const be = who === 'YOU' ? "YOU'RE" : `${who} IS`, low = op === '<' || op === '<=', high = op === '>' || op === '>=';
    if (k === 'cooldown' && low) out.push(n <= 1 ? `${who} CAN HIT` : (who === 'YOU' ? "YOU'RE ABOUT TO HIT" : `${who} IS ABOUT TO HIT`));
    else if (k === 'cooldown' && high) out.push(`${who} CAN'T HIT`);
    else if (k === 'dodgeCooldown' && low) out.push(`${who} CAN DODGE`);
    else if (k === 'dodgeCooldown' && high) out.push(`${who} CAN'T DODGE`);
    else if (k === 'hp' && low) out.push(`${be} HURT`);
    else if (k === 'hp' && high) out.push(`${be} FRESH`);
    else if (k === 'guardBroken' && !op) out.push(not ? `${who === 'YOU' ? 'YOUR' : who + "'S"} GUARD HOLDS` : `${who === 'YOU' ? 'YOUR' : who + "'S"} GUARD IS BROKEN`);
    else return null;
  }
  // a field we do not read (enemy.x, me.lastAction) must not vanish into "ANY TIME UP CLOSE" (r10c, found by HabitCopy.words' test)
  if (/\b(me|enemy)\.\w+/.test(c.replace(/\b(me|enemy)\.(cooldown|dodgeCooldown|hp|guardBroken)\b/g, '').replace(/\bme\.near\b/g, ''))) return null;
  if (!out.length && /\bme\.near\b/.test(c)) return 'ANY TIME UP CLOSE';
  return out.length ? out.join(' & ') : null;
}
function conds(champ, out) {
  const A = path.join(out, 'A.js'), B = path.join(out, 'B.js');
  if (!fs.existsSync(A) || !fs.existsSync(B)) return null;
  // "condition|ACTION": {who} CAN HIT|DODGE (the booth draws the action big and the condition under it)
  const at = f => { const o = ownLine(champ, f); const c = o && condOf(fs.readFileSync(f, 'utf8').split('\n')[o.no - 1]); return c ? { c, act: YOU[o.act] || o.act.toUpperCase() } : null; };
  const a = at(A), b = at(B);
  return a && b && a.c !== b.c ? { A: `${a.c}|${a.act}`, B: `${b.c}|${b.act}` } : null;
}

// The habit tape (READ THE CHAMP step 4b): 4 s of a scout fight (champion vs the plain starter bot, the "you" of the habit)
// around the first moment the champion shows its habit, in the arena's --lines format so the booth plays it with the same
// parser and replay as a fight. 40 ticks at the replay's 2x = 2 s. null when the habit never shows in that fight.
// r10 P0-3 (10/11 seats): the window opened 12 ticks before the FIRST habit moment, so most of it was walking in and ordinary
// swings, and 5 of 8 stills showed the opposite of the caption (TOM "shields when you're ready": 11 of 40 ticks shield). Now the
// window is the 40 ticks with the most habit moments (from a 4-tick lead-in), and each habit tick carries the event "habit" so
// the booth can hold it for a beat.
const TAPE_TICKS = 40, TAPE_LEAD = 4;
function tape(champ, h, seed = 21) {
  if (!h) return null;
  const r = fight(champ, path.join(__dirname, 'bots/starter.js'), { seed });
  const m = MOMENTS.find(x => x.when === h.when);
  const inMoment = h.when === 'always' ? () => true : h.when === 'close' ? s => s.near : m.test;
  let sd = r.trace.findIndex(t => t.ev.includes('suddendeath')); if (sd < 0) sd = r.trace.length;
  const hit = r.trace.map((t, i) => i < sd && !!t.seen && inMoment(t.seen) && t.a.act === h.act && (h.act !== 'attack' || t.seen.cd[0] < 1));
  if (!hit.includes(true)) return null;
  let from = 0, best = -1;
  for (let s = 0; s + 1 <= Math.max(1, sd - TAPE_TICKS + 1); s++) {
    const n = hit.slice(s + TAPE_LEAD, s + TAPE_TICKS).filter(Boolean).length - (hit.slice(s, s + TAPE_LEAD).some(Boolean) ? 0.5 : 0);
    if (n > best) { best = n; from = s; }
  }
  const win = r.trace.slice(from, from + TAPE_TICKS), last = win[win.length - 1];
  return [`RESULT tape tape ${last.a.hp} ${last.b.hp} ${win.length}`,
    ...win.map((t, j) => { const ev = [...t.ev, ...(hit[from + j] ? ['habit'] : [])];
      return `T ${t.a.x.toFixed(2)} ${t.a.hp} ${t.a.act} ${t.b.x.toFixed(2)} ${t.b.hp} ${t.b.act} ${ev.join(',').replace(/\s+/g, '_') || '-'} ${t.a.line || '-'} ${t.b.line || '-'}`; })].join('\n') + '\n';
}

function check(champ, A, B) {
  try { return checkPair(champ, A, B); } catch (e) { return { ok: false, why: `unreadable variant: ${String(e && e.message).slice(0, 60)}` }; }
}

// A bot that dodges, shields or steps back while still far away never closes in. Once it holds the title no fight starts:
// every change ends in a standoff and the booth has nothing to offer (08.12 bench D: the arena's own "Dodge while still far
// away." won, then NONE for 83 of 101 rounds). Neither the arena nor Junie may offer such a line.
const farPassive = l => /\b(me\.)?distance\s*>=?\s*\d+[^?]*\?\s*(['"])(dodge|shield|retreat)\2/.test(codeOf(l)) && !/near/.test(codeOf(l).split('?')[0]);

// An option that ends in a standoff, or whose line never drives the bot, leaves the visitor an empty ending: review r8,
// 4 of 6 fights stood still 5 s at full hp. Champion RAY shields when the enemy is ready; Junie's losing ideas (retreat when
// near, dodge when the enemy is ready) never swing either, so nobody strikes. Visitor 5's retreat line fired 0 times.
// flatWhy() names the empty side; such a pair is not thrown away but ranked below every lively pair, like a repeat.
const FIRE_MIN = 3;
function lineFires(champ, f, r) {
  const a = new Set(fs.readFileSync(champ, 'utf8').split('\n')), b = fs.readFileSync(f, 'utf8').split('\n');
  const at = b.findIndex(l => !a.has(l)) + 1;
  return at ? r.trace.filter(t => t.b.line && +t.b.line.split(':')[0] === at).length : 0;
}
// every seed of the winrate, since the booth's own fight runs on the round number (a line may fire in one seed and not another).
// One pass gives both the winrate and the flat verdict (two passes made candidates() 40% slower, and it runs before Junie).
const probe = (champ, f) => known('probe', [champ, f], () => probeNow(champ, f));
function probeNow(champ, f) {
  let won = 0, flat = '', first = '';
  for (const seed of SEEDS) {
    const r = fight(champ, f, { seed });
    first = first || r.reason;
    if (r.winner === 'challenger') won++;
    if (!flat && r.reason === 'standoff') flat = 'ends in a standoff';
    else if (!flat && lineFires(champ, f, r) < FIRE_MIN) flat = 'its line barely fires';
  }
  return { w: won / SEEDS.length, flat, first };
}
const flatWhy = c => c && c.flat ? `option ${c.flat}` : '';

function checkPair(champ, A, B) {
  if (!fs.existsSync(A) || !fs.existsSync(B)) return { ok: false, why: 'missing file' };
  if (![A, B].every(f => fs.statSync(f).isFile() && fs.statSync(f).size < 1e6)) return { ok: false, why: 'not a bot file' };
  const ca = changedLine(champ, A), cb = changedLine(champ, B);
  if (ca.count !== 1 || cb.count !== 1) return { ok: false, why: `changed lines ${ca.count}/${cb.count}` };
  if (ca.line === cb.line) return { ok: false, why: 'same change' };
  const act = l => (l.match(/(['"])(forward|retreat|attack|dodge|shield)\1/) || [])[2];
  if (act(ca.line) && act(ca.line) === act(cb.line)) return { ok: false, why: `same action (${act(ca.line)})`, lines: { A: ca.line, B: cb.line }, wa: 0, wb: 0 };
  if (farPassive(ca.line) || farPassive(cb.line)) return { ok: false, why: 'a side never closes in (passive while far)' };
  if (!legal(A) || !legal(B)) return { ok: false, why: 'illegal variant' };
  const pa = probe(champ, A), pb = probe(champ, B), wa = pa.w, wb = pb.w;
  // a passive side may be the losing one (it ends in a 5-s standoff); both passive is no fight at all. Requiring both sides
  // to trade blows made Junie miss 3 of 3 (08.12): its tempting losing idea is nearly always a dodge or a shield.
  const dull = pa.first === 'standoff' && pb.first === 'standoff';   // the first seed's ending
  if (dull) return { ok: false, why: 'both sides end in a standoff', lines: { A: ca.line, B: cb.line }, wa, wb, dull: true };
  const matters = decides(wa, wb);
  const fa = pa.flat, fb = pb.flat;
  const flat = fa ? `A ${fa}` : fb ? `B ${fb}` : undefined;
  return { ok: matters, why: matters ? '' : `choice does not matter (${wa} vs ${wb})`, wa, wb, lines: { A: ca.line, B: cb.line }, flat };
}

// Two Junie runs at once (same 35 s budget, twice the chance of a pair that matters), then a second round only if quick.
// Order of preference: a live pair that matters → a reserve change moved onto THIS champion that matters → a live pair
// that does not matter → nothing. A pair where both sides lose for sure is the worst thing a visitor can get.
// a pair compared by its code only: Junie's sentences change while the code repeats (review r6: pair 2 was pair 1 swapped, pair 5 repeated pair 4)
const codeOf = l => String(l || '').split('//')[0].replace(/\s+/g, ' ').trim();
const pairKey = l => l ? [codeOf(l.A), codeOf(l.B)].sort().join('|') : '';
// The last offer's lines live in shown.json, not only pair.json: the plugin deletes pair.json before every prepare (so a dead lane
// never re-shows a pair), which left lane blind to the last offer: 08.12 live run, visitors 2-5 all got the same shield line.
const lastOffer = out => { for (const f of ['shown.json', 'pair.json']) { try { const l = JSON.parse(fs.readFileSync(path.join(out, f), 'utf8')).lines; if (l) return l; } catch (e) {} } return null; };
// not rejected: an option whose code already stands lower in the champion's file. Junie moves it up, which changes
// priority and the result (08.12 run54: rejecting those cut LIVE pairs from 6/7 to 2/6)
// RECENT: the last 3 offered pairs (shown.json). 08.12 live run: visitor 6 got visitor 4's pair with A/B swapped, one round between.
let RECENT = [];
const notLast = (champ, l, prev) => !(prev && pairKey(l) === pairKey(prev));
const fresh = (champ, l, prev) => notLast(champ, l, prev) && !RECENT.includes(pairKey(l));
// review r7 ADV-02-5 / §4d: 3 of 12 options were lines the champion already has, and two B options repeated the previous B.
// Such a pair is not thrown away (see run54 above) but ranked below every clean pair: the visitor sees it only when the
// arena has nothing new. repeats() names what repeats, '' when the pair is clean.
const champCodes = champ => { try { return new Set(fs.readFileSync(champ, 'utf8').split('\n').map(codeOf).filter(c => /\?/.test(c))); } catch (e) { return new Set(); } };
function repeats(champ, l, prev) {
  if (!l) return '';
  if (!fresh(champ, l, prev)) return 'repeats the last pair';
  const have = champCodes(champ), last = prev ? [codeOf(prev.A), codeOf(prev.B)] : [];
  for (const k of ['A', 'B']) {
    const c = codeOf(l[k]);
    if (have.has(c)) return `${k} is already in the champion's code`;
    if (last.includes(c)) return `${k} was offered last round`;
  }
  return '';
}
const clean = (champ, l, prev) => !repeats(champ, l, prev);

async function prepare(champ, last, out, tries = 2, cacheDir = path.join(__dirname, 'cache'), parallel = +(process.env.AOR_PARALLEL || 2), defenses = 0) {
  RULES = { champHp: tiredHp(defenses) };
  fs.mkdirSync(out, { recursive: true });
  SESSION = { file: path.join(out, 'session.jsonl'), t0: Date.now() };
  try { fs.writeFileSync(SESSION.file, ''); } catch (e) { /* best effort */ }
  // first of all, so the booth screen does not say "Junie is writing" through the scouting (nothing else runs yet: the timer is honest)
  const offline = !!process.env.JUNIE_TOKEN && !(await hasNetwork());
  if (offline) say(NO_NET);
  const attempts = [];
  const cands = candidates(champ);
  const prevOffer = lastOffer(out);
  try { RECENT = JSON.parse(fs.readFileSync(path.join(out, 'shown.json'), 'utf8')).recent || []; } catch (e) { RECENT = []; }
  CHAMP = champ; HABIT = habit(champ);
  if (HABIT) say(`the champion's habit: ${HABIT.text.replace('{who} ', '').toLowerCase()}`);
  const report = scout(champ) + (HABIT ? ` Its clearest habit: it ${HABIT.act === 'forward' ? 'steps in' : HABIT.act + 's'} ${{ ready: 'when the challenger is close and ready to swing', recovering: 'while the challenger recovers from a swing', far: 'while the challenger is still far away', close: 'whenever the challenger is close', always: 'no matter what the challenger does' }[HABIT.when]} (${Math.round(HABIT.share * 100)}% of those moments). Make the winning change the one that answers this habit, and the other a sensible-sounding change that does not.` : '') + testHint(cands) +
    (prevOffer ? ` The last visitor was offered: ${codeOf(prevOffer.A)} / ${codeOf(prevOffer.B)}; do not offer either again.` : '');
  const prev = prevOffer;
  const lively = cands.filter(c => !c.flat);
  say(`test fights: ${lively.filter(c => c.w >= 0.6).length} of ${lively.length} simple one-line changes beat it`);
  // the last offer's pair.json goes now: if this preparation dies, the booth must not show that pair again as if it were new
  try { fs.unlinkSync(path.join(out, 'pair.json')); } catch (e) {}
  try { return await prepareIn(champ, last, out, tries, cacheDir, parallel, attempts, cands, report, prev, offline); } finally { cleanTemps(); }
}

async function prepareIn(champ, last, out, tries, cacheDir, parallel, attempts, cands, report, prev, offline = false) {
  let total = 0;
  let usable = null; // a clean pair whose choice did not change the result
  let rerun = null;  // a pair that matters but repeats a champion line or last round's option (ranked below clean pairs)
  for (let k = 0; k < tries && !offline; k++) {
    if (k > 0 && total > RETRY_IF_UNDER_S) break;
    const t0 = Date.now();
    say(process.env.JUNIE_TOKEN ? `asked Junie for two one-line changes · ${parallel} run${parallel > 1 ? 's' : ''} at once` : 'Junie is offline here (no token) · tested reserve');
    // each run is checked the moment it ends, and the first pair that matters is taken: the other runs are stopped
    const base = total, waiting = new Map();
    for (let i = 0; i < parallel; i++) waiting.set(i, askJunie(champ, last, report, k * parallel + i + 1).then(r => ({ ...r, j: i })));
    while (waiting.size) {
      const { work, secs, j } = await Promise.race(waiting.values());
      waiting.delete(j);
      total = base + (Date.now() - t0) / 1000;
      const A = path.join(work, 'bot_A.js'), B = path.join(work, 'bot_B.js');
      const c = check(champ, A, B);
      const again = c.ok ? (repeats(champ, c.lines, prev) || flatWhy(c)) : '';
      const n = k * parallel + j + 1, hi = Math.round(5 * Math.max(c.wa || 0, c.wb || 0)), lo = Math.round(5 * Math.min(c.wa || 0, c.wb || 0));
      if (process.env.JUNIE_TOKEN) say(c.ok && !again ? `run ${n} · 5 test fights: one wins ${hi}/5, the other ${lo}/5 ✓`
        : `run ${n} · not used: ${again || c.why}`);
      if (again) {
        c.ok = false; c.why = again;
        if (!rerun && fresh(champ, c.lines, prev)) { rerun = { A: path.join(out, '_rA.js'), B: path.join(out, '_rB.js'), c }; fs.copyFileSync(A, rerun.A); fs.copyFileSync(B, rerun.B); }
      }
      attempts.push({ secs, ...c });
      if (c.ok) {
        fs.copyFileSync(A, path.join(out, 'A.js')); fs.copyFileSync(B, path.join(out, 'B.js')); whyFromLines(c.lines, out);
        stopRuns();
        toCache(out, cacheDir);
        return write(out, { source: 'LIVE', secs: total, tries: k + 1, winrate: { A: c.wa, B: c.wb }, matters: true, lines: c.lines, attempts });
      }
      // a clean one replaces a repeating one (live run 08.12: 1 of 3 champion repeats came through this tier)
      if (c.lines && !c.dull && fresh(champ, c.lines, prev) && (!usable || (usable.dup && clean(champ, c.lines, prev)))) {
        usable = { A: path.join(out, '_A.js'), B: path.join(out, '_B.js'), c, dup: !clean(champ, c.lines, prev) };
        fs.copyFileSync(A, usable.A); fs.copyFileSync(B, usable.B);
      }
    }
  }
  // clean pairs first (no option the champion already has, none from last round), then the same sources with repeats allowed
  for (const strict of [true, false]) {
    const moved = transplant(champ, out, cacheDir, prev, strict);
    if (moved) return write(out, { source: 'CACHED', secs: total, tries, winrate: moved.winrate, matters: true, lines: moved.lines, attempts, repeat: strict ? undefined : repeats(champ, moved.lines, prev), flat: moved.flat });
    const auto = synth(champ, out, cands, prev, strict);
    if (auto) return write(out, { source: 'AUTO', secs: total, tries, winrate: auto.winrate, matters: true, lines: auto.lines, attempts, repeat: strict ? undefined : repeats(champ, auto.lines, prev) });
    if (strict && rerun) {
      fs.renameSync(rerun.A, path.join(out, 'A.js')); fs.renameSync(rerun.B, path.join(out, 'B.js')); whyFromLines(rerun.c.lines, out);
      return write(out, { source: 'LIVE', secs: total, tries, winrate: { A: rerun.c.wa, B: rerun.c.wb }, matters: true, lines: rerun.c.lines, attempts, repeat: repeats(champ, rerun.c.lines, prev) || undefined, flat: rerun.c.flat });
    }
  }
  if (usable) {
    fs.renameSync(usable.A, path.join(out, 'A.js')); fs.renameSync(usable.B, path.join(out, 'B.js')); whyFromLines(usable.c.lines, out);
    return write(out, { source: 'LIVE', secs: total, tries, winrate: { A: usable.c.wa, B: usable.c.wb }, matters: false, lines: usable.c.lines, attempts, repeat: repeats(champ, usable.c.lines, prev) || undefined, flat: usable.c.flat });
  }
  // the dead end (08.12 bench, long run): a fresh champion that no reserve change and no one-branch change beats, and no Junie.
  // NONE gave no fight, so the champion never got tired and every later visitor got NONE too. Two different arena changes that
  // do not decide the fight still give the visitor a round (labelled AUTO, matters false); the defence makes the champion tired.
  const weak = synthAny(champ, out, cands, prev);
  if (weak) return write(out, { source: 'AUTO', secs: total, tries, winrate: weak.winrate, matters: false, lines: weak.lines, attempts, repeat: repeats(champ, weak.lines, prev) || (weak.older ? 'pair shown 2-3 rounds ago (nothing newer)' : undefined), same: weak.same || undefined, flat: weak.flat });
  copyWhy(out, out, '-', '-');
  return write(out, { source: 'NONE', secs: total, tries, matters: false, attempts });
}

// The changed line of a reserve file: the one whose comment is the pair's sentence.
function reserveLine(js, txt) {
  const why = fs.existsSync(txt) ? fs.readFileSync(txt, 'utf8').trim() : '';
  const lines = fs.readFileSync(js, 'utf8').split('\n');
  const hit = why && lines.find(l => l.includes('//') && l.split('//').slice(1).join('//').trim().startsWith(why.slice(0, 40)));
  return hit ? hit.trim() : null;
}

// A reserve change put on top of THIS champion's branches, so the screen still shows "one line changed in the champion".
function insertBranch(champ, line) {
  const src = fs.readFileSync(champ, 'utf8').split('\n');
  const at = src.findIndex(l => /return\s*\(\s*$/.test(l));
  if (at < 0 || src.some(l => l.trim() === line)) return null;
  const indent = (src[at + 1] || '').match(/^\s*/)[0] || '    ';
  src.splice(at + 1, 0, indent + line);
  return src.join('\n');
}

// Last resort that never leaves a visitor without a real choice: the arena itself tries small one-branch changes
// against THIS champion and offers one that wins and one that loses, with a plain sentence for each. Shown as AUTO, not as Junie.
const COND = {
  'me.near && enemy.cooldown < 1': 'when the champion is close and ready to strike',
  'me.near && enemy.cooldown > 0': 'while the champion is recovering from a swing',
  'me.near && me.cooldown < 1': 'as soon as my attack is ready up close',
  'me.near && enemy.dodgeCooldown > 0': 'right after the champion has used its dodge',
  'me.near && enemy.guardBroken': 'the moment the champion\'s shield breaks',
  'me.hp < enemy.hp && me.near': 'up close while behind on health',
  'enemy.hp < 50': 'once the champion is below 50 health',
  'me.distance > 3': 'while still far away',
  // against a turtle champion (shield while the enemy is ready) only attacks start a fight; these two give it attacks at other
  // moments, lively and losing, so a pair still matters (08.12 bench D, champion of rounds 78-101: 2 lively candidates -> 6)
  'me.near && enemy.cooldown < 2': 'when the champion is close and almost ready to strike',
  'me.near && me.hp > 75': 'up close while above 75 health',
};
const ACT = { attack: 'Attack', dodge: 'Dodge', shield: 'Shield', forward: 'Charge in', retreat: 'Step back' };
// What the arena's own test fights say, given to Junie like test results to a developer (it may not run anything itself).
function testHint(cands) {
  cands = cands.filter(c => !c.flat);   // Junie is shown lively lines only, winners and losers
  const code = c => c.line.split('//')[0].trim();
  const good = cands.filter(c => c.w >= 0.6).sort((a, b) => b.w - a.w).slice(0, 3);
  const bad = cands.filter(c => c.w === 0).slice(0, 2);
  if (!good.length) return ' In test fights no simple one-branch change beat it; try something new.';
  return ` Test fights (branch added at the top): these WON: ${good.map(c => `${code(c)} (${Math.round(c.w * 100)}%)`).join('; ')}.` +
    (bad.length ? ` These LOST every time: ${bad.map(code).join('; ')}.` : '') +
    ' Make one of your two changes a winner (you may rephrase or refine it) and the other a tempting, sensible-sounding idea that the test fights show LOSING (like the lost ones above), so the visitor\'s pick decides the fight.';
}

function candidates(champ) {
  const tmp = tempDir('aor-s-');
  const cands = [];
  for (const [c, say] of Object.entries(COND)) for (const a of ['attack', 'dodge', 'shield', 'forward']) {
    if (farPassive(`${c} ? '${a}'`)) continue;
    const line = `${c} ? '${a}' : // ${ACT[a]} ${say}.`;
    const text = insertBranch(champ, line); if (!text) continue;
    const f = path.join(tmp, `${cands.length}.js`); fs.writeFileSync(f, text);
    // flat ones are kept, marked: only the very last tier may use them (08.12 bench D: dropping them left a dodging champion
    // with no pair at all, NONE for rounds 73-101, and a champion that never fights never gets tired, so it never ends)
    const pr = probe(champ, f);
    cands.push({ f, a, line, w: pr.w, flat: pr.flat });
  }
  return cands;
}

// [prev]: the last offer's lines; the arena's own pairs skip it too (08.12 bench, long run: the same AUTO pair twice in a row
// while the champion kept defending)
function synth(champ, out, cands = candidates(champ), prev = null, strict = false) {
  cands = cands.filter(x => !x.flat);
  const ok2 = strict ? clean : fresh;
  const win = cands.filter(x => x.w >= 0.6).sort((x, y) => y.w - x.w);
  for (const w of win) {
    const ok = x => w.w - x.w >= MATTERS && ok2(champ, { A: w.line, B: x.line }, prev);
    const lose = cands.find(x => x.a !== w.a && ok(x)) || cands.find(x => x.line !== w.line && ok(x));
    if (!lose) continue;
    fs.copyFileSync(w.f, path.join(out, 'A.js')); fs.copyFileSync(lose.f, path.join(out, 'B.js'));
    const lines = { A: w.line, B: lose.line }; whyFromLines(lines, out);
    return { winrate: { A: w.w, B: lose.w }, lines };
  }
  return null;
}

function synthAny(champ, out, cands, prev = null) {
  const by = [...cands].sort((x, y) => y.w - x.w);
  let a, b, older = false;
  // a clean pair first, as in every other tier; last of all a pair seen 2-3 rounds ago beats no round at all (bench D: NONE 3/101)
  // Last of all two lines with the same action but different conditions ("Attack as soon as ready" / "Attack when the guard
  // breaks"): against a turtle champion (shield while the enemy is ready) every dodge, shield or charge ends in a standoff, so
  // only attacks are left (08.12 bench D: NONE for rounds 78-101 with two attack candidates). Still a real choice of timing.
  let same = false, flat;
  const lively = by.filter(x => !x.flat);
  // lively lines first; only when none pair up, a pair with an empty side (flagged, so the booth and the bench know)
  for (const [ok, diff, pool] of [[clean, true, lively], [fresh, true, lively], [notLast, true, lively], [notLast, false, lively], [notLast, true, by], [notLast, false, by]]) {
    for (const x of pool) { const y = pool.find(z => z.line !== x.line && (!diff || z.a !== x.a) && codeOf(z.line) !== codeOf(x.line) && ok(champ, { A: x.line, B: z.line }, prev)); if (y) { a = x; b = y; break; } }
    if (a) { older = ok === notLast && !fresh(champ, { A: a.line, B: b.line }, prev); same = !diff; flat = a.flat ? `A ${a.flat}` : b.flat ? `B ${b.flat}` : undefined; break; }
  }
  if (!a || !b) return null;
  fs.copyFileSync(a.f, path.join(out, 'A.js')); fs.copyFileSync(b.f, path.join(out, 'B.js'));
  const lines = { A: a.line, B: b.line }; whyFromLines(lines, out);
  return { winrate: { A: a.w, B: b.w }, lines, older, same, flat };
}

function transplant(champ, out, cacheDir = path.join(__dirname, 'cache'), lastOut = lastOffer(out), strict = false) {
  const cached = fs.existsSync(cacheDir) ? fs.readdirSync(cacheDir).filter(f => /^live\d+_A\.js$/.test(f)).sort().reverse() : [];
  const tmp = tempDir('aor-t-');
  // the crowd must not see the same pair twice in a row (review r5: visitor 2 got visitor 1's pair with A/B swapped):
  // skip the reserve pairs shown in the last 5 offers, and a pair whose two lines were the last offer's lines
  const seenFile = path.join(cacheDir, '.shown.json');
  let seen = { ids: [], lines: [] };
  try { seen = JSON.parse(fs.readFileSync(seenFile, 'utf8')); } catch (e) {}
  for (const a of cached) {
    const id = a.replace(/_A\.js$/, '');
    if (seen.ids.includes(id)) continue;
    const la = reserveLine(path.join(cacheDir, `${id}_A.js`), path.join(cacheDir, `${id}_A.txt`));
    const lb = reserveLine(path.join(cacheDir, `${id}_B.js`), path.join(cacheDir, `${id}_B.txt`));
    if (!la || !lb) continue;
    if (!(strict ? clean : fresh)(champ, { A: la, B: lb }, lastOut)) continue;   // before the fights: it only reads the two lines
    const ta = insertBranch(champ, la), tb = insertBranch(champ, lb);
    if (!ta || !tb) continue;
    const A = path.join(tmp, 'A.js'), B = path.join(tmp, 'B.js');
    fs.writeFileSync(A, ta); fs.writeFileSync(B, tb);
    const c = check(champ, A, B);
    if (!c.ok) continue;
    if (strict && c.flat) continue;
    try { fs.writeFileSync(seenFile, JSON.stringify({ ids: [id, ...seen.ids].slice(0, 5) })); } catch (e) {}
    fs.copyFileSync(A, path.join(out, 'A.js')); fs.copyFileSync(B, path.join(out, 'B.js')); whyFromLines(c.lines, out);
    return { winrate: { A: c.wa, B: c.wb }, lines: c.lines, flat: c.flat };
  }
  return null;
}

// plain-English line per change; cached pairs keep theirs next to the .js files
// every good live pair also goes into the reserve, so a slow Junie falls back to a pair in today's format with its sentences
function toCache(out, cacheDir, keep = 40) {
  try {
    fs.mkdirSync(cacheDir, { recursive: true });
    const id = `live${Date.now()}`;
    for (const k of ['A', 'B']) {
      fs.copyFileSync(path.join(out, `${k}.js`), path.join(cacheDir, `${id}_${k}.js`));
      const w = path.join(out, `why_${k}.txt`); if (fs.existsSync(w)) fs.copyFileSync(w, path.join(cacheDir, `${id}_${k}.txt`));
    }
    const live = fs.readdirSync(cacheDir).filter(f => /^live\d+_A\.js$/.test(f)).sort();
    for (const old of live.slice(0, Math.max(0, live.length - keep))) for (const ext of ['_A.js', '_B.js', '_A.txt', '_B.txt']) {
      const f = path.join(cacheDir, old.replace('_A.js', ext)); if (fs.existsSync(f)) fs.unlinkSync(f);
    }
  } catch { /* the reserve is best effort */ }
}

// Review r6 ADV-03-6: the sentence must say only what the condition and action do. Junie adds purposes
// ("to counterattack harder", "to overwhelm the champion") that the code does not do. Keep "ready to strike" (a condition),
// drop any other "to <verb> ..." up to the next condition word, or to the end. Tested on the 76 cached sentences (35 cut).
function plainWhy(s) {
  s = (s || '').trim();
  const re = /\s+(?:in order to|so as to|so that|to)\s+(\w+)[^.]*/gi; let m, cut = -1;
  while ((m = re.exec(s))) {
    const before = s.slice(0, m.index).split(/\s+/).pop().toLowerCase();
    if (/^(ready|able|likely|about|prepares|prepared|trying)$/.test(before) && /^(strike|attack|hit|dodge|shield|block|swing)$/i.test(m[1])) continue;
    cut = m.index; break;
  }
  if (cut < 0) return s;
  const rest = s.slice(cut), c = rest.search(/\s(?:when|whenever|while|if|unless|as soon as|once)\s/i);
  if (c > 0) return plainWhy(s.slice(0, cut) + rest.slice(c));
  const t = s.slice(0, cut).replace(/[\s,;]+$/, '');
  return t.endsWith('.') ? t : t + '.';
}

// Writes why_A/why_B.txt and puts the same plain sentence into the changed line's comment in A.js/B.js
// (the editor shows that comment, and reserveLine() finds a cached line by it). Mutates lines so pair.json matches.
function whyFromLines(lines, out) {
  for (const k of ['A', 'B']) {
    const l = (lines && lines[k]) || '';
    const m = l.match(/\/\/\s*(.+)$/);
    const said = m ? m[1].trim() : '', plain = plainWhy(said);
    if (m && plain !== said) {
      const f = path.join(out, `${k}.js`), nl = l.replace(/\/\/\s*(.+)$/, `// ${plain}`);
      if (fs.existsSync(f)) {
        const src = fs.readFileSync(f, 'utf8').split('\n'); const i = src.findIndex(x => x.trim() === l.trim());
        if (i >= 0) { src[i] = src[i].replace(/\/\/\s*(.+)$/, `// ${plain}`); fs.writeFileSync(f, src.join('\n')); lines[k] = nl; }
      }
    }
    fs.writeFileSync(path.join(out, `why_${k}.txt`), plain.slice(0, 90));
  }
}

function copyWhy(from, out, a = 'why_A.txt', b = 'why_B.txt') {
  for (const [src, dst] of [[a, 'why_A.txt'], [b, 'why_B.txt']]) {
    const f = path.join(from, src);
    const text = fs.existsSync(f) ? plainWhy(fs.readFileSync(f, 'utf8').trim().split('\n')[0]).slice(0, 90) : '';
    fs.writeFileSync(path.join(out, dst), text);
  }
}

// Junie tends to put its stronger idea first, so the winner would almost always be A. Shuffle the sides.
function shuffle(out, meta) {
  if (Math.random() < 0.5 || !fs.existsSync(path.join(out, 'A.js'))) return meta;
  const sw = (x, y) => { const t = path.join(out, '_swap'); fs.renameSync(path.join(out, x), t); fs.renameSync(path.join(out, y), path.join(out, x)); fs.renameSync(t, path.join(out, y)); };
  sw('A.js', 'B.js');
  if (fs.existsSync(path.join(out, 'why_A.txt')) && fs.existsSync(path.join(out, 'why_B.txt'))) sw('why_A.txt', 'why_B.txt');
  if (meta.winrate) meta.winrate = { A: meta.winrate.B, B: meta.winrate.A };
  if (meta.lines) meta.lines = { A: meta.lines.B, B: meta.lines.A };
  if (meta.tags) meta.tags = { A: meta.tags.B, B: meta.tags.A };
  if (meta.conds) meta.conds = { A: meta.conds.B, B: meta.conds.A };
  if (meta.flat) meta.flat = meta.flat.replace(/^[AB]\b/, k => k === 'A' ? 'B' : 'A');   // the flag names the side after the swap
  meta.swapped = true;
  return meta;
}

function write(out, meta) {
  // review r8 ADV-01-3 / TWIN-2: the two diffs themselves, not only "wrote bot_A.js and bot_B.js". Code only (the plain sentence
  // is on the offer screen), no A/B (the sides are shuffled below), so the pane never tells which one wins.
  if (meta.lines) for (const l of [meta.lines.A, meta.lines.B]) if (l) say(`+ ${l.split('//')[0].trim().slice(0, 60)}`);
  say(meta.source === 'LIVE' ? `ready · LIVE pair, written and tested in ${meta.secs.toFixed(0)} s`
    : meta.source === 'CACHED' ? 'ready · a pair Junie wrote earlier, tested again on this champion'
    : meta.source === 'AUTO' ? "ready · the arena's own pair (no Junie pair decided the fight)" : 'no pair this time');
  SESSION = null;
  try { fs.unlinkSync(path.join(out, 'tape.txt')); } catch (e) {}
  if (HABIT) {
    meta.habit = HABIT; const tg = CHAMP && tags(CHAMP, out, HABIT); if (tg) meta.tags = tg;
    const cd = CHAMP && conds(CHAMP, out); if (cd) meta.conds = cd;
    const tp = CHAMP && tape(CHAMP, HABIT); if (tp) try { fs.writeFileSync(path.join(out, 'tape.txt'), tp); } catch (e) { /* best effort */ }
  }
  meta = shuffle(out, meta); fs.writeFileSync(path.join(out, 'pair.json'), JSON.stringify(meta, null, 1));
  if (meta.lines) try { fs.writeFileSync(path.join(out, 'shown.json'), JSON.stringify({ lines: meta.lines, recent: [pairKey(meta.lines), ...RECENT.filter(k => k !== pairKey(meta.lines))].slice(0, 3) })); } catch (e) { /* best effort */ }
  // one line per prepared pair next to the booth's history.log, so every pair's story (tries, why rejected) survives the next one
  try { fs.appendFileSync(path.join(out, '..', 'lane.log'), JSON.stringify({ at: new Date().toISOString(), source: meta.source, secs: +meta.secs.toFixed(1), matters: meta.matters, winrate: meta.winrate, repeat: meta.repeat || undefined, flat: meta.flat || undefined, rejected: (meta.attempts || []).filter(a => !a.ok).map(a => a.why) }) + '\n'); } catch { /* log is best effort */ }
  return meta;
}

module.exports = { prepare, decides, hasNetwork, habit, habitFrom, tagFor, condOf, conds, tape, check, transplant, synth, plainWhy, whyFromLines, pairKey, fresh, repeats, clean, setTired: n => { RULES = { champHp: tiredHp(n) }; } };

if (require.main === module) {
  const [cmd, champ, last, out] = process.argv.slice(2);
  const tries = +(process.argv[process.argv.indexOf('--tries') + 1]) || 2;
  const defenses = process.argv.includes('--tired') ? +process.argv[process.argv.indexOf('--tired') + 1] : 0;
  if (cmd !== 'prepare' || !out) { console.error('usage: node lane.js prepare <champion.js> "<last fight>" <outdir> [--tries 2]'); process.exit(2); }
  prepare(path.resolve(champ), last, path.resolve(out), tries, undefined, undefined, defenses).then(m => console.log(`${m.source} in ${m.secs.toFixed(1)} s, tries ${m.tries}, winrate A ${m.winrate?.A} B ${m.winrate?.B}${m.attempts.filter(a => !a.ok).map(a => ` | rejected: ${a.why}`).join('')}`));
}
