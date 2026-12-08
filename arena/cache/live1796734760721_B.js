// Arena bot. Called every tick, no memory between calls.
// me / enemy: { hp, x, near, cooldown, dodgeCooldown, guardBroken, distance }
function move(me, enemy) {
  return (
    me.near && enemy.dodgeCooldown > 0 ? 'shield' : // Raise shield when the enemy cannot dodge attacks.
    me.near && me.cooldown < 1 ? 'attack' : // Attack immediately whenever in range and attack is ready.
    me.near ? 'attack' :
    'forward'
  );
}
module.exports = { move };
