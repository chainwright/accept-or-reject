// Arena bot. Called every tick, no memory between calls.
// me / enemy: { hp, x, near, cooldown, dodgeCooldown, distance }
function move(me, enemy) {
  return (
    me.near && me.dodgeCooldown === 0 ? 'dodge' : // Dodge incoming blows to prepare a devastating counterattack.
    me.near && me.hp <= 70 ? 'shield' : // Raise shield when health is low to block incoming attacks.
    me.near ? 'attack' :
    'forward'
  );
}
module.exports = { move };
