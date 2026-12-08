// Game-balance metrics over Junie pairs, averaged over seeds.
// choice matters = |winrate(A) - winrate(B)| >= 0.4 against the same champion over the same seeds.
const { fight } = require('./arena');
const fs = require('fs'), path = require('path');
const dir = process.argv[2];
const rules = JSON.parse(process.argv[3] || '{}');
const SEEDS = [1, 2, 3, 4, 5];
const ids = [...new Set(fs.readdirSync(dir).filter(f => /_A\.js$/.test(f)).map(f => f.split('_')[0]))];
const all = fs.readdirSync(dir).filter(f => f.endsWith('.js')).map(f => path.join(dir, f));
let n = 0, matters = 0, draws = 0, chall = 0, fights = 0, dko = 0, ticks = 0;
for (const c of all.filter((_, k) => k % 2 === 0)) for (const id of ids) {
  const A = path.join(dir, `${id}_A.js`), B = path.join(dir, `${id}_B.js`);
  if (c === A || c === B) continue;
  const wr = [A, B].map(f => { let w = 0; for (const seed of SEEDS) { const r = fight(c, f, { ...rules, seed }); fights++; ticks += r.ticks;
    if (r.reason === 'draw') draws++; if (r.reason === 'ko' && r.hp.champion === r.hp.challenger) dko++;
    if (r.winner === 'challenger') { w++; chall++; } } return w / SEEDS.length; });
  n++; if (Math.abs(wr[0] - wr[1]) >= 0.4) matters++;
}
console.log(JSON.stringify(rules), `| choice matters ${(100*matters/n).toFixed(0)}% | challenger wins ${(100*chall/fights).toFixed(0)}% | draws ${(100*draws/fights).toFixed(0)}% | double KO ${(100*dko/fights).toFixed(0)}% | avg ${(ticks/fights/10).toFixed(1)} s`);
