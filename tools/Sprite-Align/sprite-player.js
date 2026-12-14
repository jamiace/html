/* sprite-player.js — 播放「角色動作對位工具」(sprite-align.html) 輸出的動作資料
 * 不依賴任何遊戲，任何網頁 / canvas 遊戲都可以用。格式說明見 SPRITE-FORMAT.md。
 *
 * 用法：
 *   const set = await SpritePlayer.load('assets/sprites.json');       // 用網址讀（http/https）
 *   const set = await SpritePlayer.load(window.SPRITE_DATA.sprites, {base:'assets/'}); // 直接開檔案時用 .js
 *   const hero = set.actor('player1');
 *   hero.play('run');                 // 動作名稱，或 states 裡的狀態 key（會照 use 對應到動作）
 *   hero.onHit = (frame, calls) => {}; // 播到作用幀時呼叫；calls 是 [{id, cmd, arg}]
 *   // 每一幀：
 *   hero.update(dtMs); hero.draw(ctx, x, y, {flip:false, scale:1});   // (x,y) = 腳底中心（工具裡的黃色十字）
 */
(function (root) {
  'use strict';
  const IMG = {};
  function loadImg(src) {
    if (IMG[src]) return IMG[src];
    const im = new Image(); im.src = src; IMG[src] = im; return im;
  }
  function callId(c) { return c && typeof c === 'object' ? c.id : c; }
  function callArg(c) { return c && typeof c === 'object' ? (c.arg || '') : ''; }

  function SpriteSet(data, base) {
    if (!data || !data.characters) throw new Error('不是動作資料（缺 characters）');
    this.data = data; this.base = base || '';
    this.commands = {}; for (const c of data.commands || []) this.commands[c.id] = c;
    for (const ch of Object.values(data.characters))
      for (const a of Object.values(ch.actions || {})) {
        let tot = 0;
        for (const f of a.frames || []) {
          f.ms = Math.max(1, +f.ms || 100);
          f._im = loadImg(this.base + f.img);
          if (!f.off) tot += f.ms;
        }
        a._tot = tot;
      }
  }
  SpriteSet.prototype.characterNames = function () { return Object.keys(this.data.characters); };
  SpriteSet.prototype.actionNames = function (ch) { const c = this.data.characters[ch]; return c ? Object.keys(c.actions) : []; };
  // "動作" 或 "角色/動作"
  SpriteSet.prototype.findAction = function (name, ch) {
    if (!name) return null; const C = this.data.characters;
    if (ch && C[ch]) { const c = C[ch]; if (c.actions[name]) return { ch, name, a: c.actions[name] }; if (c.use && c.use[name] && c.actions[c.use[name]]) return { ch, name: c.use[name], a: c.actions[c.use[name]] }; }
    const i = name.indexOf('/'); if (i > 0 && C[name.slice(0, i)] && C[name.slice(0, i)].actions[name.slice(i + 1)]) return { ch: name.slice(0, i), name: name.slice(i + 1), a: C[name.slice(0, i)].actions[name.slice(i + 1)] };
    for (const [k, c] of Object.entries(C)) if (c.actions[name]) return { ch: k, name, a: c.actions[name] };
    return null;
  };
  SpriteSet.prototype.actor = function (ch) { return new Actor(this, ch); };

  function Actor(set, ch) {
    if (!set.data.characters[ch]) throw new Error('沒有這個角色：' + ch);
    this.set = set; this.ch = ch; this.cur = null; this.t = 0; this.k = -1; this.loop = true; this.fx = []; this.onHit = null; this.onEnd = null;
  }
  // name：動作名稱或狀態 key；opt.loop 預設 true；opt.restart 預設 false（同一個動作不會重頭播）
  Actor.prototype.play = function (name, opt) {
    opt = opt || {}; const f = this.set.findAction(name, this.ch); if (!f) return false;
    if (this.cur && this.cur.a === f.a && !opt.restart) return true;
    this.cur = f; this.t = 0; this.k = -1; this.loop = opt.loop !== false; return true;
  };
  function frameAt(F, tot, t) { let m = t % tot, k = -1; for (let i = 0; i < F.length; i++) { if (F[i].off) continue; k = i; if (m < F[i].ms) return i; m -= F[i].ms; } return k; }
  Actor.prototype.frame = function () { const a = this.cur && this.cur.a; if (!a || !a._tot) return null; return a.frames[this.k >= 0 ? this.k : frameAt(a.frames, a._tot, 0)]; };
  Actor.prototype.update = function (dt) {
    const a = this.cur && this.cur.a; if (!a || !a._tot) return;
    this.t += dt;
    if (!this.loop && this.t >= a._tot) { this.t = a._tot - 0.001; if (this.onEnd) { const cb = this.onEnd; cb(this.cur.name); } }
    const k = frameAt(a.frames, a._tot, this.t);
    if (k !== this.k) {
      this.k = k; const f = a.frames[k];
      if (f && f.hit) {
        const calls = (f.calls || []).map(c => ({ id: callId(c), arg: callArg(c), cmd: this.set.commands[callId(c)] || null }));
        for (const c of calls) if (c.cmd && c.cmd.type === 'chain') { const fx = this.set.findAction(c.arg, this.ch); if (fx && fx.a._tot) this.fx.push({ a: fx.a, t: 0 }); }
        if (this.onHit) this.onHit(f, calls);
      }
    }
    this.fx = this.fx.filter(e => (e.t += dt) < e.a._tot);
  };
  function drawFrame(ctx, f, x, y, s, flip) {
    const im = f && f._im; if (!im || !im.complete || !im.naturalWidth) return;
    const k = f.sc || 1, ax = f.ax == null ? .5 : f.ax, ay = f.ay == null ? 1 : f.ay;
    ctx.save(); ctx.translate(x, y); if (flip) ctx.scale(-1, 1);
    ctx.drawImage(im, f.x, f.y, f.w, f.h, (-f.w * k * ax + (f.dx || 0)) * s, (-f.h * k * ay + (f.dy || 0)) * s, f.w * k * s, f.h * k * s);
    ctx.restore();
  }
  // (x,y) = 腳底中心；opt.scale 會再乘上角色的 scale
  Actor.prototype.draw = function (ctx, x, y, opt) {
    opt = opt || {}; const C = this.set.data.characters[this.ch], s = (C.scale || 1) * (opt.scale == null ? 1 : opt.scale);
    drawFrame(ctx, this.frame(), x, y, s, opt.flip);
    for (const e of this.fx) drawFrame(ctx, e.a.frames[frameAt(e.a.frames, e.a._tot, e.t)], x, y, s, opt.flip);
  };

  // src：json 網址，或已經讀進來的資料物件（例如 window.SPRITE_DATA.sprites）
  // opt.base：圖片路徑前綴（資料裡的 img 是相對於 json 所在資料夾）
  async function load(src, opt) {
    opt = opt || {};
    if (typeof src === 'string') {
      const base = opt.base != null ? opt.base : src.replace(/[^/]*$/, '');
      const r = await fetch(src, { cache: 'no-cache' }); if (!r.ok) throw new Error('讀不到 ' + src);
      return new SpriteSet(await r.json(), base);
    }
    return new SpriteSet(src, opt.base || '');
  }
  root.SpritePlayer = { load, SpriteSet, Actor };
})(typeof window !== 'undefined' ? window : globalThis);
