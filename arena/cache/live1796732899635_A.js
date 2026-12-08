// Arena bot. Called every tick, no memory between calls.
// me / enemy: { hp, x, near, cooldown, dodgeCooldown, guardBroken, distance }
function move(me, enemy) {
  return (
    me.near && me.cooldown < 1 ? 'attack' : // Attack immediately when strike is ready in close range.
    me.near && enemy.cooldown < 1 ? 'shield' : // Raise shield to block incoming strikes when close.
    me.near && me.cooldown < 1 ? 'attack' : // Attack immediately whenever strikes are ready in close range.
    me.near && enemy.cooldown < 1 ? 'dodge' : // Dodge incoming champion strikes when close.
    me.near ? 'attack' :
    'forward'
  );
}
module.exports = { move };
