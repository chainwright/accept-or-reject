// Arena bot. Called every tick, no memory between calls.
// me / enemy: { hp, x, near, cooldown, dodgeCooldown, guardBroken, distance }
function move(me, enemy) {
  return (
    me.near && me.cooldown < 1 ? 'attack' : // Attack right away when ready to overwhelm the champion.
    me.near && enemy.guardBroken ? 'dodge' : // Dodge broken guard to boost next hit and finish duel.
    me.near && enemy.cooldown < 1 ? 'shield' : // Raise shield when the champion attacks to block damage and stall.
    me.near && me.cooldown < 1 ? 'attack' : // Attack immediately whenever off cooldown to keep trading winning blows.
    me.near && enemy.cooldown < 1 ? 'dodge' : // Dodge incoming champion strikes when near to evade and counterattack hard.
    me.near ? 'attack' :
    'forward'
  );
}
module.exports = { move };
