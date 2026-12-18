// READ THE CHAMP feasibility (18.12, review r9 P0 "the pick is a guess"): how often is a one-branch change NOT decided
// before the press? For each champion (starter + reserve bots used as champions) every arena candidate line is fought
// over 5 seeds (the booth's SEEDS) and 20 seeds. Band = wins 3-4 of 5 for the answer, 1-2 of 5 for the other side.
// usage: node bench/band_probe.js [maxChampions]
'use strict';
const fs = require('fs'), path = require('path'), os = require('os');
const { fight } = require('../arena/arena');
const ARENA = path.join(__dirname, '..', 'arena');
const COND = ['me.near && enemy.cooldown < 1', 'me.near && enemy.cooldown > 0', 'me.near && me.cooldown < 1',
  'me.near && enemy.dodgeCooldown > 0', 'me.near && enemy.guardBroken', 'me.hp < enemy.hp && me.near', 'enemy.hp < 50',
  'me.near && enemy.cooldown < 2', 'me.near && me.hp > 75'];
const ACTS = ['attack', 'dodge', 'shield', 'forward'];
const S5 = [11, 12, 13, 14, 15], S20 = Array.from({ length: 20 }, (_, i) => 11 + i);

function insertBranch(src, line) {
  const l = src.split('\n'); const at = l.findIndex(x => /return\s*\(\s*$/.test(x));
  if (at < 0) return null; l.splice(at + 1, 0, '    ' + line); return l.join('\n');
}
const tmp = fs.mkdtempSync(path.join(os.tmpdir(), 'aor-band-'));
const all = fs.readdirSync(path.join(ARENA, 'cache')).filter(f => /^live\d+_A\.js$/.test(f)).sort().map(f => path.join(ARENA, 'cache', f));
const step = +process.argv[3] || 1;
const champs = [path.join(ARENA, 'bots', 'starter.js'), ...all.filter((_, i) => i % step === 0)];
const max = +process.argv[2] || 25;
const rows = [];
let k = 0;
for (const champ of champs.slice(0, max)) {
  const src = fs.readFileSync(champ, 'utf8');
  const cands = []; const t0 = Date.now();
  for (const c of COND) for (const a of ACTS) {
    const text = insertBranch(src, `${c} ? '${a}' :`); if (!text) continue;
    const f = path.join(tmp, `${k++}.js`); fs.writeFileSync(f, text);
    const w5 = S5.filter(seed => fight(champ, f, { seed }).winner === 'challenger').length;
    const w20 = S20.filter(seed => fight(champ, f, { seed }).winner === 'challenger').length;
    cands.push({ line: `${c} ? '${a}'`, a, w5, w20 });
  }
  const hi = cands.filter(x => x.w5 === 3 || x.w5 === 4), lo = cands.filter(x => x.w5 === 1 || x.w5 === 2);
  const pair = hi.some(h => lo.some(l => l.a !== h.a));
  const hist = [0, 1, 2, 3, 4, 5].map(n => cands.filter(x => x.w5 === n).length);
  const H = cands.filter(x => x.w20 >= 12 && x.w20 <= 16), L = cands.filter(x => x.w20 >= 4 && x.w20 <= 8);
  const pair20 = H.flatMap(h => L.filter(l => l.a !== h.a).map(l => `${h.line} ${h.w20}/20 vs ${l.line} ${l.w20}/20`));
  rows.push({ champ: path.basename(champ), n: cands.length, hist, band: pair, pair20: pair20.length, ex: pair20[0] || '', ms: Date.now() - t0, all: cands.map(x => x.w20).sort((a, b) => b - a),
    w20mid: cands.filter(x => x.w20 >= 4 && x.w20 <= 16).length });
}
fs.rmSync(tmp, { recursive: true, force: true });
// W20HIST
for (const r of rows) if (process.env.W20HIST) console.log(r.champ, 'w20 sorted:', r.all.join(' '));
for (const r of rows) console.log(`${r.champ.padEnd(26)} n=${r.n} wins-of-5 hist ${r.hist.join('/')}  band pair: ${r.band ? 'YES' : 'no'}  20-seed 20-80%: ${r.w20mid}  20-seed band pairs: ${r.pair20} (${(r.ms/1000).toFixed(0)} s)  ${r.ex}`);
const yes = rows.filter(r => r.band).length;
console.log(`champions with a 20-seed pair 12-16/20 vs 4-8/20 (different actions): ${rows.filter(r => r.pair20).length}/${rows.length}`);
const tot = rows.reduce((a, r) => a.map((v, i) => v + r.hist[i]), [0, 0, 0, 0, 0, 0]);
console.log(`\nchampions with a 3-4 vs 1-2 pair (different actions): ${yes}/${rows.length}`);
console.log(`all candidates, wins of 5 = 0..5: ${tot.join(' / ')} (mid 1-4: ${tot.slice(1, 5).reduce((a, b) => a + b, 0)} of ${tot.reduce((a, b) => a + b, 0)})`);
