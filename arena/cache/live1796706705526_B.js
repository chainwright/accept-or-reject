// Arena bot. Called every tick, no memory between calls.
// me / enemy: { hp, x, near, cooldown, dodgeCooldown, distance }
function move(me, enemy) {
  return (
    me.near && me.dodgeCooldown <= 0 ? 'dodge' : // Dodge nearby attacks and strike harder afterward.
    me.near && me.cooldown < 1 ? 'attack' : // Attack as soon as my attack is ready up close.
    me.near && enemy.cooldown === 0 ? 'shield' : // Block incoming strikes when the enemy is ready to attack.
    me.near && me.cooldown > 0 ? 'shield' : // Block incoming champion strikes while waiting for my attack to recharge.
    'forward'
  );
}
module.exports = { move };
