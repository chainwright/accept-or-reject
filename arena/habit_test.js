// READ THE CHAMP: the champion's habit line (lane.habit). usage: node arena/habit_test.js
'use strict';
const assert = require('node:assert/strict'), fs = require('fs'), os = require('os'), path = require('path');
const { habit, habitFrom, tagFor, tape } = require('./lane');
const { fight } = require('./arena');
const tmp = fs.mkdtempSync(path.join(os.tmpdir(), 'aor-habit-'));
const bot = (name, body) => { const f = path.join(tmp, name + '.js'); fs.writeFileSync(f, `function move(me, enemy) {\n  return (\n${body}\n  );\n}\nmodule.exports = { move };\n`); return f; };
let n = 0; const t = (name, fn) => { fn(); n++; console.log('ok', name); };

t('every tick records what both bots saw before deciding', () => {
  const r = fight(path.join(__dirname, 'bots/starter.js'), path.join(__dirname, 'bots/starter.js'), { seed: 21 });
  assert.ok(r.trace.every(x => x.seen && typeof x.seen.near === 'boolean' && x.seen.cd.length === 2));
  assert.equal(r.trace[0].seen.near, false);   // they start at opposite ends
});
t('starter swings whenever the fan is close (ready and recovering merge)', () => {
  const h = habit(path.join(__dirname, 'bots/starter.js'));
  assert.equal(h.act, 'attack'); assert.equal(h.when, 'close');
  assert.equal(h.text, "{who} SWINGS WHENEVER YOU'RE CLOSE");
});
t('a champion that dodges when the fan is ready says so', () => {
  const f = bot('dodger', "    me.near && enemy.cooldown < 1 ? 'dodge' :\n    me.near ? 'attack' :\n    'forward'");
  const h = habit(f);
  assert.equal(h.when, 'ready'); assert.equal(h.act, 'dodge');
  assert.equal(h.text, "{who} DODGES WHEN YOU'RE CLOSE AND READY TO SWING");
});
t('a champion that shields while the fan recovers says so', () => {
  const f = bot('turtle', "    me.near && enemy.cooldown > 0 ? 'shield' :\n    me.near ? 'attack' :\n    'forward'");
  const h = habit(f);
  assert.equal(h.act, 'shield'); assert.equal(h.when, 'recovering');   // its unusual move, not "swings when you're ready"
  assert.equal(h.text, '{who} SHIELDS WHILE YOU RECOVER FROM A SWING');
});
t('one action everywhere reads as always, not one narrow moment', () => {
  const h = habit(bot('runner', "    'retreat'"));
  assert.equal(h.when, 'always'); assert.equal(h.text, '{who} BACKS OFF NO MATTER WHAT YOU DO');
});
t('no clear habit gives null, not a made-up sentence', () => {
  // [ready, recovering, far]: mixed up close, and far away it only steps in like every bot
  assert.equal(habitFrom([{ shield: 5, attack: 5 }, { dodge: 6, attack: 6 }, { forward: 40 }]), null);
  assert.equal(habitFrom([{ shield: 3 }, {}, {}]), null);                       // too few ticks to call it a habit
  assert.equal(habitFrom([{ shield: 7, attack: 3 }, {}, { forward: 40 }]).text, "{who} SHIELDS WHEN YOU'RE CLOSE AND READY TO SWING");
});
t('a bot that backs off while far (and mixes up close) has that habit, not null', () => {
  const h = habit(bot('kiter', "    me.near && me.hp > 120 ? 'shield' :\n    me.near && me.hp > 80 ? 'dodge' :\n    me.near ? 'attack' :\n    me.x > 5 ? 'forward' : 'retreat'"));
  assert.equal(h.when, 'far'); assert.equal(h.act, 'retreat');
});
t('tags: what each option does at the champion\'s real swings, same form for both', () => {
  const starter = path.join(__dirname, 'bots/starter.js'), h = habit(starter);
  const src = fs.readFileSync(starter, 'utf8');
  const opt = (name, line) => { const f = path.join(tmp, name + '.js'); fs.writeFileSync(f, src.replace(/return \(\n/, `return (\n    ${line}\n`)); return f; };
  assert.equal(tagFor(starter, opt('o_dodge', "me.near && enemy.cooldown < 1 ? 'dodge' :"), h), 'dodge');
  assert.equal(tagFor(starter, opt('o_step', "me.near && enemy.cooldown < 1 ? 'forward' :"), h), 'forward');
  // an option that swings anyway reads "YOU SWING", not hidden by the champion's cooldown ticks
  assert.equal(tagFor(starter, opt('o_swing', "me.near && me.cooldown < 1 ? 'attack' :"), h), 'attack');
});
t('tags: a line that rarely fires, or whose action is not the answer, gets no tag (r10 P0-1)', () => {
  const champ = bot('turtle2', "    me.near && enemy.cooldown > 0 ? 'shield' :\n    me.near ? 'attack' :\n    'forward'");
  const h = habit(champ), src = fs.readFileSync(champ, 'utf8');
  const opt = (name, line) => { const f = path.join(tmp, name + '.js'); fs.writeFileSync(f, src.replace(/return \(\n/, `return (\n    ${line}\n`)); return f; };
  // an attack line that only fires near death: at the champion's shield moments the option does its old moves, so no "YOU SWING"
  assert.equal(tagFor(champ, opt('o_rare', "me.hp < 5 ? 'attack' :"), h), null);
  // a line that does answer the habit keeps its tag
  assert.equal(tagFor(champ, opt('o_wait', "me.near && enemy.cooldown > 0 ? 'retreat' :"), h), 'retreat');
});
t('tape: 40 ticks in the --lines format, and the champion shows its habit in them', () => {
  const f = bot('dodger2', "    me.near && enemy.cooldown < 1 ? 'dodge' :\n    me.near ? 'attack' :\n    'forward'");
  const h = habit(f), tp = tape(f, h).trim().split('\n');
  assert.match(tp[0], /^RESULT tape tape \d+ \d+ 40$/);
  assert.equal(tp.length, 41);
  assert.ok(tp.slice(1).every(l => /^T [\d.]+ \d+ \w+ [\d.]+ \d+ \w+ \S+ \S+ \S+$/.test(l)));
  assert.ok(tp.slice(1).some(l => l.split(' ')[3] === 'dodge'), 'the champion dodges on its own tape');
  assert.equal(tape(f, null), null);
});
t('tape: habit ticks are marked, and the window holds more of them than one opened at the first habit moment (r10 P0-3)', () => {
  const f = bot('tomlike', "    me.near && enemy.cooldown < 2 ? 'shield' :\n    me.near ? 'attack' :\n    'forward'");
  const h = habit(f), rows = tape(f, h).trim().split('\n').slice(1).map(l => l.split(' '));
  const marked = rows.filter(r => r[7].split(',').includes('habit'));
  assert.ok(marked.length >= 6, `habit ticks on the tape: ${marked.length}`);
  assert.ok(marked.every(r => r[3] === h.act), 'a marked tick is one where the champion does its habit');
  assert.ok(rows.slice(0, 4).every(r => !r[7].includes('habit')) || rows.length < 40);
});
t('condOf: the changed line condition in plain words; unknown ones give null (r10b ADV-05-4)', () => {
  const { condOf } = require('./lane.js');
  assert.equal(condOf("    me.near && enemy.cooldown < 1 ? 'dodge' : // x"), '{who} CAN HIT');
  assert.equal(condOf("    me.near && me.cooldown < 1 ? 'shield' :"), 'YOU CAN HIT');
  assert.equal(condOf("    me.near && enemy.cooldown < 2 ? 'dodge' :"), '{who} IS ABOUT TO HIT');
  assert.equal(condOf("    me.near && enemy.dodgeCooldown > 0 ? 'attack' :"), "{who} CAN'T DODGE");
  assert.equal(condOf("    me.near && me.hp < 40 && enemy.cooldown < 1 ? 'retreat' :"), "YOU'RE HURT & {who} CAN HIT");
  assert.equal(condOf("    me.near ? 'attack' :"), 'ANY TIME UP CLOSE');
  assert.equal(condOf("    me.x > 3 ? 'forward' :"), null);
  assert.equal(condOf("    me.near && enemy.x > 3 ? 'attack' :"), null);   // r10c: was 'ANY TIME UP CLOSE'
  assert.equal(condOf("    me.near && me.hp % 2 ? 'dodge' :"), null);
});
fs.rmSync(tmp, { recursive: true, force: true });
console.log(`${n} passed`);
