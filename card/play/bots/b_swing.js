// Arena bot. Called every tick, no memory between calls.
// me / enemy: { hp, x, near, cooldown, dodgeCooldown, guardBroken, distance }
function move(me, enemy) {
  return (
    me.near && enemy.cooldown < 2 ? 'attack' : // Attacks when close and the enemy strikes soon.
    me.near ? 'attack' :
    'forward'
  );
}
module.exports = { move };
