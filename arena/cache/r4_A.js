// Arena bot. Called every tick. me/enemy: {hp, x, y, near, cooldown}
// Return one of: 'forward' | 'retreat' | 'attack' | 'dodge' | 'shield'
function move(me, enemy) {
  return !me.near ? 'forward' : enemy.cooldown === 0 ? (me.dodgeCooldown === 0 ? 'dodge' : 'shield') : me.cooldown === 0 ? 'attack' : 'retreat';
}
module.exports = { move };
