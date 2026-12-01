// Azure Requiem 測試輔助（只給 _t*.html 測試頁用；正式遊戲不會載入）。在隱藏的瀏覽器窗格裡驅動遊戲迴圈、量每幀時間、擷取畫面。
(() => {
  if (window.__t) return;
  const g = window.__game; if (!g || !g.renderer) { window.__tErr = 'game not ready'; return; }
  const gl = g.renderer.getContext(), cv = g.renderer.domElement;
  try { HTMLMediaElement.prototype.play = function () { return Promise.resolve(); }; AudioContext.prototype.resume = function () { return Promise.resolve(); }; } catch (e) {}
  const T = window.__t = { ov: null, busy: false, log: [], fake: performance.now() + 60000, T0: performance.now(), mx: {} };
  const L = T.L = (s) => T.log.push(((performance.now() - T.T0) / 1000).toFixed(1) + 's ' + s);
  cv.addEventListener('webglcontextlost', () => L('CONTEXT LOST mode=' + g.mode));
  cv.addEventListener('webglcontextrestored', () => L('context restored'));
  let hb = performance.now(); setInterval(() => { const n = performance.now(); if (n - hb > 1500) L('main thread stall ' + ((n - hb) / 1000).toFixed(1) + 's mode=' + g.mode + ' comp=' + g.compilingSortie); hb = n; }, 200);
  let lm = g.mode; setInterval(() => { if (g.mode !== lm) { L('mode ' + lm + ' -> ' + g.mode); lm = g.mode; } }, 100);
  g.pause = () => {}; g.uncapFps = true;
  const c = g.camCtl, u0 = c.update.bind(c);
  c.update = (...a) => { const r = u0(...a); const o = T.ov; if (o) { c.camera.position.set(o.at[0], o.at[1], o.at[2]); c.camera.lookAt(o.to[0], o.to[1], o.to[2]); c.camera.updateMatrixWorld(true); } return r; };
  const tick = () => new Promise((r) => { const ch = new MessageChannel(); ch.port1.onmessage = () => r(); ch.port2.postMessage(0); });
  const RR = window.requestAnimationFrame;
  const px = new Uint8Array(4);
  // 等顯示卡把送出去的指令全部做完（讀一個像素）
  T.sync = () => { gl.bindFramebuffer(gl.FRAMEBUFFER, null); gl.readPixels(0, 0, 1, 1, gl.RGBA, gl.UNSIGNED_BYTE, px); g.renderer.setRenderTarget(g.renderer.getRenderTarget()); };
  const stats = (times) => { const s = times.slice().sort((x, y) => x - y), n = s.length; if (!n) return { n: 0 }; const avg = s.reduce((p, v) => p + v, 0) / n;
    return { n, avg: +avg.toFixed(2), p50: +s[n >> 1].toFixed(1), p95: +s[Math.floor(n * 0.95)].toFixed(1), p99: +s[Math.floor(n * 0.99)].toFixed(1), max: +s[n - 1].toFixed(0), fps: Math.round(1000 / avg), lost: gl.isContextLost() }; };
  // 連續跑遊戲迴圈 ms 毫秒；sync = true 時每幀等顯示卡做完（量到的是 CPU＋GPU 的真實每幀時間）
  T.pump = async (ms, until, sync) => {
    if (T.busy) return 'busy'; T.busy = true;
    const q = new Set(); window.requestAnimationFrame = (cb) => { q.add(cb); return 1; };
    const times = [], t0 = performance.now();
    try {
      q.add(g.loop);
      while (performance.now() - t0 < ms) {
        const cbs = [...q]; q.clear(); if (!cbs.length) break;
        const a = performance.now(); T.fake += 16.667;
        for (const cb of cbs) cb(T.fake);
        if (sync) T.sync();
        times.push(performance.now() - a);
        g.volSlow = 0; g.volDisabled = '';
        if (until && until()) break;
        await tick();
      }
    } finally { window.requestAnimationFrame = RR; for (const cb of q) if (cb !== g.loop) RR(cb); T.busy = false; }
    return stats(times);
  };
  T.views = { port: [[-10500,450,1500],[-6500,0,5200]], port_low: [[-8200,60,2600],[-7000,10,4200]], bridge: [[2600,160,1600],[1300,80,500]], tamsui: [[9000,600,6000],[5000,0,1000]], bali: [[-1000,300,9000],[-2500,0,4000]], city_low: [[5200,120,2600],[6400,20,1400]], far_e: [[20000,2500,20000],[90000,0,60000]], high: [[0,6000,3000],[3000,0,-3000]], coast_low: [[1500,40,-1500],[-1500,0,3500]] };
  T.view = (n) => { const v = typeof n === 'string' ? T.views[n] : n; T.ov = { at: v[0], to: v[1] }; };
  T.measure = async (name, warm, secs) => { T.view(name); await T.pump(warm); const r = await T.pump(secs, null, true); return name + ': ' + JSON.stringify(r); };
  // 沿路徑飛（speed m/s，每幀 1/60 秒），每幀等顯示卡做完；回傳每幀時間統計與超過 16.7 ms 的幀
  T.fly = async (pts, speed, maxMs) => {
    window.requestAnimationFrame = () => 1;
    const times = [], spikes = []; let seg = 0, s = 0; const t0 = performance.now();
    try {
      while (seg < pts.length - 1 && performance.now() - t0 < maxMs) {
        const a = pts[seg], b = pts[seg + 1], Ln = Math.hypot(b[0] - a[0], b[1] - a[1], b[2] - a[2]), k = s / Ln;
        const p = [a[0] + (b[0] - a[0]) * k, a[1] + (b[1] - a[1]) * k, a[2] + (b[2] - a[2]) * k], d = [(b[0] - a[0]) / Ln, (b[1] - a[1]) / Ln, (b[2] - a[2]) / Ln];
        T.ov = { at: p, to: [p[0] + d[0] * 1000, p[1] + d[1] * 1000 - 120, p[2] + d[2] * 1000] };
        T.fake += 16.667; const x = performance.now(); g.loop(T.fake); T.sync(); const dt = performance.now() - x; times.push(dt);
        if (dt > 16.7) spikes.push([seg, Math.round(k * 100), +dt.toFixed(0)]);
        g.volSlow = 0; g.volDisabled = '';
        s += speed / 60; if (s >= Ln) { s = 0; seg++; }
        if (times.length % 20 === 0) await tick();
      }
    } finally { window.requestAnimationFrame = RR; }
    const r = stats(times); r.over16 = spikes.length; r.over33 = spikes.filter((v) => v[2] > 33.4).length; r.worst = spikes.sort((p, q) => q[2] - p[2]).slice(0, 10); r.doneSeg = seg; return r;
  };
  T.path = [[-11000,250,1000],[-6000,250,5000],[0,200,3500],[1500,150,800],[6000,250,1500],[11000,300,6000]];
  // 擷取畫面：畫一幀後把畫布轉成圖片蓋在頁面上（隱藏的窗格截不到 WebGL 畫布，但截得到圖片）。crop = [x0,y0,x1,y1]（0～1）放大局部
  T.snap = async (name, warm, crop) => {
    if (name) T.view(name); await T.pump(warm || 1500);
    window.requestAnimationFrame = () => 1; T.fake += 16.667; g.loop(T.fake);
    let url;
    if (crop) { const W = cv.width, H = cv.height, k = document.createElement('canvas'); k.width = Math.round((crop[2] - crop[0]) * W); k.height = Math.round((crop[3] - crop[1]) * H); k.getContext('2d').drawImage(cv, crop[0] * W, crop[1] * H, k.width, k.height, 0, 0, k.width, k.height); url = k.toDataURL('image/jpeg', 0.95); }
    else url = cv.toDataURL('image/jpeg', 0.93);
    window.requestAnimationFrame = RR;
    let im = document.getElementById('__shot'); if (!im) { im = document.createElement('img'); im.id = '__shot'; im.style.cssText = 'position:fixed;left:0;top:0;width:100vw;height:100vh;z-index:2147483647;background:#000;object-fit:contain'; document.body.appendChild(im); }
    await new Promise((r) => { im.onload = r; im.src = url; }); return url.length;
  };
  T.wrap = (obj, name, label) => { if (!obj || typeof obj[name] !== 'function' || obj[name].__w2) return; const f = obj[name].bind(obj); const w = function (...a) { const t = performance.now(); try { return f(...a); } finally { const d = performance.now() - t; const e = T.mx[label] || (T.mx[label] = { max: 0, over4: 0, sum: 0, n: 0 }); e.max = Math.max(e.max, d); if (d > 4) e.over4++; e.sum += d; e.n++; } }; w.__w2 = 1; obj[name] = w; };
  T.wrapAll = () => { const w = g.world; T.wrap(w.city, 'update', 'city'); T.wrap(w.trees3, 'update', 'trees'); T.wrap(w.port3, 'update', 'port'); T.wrap(w.via3, 'update', 'via'); T.wrap(w, 'update', 'world'); T.wrap(g.view, 'update', 'view'); T.wrap(g.fx, 'update', 'fx'); T.wrap(g.vol, 'render', 'vol'); T.wrap(g.post, 'render', 'post'); T.wrap(g.hud, 'draw', 'hud'); T.wrap(g.sim, 'step', 'sim'); };
  T.mxOut = () => { const o = {}; for (const k in T.mx) o[k] = { max: +T.mx[k].max.toFixed(1), over4: T.mx[k].over4, avg: +(T.mx[k].sum / T.mx[k].n).toFixed(2) }; T.mx = {}; return o; };
  // 出擊到指定關卡，等到可以玩；回傳花了多久
  T.launch = async (map, maxMs) => { const t0 = performance.now(); if (g.mode !== 'playing') { g.roster.settings.mission = map; g.roster.settings.story = false; g.launch(); L('launch ' + map); }
    await T.pump(maxMs, () => g.mode === 'playing' && g.compilingSortie === null && !(g.fxWarm > 0));
    return { mode: g.mode, comp: g.compilingSortie, fxWarm: g.fxWarm, secs: +((performance.now() - t0) / 1000).toFixed(1), lost: gl.isContextLost() }; };
  T.hideOverlays = () => { for (const e of [...document.body.querySelectorAll('*')]) { if (e.tagName === 'CANVAS' || e.id === '__shot') continue; const s = getComputedStyle(e), r = e.getBoundingClientRect(); if (r.width >= innerWidth * 0.9 && r.height >= innerHeight * 0.9 && s.backgroundColor !== 'rgba(0, 0, 0, 0)') e.style.display = 'none'; } for (const k of document.querySelectorAll('canvas')) if (k !== cv) k.style.opacity = '0'; };
  L('harness ready');
})();
