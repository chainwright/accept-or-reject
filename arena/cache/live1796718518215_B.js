// Arena bot. Called every tick, no memory between calls.
// me / enemy: { hp, x, near, cooldown, dodgeCooldown, guardBroken, distance }
function move(me, enemy) {
  return (
    me.near && enemy.cooldown > 0 ? 'shield' : // Raise shield while enemy recovers to block any incoming blow.
    me.near && enemy.guardBroken ? 'attack' : // Strike when enemy guard breaks.
    me.near && enemy.cooldown < 1 ? 'shield' : // Shield when enemy is ready to strike close.
    me.near && me.cooldown < 1 ? 'attack' : // Attack up close whenever attack is ready to strike first.
    me.near && me.dodgeCooldown < 1 ? 'dodge' : // Dodge ready enemy attacks to evade damage and strike harder next.
    me.near && me.cooldown > 0 ? 'shield' : // Block attacks while waiting for the next strike.
    me.near && me.cooldown < 1 ? 'attack' : // Attack immediately when close and ready to strike first.
    me.near && enemy.cooldown < 1 ? 'shield' : // Raise shield when the enemy is close and ready to strike.
    me.near && me.cooldown < 1 ? 'attack' : // Strike whenever weapon is ready before the enemy can react.
    me.near && enemy.cooldown < 1 ? 'dodge' : // Dodge ready enemy attacks up close to counter strike harder.
    me.near && me.cooldown < 1 ? 'attack' : // Attack immediately when in range whenever weapon is ready.
    me.near ? 'attack' :
    'forward'
  );
}
module.exports = { move };
