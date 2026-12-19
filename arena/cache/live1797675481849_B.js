// Arena bot. Called every tick, no memory between calls.
// me / enemy: { hp, x, near, cooldown, dodgeCooldown, guardBroken, distance }
function move(me, enemy) {
  return (
    me.near && me.cooldown < 1 ? 'shield' : // Raise shield when near and your attack is ready.
    me.near ? 'attack' :
    'forward'
  );
}
module.exports = { move };
