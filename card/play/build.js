// Writes fights.js for the browser round: the booth's own arena plays three fights, the page only replays them.
//   node card/play/build.js          write fights.js
//   node card/play/build.js --check  exit 1 if fights.js is not what the arena says today
// The bots are the files of the filmed session: KAI the starter, Junie's two changes for the second visitor, MAY's bot and DAN's.
// Seeds and tired steps are the ones the booth used (Engine.liveSeed: visitor 2 -> 12, visitor 6 -> 11; KAI had held the title once).
'use strict';
const fs = require('fs'), path = require('path');
const { fight, tiredHp } = require('../../arena/arena.js');
const bot = n => path.join(__dirname, 'bots', n + '.js');
const line = l => (l ? +l.split(':')[0] : 0);
function run(champ, chall, seed, tired) {
  const r = fight(bot(champ), bot(chall), { seed, champHp: tiredHp(tired), suddenDeath: true });
  // one row per tick: x, hp, act, line of the champion, the same for the challenger, events
  return { winner: r.winner, hp: [r.hp.champion, r.hp.challenger], full: [tiredHp(tired), 150],
    t: r.trace.map(t => [+t.a.x.toFixed(2), t.a.hp, t.a.act, line(t.a.line), +t.b.x.toFixed(2), t.b.hp, t.b.act, line(t.b.line), t.ev.join(',')]) };
}
const F = { A: run('kai', 'a_shield', 12, 1), B: run('kai', 'b_swing', 12, 1), later: run('may', 'dan', 11, 0) };
// what the page says in words must be true of the fights
const must = (ok, what) => { if (!ok) { console.error('NOT TRUE: ' + what); process.exit(1); } };
must(F.A.winner === 'challenger', 'the shield beats KAI');
must(F.B.winner === 'champion', 'the swing loses to KAI');
must(F.later.winner === 'champion', 'MAY keeps the title against DAN');
const fired = F.later.t.filter(t => t[3] === 6).length;
must(fired === 35, `your line (6) fires 35 times in MAY's bot, got ${fired}`);
const out = '// made by build.js from the arena, do not edit\nwindow.FIGHTS = ' + JSON.stringify(F) + ';\n';
const file = path.join(__dirname, 'fights.js');
if (process.argv.includes('--check')) { must(fs.readFileSync(file, 'utf8') === out, 'fights.js is up to date'); console.log('play: fights match the arena'); }
else { fs.writeFileSync(file, out); console.log(`fights.js ${out.length} bytes: A ${F.A.t.length} ticks hp ${F.A.hp}, B ${F.B.t.length} ticks hp ${F.B.hp}, later ${F.later.t.length} ticks, line 6 fired ${fired}`); }
