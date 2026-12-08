// Arena bot. Called every tick, no memory between calls.
// me / enemy: { hp, x, near, cooldown, dodgeCooldown, guardBroken, distance }
function move(me, enemy) {
  return (
    me.near && me.cooldown < 1 ? 'attack' : // Attack immediately whenever ready to overwhelm the champion.
    me.near && enemy.cooldown < 1 ? 'shield' : // Shield when enemy strike is ready.
    me.near && me.cooldown < 1 ? 'attack' : // Attack instantly whenever our strike is ready.
    me.near && enemy.cooldown < 1 ? 'dodge' : // Dodge when enemy is ready to strike.
    me.near ? 'attack' :
    'forward'
  );
}
module.exports = { move };
