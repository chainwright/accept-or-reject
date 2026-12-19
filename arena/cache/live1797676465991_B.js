// Arena bot. Called every tick, no memory between calls.
// me / enemy: { hp, x, near, cooldown, dodgeCooldown, guardBroken, distance }
function move(me, enemy) {
  return (
    me.near && me.cooldown < 1 ? 'attack' : // Attack when close and ready to swing.
    me.near && enemy.cooldown < 1 ? 'shield' : // Shield when close and enemy can attack.
    me.near ? 'attack' :
    'forward'
  );
}
module.exports = { move };
