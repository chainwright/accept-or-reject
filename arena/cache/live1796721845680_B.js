// Arena bot. Called every tick, no memory between calls.
// me / enemy: { hp, x, near, cooldown, dodgeCooldown, guardBroken, distance }
function move(me, enemy) {
  return (
    me.near && enemy.hp < me.hp ? 'shield' : // Turtle behind shield with the health lead to stall the clock.
    me.near && enemy.guardBroken ? 'attack' : // Strike hard whenever the champion shield breaks to win the duel.
    me.near && enemy.cooldown < 1 ? 'shield' : // Raise shield when the champion attacks to block damage and stall.
    me.near && me.cooldown < 1 ? 'attack' : // Attack immediately whenever off cooldown to keep trading winning blows.
    me.near && enemy.cooldown < 1 ? 'dodge' : // Dodge incoming champion strikes when near to evade and counterattack hard.
    me.near ? 'attack' :
    'forward'
  );
}
module.exports = { move };
