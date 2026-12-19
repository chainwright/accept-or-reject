// King-of-the-hill with Junie in the loop, no visitor: the "visitor" picks A or B at random.
// Measures what the booth will feel like: does the choice change the result, how often the title changes.
// usage: JUNIE_TOKEN=... node lane_test.js <rounds> '<rules json>' <workdir>
'use strict';
const { fight } = require('./arena');
const fs = require('fs'), path = require('path'), { execFileSync } = require('child_process');

const ROUNDS = +process.argv[2] || 8;
const rules = JSON.parse(process.argv[3] || '{}');
const W = process.argv[4];
const SEEDS = [11, 12, 13, 14, 15];
fs.mkdirSync(path.join(W, 'proj'), { recursive: true });
fs.copyFileSync(path.join(__dirname, 'bots/starter.js'), path.join(W, 'proj/bot.js'));

function junie(task) {
  for (const f of ['bot_A.js', 'bot_B.js']) try { fs.unlinkSync(path.join(W, 'proj', f)); } catch {}
  const t0 = Date.now();
  try { execFileSync('junie', ['--trust-project', '--max-steps=6', '--task', task],   // token in env, as in lane.js
    { cwd: path.join(W, 'proj'), stdio: 'ignore', timeout: 90000, env: { ...process.env, JUNIE_API_KEY: process.env.JUNIE_TOKEN } }); } catch {}
  return (Date.now() - t0) / 1000;
}
const winrate = (c, f) => SEEDS.filter(seed => fight(c, f, { ...rules, seed }).winner === 'challenger').length / SEEDS.length;

let last = 'No fight yet: the bot only walks forward.';
const log = [];
for (let k = 1; k <= ROUNDS; k++) {
  const champ = path.join(W, 'proj/bot.js');
  const task = `Arena bot duel. Last fight: ${last} Create two files, bot_A.js and bot_B.js. Each is a copy of bot.js with exactly ONE line inside move() changed, offering two DIFFERENT tactics, and at least one must directly answer the numbers above. Fields on me and enemy: hp, x, near (true when within striking distance), cooldown (ticks until attack is ready), dodgeCooldown, distance. Actions: forward, retreat, attack, dodge (evades one attack, then your next attack hits harder), shield (blocks most damage and stalls the attacker). The bot must not keep state between calls. Do not modify bot.js. Do not run anything. Be fast.`;
  const secs = junie(task);
  const A = path.join(W, 'proj/bot_A.js'), B = path.join(W, 'proj/bot_B.js');
  if (!fs.existsSync(A) || !fs.existsSync(B)) { log.push({ k, secs, fail: 'no pair' }); console.log(`r${k} junie ${secs}s: no pair`); continue; }
  const wa = winrate(champ, A), wb = winrate(champ, B);
  const pick = Math.random() < 0.5 ? A : B;
  const r = fight(champ, pick, { ...rules, seed: 100 + k });
  const line = f => (fs.readFileSync(f, 'utf8').match(/return[^\n]*/) || [''])[0].trim();
  fs.copyFileSync(A, path.join(W, `r${k}_A.js`)); fs.copyFileSync(B, path.join(W, `r${k}_B.js`)); fs.copyFileSync(champ, path.join(W, `r${k}_champ.js`));
  const took = r.winner === 'challenger';
  last = `${took ? 'the challenger' : 'the champion'} won by ${r.reason} at tick ${r.ticks}; champion hp ${r.hp.champion}, challenger hp ${r.hp.challenger}.`;
  if (took) fs.copyFileSync(pick, champ);
  log.push({ k, secs, wa, wb, matters: Math.abs(wa - wb) >= 0.4, took, ticks: r.ticks });
  console.log(`r${k} junie ${secs.toFixed(1)}s | A ${wa} B ${wb} ${Math.abs(wa - wb) >= 0.4 ? 'MATTERS' : '-'} | picked ${pick.endsWith('A.js') ? 'A' : 'B'} → ${took ? 'NEW CHAMPION' : 'defended'} (${(r.ticks / 10).toFixed(1)} s)`);
  console.log(`   A: ${line(A)}\n   B: ${line(B)}`);
}
const ok = log.filter(x => !x.fail);
console.log(`SUMMARY rounds ${log.length}, pairs ${ok.length}, matters ${ok.filter(x => x.matters).length}/${ok.length}, title changes ${ok.filter(x => x.took).length}, junie p50 ${ok.map(x => x.secs).sort((a, b) => a - b)[Math.floor(ok.length / 2)]}s`);
fs.writeFileSync(path.join(W, 'lane_log.json'), JSON.stringify(log, null, 1));
