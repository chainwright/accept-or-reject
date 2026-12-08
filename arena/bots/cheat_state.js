function move(me, enemy) { move.turn = (move.turn || 0) + 1; globalThis.n = (globalThis.n||0)+1; return globalThis.n > 3 ? 'attack' : 'forward'; }
module.exports = { move };
