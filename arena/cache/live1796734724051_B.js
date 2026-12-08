// Arena bot. Called every tick, no memory between calls.
// me / enemy: { hp, x, near, cooldown, dodgeCooldown, guardBroken, distance }
function move(me, enemy) {
  return (
    me.near && enemy.cooldown < 1 ? 'attack' : // Strike aggressively whenever the enemy is ready to attack.
    me.near && me.cooldown < 1 ? 'attack' : // Attack immediately whenever in range and attack is ready.
    me.near ? 'attack' :
    'forward'
  );
}
module.exports = { move };
