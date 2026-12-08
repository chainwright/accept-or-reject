// Arena bot. Called every tick, no memory between calls.
// me / enemy: { hp, x, near, cooldown, dodgeCooldown, guardBroken, distance }
function move(me, enemy) {
  return (
    me.near && enemy.cooldown < 1 ? 'attack' : // Attack champion immediately when within reach.
    me.near ? 'attack' :
    'forward'
  );
}
module.exports = { move };
