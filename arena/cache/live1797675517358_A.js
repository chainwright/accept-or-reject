// Arena bot. Called every tick, no memory between calls.
// me / enemy: { hp, x, near, cooldown, dodgeCooldown, guardBroken, distance }
function move(me, enemy) {
  return (
    me.near && enemy.dodgeCooldown > 0 ? 'attack' : // Attack when near and the enemy cannot dodge.
    me.near && enemy.cooldown < 2 ? 'dodge' : // Dodge when near and the enemy can attack soon.
    me.near ? 'attack' :
    'forward'
  );
}
module.exports = { move };
