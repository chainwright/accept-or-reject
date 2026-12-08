// Arena bot. Called every tick. me/enemy: {hp, x, y, near, cooldown}
// Return one of: 'forward' | 'retreat' | 'attack' | 'dodge' | 'shield'
function move(me, enemy) {
  return !me.near ? 'forward' : me.hp <= 40 && enemy.cooldown === 0 && me.dodgeCooldown === 0 ? 'dodge' : me.cooldown === 0 ? 'attack' : enemy.cooldown === 0 ? 'shield' : 'retreat';
}
module.exports = { move };
