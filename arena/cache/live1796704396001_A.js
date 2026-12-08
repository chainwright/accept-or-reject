// Arena bot. Called every tick, no memory between calls.
// me / enemy: { hp, x, near, cooldown, dodgeCooldown, distance }
function move(me, enemy) {
  return (
    me.near && me.dodgeCooldown <= 0 ? 'dodge' : // Dodges attacks, then hits harder.
    me.near ? 'attack' :
    'forward'
  );
}
module.exports = { move };
