// Arena bot. Called every tick, no memory between calls.
// me / enemy: { hp, x, near, cooldown, dodgeCooldown, guardBroken, distance }
function move(me, enemy) {
  return (
    me.near && enemy.cooldown < 1 ? 'shield' : // Raise shield when near and the enemy is ready to attack.
    me.near && me.cooldown < 1 ? 'attack' : // Attack when near and attack is ready.
    me.near && enemy.cooldown < 1 ? 'dodge' : // Dodge when near and the enemy is ready to attack.
    me.near ? 'attack' :
    'forward'
  );
}
module.exports = { move };
