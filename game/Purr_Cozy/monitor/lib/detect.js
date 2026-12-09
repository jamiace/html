'use strict';
/* 偵測規則（純函式，不碰資料庫，方便測試）。每條規則回傳 0 到多個警報：
   { key, level: 'urgent'|'warn'|'info', kind, title, body }
   key 用來防洗版：同一個 key 在冷卻時間內只通知一次。 */

const LEVELS = ['info', 'warn', 'urgent'];
const LEVEL_NAME = { urgent: '緊急', warn: '警告', info: '資訊' };
const KIND_NAME = {
  load: '卡在載入畫面', enter: '進房間', save: '存檔一直失敗', perm: '存讀檔權限被拒', conflict: '存檔衝突迴圈',
  toobig: '存檔太大寫不進去', auth: '登入失敗', jserr: '程式錯誤後點不動', net: '操作中斷線',
};
const lvAtLeast = (a, b) => LEVELS.indexOf(a) >= LEVELS.indexOf(b);
const ms = n => n * 60e3;
const short = (s, n) => String(s == null ? '' : s).replace(/\s+/g, ' ').slice(0, n);
const who = r => (r.test ? '測試帳號 ' : '') + (short(r.acct, 40) || short(r.by, 10));

function distinct(rows, f) { return new Set(rows.filter(f).map(r => r.by)).size; }
function median(a) {
  if (!a.length) return 0; const s = [...a].sort((x, y) => x - y), m = s.length >> 1;
  return s.length % 2 ? s[m] : (s[m - 1] + s[m]) / 2;
}

/** 收到一份 trouble 事件時：row = 新事件，recent = 最近 30 分鐘內的事件（含 row），now = 毫秒 */
function evalTrouble(row, recent, cfg, now) {
  const out = [], kind = row.kind, code = short(row.code, 60);
  if (kind === 'enter') return out;                       // 只用來算中位數（每 15 分鐘檢查）
  // 卡住一定要「玩家正在操作」；網路類事件是恢復後補送，同樣要求當時有操作
  if (row.active !== true && kind !== 'toobig') return out;
  const win = m => recent.filter(r => r.kind === kind && r.active !== false && r.atMs >= now - ms(m));
  const detail = `${who(row)}・${row.ver || '?'}・${code}${row.msg ? '\n' + short(row.msg, 200) : ''}`;

  if (kind === 'load') {
    const n = distinct(win(cfg.loadWinMin), () => true);
    if (n >= cfg.loadPeople) out.push({ key: 'g:load', level: 'urgent', kind, title: `${n} 位玩家卡在載入畫面`, body: `${cfg.loadWinMin} 分鐘內 ${n} 位玩家載入超過 60 秒或出現重試鈕，可能是新版素材或主機出問題。\n最新一筆：${detail}` });
    return out;                                            // 單一玩家載入慢不通知（可能只是網路慢），進每日摘要
  }
  if (kind === 'auth') {
    const people = distinct(win(10), () => true);
    if (people >= cfg.authPeople) { out.push({ key: 'g:auth', level: 'urgent', kind, title: `${people} 位玩家登入失敗`, body: `10 分鐘內 ${people} 位玩家登入失敗，可能是 Firebase 登入設定或網域授權出問題。\n最新一筆：${detail}` }); return out; }
    const self = win(cfg.authSelfWinMin).filter(r => r.by === row.by).length;
    if (self >= cfg.authSelfN) out.push({ key: `p:auth:${row.by}`, level: 'warn', kind, title: '玩家一直登入失敗', body: `${cfg.authSelfWinMin} 分鐘內失敗 ${self} 次。\n${detail}` });
    return out;
  }
  if (kind === 'jserr') {
    const n = distinct(win(cfg.jserrWinMin), r => short(r.code, 60) === code);
    if (n >= cfg.jserrPeople) out.push({ key: `g:jserr:${code}`, level: 'urgent', kind, title: `${n} 位玩家遇到同一個程式錯誤`, body: `${cfg.jserrWinMin} 分鐘內 ${n} 位玩家在錯誤後點擊沒反應。\n錯誤：${code}\n最新一筆：${detail}` });
    return out;
  }
  if (kind === 'net') {
    const n = distinct(win(10), () => true);
    if (n >= cfg.netPeople) out.push({ key: 'g:net', level: 'warn', kind, title: `${n} 位玩家操作中斷線`, body: `10 分鐘內 ${n} 位玩家在操作中斷線 2 分鐘以上（恢復後補報），可能是 Firebase 或主機連線不穩。\n最新一筆：${detail}` });
    return out;
  }
  // save / perm / conflict / toobig：單一玩家就通知；同一錯誤多人發生就升級為緊急
  if (KIND_NAME[kind]) {
    const n = distinct(win(15), r => short(r.code, 60) === code);
    if (n >= cfg.samePeople) {
      out.push({ key: `g:${kind}:${code}`, level: 'urgent', kind, title: `${n} 位玩家${KIND_NAME[kind]}`, body: `15 分鐘內 ${n} 位玩家遇到同樣的問題（${code}），可能是規則或伺服器問題。\n最新一筆：${detail}` });
    } else {
      const level = kind === 'toobig' ? 'urgent' : 'warn';
      const extra = kind === 'save' ? `連續失敗 ${row.n | 0} 次` : kind === 'conflict' ? `10 分鐘內衝突 ${row.n | 0} 次` : kind === 'toobig' ? '存檔超過上限，進度可能沒有存到雲端' : '';
      out.push({ key: `p:${kind}:${row.by}`, level, kind, title: `玩家${KIND_NAME[kind]}`, body: `${extra ? extra + '。\n' : ''}${detail}` });
    }
  }
  return out;
}

/** 問題回報：stuck 類立刻通知；1 小時回報數暴增也通知 */
function evalReport(rep, lastHourCount, cfg) {
  const out = [];
  if (rep.cat === 'stuck') out.push({ key: `r:stuck:${rep.by}`, level: 'warn', kind: 'report', title: '玩家回報「卡住」', body: `${who(rep)}・${rep.ver || '?'}\n${short(rep.text, 300)}` });
  if (lastHourCount >= cfg.reportsPerHour) out.push({ key: 'r:surge', level: 'warn', kind: 'report', title: `1 小時內 ${lastHourCount} 份問題回報`, body: '問題回報突然變多，請到後台「問題回報」查看是否同一個問題。' });
  return out;
}

/** 學習回合數：hourCount = 最近 1 小時回合數，base = 過去 7 天同時段平均（沒有資料時為 null） */
function evalSessRate(hourCount, base, cfg) {
  if (base == null) return [];
  if (base >= cfg.sessZeroBaseline && hourCount === 0) return [{ key: 'm:sess0', level: 'urgent', kind: 'data', title: '學習紀錄突然歸零', body: `平常這個時段每小時約 ${Math.round(base)} 回合，最近 1 小時是 0。可能整站壞掉、Firebase 寫入失敗或規則有誤。` }];
  if (hourCount >= cfg.sessSpikeMin && hourCount > base * cfg.sessSpikeX) return [{ key: 'm:sessSpike', level: 'warn', kind: 'data', title: '學習紀錄暴增', body: `最近 1 小時 ${hourCount} 回合，平常這個時段約 ${Math.round(base)}（${(hourCount / Math.max(base, 1)).toFixed(1)} 倍）。可能是程式迴圈重複上傳或有人灌資料。` }];
  return [];
}

/** 學習回合內容檢查：rows = 新進回合 { lid, acct, n, dur, coins, xp } */
function evalSessions(rows, cfg) {
  const out = [], per = new Map(), bad = [];
  for (const r of rows) {
    per.set(r.lid, (per.get(r.lid) || 0) + 1);
    const why = [];
    if (typeof r.dur === 'number' && r.dur < 0) why.push(`時間為負（${r.dur}）`);
    if ((r.n | 0) > cfg.maxSessQ) why.push(`題數 ${r.n}`);
    if ((r.coins | 0) > cfg.maxSessCoins) why.push(`金幣 +${r.coins}`);
    if ((r.xp | 0) > cfg.maxSessXp) why.push(`經驗 +${r.xp}`);
    if (why.length) bad.push({ r, why });
  }
  for (const [lid, n] of per) if (n > cfg.floodPer15) {
    const acct = (rows.find(r => r.lid === lid) || {}).acct || lid;
    out.push({ key: `m:flood:${lid}`, level: 'warn', kind: 'data', title: '單一帳號大量寫入', body: `${short(acct, 40)} 15 分鐘內寫入 ${n} 個學習回合（上限 ${cfg.floodPer15}）。可能是程式迴圈或惡意灌資料，可到後台「封停與踢下線」處理。` });
  }
  const byLid = new Map();
  for (const b of bad) { if (!byLid.has(b.r.lid)) byLid.set(b.r.lid, []); byLid.get(b.r.lid).push(b); }
  for (const [lid, list] of byLid) {
    out.push({ key: `m:odd:${lid}`, level: 'warn', kind: 'data', title: '學習紀錄數值異常', body: `${short(list[0].r.acct || lid, 40)} 有 ${list.length} 個回合數值不合理：${list.slice(0, 3).map(b => b.why.join('、')).join('；')}` });
  }
  return out;
}

/** 進房間耗時中位數（秒） */
function evalEnter(msList, cfg) {
  if (msList.length < cfg.enterMinSamples) return [];
  const m = median(msList) / 1000;
  if (m > cfg.enterMedianSec) return [{ key: 'm:enter', level: 'warn', kind: 'load', title: '進房間變慢', body: `近 15 分鐘 ${msList.length} 次進房間，耗時中位數 ${m.toFixed(1)} 秒（門檻 ${cfg.enterMedianSec} 秒）。` }];
  return [];
}

function evalOnline(n, cfg) {
  return n > cfg.onlineMax ? [{ key: 'm:online', level: 'warn', kind: 'load', title: `同時在線 ${n} 人`, body: `近 15 分鐘有 ${n} 位玩家在線，超過門檻 ${cfg.onlineMax}。請留意讀寫量與費用。` }] : [];
}

/** 今天（太平洋時間午夜起，和 Firebase 免費額度一致）累計讀寫量 */
function evalDayUsage(reads, writes, cfg) {
  const out = [];
  for (const [name, used, cap] of [['讀取', reads, cfg.readsDay], ['寫入', writes, cfg.writesDay]]) {
    if (used == null || !cap) continue;
    const pct = used / cap * 100;
    const lvl = pct >= cfg.dayUrgentPct ? 'urgent' : pct >= cfg.dayWarnPct ? 'warn' : null;
    if (lvl) out.push({ key: `u:${name}:${lvl}`, level: lvl, kind: 'load', title: `Firestore ${name}量已達免費額度 ${Math.floor(pct)}%`, body: `今天（太平洋時間）已${name} ${used.toLocaleString('en')} 次，免費額度每天 ${cap.toLocaleString('en')} 次。${lvl === 'urgent' ? '超過的部分開始計費。' : ''}` });
  }
  return out;
}

/** 15 分鐘讀寫量暴衝：cur = 這 15 分鐘，base = 過去 7 天同時段平均 */
function evalBurst(name, cur, base, cfg) {
  if (cur == null || base == null) return [];
  if (cur >= cfg.burstMin && cur > base * cfg.burstX) return [{ key: `u:burst:${name}`, level: 'urgent', kind: 'load', title: `Firestore ${name}量暴衝`, body: `最近 15 分鐘${name} ${cur.toLocaleString('en')} 次，平常這個時段約 ${Math.round(base).toLocaleString('en')} 次（${(cur / Math.max(base, 1)).toFixed(1)} 倍）。可能是程式迴圈或被灌資料。` }];
  return [];
}

/** 每日學習成效：day = { q, right }，hist = 過去 7 天 [{ q, right }] */
function evalLearnDay(day, hist, cfg) {
  if (!day || day.q < cfg.learnMinQ) return [];
  const ok = hist.filter(h => h && h.q >= cfg.learnMinQ);
  if (ok.length < 3) return [];
  const rate = day.right / day.q * 100, avg = ok.reduce((s, h) => s + h.right / h.q * 100, 0) / ok.length;
  if (avg - rate >= cfg.learnDropPts) return [{ key: 'm:learnDrop', level: 'warn', kind: 'data', title: '昨天答對率明顯下降', body: `昨天 ${day.q} 題答對率 ${rate.toFixed(1)}%，近 ${ok.length} 天平均 ${avg.toFixed(1)}%（低 ${(avg - rate).toFixed(1)} 個百分點）。可能是題目或計分出問題。` }];
  return [];
}

/** Google Cloud 預算通知（Pub/Sub 訊息內容） */
function evalBudget(msg) {
  const cost = Number(msg.costAmount), budget = Number(msg.budgetAmount);
  if (!(budget > 0) || !Number.isFinite(cost)) return [];
  const pct = cost / budget * 100, th = Number(msg.alertThresholdExceeded) * 100 || pct;
  if (th < 50) return [];
  const lvl = th >= 90 ? 'urgent' : 'warn', step = th >= 100 ? 100 : th >= 90 ? 90 : 50;
  return [{ key: `b:${msg.costIntervalStart || ''}:${step}`, level: lvl, kind: 'cost', title: `Google Cloud 費用已達預算 ${Math.floor(pct)}%`, body: `本月目前 ${cost.toFixed(2)} ${msg.currencyCode || ''}，預算 ${budget.toFixed(2)}（${short(msg.budgetDisplayName, 60)}）。` }];
}

/** 台灣時間 HH:MM 是否在勿擾時段（from > to 表示跨午夜） */
function inQuiet(quiet, date) {
  if (!quiet || !quiet.from || !quiet.to || quiet.from === quiet.to) return false;
  const t = new Intl.DateTimeFormat('en-GB', { timeZone: 'Asia/Taipei', hour: '2-digit', minute: '2-digit', hourCycle: 'h23' }).format(date);
  return quiet.from < quiet.to ? t >= quiet.from && t < quiet.to : t >= quiet.from || t < quiet.to;
}

/** 這位收件人這個等級要走哪些管道 */
function channelsFor(sub, level, quiet) {
  if (!sub || sub.on === false || !lvAtLeast(level, sub.min || 'warn')) return [];
  if (level === 'info') return [];                          // 資訊只進每日摘要
  if (quiet && level !== 'urgent') return [];               // 勿擾：只發緊急，其餘進早上摘要
  const out = [];
  if (sub.tgOn !== false) out.push('tg');
  if (sub.mailOn !== false) out.push('mail');
  if (sub.lineOn !== false && (level === 'urgent' || sub.lineWarn === true)) out.push('line');
  return out;
}

function taipeiTime(d) {
  return new Intl.DateTimeFormat('zh-TW', { timeZone: 'Asia/Taipei', month: '2-digit', day: '2-digit', hour: '2-digit', minute: '2-digit', hourCycle: 'h23' }).format(d);
}

module.exports = {
  LEVELS, LEVEL_NAME, KIND_NAME, lvAtLeast, median, evalTrouble, evalReport, evalSessRate, evalSessions, evalEnter, evalOnline,
  evalDayUsage, evalBurst, evalLearnDay, evalBudget, inQuiet, channelsFor, taipeiTime,
};
