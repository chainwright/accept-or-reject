// Arena bot. Called every tick, no memory between calls.
// me / enemy: { hp, x, near, cooldown, dodgeCooldown, guardBroken, distance }
function move(me, enemy) {
  return (
    me.near && me.hp > enemy.hp ? 'retreat' : // Retreat when near and our health is higher than enemy health.
    me.near && enemy.cooldown < 1 ? 'shield' : // Shield when near and the enemy is ready to attack.
    me.near ? 'attack' :
    'forward'
  );
}
module.exports = { move };
