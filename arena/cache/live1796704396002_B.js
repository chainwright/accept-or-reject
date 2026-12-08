// Arena bot. Called every tick, no memory between calls.
// me / enemy: { hp, x, near, cooldown, dodgeCooldown, distance }
function move(me, enemy) {
  return (
    me.near && me.cooldown > 0 ? 'shield' : // Blocks attacks while waiting to strike again.
    me.near ? 'attack' :
    'forward'
  );
}
module.exports = { move };
