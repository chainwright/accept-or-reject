// Arena bot. Called every tick, no memory between calls.
// me / enemy: { hp, x, near, cooldown, dodgeCooldown, guardBroken, distance }
function move(me, enemy) {
  return (
    me.near && enemy.cooldown < 2 ? 'shield' : // Shield when close and enemy attack is imminent.
    me.near && me.cooldown < 1 ? 'attack' : // Attack when close and ready to swing.
    me.near && enemy.cooldown < 1 ? 'dodge' : // Dodge when close and the enemy is ready to attack.
    me.near ? 'attack' :
    'forward'
  );
}
module.exports = { move };
