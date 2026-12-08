// Arena bot. Called every tick, no memory between calls.
// me / enemy: { hp, x, near, cooldown, dodgeCooldown, guardBroken, distance }
function move(me, enemy) {
  return (
    me.near && me.cooldown < 1 ? 'attack' : // Attack immediately when close and ready to strike first.
    me.near && enemy.cooldown < 1 ? 'dodge' : // Dodge ready enemy attacks up close to counter strike harder.
    me.near ? 'attack' :
    'forward'
  );
}
module.exports = { move };
