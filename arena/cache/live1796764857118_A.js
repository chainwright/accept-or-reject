// Arena bot. Called every tick, no memory between calls.
// me / enemy: { hp, x, near, cooldown, dodgeCooldown, guardBroken, distance }
function move(me, enemy) {
  return (
    me.near && enemy.cooldown < 1 ? 'shield' : // Shield when near and the enemy is ready to strike.
    me.near && me.cooldown < 1 ? 'attack' : // Attack the enemy when close and ready to strike.
    me.near && enemy.cooldown < 1 ? 'dodge' : // Dodge ready enemy strikes.
    me.near ? 'attack' :
    'forward'
  );
}
module.exports = { move };
