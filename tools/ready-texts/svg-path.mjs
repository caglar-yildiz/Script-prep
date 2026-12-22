// Turns the small line drawings on the play covers into one path of absolute M, L, C and Z commands,
// which both apps can draw with a few lines of code.
const num = (s) => (s.match(/-?(?:\d+\.\d*|\.\d+|\d+)(?:e-?\d+)?/gi) || []).map(Number);
const r2 = (n) => +n.toFixed(2);

const attrs = (tag) => Object.fromEntries([...tag.matchAll(/([\w-]+)="([^"]*)"/g)].map((m) => [m[1], m[2]]));

const K = 0.5522847498;
const ellipse = (cx, cy, rx, ry) => `M${cx - rx} ${cy}c0 ${-ry * K} ${rx - rx * K} ${-ry} ${rx} ${-ry}s${rx} ${ry - ry * K} ${rx} ${ry}s${-(rx - rx * K)} ${ry} ${-rx} ${ry}s${-rx} ${-(ry - ry * K)} ${-rx} ${-ry}z`;

function shapeToPath(name, a) {
  const n = (k, d = 0) => (a[k] === undefined ? d : Number(a[k]));
  switch (name) {
    case 'path': return a.d;
    case 'circle': return ellipse(n('cx'), n('cy'), n('r'), n('r'));
    case 'ellipse': return ellipse(n('cx'), n('cy'), n('rx'), n('ry'));
    case 'line': return `M${n('x1')} ${n('y1')}L${n('x2')} ${n('y2')}`;
    case 'polyline': case 'polygon': {
      const p = num(a.points);
      return `M${p[0]} ${p[1]}L${p.slice(2).join(' ')}${name === 'polygon' ? 'Z' : ''}`;
    }
    case 'rect': {
      const x = n('x'), y = n('y'), w = n('width'), h = n('height'), r = Math.min(n('rx', n('ry')), w / 2, h / 2);
      return r ? `M${x + r} ${y}h${w - 2 * r}a${r} ${r} 0 0 1 ${r} ${r}v${h - 2 * r}a${r} ${r} 0 0 1 ${-r} ${r}h${-(w - 2 * r)}a${r} ${r} 0 0 1 ${-r} ${-r}v${-(h - 2 * r)}a${r} ${r} 0 0 1 ${r} ${-r}z`
        : `M${x} ${y}h${w}v${h}h${-w}z`;
    }
    default: throw new Error(`cover drawing uses <${name}>`);
  }
}

/** An elliptical arc as cubic curves (SVG 1.1, appendix F.6). */
function arc(x1, y1, rx, ry, deg, large, sweep, x2, y2) {
  if (!rx || !ry) return [['L', x2, y2]];
  const phi = deg * Math.PI / 180, c = Math.cos(phi), s = Math.sin(phi);
  const dx = (x1 - x2) / 2, dy = (y1 - y2) / 2, xp = c * dx + s * dy, yp = -s * dx + c * dy;
  rx = Math.abs(rx); ry = Math.abs(ry);
  const lam = (xp / rx) ** 2 + (yp / ry) ** 2;
  if (lam > 1) { rx *= Math.sqrt(lam); ry *= Math.sqrt(lam); }
  const top = Math.max(0, rx * rx * ry * ry - rx * rx * yp * yp - ry * ry * xp * xp);
  const f = (large === sweep ? -1 : 1) * Math.sqrt(top / (rx * rx * yp * yp + ry * ry * xp * xp || 1));
  const cxp = f * rx * yp / ry, cyp = -f * ry * xp / rx;
  const cx = c * cxp - s * cyp + (x1 + x2) / 2, cy = s * cxp + c * cyp + (y1 + y2) / 2;
  const t1 = Math.atan2((yp - cyp) / ry, (xp - cxp) / rx);
  let dt = Math.atan2((-yp - cyp) / ry, (-xp - cxp) / rx) - t1;
  if (sweep && dt < 0) dt += 2 * Math.PI;
  if (!sweep && dt > 0) dt -= 2 * Math.PI;
  const parts = Math.max(1, Math.ceil(Math.abs(dt) / (Math.PI / 2) - 1e-9)), step = dt / parts, k = 4 / 3 * Math.tan(step / 4);
  const at = (x, y) => [c * rx * x - s * ry * y + cx, s * rx * x + c * ry * y + cy];
  return Array.from({ length: parts }, (_, i) => {
    const a = t1 + i * step, b = a + step;
    return ['C', ...at(Math.cos(a) - k * Math.sin(a), Math.sin(a) + k * Math.cos(a)),
      ...at(Math.cos(b) + k * Math.sin(b), Math.sin(b) - k * Math.cos(b)), ...at(Math.cos(b), Math.sin(b))];
  });
}

const SIZE = { M: 2, L: 2, H: 1, V: 1, C: 6, S: 4, Q: 4, T: 2, A: 7, Z: 0 };

function args(letter, text) {
  if (letter !== 'A') return num(text);
  // The two flags of an arc may be written without a space: "a4 4 0 015 5".
  const out = [];
  const re = /\s*,?\s*(-?(?:\d+\.\d*|\.\d+|\d+))\s*,?\s*(-?(?:\d+\.\d*|\.\d+|\d+))\s*,?\s*(-?(?:\d+\.\d*|\.\d+|\d+))\s*,?\s*([01])\s*,?\s*([01])\s*,?\s*(-?(?:\d+\.\d*|\.\d+|\d+))\s*,?\s*(-?(?:\d+\.\d*|\.\d+|\d+))/y;
  for (let m; (m = re.exec(text));) out.push(...m.slice(1).map(Number));
  return out;
}

export function normalize(d) {
  const out = [];
  let x = 0, y = 0, sx = 0, sy = 0, px, py, last = '';
  const add = (...c) => { out.push(c); if (c.length > 1) { x = c.at(-2); y = c.at(-1); } };
  for (const [, letter, text] of d.matchAll(/([a-zA-Z])([^a-zA-Z]*)/g)) {
    const L = letter.toUpperCase(), rel = letter !== L, all = args(L, text), n = SIZE[L];
    for (let i = 0; i === 0 || i < all.length; i += n || 1) {
      const v = all.slice(i, i + n), ox = rel ? x : 0, oy = rel ? y : 0;
      const [x0, y0] = [x, y];
      if (L === 'Z') { out.push(['Z']); x = sx; y = sy; }
      else if (L === 'M') { if (i) add('L', v[0] + ox, v[1] + oy); else { add('M', v[0] + ox, v[1] + oy); sx = x; sy = y; } }
      else if (L === 'L') add('L', v[0] + ox, v[1] + oy);
      else if (L === 'H') add('L', v[0] + ox, y);
      else if (L === 'V') add('L', x, v[0] + oy);
      else if (L === 'C') { px = v[2] + ox; py = v[3] + oy; add('C', v[0] + ox, v[1] + oy, px, py, v[4] + ox, v[5] + oy); }
      else if (L === 'S') {
        const [a, b] = /[CS]/.test(last) ? [2 * x - px, 2 * y - py] : [x, y];
        px = v[0] + ox; py = v[1] + oy; add('C', a, b, px, py, v[2] + ox, v[3] + oy);
      } else if (L === 'Q' || L === 'T') {
        const [qx, qy] = L === 'Q' ? [v[0] + ox, v[1] + oy] : /[QT]/.test(last) ? [2 * x - px, 2 * y - py] : [x, y];
        const [ex, ey] = L === 'Q' ? [v[2] + ox, v[3] + oy] : [v[0] + ox, v[1] + oy];
        px = qx; py = qy;
        add('C', x0 + 2 / 3 * (qx - x0), y0 + 2 / 3 * (qy - y0), ex + 2 / 3 * (qx - ex), ey + 2 / 3 * (qy - ey), ex, ey);
      } else if (L === 'A') for (const c of arc(x0, y0, v[0], v[1], v[2], v[3], v[4], v[5] + ox, v[6] + oy)) add(...c);
      last = L;
    }
  }
  if (out.flat().some((v) => typeof v === 'number' && !Number.isFinite(v))) throw new Error(`bad drawing: ${d}`);
  return out.map(([c, ...v]) => c + v.map(r2).join(' ')).join('');
}

/** The drawing inside an <svg>, as one path. */
export function markPath(svg) {
  const inner = svg.replace(/^<svg[^>]*>|<\/svg>$/g, '');
  if (/<g\b|transform=/.test(inner)) throw new Error('cover drawing uses a group or a transform');
  return [...inner.matchAll(/<(\w+)\b([^>]*)>/g)].map(([, name, a]) => normalize(shapeToPath(name, attrs(a)))).join('');
}
