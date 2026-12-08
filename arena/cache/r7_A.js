// Arena bot. Called every tick. me/enemy: {hp, x, y, near, cooldown}
// Return one of: 'forward' | 'retreat' | 'attack' | 'dodge' | 'shield'
function move(me, enemy) {
  return !me.near ? 'forward' : me.hp === 150 && enemy.hp === 150 && me.cooldown === 0 ? 'attack' : enemy.cooldown === 0 ? 'shield' : me.cooldown === 0 ? 'attack' : 'retreat';
}
module.exports = { move };
