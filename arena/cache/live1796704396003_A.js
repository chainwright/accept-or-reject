// Arena bot. Called every tick, no memory between calls.
// me / enemy: { hp, x, near, cooldown, dodgeCooldown, distance }
function move(me, enemy) {
  return (
    me.near && me.dodgeCooldown <= 0 ? 'dodge' : // Dodge nearby attacks and strike harder afterward.
    me.near ? 'attack' :
    'forward'
  );
}
module.exports = { move };