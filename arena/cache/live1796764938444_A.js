// Arena bot. Called every tick, no memory between calls.
// me / enemy: { hp, x, near, cooldown, dodgeCooldown, guardBroken, distance }
function move(me, enemy) {
  return (
    me.near && me.cooldown < 1 ? 'attack' : // Attack nearby enemy when weapon is ready.
    me.near && enemy.cooldown < 1 ? 'shield' : // Shield when the nearby enemy is ready to attack.
    me.near && me.cooldown < 1 ? 'attack' : // Attack the enemy when close and ready to strike.
    me.near && enemy.cooldown < 1 ? 'dodge' : // Dodge ready enemy strikes.
    me.near ? 'attack' :
    'forward'
  );
}
module.exports = { move };
