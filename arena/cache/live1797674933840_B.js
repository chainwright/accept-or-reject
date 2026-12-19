// Arena bot. Called every tick, no memory between calls.
// me / enemy: { hp, x, near, cooldown, dodgeCooldown, guardBroken, distance }
function move(me, enemy) {
  return (
    me.near && enemy.cooldown < 1 ? 'dodge' : // Dodge when close and the enemy can strike immediately.
    me.near && enemy.cooldown < 2 ? 'dodge' : // Dodge when close and the enemy is ready to strike.
    me.near ? 'attack' :
    'forward'
  );
}
module.exports = { move };
