// Arena bot. Called every tick, no memory between calls.
// me / enemy: { hp, x, near, cooldown, dodgeCooldown, distance }
function move(me, enemy) {
  return (
    me.hp < enemy.hp && me.near ? 'dodge' : // Dodge attacks when trailing in health.
    me.near ? 'attack' :
    'forward'
  );
}
module.exports = { move };
