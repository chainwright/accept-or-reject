// The booth's two fighters as SVG for the phone card (review r9 ADV-03-3: the card gets fighter art).
// Copied from the fighter sketches (direction B "Title Fight"), the same source the IDE's Brawler.kt ports.
// wrapped so its short names (C, P, R, …) stay out of the card page; only fighter() and fighterDefs() go out
(() => {
const C = { STAGE:'#0E0F13', ISLAND:'#1A1C22', ISLAND2:'#24272F', TEXT:'#F3F4F6', MUTED:'#A3A8B5', DIM:'#8A8F9E',
            GOLD:'#F5C451', CORAL:'#FF6A5C', C9:'#1FA3E0', INK:'#121318', LIMB:'#D9DCE3' };
const SH = { gold:{ c:'#F5C451', d:'#C9982E', k:'#5E4511', l:'#FFE6A3' },
             coral:{ c:'#FF6A5C', d:'#C9453A', k:'#5C1B16', l:'#FFC0B8' } };
let N = 0, MIR = false;
const at = o => Object.entries(o).map(([k, v]) => `${k.replace(/_/g, '-')}="${v}"`).join(' ');
function R(x, y, w, h, r, fill, o = {}) { N++; return `<rect x="${x}" y="${y}" width="${w}" height="${h}" rx="${r}" fill="${fill}" ${at(o)}/>`; }
function E(cx, cy, rx, ry, fill, o = {}) { N++; return `<ellipse cx="${cx}" cy="${cy}" rx="${rx}" ry="${ry}" fill="${fill}" ${at(o)}/>`; }
function P(d, fill, o = {}) { N++; return `<path d="${d}" fill="${fill}" ${at(o)}/>`; }
function S(d, col, w, o = {}) { N++; return `<path d="${d}" fill="none" stroke="${col}" stroke-width="${w}" stroke-linecap="round" stroke-linejoin="round" ${at(o)}/>`; }
function T(x, y, s, size, fill, o = {}) {
  N++; let anchor = o.anchor || 'middle'; delete o.anchor; if (MIR && anchor !== 'middle') anchor = anchor === 'start' ? 'end' : 'start';
  return `<text transform="translate(${x},${y}) scale(${MIR ? -1 : 1},1)" font-size="${size}" fill="${fill}" text-anchor="${anchor}" font-family="JBM, Menlo, Consolas, monospace" font-weight="${o.weight || 800}" ${at(o)}>${s}</text>`;
}
const G = (tr, inner, o = {}) => `<g transform="${tr}" ${at(o)}>${inner}</g>`;
function crown(cx, top, w, h, fill, stroke) {
  const x0 = cx - w / 2, x1 = cx + w / 2, b = top + h;
  return P(`M${x0} ${b} L${x0 - 2} ${top + h * .25} L${cx - w * .25} ${top + h * .6} L${cx} ${top} L${cx + w * .25} ${top + h * .6} L${x1 + 2} ${top + h * .25} L${x1} ${b} Z`, fill, { stroke, stroke_width: 3, stroke_linejoin: 'round' });
}
function star(cx, cy, r1, r2, n, fill, o = {}) {
  let d = '';
  for (let i = 0; i < n * 2; i++) { const r = i % 2 ? r2 : r1, a = Math.PI * i / n - Math.PI / 2; d += (i ? 'L' : 'M') + (cx + r * Math.cos(a)).toFixed(1) + ' ' + (cy + r * Math.sin(a)).toFixed(1) + ' '; }
  return P(d + 'Z', fill, o);
}
const xEye = (x, y, r, col, w) => S(`M${x - r} ${y - r} L${x + r} ${y + r} M${x + r} ${y - r} L${x - r} ${y + r}`, col, w);
const speed = (x, y, n, len, gap, col) => { let d = ''; for (let i = 0; i < n; i++) d += `M${x} ${y + i * gap} L${x - len + i * 14} ${y + i * gap} `; return S(d, col, 5, { opacity: .55 }); };

function brawler(pose, w) {
  const p = SH[w.side], ch = w.champ; let s = '';
  const L = ch ? 50 : 62, W = ch ? 160 : 118, H = ch ? 170 : 178, top = -L - H + 6, rad = ch ? 56 : 42;
  if (pose === 'ko') return brawlerKO(w, L, W, H, top, rad);
  const lean = { idle: 0, forward: 8, retreat: -8, attack: 12, shield: -2, dodge: -20, hit: -15 }[pose];
  const shift = { dodge: -24, hit: -14, retreat: -6 }[pose] || 0;
  const legs = { forward: [-18, 16], retreat: [16, -18], attack: [-22, 12], dodge: [16, -6], hit: [18, -4] }[pose] || [0, 0];
  const lx = ch ? 34 : 26;
  const leg = (x, a) => G(`rotate(${a} ${x} ${-L})`, R(x - 14, -L, 28, L + 2, 13, p.d));
  s += leg(-lx, legs[0]) + leg(lx, legs[1]);
  let up = '';
  const gr = ch ? 31 : 26, shX = W / 2 - 22, shY = top + 92;
  const glove = (x, y, back) => S(`M${back ? shX - 30 : shX} ${shY} L${x} ${y}`, p.d, 18) + E(x, y, gr, gr * .92, back ? p.d : p.l, { stroke: p.d, stroke_width: 4 });
  const GL = { idle: [[W / 2 - 6, top + 80], [W / 2 + 18, top + 118]], forward: [[W / 2 + 4, top + 74], [W / 2 + 30, top + 114]],
    retreat: [[W / 2 - 4, top + 56], [W / 2 + 22, top + 96]], attack: [[W / 2 - 2, top + 62], [W / 2 + 128, top + 82]],
    shield: [[W / 2 + 14, top + 40], [W / 2 + 18, top + 98]], dodge: [[W / 2 - 18, top + 50], [W / 2 + 6, top + 96]],
    hit: [[W / 2 - 40, top - 4], [W / 2 + 30, top + 150]] }[pose];
  up += glove(GL[0][0] - 8, GL[0][1], true);
  up += R(-W / 2, top, W, H, rad, `url(#body_${w.side})`);
  if (ch) {   // the title belt
    up += R(-W / 2 - 3, top + H - 52, W + 6, 24, 9, p.k) + E(8, top + H - 40, 28, 18, p.l, { stroke: p.d, stroke_width: 4 });
  } else {    // the jersey: the visitor's tag
    up += T(6, top + H - 22, w.tag, 42, p.k);
  }
  // visor face, pushed to the facing side
  const vx = -W / 2 + 22, vy = top + 22, vw = W - 30, vh = 66;
  up += R(vx, vy, vw, vh, 28, C.INK);
  const ex1 = vx + vw * .38, ex2 = vx + vw * .74, ey = vy + vh / 2;
  if (pose === 'hit') up += S(`M${ex1 - 9} ${ey - 10} L${ex1 + 7} ${ey} L${ex1 - 9} ${ey + 10} M${ex2 + 9} ${ey - 10} L${ex2 - 7} ${ey} L${ex2 + 9} ${ey + 10}`, p.l, 6);
  else if (pose === 'attack' || pose === 'forward') up += P(`M${ex1 - 11} ${ey - 8} L${ex1 + 11} ${ey - 2} L${ex1 + 11} ${ey + 10} Q${ex1} ${ey + 16} ${ex1 - 11} ${ey + 8} Z M${ex2 - 11} ${ey - 2} L${ex2 + 11} ${ey - 8} L${ex2 + 11} ${ey + 8} Q${ex2} ${ey + 16} ${ex2 - 11} ${ey + 10} Z`, p.l);
  else if (pose === 'shield') up += R(ex1 - 11, ey - 3, 22, 8, 4, p.l) + R(ex2 - 11, ey - 3, 22, 8, 4, p.l);
  else { const look = pose === 'dodge' ? 5 : 0; up += E(ex1 + look, ey, 10, 14, p.l) + E(ex2 + look, ey, 10, 14, p.l); }
  // r10c 03 ADV-03-5: a fan who took the title wears the crown over the jersey with their tag (w.crowned), in gold
  if (ch || w.crowned) up += G(`rotate(${pose === 'hit' ? -24 : -8} 0 ${top})`, crown(-4, top - 34, 66, 36, p.c, p.k));
  else up += R(-W / 2 + 30, top - 30, 6, 32, 3, p.d) + E(-W / 2 + 33, top - 34, 9, 9, p.l);
  up += glove(GL[1][0], GL[1][1], false);
  if (pose === 'shield') up += S(`M${W / 2 + 56} ${top - 6} Q${W / 2 + 92} ${top + H / 2} ${W / 2 + 56} ${top + H + 30}`, p.c, 9, { opacity: .9 }) + S(`M${W / 2 + 76} ${top + 10} Q${W / 2 + 106} ${top + H / 2} ${W / 2 + 76} ${top + H + 14}`, p.c, 5, { opacity: .4 });
  let body = G(`translate(${shift} 0) rotate(${lean} 0 ${-L})`, up);
  if (pose === 'dodge') s = G('translate(44 0)', R(-W / 2, top, W, H, rad, 'none', { stroke: p.c, stroke_width: 4 }), { opacity: .22 }) + G('', s + body, { opacity: .8 });
  else s += body;
  if (pose === 'forward') s += speed(-W / 2 - 24, top + 40, 3, 60, 36, p.c);
  if (pose === 'retreat') s += speed(W / 2 + 70, top + 40, 3, -60, 36, p.c);
  if (pose === 'attack') s += speed(W / 2 + 80, top + 64, 2, 60, 34, p.c);
  if (pose === 'hit') s += star(W / 2 + 20, top + 40, 36, 14, 7, C.TEXT);
  return s;
}
function brawlerKO(w, L, W, H, top, rad) {
  const p = SH[w.side], ch = w.champ; let up = '';
  up += G(`rotate(-30 -20 ${-L})`, R(-34, -L, 28, L + 2, 13, p.d)) + G(`rotate(-62 22 ${-L})`, R(8, -L, 28, L + 2, 13, p.d)) + R(-W / 2, top, W, H, rad, `url(#body_${w.side})`);
  // r10b 03 ADV-03-9: the champion's belt, lying down, was a bar under the round fist and the body read as "iD"; a KO'd champion
  // has lost the belt with the crown (the crown lies beside it). The challenger's tag is drawn upright below (r10: KIM read as "ID").
  const vx = -W / 2 + 22, vy = top + 22, vw = W - 30, vh = 66, ey = vy + vh / 2;
  up += R(vx, vy, vw, vh, 28, C.INK) + xEye(vx + vw * .38, ey, 9, p.l, 6) + xEye(vx + vw * .74, ey, 9, p.l, 6);
  up += E(W / 2 - 10, top + 120, 28, 26, p.l, { stroke: p.d, stroke_width: 4 });
  let s = G(`translate(${(L + H) / 2} ${-W / 2 - 4}) rotate(-90)`, up);
  // the tag on the lying body, upright, over its lower half (the visor end is on the left once it lies down)
  if (!ch) s += T(top + H * 0.7 + (L + H) / 2, -W / 2 + 10, w.tag, 34, p.k);
  s += star(-40, -W - 40, 13, 5, 5, C.TEXT) + star(10, -W - 58, 10, 4, 5, C.TEXT) + star(56, -W - 36, 12, 5, 5, C.TEXT);
  if (ch) s += G('rotate(26 200 -24)', crown(200, -50, 58, 32, p.c, p.k));
  return s;
}

// ---------------------------------------------------------------- C: "Keystroke" (the key you pressed is the fighter)
function fighterDefs() {
  let d = '<defs>';
  for (const [k, p] of Object.entries(SH)) {
    d += `<linearGradient id="body_${k}" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="${p.l}"/><stop offset=".35" stop-color="${p.c}"/><stop offset="1" stop-color="${p.d}"/></linearGradient>`;
    d += `<radialGradient id="spot_${k}"><stop offset="0" stop-color="${p.c}" stop-opacity=".42"/><stop offset="1" stop-color="${p.c}" stop-opacity="0"/></radialGradient>`;
  }
  return d + '</defs>';
}
// one fighter: feet centre at (x, y), sc px per unit, facing right unless mirrored; w = { side:'gold'|'coral', champ, tag }
function fighter(pose, w, x, y, sc, mirror) {
  MIR = !!mirror; const inner = pose === 'ko' ? brawler('ko', w) : brawler(pose, w); MIR = false;
  return `<ellipse cx="${x}" cy="${y - 6 * sc}" rx="${190 * sc}" ry="${46 * sc}" fill="url(#spot_${w.side})"/>` +
    `<ellipse cx="${x}" cy="${y}" rx="${80 * sc}" ry="${11 * sc}" fill="#000" opacity=".5"/>` + G(`translate(${x} ${y}) scale(${mirror ? -sc : sc} ${sc})`, inner);
}
window.fighter = fighter; window.fighterDefs = fighterDefs;
})();
