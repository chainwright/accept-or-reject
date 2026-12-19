// Arena bot. Called every tick, no memory between calls.
// me / enemy: { hp, x, near, cooldown, dodgeCooldown, guardBroken, distance }
function move(me, enemy) {
  return (
    me.near && enemy.cooldown <= 0 ? 'dodge' : // Dodge when near and the enemy is ready to attack.
    me.near && me.dodgeCooldown <= 0 ? 'dodge' : // Dodge when near and ready.
    me.near && me.cooldown <= 0 ? 'attack' : // Attack when close and ready to strike.
    me.near && enemy.cooldown < 2 ? 'shield' : // Shield when near and the enemy will attack soon.
    me.near && me.cooldown < 1 ? 'attack' : // Attack when near and ready to strike.
    me.near && enemy.cooldown < 1 ? 'dodge' : // Dodge when near and the enemy is ready to attack.
    me.near ? 'attack' :
    'forward'
  );
}
module.exports = { move };
