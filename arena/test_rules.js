// Rule invariants the booth depends on (07.12 balance pass). Run: node test_rules.js — exits 1 on any failure.
'use strict';
const { fight, tiredHp } = require('./arena');
const lane = require('./lane');
const fs = require('fs'), os = require('os'), path = require('path');
const tmp = fs.mkdtempSync(path.join(os.tmpdir(), 'aor-test-'));
const bot = (name, branches) => { const f = path.join(tmp, name + '.js'); fs.writeFileSync(f, `function move(me, enemy) {\n  return (\n${branches.map(b => '    ' + b).join('\n')}\n  );\n}\nmodule.exports = { move };\n`); return f; };
let fails = 0; const ok = (cond, what) => { console.log(`${cond ? 'ok  ' : 'FAIL'} ${what}`); if (!cond) fails++; };

const starter = path.join(__dirname, 'bots/starter.js');
const turtle = bot('turtle', ["me.near && enemy.cooldown < 1 ? 'shield' :", "me.near && me.cooldown < 1 ? 'attack' :", "me.near ? 'attack' :", "'forward'"]);
const dodger = bot('dodger', ["me.near ? 'dodge' :", "'forward'"]);
const breaker = bot('breaker', ["me.near && enemy.guardBroken ? 'attack' :", "me.near && enemy.cooldown < 1 ? 'shield' :", "me.near && me.cooldown < 1 ? 'attack' :", "me.near ? 'attack' :", "'forward'"]);

ok(tiredHp(0) === 150 && tiredHp(1) === 142 && tiredHp(6) === 102 && tiredHp(60) === 102, 'tired: −8 hp per defense, capped at 6 defenses');
for (let a = 0; a <= 5; a++) for (let b = 0; b <= 5; b++) if (lane.decides(a / 5, b / 5) !== (Math.abs(a - b) >= 2)) ok(false, `a pick decides at a gap of 2 wins of 5: ${a} vs ${b}`);
ok(lane.decides(3 / 5, 1 / 5) && !lane.decides(2 / 5, 1 / 5), 'a pick decides at a gap of 2 wins of 5, whatever the rounding');
const first = fight(starter, starter, { seed: 1, champHp: tiredHp(2) }).trace[0];
ok(first.a.hp === 134 && first.b.hp === 150, 'tired hp applies to the champion only');

// review r8: two turtles (shield while the enemy is ready) used to stand still 5 s. Now sudden death at 5 s switches the
// shields off, both fall through to their own attack lines and blows land; the tired champion fights on its lower hp
const st = fight(turtle, turtle, { seed: 3, champHp: tiredHp(6) });
const sdAt = st.trace.findIndex(t => t.ev.includes('suddendeath'));
ok(sdAt === 50 && st.reason === 'ko' && st.landed[0] + st.landed[1] > 0, `mirror turtles: sudden death at 5 s, then a real fight (${st.reason} at ${st.ticks}, sudden death at ${sdAt})`);
// two bots with no attack at all: still a standoff, 3 s into sudden death, before the 10-s stall bleed (run 13)
const nr = bot('noreach', ["me.near ? 'shield' :", "'retreat'"]);
const st2 = fight(nr, nr, { seed: 3, champHp: tiredHp(6) });
ok(st2.reason === 'standoff' && st2.winner === 'champion' && st2.ticks === 81, `no attack on either side: standoff at 8 s, title stays (${st2.reason}, ${st2.ticks})`);
const dz = fight(turtle, dodger, { seed: 3, champHp: tiredHp(6) });
ok(dz.winner === 'champion', `a bot that only dodges cannot win on bleed against a tired champion (${dz.reason})`);

// guardBroken is visible and gives an answer to the turtle
let seen = false;
const probe = bot('probe', ["me.near && enemy.guardBroken ? 'attack' :", "me.near ? 'shield' :", "'forward'"]);
for (const t of fight(turtle, probe, { seed: 4 }).trace) if (t.b.line && t.b.line.startsWith('3:')) seen = true;   // line 3 = first branch (line 1 function, line 2 return
ok(seen, 'enemy.guardBroken becomes true and the branch reading it fires');
const wins = [11, 12, 13, 14, 15].filter(seed => fight(turtle, breaker, { seed, champHp: tiredHp(1) }).winner === 'challenger').length;
ok(wins >= 3, `the guard-break answer beats a once-tired turtle (${wins}/5)`);

// the arena's own pair maker finds a choice that matters against the turtle once it is tired
lane.setTired(2); const out = path.join(tmp, 'auto'); fs.mkdirSync(out);
const p = lane.synth(turtle, out);
ok(p && Math.abs(p.winrate.A - p.winrate.B) >= 0.4, `AUTO pair matters against a tired turtle (${p && JSON.stringify(p.winrate)})`);
ok(p && fs.readFileSync(path.join(out, 'why_A.txt'), 'utf8').length > 10, 'AUTO pair has a plain sentence');

// sandbox (08.12 break-it bench): nothing the bot touches comes from the host, nothing it returns or throws runs outside its budget
const raw = (name, src) => { const f = path.join(tmp, name + '.js'); fs.writeFileSync(f, src); return f; };
const esc = bot('esc', ["typeof me.constructor.constructor('return process')().pid === 'number' ? 'attack' :", "'forward'"]);
ok(fight(starter, esc, { seed: 1 }).trace.every(t => t.b.act !== 'attack'), 'me.constructor.constructor does not reach the host process');
const esc2 = bot('esc2', ["typeof __aorHit.constructor('return process')().pid === 'number' ? 'attack' :", "'forward'"]);
ok(fight(starter, esc2, { seed: 1 }).trace.every(t => t.b.act !== 'attack'), 'the hit hook does not reach the host process');
for (const [name, src] of [['toString that never returns', "function move() { return { toString() { while (true) {} } }; }\nmodule.exports = { move };\n"],
  ['thrown object whose message never returns', "function move() { throw { get message() { while (true) {} } }; }\nmodule.exports = { move };\n"],
  ['promise job that never ends', "function move() { Promise.resolve().then(() => { while (true) {} }); return 'attack'; }\nmodule.exports = { move };\n"]]) {
  const r = require('child_process').spawnSync(process.execPath, [path.join(__dirname, 'arena.js'), starter, raw('h' + name.length, src)], { timeout: 15000, encoding: 'utf8' });
  ok(r.status === 0 && /^champion by (forfeit|ko)/.test(r.stdout), `a bot with a ${name} cannot hang the arena (${r.signal || r.stdout.trim().slice(0, 40)})`);
}
let syn; try { syn = fight(starter, raw('syn', "function move( { return 'attack' }\nmodule.exports = { move };\n"), { seed: 1 }); } catch (e) { syn = null; }
ok(syn && syn.winner === 'champion' && syn.trace[0].ev.some(e => e.startsWith('1:err syntax')), 'a bot that does not parse idles with the reason, the arena does not crash');
ok(!fight(bot('mathy', ["Math.abs(me.x - enemy.x) <= 1.5 ? 'attack' :", "'forward'"]), starter, { seed: 1 }).trace.some(t => t.ev.some(e => e.startsWith('0:err'))), 'Math.abs works inside a bot');

// the dead end (08.12 bench, long run): a fresh champion that no reserve and no one-branch change beats, Junie unreachable.
// The lane must still give the visitor a round (AUTO, matters false), or the champion never tires and the booth stays empty.
const hard = raw('hard', "// Arena bot. Called every tick, no memory between calls.\n// me / enemy: { hp, x, near, cooldown, dodgeCooldown, guardBroken, distance }\nfunction move(me, enemy) {\n  return (\n    me.near && me.cooldown < 1 ? 'attack' : // Attack nearby enemy when weapon is ready.\n    me.near && me.dodgeCooldown < 1 ? 'dodge' : // Dodge attacks.\n    me.near && me.cooldown < 1 ? 'attack' : // Attack immediately when ready to strike first.\n    me.near && enemy.cooldown < 1 ? 'shield' : // Shield when the champion is close and ready to strike.\n    me.near && me.cooldown < 1 ? 'attack' : // Attack the enemy when close and ready to strike.\n    me.near && enemy.cooldown < 1 ? 'dodge' : // Dodge ready enemy strikes.\n    me.near ? 'attack' :\n    'forward'\n  );\n}\nmodule.exports = { move };\n");
(async () => {
  const pathWas = process.env.PATH; process.env.PATH = '/nonexistent';   // no Junie at all
  lane.setTired(0); const dead = path.join(tmp, 'dead'), empty = path.join(tmp, 'emptycache'); fs.mkdirSync(empty);
  const m = await lane.prepare(hard, 'x', dead, 1, empty, 1, 0); process.env.PATH = pathWas;
  ok(m.source === 'AUTO' && fs.existsSync(path.join(dead, 'A.js')), `no Junie, no reserve, unbeatable fresh champion: still a pair (${m.source})`);
  process.env.PATH = '/nonexistent';
  const m2 = await lane.prepare(hard, 'x', dead, 1, empty, 1, 1); process.env.PATH = pathWas;
  ok(m2.source !== 'NONE' && lane.pairKey(m2.lines) !== lane.pairKey(m.lines), 'the next visitor does not get the same arena pair again');
  console.log(fails ? `${fails} FAILED` : 'all rules hold');
  process.exit(fails ? 1 : 0);
})();
