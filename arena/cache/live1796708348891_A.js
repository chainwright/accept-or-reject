// Arena bot. Called every tick, no memory between calls.
// me / enemy: { hp, x, near, cooldown, dodgeCooldown, guardBroken, distance }
function move(me, enemy) {
  return (
    me.near && me.cooldown < 1 ? 'attack' : // Attack immediately when in range whenever weapon is ready.
    me.near && enemy.cooldown > 0 ? 'attack' : // Attack up close whenever the enemy cannot strike back.
    me.near && me.dodgeCooldown <= 0 ? 'dodge' : // Dodge nearby attacks and strike harder afterward.
    me.near && me.cooldown > 0 ? 'shield' : // Shield yourself from incoming attacks while your weapon cooldown recovers.
    me.near && enemy.cooldown > 0 ? 'attack' : // Attack up close whenever the enemy cannot strike back.
    me.near ? 'attack' :
    'forward'
  );
}
module.exports = { move };
