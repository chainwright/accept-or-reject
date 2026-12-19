// Arena bot. Called every tick, no memory between calls.
// me / enemy: { hp, x, near, cooldown, dodgeCooldown, guardBroken, distance }
function move(me, enemy) {
  return (
    me.near && enemy.cooldown < 1 ? 'shield' : // Shield when near and the enemy is ready to attack.
    me.near && enemy.cooldown < 2 ? 'dodge' : // Dodge when near and the enemy can attack soon.
    me.near ? 'attack' :
    'forward'
  );
}
module.exports = { move };
