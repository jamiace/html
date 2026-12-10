// 外圈 z17 航照的資料檢查（不跑遊戲）：用法 node o17check.mjs <basis_transcoder.js 所在資料夾> <外圈 photo17o> <本體 assets 資料夾（q_i_j-*.ktx2 或 q_i_j.ktx2）> <groups.json> <run_o17.log 或 -> <輸出資料夾>
// 輸出：report.json（缺格、每格黑色比例、和本體／相鄰格的邊界色差）、montage.jpg（每格 32 px 的總覽，本體＋外圈）
import fs from 'fs'; import path from 'path'; import { createRequire } from 'module';
const [, , BDIR, OUTER, BODY, GROUPS, LOG, OUT] = process.argv;
const require = createRequire(import.meta.url);
fs.mkdirSync(OUT, { recursive: true });
let BASIS = require(path.join(BDIR, 'basis_transcoder.js'));
if (typeof BASIS !== 'function') { const vm = await import('vm'); const ctx = { module: {}, exports: {}, console, WebAssembly, TextDecoder, TextEncoder, setTimeout, clearTimeout, performance }; vm.createContext(ctx); vm.runInContext(fs.readFileSync(path.join(BDIR, 'basis_transcoder.js'), 'utf8') + ';globalThis.__B = typeof BASIS !== "undefined" ? BASIS : null;', ctx); BASIS = ctx.__B; }
const M = await BASIS({ wasmBinary: fs.readFileSync(path.join(BDIR, 'basis_transcoder.wasm')) });
M.initializeBasis();
const RGBA32 = 13, LV = 3;      // 2048 → 第 3 級 256²（每像素約 16 m）
function decode(file) {
  const f = new M.KTX2File(new Uint8Array(fs.readFileSync(file)));
  try {
    if (!f.isValid() || !f.startTranscoding()) return null;
    const lv = Math.min(LV, f.getLevels() - 1), info = f.getImageLevelInfo(lv, 0, 0);
    const dst = new Uint8Array(f.getImageTranscodedSizeInBytes(lv, 0, 0, RGBA32));
    if (!f.transcodeImage(dst, lv, 0, 0, RGBA32, 0, -1, -1)) return null;
    return { w: info.origWidth, h: info.origHeight, d: dst };
  } finally { f.close(); f.delete(); }
}
const key = (i, j) => `q_${i}_${j}`.replace(/-/g, 'm');
const parse = (n) => { const m = /^q_(m?\d+)_(m?\d+)/.exec(n); return m ? [m[1], m[2]].map((s) => s[0] === 'm' ? -Number(s.slice(1)) : Number(s)) : null; };
// 外圈：預計的格（groups.json），實際的 ktx2、.none（整格沒有陸地的資料，跳過）
const groups = JSON.parse(fs.readFileSync(GROUPS, 'utf8'));
const expect = new Set(); for (const g of groups) for (const [i, j] of g.cells) expect.add(key(i, j));
const files = fs.readdirSync(OUTER);
const have = new Set(files.filter((f) => f.endsWith('.ktx2')).map((f) => f.slice(0, -5)));
const none = new Set(files.filter((f) => f.endsWith('.none')).map((f) => f.slice(0, -5)));
const missing = [...expect].filter((k) => !have.has(k) && !none.has(k));
let list = null; try { list = JSON.parse(fs.readFileSync(path.join(OUTER, 'list.json'), 'utf8')); } catch { }
// 本體
const body = new Map(); for (const f of fs.readdirSync(BODY)) { if (!/^q_m?\d+_m?\d+(-[A-Z0-9]+)?\.ktx2$/.test(f)) continue; const p = parse(f); if (p) body.set(key(p[0], p[1]), path.join(BODY, f)); }
// 解碼
const img = new Map(), cells = {};
let bad = [];
for (const k of have) {
  const im = decode(path.join(OUTER, k + '.ktx2')); if (!im) { bad.push(k); continue; }
  img.set(k, im);
  let blk = 0, n = im.w * im.h; for (let p = 0; p < n; p++) { const o = p * 4; if (im.d[o] + im.d[o + 1] + im.d[o + 2] < 10) blk++; }
  cells[k] = { black: +(blk / n).toFixed(4), bytes: fs.statSync(path.join(OUTER, k + '.ktx2')).size };
}
for (const [k, f] of body) { if (!img.has(k)) { const im = decode(f); if (im) img.set(k, im); } }
// 邊界色差：格子 2048 裡有 16 px 護邊（第 3 級約 2 px），內容範圍是 [G, w-G)。相鄰兩格在共用邊兩側各取 6 px 寬的帶，逐段（8 段）比平均色
const G = 2, BW = 6;
function strip(im, side) {      // side: 0 左、1 右、2 上、3 下；回傳 8 段的平均 rgb（黑色不算）
  const segs = []; const W = im.w, H = im.h;
  for (let s = 0; s < 8; s++) {
    let r = 0, g = 0, b = 0, c = 0;
    for (let t = 0; t < BW; t++) for (let u = Math.floor(G + (W - 2 * G) * s / 8); u < G + (W - 2 * G) * (s + 1) / 8; u++) {
      let x, y; if (side === 0) { x = G + t; y = u; } else if (side === 1) { x = W - G - 1 - t; y = u; } else if (side === 2) { x = u; y = G + t; } else { x = u; y = H - G - 1 - t; }
      const o = (y * W + x) * 4; const sum = im.d[o] + im.d[o + 1] + im.d[o + 2]; if (sum < 10) continue;
      r += im.d[o]; g += im.d[o + 1]; b += im.d[o + 2]; c++;
    }
    segs.push(c > BW * 4 ? [r / c, g / c, b / c] : null);
  }
  return segs;
}
const seams = [];
for (const k of img.keys()) {
  const [i, j] = parse(k);
  for (const [di, dj, sa, sb] of [[1, 0, 1, 0], [0, 1, 3, 2]]) {
    const k2 = key(i + di, j + dj); if (!img.has(k2)) continue;
    const A = strip(img.get(k), sa), B = strip(img.get(k2), sb);
    let worst = 0, sum = 0, n = 0;
    for (let s = 0; s < 8; s++) if (A[s] && B[s]) { const d = Math.max(...[0, 1, 2].map((c) => Math.abs(A[s][c] - B[s][c]))); worst = Math.max(worst, d); sum += d; n++; }
    if (!n) continue;
    const kind = (body.has(k) ? 'B' : 'O') + (body.has(k2) ? 'B' : 'O');
    seams.push({ a: k, b: k2, kind, mean: +(sum / n).toFixed(1), worst: +worst.toFixed(1) });
  }
}
const stat = (arr) => { if (!arr.length) return null; const v = arr.map((s) => s.mean).sort((a, b) => a - b); return { n: v.length, median: v[v.length >> 1], p90: v[Math.floor(v.length * 0.9)], max: v[v.length - 1] }; };
const byKind = {}; for (const kd of ['OO', 'BO', 'OB', 'BB']) byKind[kd] = stat(seams.filter((s) => s.kind === kd));
// run_o17.log：每組的 404／fail 圖磚數
const tileIssues = []; if (LOG && LOG !== '-' && fs.existsSync(LOG)) for (const ln of fs.readFileSync(LOG, 'utf8').split(/\r?\n/)) { const m = /group (\S+) tiles (\d+) 404 (\d+) fail (\d+)/.exec(ln); if (m && (+m[3] > 0 || +m[4] > 0)) tileIssues.push({ g: m[1], tiles: +m[2], n404: +m[3], fail: +m[4] }); }
const totBytes = Object.values(cells).reduce((a, c) => a + c.bytes, 0);
const rep = {
  expected: expect.size, ktx2: have.size, noneCells: none.size, missing: missing.length, missingList: missing.slice(0, 200), undecodable: bad,
  totalMB: +(totBytes / 1e6).toFixed(1), listJson: list ? list.cells.length : 'missing',
  blackOver5pct: Object.entries(cells).filter(([, c]) => c.black > 0.05).sort((a, b) => b[1].black - a[1].black).map(([k, c]) => ({ k, black: c.black })),
  seamStats: byKind, worstSeams: seams.filter((s) => s.kind !== 'BB').sort((a, b) => b.mean - a.mean).slice(0, 40), tileIssues,
};
fs.writeFileSync(path.join(OUT, 'report.json'), JSON.stringify(rep, null, 1));
// 總覽圖（每格 32 px；本體格右下角不加標記，外圈缺格塗紅）
try {
  const sharp = require(path.join(path.dirname(BDIR), 'node_modules', 'sharp'));
  void sharp;
} catch { }
let sharpMod = null; for (const p of [process.env.SHARP_DIR, path.join(process.cwd(), 'node_modules', 'sharp')].filter(Boolean)) { try { sharpMod = require(p); break; } catch { } }
if (sharpMod) {
  const all = [...img.keys(), ...missing].map(parse); const i0 = Math.min(...all.map((p) => p[0])), i1 = Math.max(...all.map((p) => p[0])), j0 = Math.min(...all.map((p) => p[1])), j1 = Math.max(...all.map((p) => p[1]));
  const C = 32, W = (i1 - i0 + 1) * C, H = (j1 - j0 + 1) * C, buf = new Uint8Array(W * H * 3);
  for (const [k, im] of img) { const [i, j] = parse(k); const ox = (i - i0) * C, oy = (j - j0) * C;
    for (let y = 0; y < C; y++) for (let x = 0; x < C; x++) { const sx = Math.floor(G + (x + 0.5) / C * (im.w - 2 * G)), sy = Math.floor(G + (y + 0.5) / C * (im.h - 2 * G)); const o = (sy * im.w + sx) * 4, q = ((oy + y) * W + ox + x) * 3; buf[q] = im.d[o]; buf[q + 1] = im.d[o + 1]; buf[q + 2] = im.d[o + 2]; } }
  for (const k of missing) { const [i, j] = parse(k); const ox = (i - i0) * C, oy = (j - j0) * C; for (let y = 0; y < C; y++) for (let x = 0; x < C; x++) { const q = ((oy + y) * W + ox + x) * 3; buf[q] = 255; buf[q + 1] = 0; buf[q + 2] = 0; } }
  await sharpMod(Buffer.from(buf), { raw: { width: W, height: H, channels: 3 } }).jpeg({ quality: 85 }).toFile(path.join(OUT, 'montage.jpg'));
  rep.montage = { file: 'montage.jpg', i0, j0, cellPx: C };
  fs.writeFileSync(path.join(OUT, 'report.json'), JSON.stringify(rep, null, 1));
}
console.log(JSON.stringify({ expected: rep.expected, ktx2: rep.ktx2, none: rep.noneCells, missing: rep.missing, undecodable: bad.length, totalMB: rep.totalMB, black5: rep.blackOver5pct.length, seamStats: byKind, tileIssueGroups: tileIssues.length }));
