// Arena bot. Called every tick, no memory between calls.
// me / enemy: { hp, x, near, cooldown, dodgeCooldown, guardBroken, distance }
function move(me, enemy) {
  return (
    me.near && enemy.guardBroken ? 'attack' : // Strike hard whenever the opponent's shield breaks.
    me.near && enemy.cooldown < 1 ? 'shield' : // Shield when enemy can strike to stall attacks.
    me.near && me.cooldown < 1 ? 'attack' : // Strike as soon as ready when close.
    me.near && enemy.cooldown < 1 ? 'dodge' : // Dodge incoming strikes when close.
    me.near ? 'attack' :
    'forward'
  );
}
module.exports = { move };
