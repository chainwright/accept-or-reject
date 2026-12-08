// Arena bot. Called every tick, no memory between calls.
// me / enemy: { hp, x, near, cooldown, dodgeCooldown, guardBroken, distance }
function move(me, enemy) {
  return (
    me.near && me.cooldown < 1 ? 'attack' : // Strike whenever ready to counter the champion shield.
    me.near && enemy.cooldown < 1 ? 'shield' : // Raise shield when the enemy is ready to attack.
    me.near && me.cooldown < 1 ? 'attack' : // Strike first whenever ready at close range.
    me.near && enemy.cooldown < 1 ? 'dodge' : // Dodge incoming champion strikes when close.
    me.near ? 'attack' :
    'forward'
  );
}
module.exports = { move };
