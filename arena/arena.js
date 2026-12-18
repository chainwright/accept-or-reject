// Accept or Reject — arena engine.
// Two bots fight on a 1-D track for 20 s (200 ticks). Each tick both bots see the same
// snapshot and return one action. Bot code runs in a fresh vm context every tick, so a bot
// cannot keep state between ticks (no globals, no properties on its own function).
//
// usage: node arena.js <champion.js> <challenger.js> [--seed N] [--json]
'use strict';
const fs = require('fs');
const vm = require('vm');
const util = require('util');

const TICKS = 200;          // 20 s at 10 ticks/s
const TRACK = 10;           // track length, units
const STEP = 0.5;           // move per tick
const REACH = 1.5;          // attack reach
const HIT = 10, SHIELDED_HIT = 3;
const ATTACK_CD = 3, DODGE_CD = 5;
const CALL_MS = 25;         // per-call time budget
const ACTIONS = ['forward', 'retreat', 'attack', 'dodge', 'shield'];

// Every action literal becomes (__aorHit(line, col), 'x'), so only the branch that was actually evaluated reports itself.
// The booth uses this to light up the exact line (and column) that drove each move. Line numbers match the bot file.
// Sudden death (review r8): after 5 s with no blow, defence stops working. In the sudden-death copy of a bot every dodge,
// shield or retreat branch is switched off (its condition becomes false), so the bot falls through to its own next branch;
// a defensive default becomes a charge. Line numbers stay, so the booth still lights the bot's own lines.
const DEF = /^(\s*)(.+?)(\s*\?\s*)(['"])(dodge|shield|retreat)\4(\s*:)/;
function suddenDeath(src) {
  return src.split('\n').map(l => {
    const code = l.split('//')[0];
    if (DEF.test(code)) return l.replace(DEF, (m, sp, cond, q, k, act, colon) => `${sp}false${q}${k}${act}${k}${colon}`);
    if (/^\s*(['"])(dodge|shield|retreat)\1\s*$/.test(code)) return l.replace(/(['"])(dodge|shield|retreat)\1/, "'forward'");
    return l;
  }).join('\n');
}
function instrument(src) {
  return src.split('\n').map((l, i) =>
    l.replace(/(['"])(forward|retreat|attack|dodge|shield)\1/g, (m, q, a, off) => `(__aorHit(${i + 1},${off}),${m})`)).join('\n');
}

// Everything the bot can touch is made INSIDE its context: the snapshot arrives as a JSON string and is parsed there, and the
// result leaves as one primitive string built by our wrapper. 08.12 break-it bench: with me/enemy/module/__aorHit/Math made in
// the host, `me.constructor.constructor('return process')()` reached the real process (process.exit killed the arena and
// the lane); a returned or thrown object whose toString/message never returns hung the host outside the 25-ms budget; a
// promise job ran after the budget and hung it too; and Math had no functions (Math's props are not enumerable).
function compile(file, sd = false) {
  const raw = fs.readFileSync(file, 'utf8');
  const src = instrument(sd ? suddenDeath(raw) : raw);
  // CommonJS shape: the bot does module.exports = { move }.
  try { return new vm.Script(wrap(src), { filename: file }); }
  catch (e) {   // a file that does not parse idles every tick with the reason, instead of crashing the arena (and the lane with it)
    return new vm.Script(`'err\\u0000' + ${JSON.stringify('syntax: ' + String(e && e.message).slice(0, 60))}`);
  }
}
const wrap = src => `(function () {
var __aorF = '', __aorS = JSON.parse(__aorSnap), me = Object.freeze(__aorS.me), enemy = Object.freeze(__aorS.enemy);
Math.random = function () { return 0.5; }; Object.freeze(Math);
var module = { exports: {} }, __aorHit = function (l, c) { __aorF = l + ':' + c; };
try {
(function (module, exports, me, enemy, __aorHit) {${src}
})(module, module.exports, me, enemy, __aorHit);
var r = module.exports.move(me, enemy);
return typeof r === 'string' ? 'ok\u0000' + r + '\u0000' + __aorF : 'bad\u0000' + typeof r;
} catch (e) { var m = 'threw'; try { m = e instanceof Error ? String(e.message) : 'threw ' + typeof e; } catch (e2) {} return 'err\u0000' + m; }
})()`;

function view(self, other) {
  const distance = Math.abs(self.x - other.x);
  const near = distance <= REACH;
  // guardBroken: the shield has been held too long and no longer blocks; without it a "shield when the enemy is ready" bot
  // had no answer at all (07.12: 0 of 36 one-line changes beat it at any hp)
  const pub = b => Object.freeze({ hp: b.hp, x: b.x, near, cooldown: b.cd, dodgeCooldown: b.dcd, guardBroken: !!b.broken });
  return { me: pub(self), enemy: pub(other), distance };
}

function decide(script, self, other) {
  const v = view(self, other);
  const snap = JSON.stringify({ me: { ...v.me, distance: v.distance }, enemy: { ...v.enemy, distance: v.distance } });
  // afterEvaluate: promise jobs run inside the same time budget, not after it on the host's queue
  const ctx = vm.createContext({ __aorSnap: snap }, { microtaskMode: 'afterEvaluate' });
  let r;
  try {
    r = script.runInContext(ctx, { timeout: CALL_MS });
  } catch (e) {
    // read only an own data property of a real error (the timeout one): a getter or a proxy would run bot code with no budget
    const d = !util.types.isProxy(e) && util.types.isNativeError(e) ? Object.getOwnPropertyDescriptor(e, 'message') : null;
    return { act: 'idle', err: d && typeof d.value === 'string' ? d.value.slice(0, 80) : 'threw' };
  }
  if (typeof r !== 'string') return { act: 'idle', err: `illegal ${typeof r}` };
  const [kind, a, line] = r.split('\u0000');
  if (kind === 'ok' && ACTIONS.includes(a)) return { act: a, line: line || null };
  if (kind === 'err') return { act: 'idle', err: String(a).slice(0, 80) };
  return { act: 'idle', err: `illegal ${String(kind === 'ok' ? a : a || kind).slice(0, 30)}` };
}

// A champion that keeps the title gets tired: each defense costs it TIRED_STEP hp at the start of the next fight (up to TIRED_MAX
// defenses). Without it an evolved champion beat 49–50 of 50 one-line changes (07.12 probe), and visitors lost 150/0.
const TIRED_STEP = +(process.env.AOR_TIRED_STEP || 8), TIRED_MAX = 6;
const tiredHp = (defenses, hp = 150) => hp - TIRED_STEP * Math.min(Math.max(0, defenses | 0), TIRED_MAX);
const DEFAULT_RULES = { shrinkFrom: 120, shrinkRate: 0.04, parry: 2, counter: 15, tiebreak: true, hitChance: 0.8, seed: 1, hp: 150, shieldHit: SHIELDED_HIT, dodgeCd: DODGE_CD, shieldMax: 6, stallFrom: 100, stallWindow: 20, stallCost: 2, standoffAt: 50, suddenDeath: process.env.AOR_SUDDEN !== '0' };

// small seeded PRNG: the same seed replays the same fight exactly
function rng(seed) { let a = seed >>> 0; return () => { a = (a + 0x6D2B79F5) >>> 0; let t = a; t = Math.imul(t ^ (t >>> 15), t | 1); t ^= t + Math.imul(t ^ (t >>> 7), t | 61); return ((t ^ (t >>> 14)) >>> 0) / 4294967296; }; }

function fight(champFile, challFile, rules = DEFAULT_RULES) {
  const R = { ...DEFAULT_RULES, ...rules };
  let s = [compile(champFile), compile(challFile)], sd = false;
  const landed = [0, 0];
  const roll = rng(R.seed);
  let lo = 0, hi = TRACK;
  const b = [{ hp: R.champHp ?? R.hp, x: 0, cd: 0, dcd: 0, riposte: 0, dir: 1, shieldRun: 0, lastSwing: 0 }, { hp: R.hp, x: TRACK, cd: 0, dcd: 0, riposte: 0, dir: -1, shieldRun: 0, lastSwing: 0 }];
  const ticks = [];
  const timeouts = [0, 0];
  let winner = null, reason = 'time';
  for (let t = 0; t < TICKS; t++) {
    // what both bots saw when they decided (READ THE CHAMP 18.12: the champion's habit is "what it does when YOU are ready
    // to swing / recovering / far", which needs the state before the tick, not after it)
    const seen = { near: Math.abs(b[0].x - b[1].x) <= REACH, cd: [b[0].cd, b[1].cd], dcd: [b[0].dcd, b[1].dcd] };
    const d = [decide(s[0], b[0], b[1]), decide(s[1], b[1], b[0])];
    const ev = [];
    // 0) late in the fight the walls close in, so nobody can run the clock out
    if (R.shrinkFrom != null && t >= R.shrinkFrom) { lo = Math.min(lo + R.shrinkRate, TRACK / 2 - 0.5); hi = Math.max(hi - R.shrinkRate, TRACK / 2 + 0.5); }
    // 1) movement
    for (let i = 0; i < 2; i++) {
      const me = b[i];
      if (d[i].act === 'forward') me.x += STEP * me.dir;
      if (d[i].act === 'retreat') me.x -= STEP * me.dir;
      me.x = Math.max(lo, Math.min(hi, me.x));
    }
    // bots cannot pass through each other
    if ((b[1].x - b[0].x) < 0.5) { const mid = (b[0].x + b[1].x) / 2; b[0].x = mid - 0.25; b[1].x = mid + 0.25; }
    const dodging = [0, 1].map(i => d[i].act === 'dodge' && b[i].dcd === 0);
    // a shield held too long breaks: it stops blocking until the bot lowers it
    const shielding = [0, 1].map(i => {
      if (d[i].act !== 'shield') { b[i].shieldRun = 0; b[i].broken = false; return false; }
      b[i].shieldRun++;
      if (R.shieldMax && b[i].shieldRun > R.shieldMax) { if (b[i].shieldRun === R.shieldMax + 1) ev.push(`${i}:guardbreak`); b[i].broken = true; return false; }
      return true;
    });
    for (let i = 0; i < 2; i++) if (d[i].act === 'attack') b[i].lastSwing = t;
    // 2) attacks resolve simultaneously
    const dmg = [0, 0];
    for (let i = 0; i < 2; i++) {
      const j = 1 - i;
      if (d[i].act !== 'attack') continue;
      if (b[i].cd > 0) { ev.push(`${i}:attack-on-cooldown`); continue; }
      b[i].cd = ATTACK_CD + 1; // +1: the end-of-tick decrement below runs this same tick
      if (Math.abs(b[i].x - b[j].x) > REACH) { ev.push(`${i}:whiff`); continue; }
      if (dodging[j]) { ev.push(`${j}:dodged`); b[j].riposte = 3; continue; }
      if (roll() > R.hitChance) { ev.push(`${i}:miss`); continue; }
      let h = shielding[j] ? R.shieldHit : HIT;
      if (b[i].riposte > 0 && R.counter) { h = shielding[j] ? R.shieldHit : R.counter; ev.push(`${i}:counter`); b[i].riposte = 0; }
      if (shielding[j] && R.parry) { b[i].cd += R.parry; ev.push(`${j}:parry`); }
      dmg[j] += h; landed[i] += h; ev.push(`${i}:hit${h}`);
    }
    // late in the fight, a bot that has not swung for a while bleeds: stalling never wins the clock
    if (R.stallFrom != null && t >= R.stallFrom) for (let i = 0; i < 2; i++) {
      if (t - b[i].lastSwing >= R.stallWindow) { dmg[i] += R.stallCost; if ((t - b[i].lastSwing) % 10 === 0) ev.push(`${i}:stalling`); }
    }
    for (let i = 0; i < 2; i++) {
      b[i].hp = Math.max(0, b[i].hp - dmg[i]);
      if (b[i].cd > 0) b[i].cd--; // cooldown always ticks down, spamming attack does not freeze it
      if (dodging[i]) b[i].dcd = R.dodgeCd; else if (b[i].dcd > 0) b[i].dcd--;
      if (b[i].riposte > 0 && !(dodging[i] && ev.includes(`${i}:dodged`))) b[i].riposte--;
      if (d[i].err) { ev.push(`${i}:err ${d[i].err}`); if (/timed out/.test(d[i].err)) timeouts[i]++; }
    }
    ticks.push({ t, a: { x: b[0].x, hp: b[0].hp, act: d[0].act, line: d[0].line }, b: { x: b[1].x, hp: b[1].hp, act: d[1].act, line: d[1].line }, ev, seen });
    // nobody has landed a blow after 5 s: a standoff, the title stays and the booth moves on. In 184 cached fights the first
    // blow came at tick 10 (p50/p90) and never after tick 34. Without this rule a tired champion lost no-contact fights on bleed (run 13).
    if (R.standoffAt != null && t >= R.standoffAt && landed[0] + landed[1] === 0) {
      // still no blow 3 s into sudden death: neither bot has any attack left, a true standoff (without this, two bots that
      // never swing would reach the 10-s stall bleed and a tired champion would lose to doing nothing, run 13)
      if (!R.suddenDeath || t >= R.standoffAt + 30) { reason = 'standoff'; winner = 'champion'; break; }
      if (!sd) { sd = true; s = [compile(champFile, true), compile(challFile, true)]; ev.push('suddendeath'); }
    }
    if (timeouts[0] || timeouts[1]) { // a bot that blows its time budget forfeits at once
      reason = 'forfeit'; winner = timeouts[1] ? 'champion' : 'challenger'; break;
    }
    if (b[0].hp === 0 || b[1].hp === 0) {
      reason = 'ko';
      winner = b[0].hp === b[1].hp ? 'champion' : (b[0].hp > b[1].hp ? 'champion' : 'challenger');
      break;
    }
  }
  if (!winner) {
    if (b[1].hp !== b[0].hp) winner = b[1].hp > b[0].hp ? 'challenger' : 'champion';
    else if (R.tiebreak && landed[0] !== landed[1]) { winner = landed[1] > landed[0] ? 'challenger' : 'champion'; reason = 'tiebreak'; }
    else { winner = 'champion'; reason = 'draw'; } // a true draw keeps the title
  }
  return { winner, reason, landed, hp: { champion: b[0].hp, challenger: b[1].hp }, ticks: ticks.length, trace: ticks };
}

module.exports = { fight, tiredHp, ACTIONS, TICKS, DEFAULT_RULES };

if (require.main === module) {
  const args = process.argv.slice(2);
  const [champ, chall] = args.filter((a, i) => !a.startsWith('--') && !['--seed', '--tired'].includes(args[i - 1]));
  const seedAt = args.indexOf('--seed');
  const rules = seedAt >= 0 ? { seed: +args[seedAt + 1] } : {};
  const tiredAt = args.indexOf('--tired');
  if (tiredAt >= 0) rules.champHp = tiredHp(+args[tiredAt + 1]);
  const t0 = Date.now();
  const r = fight(champ, chall, rules);
  r.ms = Date.now() - t0;
  if (args.includes('--json')) { console.log(JSON.stringify(r)); }
  else if (args.includes('--lines')) {
    // plain format for the plugin: header, then one line per tick
    console.log(`RESULT ${r.winner} ${r.reason} ${r.hp.champion} ${r.hp.challenger} ${r.ticks}`);
    for (const t of r.trace) console.log(`T ${t.a.x.toFixed(2)} ${t.a.hp} ${t.a.act} ${t.b.x.toFixed(2)} ${t.b.hp} ${t.b.act} ${t.ev.join(',').replace(/\s+/g, '_') || '-'} ${t.a.line || '-'} ${t.b.line || '-'}`);
  } else {
    const errs = r.trace.flatMap(x => x.ev.filter(e => e.includes('err'))).length;
    console.log(`${r.winner} by ${r.reason} after ${r.ticks} ticks; hp champ ${r.hp.champion} / chall ${r.hp.challenger}; errors ${errs}; ${r.ms} ms`);
  }
}
