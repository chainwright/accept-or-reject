// Arena bot. Called every tick, no memory between calls.
// me / enemy: { hp, x, near, cooldown, dodgeCooldown, guardBroken, distance }
function move(me, enemy) {
  return (
    me.near && enemy.dodgeCooldown > 0 ? 'shield' : // Raise shield while the enemy recovers from dodging.
    me.near && enemy.cooldown < 1 ? 'dodge' : // Dodge ready enemy attacks to counter-strike harder.
    me.near ? 'attack' :
    'forward'
  );
}
module.exports = { move };
