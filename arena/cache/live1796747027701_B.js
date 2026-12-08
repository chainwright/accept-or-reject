// Arena bot. Called every tick, no memory between calls.
// me / enemy: { hp, x, near, cooldown, dodgeCooldown, guardBroken, distance }
function move(me, enemy) {
  return (
    me.near && enemy.dodgeCooldown < 1 ? 'shield' : // Shield when the enemy is likely to dodge our blows.
    me.near && enemy.cooldown < 1 ? 'dodge' : // Dodge ready enemy strikes to counter with boosted damage.
    me.near ? 'attack' :
    'forward'
  );
}
module.exports = { move };
