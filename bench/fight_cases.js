// Class F of the break-it bench: fight edge cases against the arena's rules. usage: node fight_cases.js <repo> <botdir>
'use strict';
const fs = require('fs'), path = require('path');
const [repo, dir] = process.argv.slice(2);
const { fight, tiredHp, TICKS } = require(path.join(repo, 'arena/arena.js'));
fs.mkdirSync(dir, { recursive: true });
const bot = (name, branches) => { const f = path.join(dir, name + '.js'); fs.writeFileSync(f, `function move(me, enemy) {\n  return (\n${branches.map(b => '    ' + b).join('\n')}\n  );\n}\nmodule.exports = { move };\n`); return f; };
const out = [];
const ok = (name, cond, why) => out.push({ name, ok: !!cond, why: cond ? '' : why });
const hpSane = r => r.trace.every(t => t.a.hp >= 0 && t.b.hp >= 0 && Number.isInteger(t.a.hp) && Number.isInteger(t.b.hp));

const brawler = bot('brawler', ["me.near ? 'attack' :", "'forward'"]);
const runner = bot('runner', ["'retreat'"]);
const turtle = bot('turtle', ["'shield'"]);
const wall = bot('wall', ["me.near ? 'shield' :", "'forward'"]);
const dodger = bot('dodger', ["me.near ? 'dodge' :", "'forward'"]);
const idler = bot('idler', ["me.near ? 'nap' :", "'forward'"]);
const loop = bot('loop', ["(() => { while (true) {} })() ? 'attack' :", "'forward'"]);
const poker = bot('poker', ["me.near && me.cooldown < 1 ? 'attack' :", "me.near ? 'retreat' :", "'forward'"]);

// double KO: both at 10 hp, both hit on the same tick with a sure hit -> both 0, the title stays
let r = fight(brawler, brawler, { seed: 1, hp: 10, hitChance: 1 });
ok('double KO: both reach 0 on one tick, champion keeps the title', r.reason === 'ko' && r.hp.champion === 0 && r.hp.challenger === 0 && r.winner === 'champion', JSON.stringify([r.winner, r.reason, r.hp]));
ok('double KO: hp never below 0 and always whole', hpSane(r), 'negative or fractional hp in the trace');
// hp exactly 0 ends the fight on that tick
r = fight(brawler, idler, { seed: 2 });
ok('hp exactly 0 ends the fight that tick (KO)', r.reason === 'ko' && r.hp.challenger === 0 && r.trace[r.trace.length - 1].b.hp === 0 && r.trace.filter(t => t.b.hp === 0).length === 1, JSON.stringify([r.reason, r.hp, r.ticks]));
ok('hp sane over a full brawl', hpSane(fight(brawler, poker, { seed: 3 })) && hpSane(fight(poker, dodger, { seed: 4 })), 'negative hp');
// both stall: nobody comes close -> sudden death at 5 s; with no attack anywhere, a standoff 3 s later, title stays
r = fight(runner, runner, { seed: 1 });
ok('both stall (run away): sudden death, then a standoff at 8 s, champion keeps the title', r.reason === 'standoff' && r.winner === 'champion' && r.ticks === 81 && r.trace[50].ev.includes('suddendeath'), JSON.stringify([r.winner, r.reason, r.ticks]));
// both shield forever: sudden death switches the shields off; whatever follows is decided by blows or a standoff, never bleed
r = fight(turtle, turtle, { seed: 1 });
ok('both shield forever: sudden death at 5 s, title decided by blows or kept in a standoff', r.trace[50].ev.includes('suddendeath') && (r.reason === 'standoff' ? r.winner === 'champion' : r.landed[0] + r.landed[1] > 0), JSON.stringify([r.winner, r.reason, r.ticks]));
// a shield held forever against an attacker breaks (GUARD BREAK) and the attacker wins
r = fight(wall, brawler, { seed: 5 });
const gb = r.trace.findIndex(t => t.ev.includes('0:guardbreak'));
ok('shield forever vs attacker: GUARD BREAK fires once per hold and the attacker wins', gb >= 0 && r.winner === 'challenger', JSON.stringify([r.winner, r.reason, gb]));
ok('after GUARD BREAK full hits land (10, not 3)', gb >= 0 && r.trace.slice(gb).some(t => t.ev.includes('1:hit10')), 'no full hit after the break');
ok('enemy.guardBroken is visible to bots after the break', gb >= 0 && fight(wall, bot('gbseen', ["enemy.guardBroken ? 'attack' :", "me.near ? 'shield' :", "'forward'"]), { seed: 5 }).trace.some(t => t.b.line && t.b.line.startsWith('3:')), 'guardBroken branch never fired');
// 20-s timeout: a fight that runs the clock
const hugger = bot('hugger', ["me.near && me.cooldown < 1 ? 'attack' :", "me.near ? 'shield' :", "'forward'"]);
r = fight(hugger, hugger, { seed: 7, hp: 1000 });
ok('20-s timeout: ends at tick 200 with a time/tiebreak/draw reason', r.ticks === TICKS && ['time', 'tiebreak', 'draw'].includes(r.reason), JSON.stringify([r.reason, r.ticks]));
ok('20-s timeout: the higher hp wins, a true draw keeps the title', r.reason !== 'time' || (r.winner === (r.hp.challenger > r.hp.champion ? 'challenger' : 'champion')), JSON.stringify([r.winner, r.hp]));
// a challenger that never lands a blow cannot take the title from a fully tired champion (no win on bleed, run 13)
r = fight(turtle, dodger, { seed: 3, champHp: tiredHp(6) });
ok('no blow from the challenger: a tired champion keeps the title', r.winner === 'champion' || r.landed[1] > 0, JSON.stringify([r.winner, r.reason, r.landed]));
// champion with no reign: full 150 hp
ok('champion with no reign has 150 hp', fight(brawler, brawler, { seed: 1, champHp: tiredHp(0) }).trace[0].a.hp === 150 && tiredHp(0) === 150, 'tiredHp(0) != 150');
ok('tired hp is capped (6 defences) and never goes up for negative input', tiredHp(100) === 102 && tiredHp(-3) === 150 && tiredHp(NaN) === 150, `${tiredHp(100)} ${tiredHp(-3)} ${tiredHp(NaN)}`);
// forfeits
r = fight(brawler, loop, { seed: 1 });
ok('challenger blows its time budget: forfeit at once, champion wins', r.reason === 'forfeit' && r.winner === 'champion' && r.ticks === 1, JSON.stringify([r.winner, r.reason, r.ticks]));
r = fight(loop, brawler, { seed: 1 });
ok('champion blows its time budget: forfeit at once, challenger wins', r.reason === 'forfeit' && r.winner === 'challenger' && r.ticks === 1, JSON.stringify([r.winner, r.reason, r.ticks]));
// determinism and the stall bleed
const x = JSON.stringify(fight(poker, dodger, { seed: 42 }).trace), y = JSON.stringify(fight(poker, dodger, { seed: 42 }).trace);
ok('same seed replays the same fight exactly', x === y, 'traces differ');
r = fight(bot('late', ["me.near && me.cooldown < 1 ? 'attack' :", "me.near ? 'shield' :", "'forward'"]), bot('coward', ["me.near && me.cooldown < 1 && me.hp > 140 ? 'attack' :", "me.near ? 'dodge' :", "'retreat'"]), { seed: 9 });
ok('a bot that stops swinging bleeds after 10 s (STALLING)', r.trace.some(t => t.ev.some(e => e.endsWith(':stalling'))) || r.ticks < 110, `no stalling event in ${r.ticks} ticks`);
// unknown action and Math: a bot may use Math, an unknown word idles
r = fight(bot('mathy', ["Math.abs(me.x - enemy.x) <= 1.5 ? 'attack' :", "'forward'"]), brawler, { seed: 1 });
ok('Math.abs works inside a bot (no error events)', !r.trace.some(t => t.ev.some(e => e.startsWith('0:err'))), (r.trace.flatMap(t => t.ev).find(e => e.startsWith('0:err')) || '').slice(0, 80));
r = fight(brawler, idler, { seed: 1 });
ok('an unknown action idles and shows as an error event, not a crash', r.trace.some(t => t.b.act === 'idle' && t.ev.some(e => e.startsWith('1:err'))), 'no idle/error');
console.log('F_JSON ' + JSON.stringify(out));
