// Arena bot. Called every tick, no memory between calls.
// me / enemy: { hp, x, near, cooldown, dodgeCooldown, guardBroken, distance }
function move(me, enemy) {
  return (
    me.near && enemy.dodgeCooldown > 0 ? 'attack' : // Attack when near and the enemy cannot dodge.
    me.near && enemy.cooldown > 0 ? 'dodge' : // Dodge when near and the enemy is cooling down.
    me.near && enemy.guardBroken ? 'attack' : // Attack when near and the enemy guard is broken.
    me.near && enemy.cooldown < 2 ? 'shield' : // Raise shield when near and enemy is ready to attack.
    me.near && enemy.dodgeCooldown < 1 ? 'attack' : // Attack when close and the enemy can dodge.
    me.near && enemy.cooldown < 1 ? 'dodge' : // Dodge when close and the enemy is ready to attack.
    me.near ? 'attack' :
    'forward'
  );
}
module.exports = { move };
