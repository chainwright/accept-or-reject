// Arena bot. Called every tick, no memory between calls.
// me / enemy: { hp, x, near, cooldown, dodgeCooldown, guardBroken, distance }
function move(me, enemy) {
  return (
    me.near && enemy.guardBroken ? 'attack' : // Attack when near and the enemy guard is broken.
    me.near && enemy.cooldown < 1 ? 'shield' : // Shield when near and the enemy is ready to attack.
    me.near ? 'attack' :
    'forward'
  );
}
module.exports = { move };
