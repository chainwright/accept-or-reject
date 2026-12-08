// Arena bot. Called every tick, no memory between calls.
// me / enemy: { hp, x, near, cooldown, dodgeCooldown, distance }
function move(me, enemy) {
  return (
    me.near && me.dodgeCooldown === 0 ? 'dodge' : // Dodge incoming blows to prepare a devastating counterattack.
    me.near && me.hp <= 15 ? 'shield' : // Raise shield when injured to block damage and survive the fight.
    me.hp <= 30 && enemy.hp >= 70 ? 'retreat' : // Back away when low on health to avoid getting knocked out.
    me.near ? 'attack' :
    'forward'
  );
}
module.exports = { move };
