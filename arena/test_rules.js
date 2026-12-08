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
const first = fight(starter, starter, { seed: 1, champHp: tiredHp(2) }).trace[0];
ok(first.a.hp === 134 && first.b.hp === 150, 'tired hp applies to the champion only');

// a fight where nobody lands a blow ends as a standoff at 10 s and the champion keeps the title, even when tired
const st = fight(turtle, turtle, { seed: 3, champHp: tiredHp(6) });
ok(st.reason === 'standoff' && st.winner === 'champion' && st.ticks <= 51, `mirror turtles: standoff at 5 s, title stays (${st.reason}, ${st.ticks} ticks)`);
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

console.log(fails ? `${fails} FAILED` : 'all rules hold');
process.exit(fails ? 1 : 0);
