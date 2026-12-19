// Arena bot. Called every tick, no memory between calls.
// me / enemy: { hp, x, near, cooldown, dodgeCooldown, guardBroken, distance }
function move(me, enemy) {
  return (
    me.near && enemy.dodgeCooldown < 1 ? 'shield' : // Shield when close and the enemy can dodge.
    me.near && enemy.cooldown < 1 ? 'dodge' : // Dodge when near and the enemy is ready to attack.
    me.near && me.cooldown < 1 ? 'attack' : // Attack when close and your weapon is ready to strike.
    me.near && enemy.dodgeCooldown > 0 ? 'attack' : // Attack when near and the enemy cannot dodge.
    me.near && enemy.cooldown < 2 ? 'dodge' : // Dodge when near and the enemy can attack soon.
    me.near ? 'attack' :
    'forward'
  );
}
module.exports = { move };
