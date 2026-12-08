// Arena bot. Called every tick, no memory between calls.
// me / enemy: { hp, x, near, cooldown, dodgeCooldown, distance }
function move(me, enemy) {
  return (
    me.near && enemy.cooldown === 0 ? 'shield' : // Block incoming strikes when the enemy is ready to attack.
    me.near ? 'attack' :
    'forward'
  );
}
module.exports = { move };
