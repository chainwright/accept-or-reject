// Arena bot. Called every tick, no memory between calls.
// me / enemy: { hp, x, near, cooldown, dodgeCooldown, guardBroken, distance }
function move(me, enemy) {
  return (
    me.near && enemy.cooldown < 1 ? 'shield' : // Raise shield when the enemy is ready to attack.
    me.near && me.cooldown < 1 ? 'attack' : // Attack instantly whenever our strike is ready.
    me.near && enemy.cooldown < 1 ? 'dodge' : // Dodge when enemy is ready to strike.
    me.near ? 'attack' :
    'forward'
  );
}
module.exports = { move };
