'use strict';
/* 警報門檻：預設值寫在這裡，最高管理者可在後台「警報」頁修改（存在 alertcfg/main，只覆蓋有填的欄位）。 */
const DEFAULTS = Object.freeze({
  adminUrl: '',            // 後台網址，訊息最後附上連結（例如 https://xxx/tools/admin.html）
  cooldownMin: 30,         // 同一種警報幾分鐘內只發一次

  // A. 玩家卡住（遊戲寫入 trouble/{id}）
  loadPeople: 3,           // 載入卡住：時間窗內幾位不同玩家 → 緊急
  loadWinMin: 10,
  authSelfN: 3,            // 登入失敗：同一人 5 分鐘內幾次 → 警告
  authSelfWinMin: 5,
  authPeople: 3,           // 登入失敗：10 分鐘內幾位不同玩家 → 緊急
  jserrPeople: 3,          // 同一個 JS 錯誤：15 分鐘內幾位不同玩家 → 緊急
  jserrWinMin: 15,
  netPeople: 5,            // 操作中斷線：10 分鐘內幾位不同玩家 → 警告
  samePeople: 3,           // 其他種類（存檔失敗等）同一錯誤代碼 15 分鐘內幾位玩家 → 升級為緊急
  enterMedianSec: 30,      // 近 15 分鐘進房間耗時中位數超過幾秒 → 警告
  enterMinSamples: 5,

  // B. 數據異常（每 15 分鐘檢查）
  sessZeroBaseline: 5,     // 過去 7 天同時段平均 ≥ 這個值，這 1 小時卻是 0 → 緊急
  sessSpikeX: 5,           // 1 小時回合數 > 平均的幾倍 → 警告
  sessSpikeMin: 200,       //   而且至少這麼多回合
  floodPer15: 500,         // 單一帳號 15 分鐘寫入學習回合超過 → 警告
  maxSessQ: 300,           // 單一回合題數上限
  maxSessCoins: 5000,      // 單一回合金幣上限
  maxSessXp: 5000,         // 單一回合經驗上限
  reportsPerHour: 5,       // 1 小時新問題回報 ≥ → 警告
  learnDropPts: 15,        // 每日答對率比近 7 天平均低幾個百分點 → 警告（每日摘要時檢查）
  learnMinQ: 300,          //   當天題數至少這麼多才算

  // C. 流量與壓力
  onlineMax: 100,          // 同時在線（近 15 分鐘有上傳使用紀錄的人數）超過 → 警告
  readsDay: 50000,         // Firestore 每日免費讀取量
  writesDay: 20000,        // Firestore 每日免費寫入量
  dayWarnPct: 70,          // 今天用量到免費額度幾 % → 警告
  dayUrgentPct: 100,       //                         → 緊急
  burstX: 10,              // 15 分鐘讀寫量 > 過去 7 天同時段平均幾倍 → 緊急
  burstMin: 2000,          //   而且至少這麼多次（量太小時不算暴衝）
});

const NUM_KEYS = Object.keys(DEFAULTS).filter(k => typeof DEFAULTS[k] === 'number');

/** 合併後台設定：只接受數字欄位與 adminUrl，其餘忽略，避免打錯字讓警報失效 */
function merge(stored) {
  const out = Object.assign({}, DEFAULTS);
  if (!stored || typeof stored !== 'object') return out;
  for (const k of NUM_KEYS) {
    const v = Number(stored[k]);
    if (Number.isFinite(v) && v >= 0) out[k] = v;
  }
  if (typeof stored.adminUrl === 'string' && /^https:\/\//.test(stored.adminUrl)) out.adminUrl = stored.adminUrl.slice(0, 300);
  return out;
}

let cache = null, cacheAt = 0;
async function load(db) {
  if (cache && Date.now() - cacheAt < 5 * 60e3) return cache;
  let stored = null;
  try { const s = await db.doc('alertcfg/main').get(); stored = s.exists ? s.data() : null; } catch (e) { console.warn('alertcfg', e.message); }
  cache = merge(stored); cacheAt = Date.now();
  return cache;
}

module.exports = { DEFAULTS, merge, load };
