// Arena bot. Called every tick, no memory between calls.
// me / enemy: { hp, x, near, cooldown, dodgeCooldown, guardBroken, distance }
function move(me, enemy) {
  return (
    me.near && enemy.cooldown < 1 ? 'dodge' : // Dodge ready enemy attacks up close to counter strike harder.
    me.near && enemy.cooldown > 0 ? 'attack' : // Attack up close whenever the enemy cannot strike back.
    me.near ? 'attack' :
    'forward'
  );
}
module.exports = { move };
