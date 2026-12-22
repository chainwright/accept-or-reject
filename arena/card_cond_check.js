// card/index.html ability() must say the same cooldown words as lane.js condOf, for every term in arena/cache/*_A.js and *_B.js
const fs = require('fs'), path = require('path'), vm = require('vm');
const { condOf } = require('./lane.js');
const html = fs.readFileSync(path.join(__dirname, '../card/index.html'), 'utf8');
const src = html.slice(html.indexOf('const MOVE'), html.indexOf('// a= (2 letters'));
const ctx = {}; vm.runInNewContext(src + ';this.ability=ability', ctx);
const dir = path.join(__dirname, 'cache'); let n = 0, bad = 0; const seen = new Set();
const terms = c => (c.match(/(!?)\b(me|enemy)\.(cooldown|dodgeCooldown)\b\s*(<=|>=|<|>|===|==)?\s*\d+(?:\.\d+)?/g) || []);
for (const f of fs.readdirSync(dir).filter(f => /_[AB]\.js$/.test(f))) {
  for (const line of fs.readFileSync(path.join(dir, f), 'utf8').split('\n')) {
    for (const t of terms(line.split('//')[0].split('?')[0])) {
      if (seen.has(t)) continue; seen.add(t);
      const booth = condOf(`${t} ? 'attack' :`), card = ctx.ability(`${t} ? 'attack' :`, 'Rex');
      const b = booth && booth.replace('{who}', 'REX'), c = card && card.replace(/ → .*/, '');
      n++; if (b !== c) { bad++; console.log('DIFF', t, '| booth:', b, '| card:', c); }
    }
  }
}
// also the full grid of operators and bounds, whatever the cache holds
for (const k of ['cooldown', 'dodgeCooldown']) for (const who of ['me', 'enemy']) for (const op of ['<', '<=', '>', '>=', '==', '===']) for (const v of [0, 1, 2, 3, 5]) {
  const t = `${who}.${k} ${op} ${v}`, booth = condOf(`${t} ? 'attack' :`), card = ctx.ability(`${t} ? 'attack' :`, 'Rex');
  const b = booth && booth.replace('{who}', 'REX'), c = card && card.replace(/ → .*/, '');
  n++; if (b !== c) { bad++; console.log('DIFF', t, '| booth:', b, '| card:', c); }
}
console.log(`${n} terms checked (${seen.size} from the cache), ${bad} differ`); process.exit(bad ? 1 : 0);
