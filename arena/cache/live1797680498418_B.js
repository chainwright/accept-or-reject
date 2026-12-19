// Arena bot. Called every tick, no memory between calls.
// me / enemy: { hp, x, near, cooldown, dodgeCooldown, guardBroken, distance }
function move(me, enemy) {
  return (
    me.near && enemy.cooldown < 2 ? 'attack' : // Attacks when close and enemy attack is ready within one tick.
    me.near && enemy.guardBroken ? 'attack' : // Attack the moment the champion's shield breaks.
    me.near && enemy.cooldown < 2 ? 'shield' : // Shields when near and enemy attack is ready within one tick.
    me.near && me.cooldown < 1 ? 'attack' : // Attacks when near and ready to strike.
    me.near && enemy.cooldown < 1 ? 'dodge' : // Dodges when near and the enemy is ready to attack.
    me.near ? 'attack' :
    'forward'
  );
}
module.exports = { move };
