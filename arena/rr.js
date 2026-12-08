// round robin over a folder of bots: how decisive are fights, how varied are winners
const { fight } = require('./arena');
const fs = require('fs'), path = require('path');
const dir = process.argv[2];
const files = fs.readdirSync(dir).filter(f => f.endsWith('.js')).map(f => path.join(dir, f));
let n = 0, ko = 0, time = 0, draws = 0, chall = 0, ms = 0; const wins = {}; const reasons = {};
for (const a of files) for (const b of files) { if (a === b) continue;
  const t0 = Date.now(); const r = fight(a, b); ms += Date.now() - t0; n++;
  reasons[r.reason] = (reasons[r.reason]||0)+1;
  if (r.reason === 'time' && r.hp.champion === r.hp.challenger) draws++;
  if (r.winner === 'challenger') chall++;
  const w = r.winner === 'champion' ? a : b; wins[w] = (wins[w]||0) + (r.reason==='time' && r.hp.champion===r.hp.challenger ? 0 : 1);
}
const top = Object.entries(wins).sort((x,y)=>y[1]-x[1]);
console.log(`fights ${n}; reasons ${JSON.stringify(reasons)}; exact draws ${draws} (${(100*draws/n).toFixed(0)}%); challenger wins ${chall}; avg ${(ms/n).toFixed(0)} ms`);
console.log('top 5:', top.slice(0,5).map(([f,w])=>`${path.basename(f)}=${w}`).join(' '), '| bots with 0 wins:', files.length - top.filter(x=>x[1]>0).length);
