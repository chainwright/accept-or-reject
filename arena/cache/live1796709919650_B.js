// Arena bot. Called every tick, no memory between calls.
// me / enemy: { hp, x, near, cooldown, dodgeCooldown, guardBroken, distance }
function move(me, enemy) {
  return (
    me.near && enemy.cooldown < 1 ? 'dodge' : // Dodge incoming strikes instead of blocking when enemy can attack.
    me.near && me.cooldown < 1 ? 'attack' : // Strike as soon as ready when close.
    me.near && enemy.cooldown < 1 ? 'dodge' : // Dodge incoming strikes when close.
    me.near ? 'attack' :
    'forward'
  );
}
module.exports = { move };
