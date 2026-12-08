// Arena bot. Called every tick, no memory between calls.
// me / enemy: { hp, x, near, cooldown, dodgeCooldown, distance }
function move(me, enemy) {
  return (
    me.near && enemy.cooldown < 1 ? 'shield' : // Shield when enemy attacks close up.
    me.near ? 'attack' :
    'forward'
  );
}
module.exports = { move };
