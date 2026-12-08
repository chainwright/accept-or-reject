// Arena bot. Called every tick, no memory between calls.
// me / enemy: { hp, x, near, cooldown, dodgeCooldown, guardBroken, distance }
function move(me, enemy) {
  return (
    me.near && me.cooldown < 1 ? 'attack' : // Strike as soon as our attack is ready.
    me.near && enemy.cooldown < 1 ? 'dodge' : // Dodge ready enemy strikes to counter with boosted damage.
    me.near ? 'attack' :
    'forward'
  );
}
module.exports = { move };
