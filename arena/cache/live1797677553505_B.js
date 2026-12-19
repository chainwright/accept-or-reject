// Arena bot. Called every tick, no memory between calls.
// me / enemy: { hp, x, near, cooldown, dodgeCooldown, guardBroken, distance }
function move(me, enemy) {
  return (
    me.near && me.cooldown < 1 ? 'dodge' : // Dodge when near and your own attack is ready.
    me.near ? 'attack' :
    'forward'
  );
}
module.exports = { move };
