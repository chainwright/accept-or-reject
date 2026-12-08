// Arena bot. Called every tick, no memory between calls.
// me / enemy: { hp, x, near, cooldown, dodgeCooldown, distance }
function move(me, enemy) {
  return (
    me.near && enemy.hp >= 140 ? 'dodge' : // Dodge strikes to empower counterattacks when the enemy is healthy.
    me.near ? 'attack' :
    'forward'
  );
}
module.exports = { move };
