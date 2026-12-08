// Arena bot. Called every tick, no memory between calls.
// me / enemy: { hp, x, near, cooldown, dodgeCooldown, distance }
function move(me, enemy) {
  return (
    me.near&&enemy.cooldown<1&&me.dodgeCooldown<1 ?'dodge': // Dodges incoming attacks, then strikes harder.
    me.near ? 'attack' :
    'forward'
  );
}
module.exports = { move };
