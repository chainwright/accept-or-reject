// Arena bot. Called every tick, no memory between calls.
// me / enemy: { hp, x, near, cooldown, dodgeCooldown, guardBroken, distance }
function move(me, enemy) {
  return (
    me.near && enemy.cooldown > 0 ? 'forward' : // Steps forward when the enemy is close and recovering.
    me.near && enemy.cooldown < 1 && !me.guardBroken ? 'shield' : // Shields when the enemy is close and about to strike.
    me.near && enemy.cooldown < 1 ? 'shield' : // Shields when close and the enemy can strike now.
    me.near ? 'attack' :
    'forward'
  );
}
module.exports = { move };
