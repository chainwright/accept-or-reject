// Arena bot. Called every tick, no memory between calls.
// me / enemy: { hp, x, near, cooldown, dodgeCooldown, guardBroken, distance }
function move(me, enemy) {
  return (
    me.near && enemy.dodgeCooldown > 0 ? 'shield' : // Raise shield when close and the enemy cannot dodge.
    me.near && enemy.cooldown < 1 ? 'dodge' : // Dodge ready enemy strikes.
    me.near ? 'attack' :
    'forward'
  );
}
module.exports = { move };
