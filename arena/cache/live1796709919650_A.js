// Arena bot. Called every tick, no memory between calls.
// me / enemy: { hp, x, near, cooldown, dodgeCooldown, guardBroken, distance }
function move(me, enemy) {
  return (
    me.near && me.cooldown < 1 ? 'attack' : // Attack immediately whenever weapon cooldown allows in close range.
    me.near && enemy.cooldown < 1 ? 'shield' : // Shield when enemy can strike to stall attacks.
    me.near && me.cooldown < 1 ? 'attack' : // Strike as soon as ready when close.
    me.near && enemy.cooldown < 1 ? 'dodge' : // Dodge incoming strikes when close.
    me.near ? 'attack' :
    'forward'
  );
}
module.exports = { move };
