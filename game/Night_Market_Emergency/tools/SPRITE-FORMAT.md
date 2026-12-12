# 角色動作對位工具：輸出格式（通用，任何遊戲都能用）

工具：`sprite-align.html`。播放器：`sprite-player.js`（不依賴任何遊戲）。範例：`sprite-player-example.html`。

## 存出來的檔案

按「存檔（json）」或「下載 zip」會得到同一個資料夾裡的：

| 檔案 | 內容 |
|---|---|
| `名稱.json` | 動作資料（下面的格式） |
| `名稱.js` | 和 json 一模一樣的資料，寫成 `window.SPRITE_DATA["名稱"] = {...}`，讓用 `file://` 直接打開的網頁也讀得到（瀏覽器不讓 file:// 用 fetch 讀 json） |
| 圖片（png） | json 裡 `img` 指到的圖，路徑**相對於 json 所在的資料夾**；用橡皮擦改過的格子會存成自己的圖（`原檔名_e1.png`…） |

json 和 js 兩個都要放，並且一起更新。

## json 格式（version 4）

```jsonc
{
  "version": 4,
  "name": "sprites",            // 輸出檔名，也是 SPRITE_DATA 的 key
  "imageDir": "anim",           // 工具新存的圖預設放這個子資料夾（只是預設，img 欄位才是準的）
  "savedAt": 1797069974430,     // 存檔時間（毫秒）。遊戲可以用它判斷哪一份比較新
  "states": [ {"key":"run","label":"跑步"} ],   // 可選：遊戲程式用的「狀態」清單
  "characters": {
    "角色名稱": {
      "scale": 0.707,           // 整個角色在遊戲裡的大小（1 = 原圖像素）
      "use": {"run":"一般跑步"},   // 狀態 key → 動作名稱
      "actions": {
        "動作名稱": { "frames": [ {
          "img": "player1.png",           // 圖片（相對於 json）
          "x": 0, "y": 0, "w": 120, "h": 160,   // 在這張圖裡的範圍（像素）
          "ax": 0.5, "ay": 1,             // 錨點（格子內的比例；預設腳底中央）
          "dx": 0, "dy": 0,               // 偏移（原圖像素，正 = 右 / 下）
          "sc": 0.873,                    // 可選：這一張自己的縮放（沒有 = 1）
          "ms": 100,                      // 這一張播多久（毫秒）
          "off": true,                    // 可選：隱藏，播放時跳過
          "hit": true,                    // 可選：作用幀
          "calls": [3, {"id":1,"arg":"刀光"}]   // 可選：作用幀要做的事（指令編號，或 {id,arg}），最多 16 個
        } ] }
      }
    }
  },
  "commands": [                 // 指令表，最多 256 條
    {"id":1, "name":"串播", "type":"chain", "builtin":true},   // 內建：同時播放 arg 指定的動作（"動作" 或 "角色/動作"，可以是空的）
    {"id":2, "name":"普通攻擊", "type":"formula", "formula":"傷害 = 攻擊力 × 1.5"},  // 交給遊戲自己解讀
    {"id":3, "name":"播放動作", "type":"action", "action":"揮劍"}  // 交給遊戲：播放指定動作
  ]
}
```

## 怎麼畫一張

(x, y) 是角色在畫面上的腳底位置（工具裡的黃色十字），`s` = 角色 `scale` × 遊戲自己的倍數，`k` = `sc`（沒有就是 1）：

```
drawImage(img, f.x, f.y, f.w, f.h,
          x + (-f.w*k*f.ax + f.dx) * s,
          y + (-f.h*k*f.ay + f.dy) * s,
          f.w*k*s, f.h*k*s)
```

向左時以 x 為軸水平翻轉。播放順序就是 `frames` 的順序，跳過 `off: true` 的；一圈的長度是沒隱藏的 `ms` 加總。

## 用 sprite-player.js

```html
<script src="assets/sprites.js"></script>   <!-- 直接開檔案時需要 -->
<script src="sprite-player.js"></script>
<script>
(async () => {
  const set = location.protocol === 'file:'
    ? await SpritePlayer.load(window.SPRITE_DATA.sprites, {base: 'assets/'})
    : await SpritePlayer.load('assets/sprites.json');
  const hero = set.actor('player1');
  hero.play('run');                         // 動作名稱或狀態 key
  hero.onHit = (frame, calls) => {          // 作用幀；串播已自動處理（特效跟著畫）
    for (const c of calls) if (c.cmd && c.cmd.type === 'formula') console.log('公式', c.cmd.name);
  };
  let last = performance.now();
  (function loop(now) {
    hero.update(now - last); last = now;
    ctx.clearRect(0, 0, cv.width, cv.height);
    hero.draw(ctx, 200, 300, {flip: false, scale: 1});
    requestAnimationFrame(loop);
  })(last);
})();
</script>
```

`play(name, {loop:false})` 播一次就停在最後一張，播完會呼叫 `actor.onEnd(name)`。
