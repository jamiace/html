'use strict';
/* ============================================================
   呼嚕小窩 本機警報監控（在你的電腦上一直開著，不需要伺服器、不需要 Blaze）
   - 每分鐘：只讀「上次之後新增」的玩家卡住事件 trouble 與問題回報 reports，立刻判斷
   - 即時：後台帳號／角色異動、後台按「發送測試」
   - 每 15 分鐘：學習紀錄數量（和過去 7 天同時段比）、新回合內容、同時在線、進房間耗時、Firestore 讀寫量
   - 每天（預設 09:00）：每日摘要＋「監控正常運作」心跳訊息；沒收到心跳就代表電腦或監控停了
   - 通知：Telegram 機器人＋Email（Gmail 應用程式密碼）。收件人與設定沿用後台「自動警報 → 我的接收設定」
   設定檔：secrets.json（金鑰，不要上傳）。狀態：state.json。紀錄：monitor.log
   ============================================================ */
const fs = require('fs'), path = require('path');
const { initializeApp, cert } = require('firebase-admin/app');
const { getFirestore, Timestamp } = require('firebase-admin/firestore');
const CFG = require('./lib/config'), D = require('./lib/detect'), N = require('./lib/notify');

const VERSION = '1.0.0';
const DIR = __dirname, SECRETS = path.join(DIR, 'secrets.json'), STATE = path.join(DIR, 'state.json'), LOGF = path.join(DIR, 'monitor.log');
const MIN = 60e3, HOUR = 60 * MIN, DAY = 24 * HOUR;
const ts = ms => Timestamp.fromMillis(ms);
const toMs = v => (v && typeof v.toMillis === 'function' ? v.toMillis() : Number(v) || 0);

function log(...a) {
  const line = `[${new Date().toLocaleString('zh-TW', { timeZone: 'Asia/Taipei', hour12: false })}] ${a.join(' ')}`;
  console.log(line);
  try { if (fs.existsSync(LOGF) && fs.statSync(LOGF).size > 5e6) fs.renameSync(LOGF, LOGF + '.old'); fs.appendFileSync(LOGF, line + '\n'); } catch (e) { }
}

/* ---------- 設定 ---------- */
let S;
try { S = JSON.parse(fs.readFileSync(SECRETS, 'utf8')); }
catch (e) { console.error(`讀不到 ${SECRETS}：請照「警報設定說明」把 secrets.example.json 複製成 secrets.json 並填好。`); process.exit(1); }
const sec = { tg: S.telegramToken || 'none', mailUser: S.mailUser || 'none', mailPass: S.mailPass || 'none', lineToken: 'none' };
const PROJECT = S.projectId || 'pocket-nook';
const HEARTBEAT = /^\d\d:\d\d$/.test(S.heartbeat || '') ? S.heartbeat : '09:00';
const POLL_MS = Math.max(20, Number(S.pollSec) || 60) * 1000;

if (process.env.FIRESTORE_EMULATOR_HOST) initializeApp({ projectId: PROJECT });
else {
  const keyPath = path.resolve(DIR, S.serviceAccount || 'service-account.json');
  if (!fs.existsSync(keyPath)) { console.error(`找不到服務帳戶金鑰：${keyPath}`); process.exit(1); }
  process.env.GOOGLE_APPLICATION_CREDENTIALS = keyPath;            // Cloud Monitoring 也用同一把金鑰
  initializeApp({ credential: cert(require(keyPath)), projectId: PROJECT });
}
const db = getFirestore();

/* ---------- 狀態（存在本機，重開也接得上） ---------- */
let st = { lastTrouble: 0, lastReport: 0, lastSess: 0, slots: {}, days: {}, tgOffset: 0, lastDigest: '', startedAt: 0 };
try { Object.assign(st, JSON.parse(fs.readFileSync(STATE, 'utf8'))); } catch (e) { }
const save = () => { try { fs.writeFileSync(STATE + '.tmp', JSON.stringify(st)); fs.renameSync(STATE + '.tmp', STATE); } catch (e) { log('state 寫入失敗', e.message); } };

function slotOf(ms) {
  const p = Object.fromEntries(new Intl.DateTimeFormat('en-CA', { timeZone: 'Asia/Taipei', year: 'numeric', month: '2-digit', day: '2-digit', hour: '2-digit', minute: '2-digit', hourCycle: 'h23' }).formatToParts(new Date(ms)).map(x => [x.type, x.value]));
  return { day: `${p.year}${p.month}${p.day}`, hm: p.hour + String(Math.floor(+p.minute / 15) * 15).padStart(2, '0'), hhmm: `${p.hour}:${p.minute}` };
}
function pacificMidnight(ms) {
  const p = Object.fromEntries(new Intl.DateTimeFormat('en-US', { timeZone: 'America/Los_Angeles', hour: 'numeric', minute: 'numeric', second: 'numeric', hourCycle: 'h23' }).formatToParts(new Date(ms)).map(x => [x.type, +x.value || 0]));
  return ms - ((p.hour * 60 + p.minute) * 60 + p.second) * 1000 - (ms % 1000);
}
const baseline = (slot, field) => {
  const v = [1, 2, 3, 4, 5, 6, 7].map(k => st.slots[`${slotOf(Date.now() - k * DAY).day}-${slot.hm}`]).filter(x => x && typeof x[field] === 'number').map(x => x[field]);
  return v.length >= 3 ? v.reduce((a, b) => a + b, 0) / v.length : null;
};

async function fire(alerts) {
  if (!alerts.length) return [];
  const cfg = await CFG.load(db);
  const res = await N.raise(db, alerts, sec, cfg);
  for (const r of res) log(r.sent ? '通知' : '冷卻中', r.key, r.res ? `tg=${r.res.tg} mail=${r.res.mail}${r.res.err.length ? ' 錯誤=' + r.res.err.join('；') : ''}` : '');
  return res;
}

/* ---------- 每分鐘：新的卡住事件與問題回報（只讀新增的） ---------- */
let recent = [], reportTimes = [];
async function pollTrouble() {
  const cfg = await CFG.load(db), now = Date.now();
  const since = st.lastTrouble || now - 30 * MIN;
  const snap = await db.collection('trouble').where('at', '>', ts(since)).orderBy('at').limit(500).get();
  for (const d of snap.docs) {
    const row = Object.assign(d.data(), { atMs: toMs(d.get('at')) });
    recent.push(row); st.lastTrouble = Math.max(st.lastTrouble, row.atMs);
    if (row.kind !== 'enter') await fire(D.evalTrouble(row, recent, cfg, Date.now()));
  }
  recent = recent.filter(r => r.atMs >= now - 30 * MIN);
}
async function pollReports() {
  const cfg = await CFG.load(db), now = Date.now();
  if (!st.lastReport) {   // 第一次：只記下起點，不補發舊回報
    st.lastReport = now;
    const s = await db.collection('reports').where('at', '>=', ts(now - HOUR)).select('at').get();
    reportTimes = s.docs.map(d => toMs(d.get('at')));
    return;
  }
  const snap = await db.collection('reports').where('at', '>', ts(st.lastReport)).orderBy('at').limit(200).get();
  for (const d of snap.docs) {
    const rep = d.data(), at = toMs(rep.at);
    st.lastReport = Math.max(st.lastReport, at); reportTimes.push(at);
    reportTimes = reportTimes.filter(t => t >= Date.now() - HOUR);
    await fire(D.evalReport(rep, reportTimes.length, cfg));
  }
}

/* ---------- 每 15 分鐘 ---------- */
let monitoring = null, monitoringOk = null;
async function metricSum(type, startMs, endMs) {
  if (process.env.FIRESTORE_EMULATOR_HOST || monitoringOk === false) return null;
  try {
    if (!monitoring) { const { MetricServiceClient } = require('@google-cloud/monitoring'); monitoring = new MetricServiceClient(); }
    const secs = Math.max(60, Math.round((endMs - startMs) / 1000));
    const [series] = await monitoring.listTimeSeries({
      name: `projects/${PROJECT}`, filter: `metric.type="${type}"`,
      interval: { startTime: { seconds: Math.floor(startMs / 1000) }, endTime: { seconds: Math.floor(endMs / 1000) } },
      aggregation: { alignmentPeriod: { seconds: secs }, perSeriesAligner: 'ALIGN_SUM', crossSeriesReducer: 'REDUCE_SUM' },
    });
    monitoringOk = true;
    let sum = 0; for (const s of series) for (const pt of s.points || []) sum += Number(pt.value.int64Value || pt.value.doubleValue || 0);
    return sum;
  } catch (e) {
    if (/PERMISSION_DENIED|permission/i.test(e.message)) { monitoringOk = false; log('讀不到 Firestore 讀寫量（服務帳戶沒有 Monitoring 檢視權限），略過這一項。'); }
    else log('monitoring', e.message);
    return null;
  }
}
const count = async q => { try { return (await q.count().get()).data().count; } catch (e) { log('count', e.message); return null; } };

let health = {};
async function watchdog() {
  const cfg = await CFG.load(db), now = Date.now(), slot = slotOf(now), out = [];
  const sess1h = await count(db.collectionGroup('lsess').where('at', '>=', ts(now - HOUR)));
  if (sess1h != null) out.push(...D.evalSessRate(sess1h, baseline(slot, 'sess1h'), cfg));

  const since = Math.max(st.lastSess || 0, now - 20 * MIN);
  const snap = await db.collectionGroup('lsess').where('at', '>', ts(since)).orderBy('at').limit(3000).select('lid', 'acct', 'n', 'dur', 'coins', 'xp', 'at').get();
  if (snap.size) { const rows = snap.docs.map(d => d.data()); st.lastSess = Math.max(...rows.map(r => toMs(r.at))); out.push(...D.evalSessions(rows, cfg)); }

  const online = await count(db.collectionGroup('bday').where('at', '>=', ts(now - 15 * MIN)));
  if (online != null) out.push(...D.evalOnline(online, cfg));
  out.push(...D.evalEnter(recent.filter(r => r.kind === 'enter' && r.atMs >= now - 15 * MIN && typeof r.ms === 'number').map(r => r.ms), cfg));

  const pm = pacificMidnight(now);
  const [readsDay, writesDay, reads15, writes15] = await Promise.all([
    metricSum('firestore.googleapis.com/document/read_count', pm, now), metricSum('firestore.googleapis.com/document/write_count', pm, now),
    metricSum('firestore.googleapis.com/document/read_count', now - 15 * MIN, now), metricSum('firestore.googleapis.com/document/write_count', now - 15 * MIN, now)]);
  out.push(...D.evalDayUsage(readsDay, writesDay, cfg));
  out.push(...D.evalBurst('讀取', reads15, baseline(slot, 'reads15'), cfg));
  out.push(...D.evalBurst('寫入', writes15, baseline(slot, 'writes15'), cfg));

  st.slots[`${slot.day}-${slot.hm}`] = Object.fromEntries(Object.entries({ sess1h, online, reads15, writes15 }).filter(([, v]) => v != null));
  for (const k of Object.keys(st.slots)) if (k.slice(0, 8) < slotOf(now - 30 * DAY).day) delete st.slots[k];
  Object.assign(health, { online: online ?? -1, readsDay: readsDay ?? -1, writesDay: writesDay ?? -1, sess1h: sess1h ?? -1, lastWatch: now });
  save();
  await fire(out);
}

/* ---------- 每日摘要＋心跳 ---------- */
async function digest(isStart) {
  const cfg = await CFG.load(db), now = Date.now(), today = slotOf(now).day;
  let day = null, learnLine = '';
  if (!isStart) {
    const s = slotOf(now), y = +s.day.slice(0, 4), m = +s.day.slice(4, 6) - 1, dd = +s.day.slice(6, 8);
    const end = Date.UTC(y, m, dd) - 8 * HOUR, start = end - DAY, key = slotOf(start).day;
    const snap = await db.collectionGroup('lsess').where('at', '>=', ts(start)).where('at', '<', ts(end)).select('n', 'right').get();
    day = snap.docs.reduce((a, d) => ({ q: a.q + (d.get('n') | 0), right: a.right + (d.get('right') | 0) }), { q: 0, right: 0 });
    st.days[key] = day;
    const hist = [1, 2, 3, 4, 5, 6, 7].map(k => st.days[slotOf(start - k * DAY).day] || null);
    await fire(D.evalLearnDay(day, hist, cfg));
    learnLine = `前一天學習：${day.q} 題${day.q ? `，答對率 ${(day.right / day.q * 100).toFixed(1)}%` : ''}`;
    for (const k of Object.keys(st.days)) if (k < slotOf(now - 60 * DAY).day) delete st.days[k];
  }
  const [al, tr, rp] = await Promise.all([
    db.collection('alerts').where('first', '>=', now - DAY).orderBy('first', 'desc').limit(50).get(),
    db.collection('trouble').where('at', '>=', ts(now - DAY)).limit(5000).select('kind', 'by', 'ms').get(),
    count(db.collection('reports').where('at', '>=', ts(now - DAY)))]);
  const kinds = {};
  for (const d of tr.docs) { const k = d.get('kind'); (kinds[k] = kinds[k] || { n: 0, p: new Set(), ms: [] }).n++; kinds[k].p.add(d.get('by')); kinds[k].ms.push(d.get('ms') | 0); }
  const L = [isStart ? `✅ 呼嚕小窩警報監控已啟動（v${VERSION}）` : `✅ 呼嚕小窩監控正常運作（每日 ${HEARTBEAT} 心跳）`, ''];
  L.push(`過去 24 小時警報 ${al.size} 則${al.size ? '：' : ''}`);
  for (const d of al.docs.slice(0, 15)) { const a = d.data(); L.push(`・[${D.LEVEL_NAME[a.level]}] ${D.taipeiTime(new Date(a.first))} ${a.title}${a.count > 1 ? `（${a.count} 次）` : ''}${a.status === 'done' ? ' ✓' : ''}`); }
  if (kinds.enter) L.push(`進房間 ${kinds.enter.n} 次，耗時中位數 ${(D.median(kinds.enter.ms) / 1000).toFixed(1)} 秒`);
  const bad = Object.entries(kinds).filter(([k]) => k !== 'enter');
  L.push(bad.length ? '玩家卡住事件：' + bad.map(([k, v]) => `${D.KIND_NAME[k] || k} ${v.n} 次／${v.p.size} 人`).join('、') : '沒有玩家卡住事件');
  if (rp != null) L.push(`新問題回報 ${rp} 份`);
  if (learnLine) L.push(learnLine);
  if (health.online >= 0) L.push(`目前在線約 ${health.online} 人`);
  if (health.readsDay >= 0) L.push(`Firestore 今天讀取 ${health.readsDay}／寫入 ${health.writesDay}`);
  L.push('', isStart ? `之後每天 ${HEARTBEAT} 會收到這則心跳。哪天沒收到，代表電腦關機、斷網或監控停了。` : `沒收到這則心跳的那天，代表電腦關機、斷網或監控停了。`);
  if (cfg.adminUrl) L.push(`後台：${cfg.adminUrl}#alerts`);
  const text = L.join('\n');
  let sent = 0;
  for (const r of await N.recipients(db)) {
    if (r.sub.on === false) continue;
    if (r.sub.tgOn !== false && r.link.tg && usable(sec.tg)) { try { await N.sendTelegram(sec.tg, r.link.tg, text); sent++; } catch (e) { log('心跳 tg', r.email, e.message); } }
    if (!isStart && r.sub.mailOn !== false && r.sub.digest !== false && usable(sec.mailUser)) { try { await N.sendMail(sec.mailUser, sec.mailPass, r.sub.mail || r.email, `[呼嚕小窩] 每日摘要與心跳 ${today}`, text); sent++; } catch (e) { log('心跳 mail', r.email, e.message); } }
  }
  if (!isStart) {
    st.lastDigest = today;
    for (const [coll, field, v] of [['trouble', 'at', ts(now - 30 * DAY)], ['alertcode', 'at', ts(now - DAY)]]) {
      const old = await db.collection(coll).where(field, '<', v).limit(400).get();
      if (old.size) { const b = db.batch(); old.docs.forEach(d => b.delete(d.ref)); await b.commit(); }
    }
  }
  save(); log(isStart ? '啟動通知' : '每日摘要', `已送出 ${sent} 則`);
}
const usable = v => typeof v === 'string' && v.length > 3 && v !== 'none';

/* ---------- Telegram 機器人：綁定（/start 代碼）與解除 ---------- */
let tgBot = '';
async function tg(method, body) {
  const r = await fetch(`${N.TG_API}/bot${sec.tg}/${method}`, { method: 'POST', headers: { 'content-type': 'application/json' }, body: JSON.stringify(body || {}) });
  const j = await r.json().catch(() => ({})); if (!j.ok) throw new Error(`Telegram ${method}: ${j.description || r.status}`); return j.result;
}
async function bindByCode(code, chat) {
  code = String(code || '').trim().toUpperCase();
  if (!/^[A-Z0-9]{8}$/.test(code)) return null;
  const ref = db.doc(`alertcode/${code}`), d = await ref.get();
  if (!d.exists) return null;
  await ref.delete();
  if (Date.now() - toMs(d.get('at')) > 30 * MIN) return 'expired';
  const email = d.get('email');
  await db.doc(`alertlink/${email}`).set({ tg: chat, tgAt: Date.now() }, { merge: true });
  return email;
}
async function tgLoop() {
  if (!usable(sec.tg)) { log('沒有設定 Telegram 機器人 token，只用 Email。'); return; }
  try { await tg('deleteWebhook', {}); const me = await tg('getMe'); tgBot = me.username; health.tgBot = tgBot; log('Telegram 機器人', '@' + tgBot); }
  catch (e) { log('Telegram 連不上：', e.message); }
  const HELP = '請到呼嚕小窩後台「自動警報 → 我的接收設定」按「綁定 Telegram」，把代碼傳給我。傳「停止」可以解除綁定。';
  for (;;) {
    try {
      const ups = await tg('getUpdates', { offset: st.tgOffset, timeout: 50, allowed_updates: ['message'] });
      for (const u of ups) {
        st.tgOffset = u.update_id + 1; save();
        const m = u.message; if (!m || !m.chat || typeof m.text !== 'string') continue;
        const chat = String(m.chat.id), text = m.text.trim();
        let reply;
        if (/^\/?(stop|停止)$/i.test(text)) {
          const q = await db.collection('alertlink').where('tg', '==', chat).get();
          for (const d of q.docs) await d.ref.update({ tg: '', tgAt: Date.now() });
          reply = q.size ? '已解除綁定，不會再收到警報。' : '這個聊天室沒有綁定。';
        } else {
          const code = text.replace(/^\/start\s*/i, '');
          const r = code ? await bindByCode(code, chat) : null;
          reply = r === 'expired' ? '代碼已過期（30 分鐘），請回後台重新產生。' : r ? `綁定完成：${r} 之後會在這裡收到警報。` : `找不到這個代碼。${HELP}`;
          if (r && r !== 'expired') log('Telegram 綁定', r);
        }
        try { await N.sendTelegram(sec.tg, chat, reply); } catch (e) { }
      }
    } catch (e) { log('Telegram 收訊', e.message); await sleep(30e3); }
  }
}

/* ---------- 即時：後台帳號異動、後台指令（發送測試） ---------- */
function watchAdmin() {
  for (const coll of ['staff', 'roles']) {
    let first = true;
    db.collection(coll).onSnapshot(snap => {
      if (first) { first = false; return; }
      for (const ch of snap.docChanges()) {
        const after = ch.type === 'removed' ? null : ch.doc.data(), act = ch.type === 'added' ? '新增' : ch.type === 'removed' ? '刪除' : '修改';
        const by = (after && (after.updatedBy || after.createdBy)) || '（主控台或未知）';
        const desc = coll === 'staff' ? `後台帳號 ${ch.doc.id}${after ? `（角色 ${after.role}、${after.active ? '啟用' : '停用'}）` : ''}` : `角色 ${ch.doc.id}`;
        fire([{ key: `s:${coll}:${ch.doc.id}:${Date.now()}`, level: 'warn', kind: 'admin', title: `後台權限異動：${act}${coll === 'staff' ? '帳號' : '角色'}`, body: `${act}${desc}\n操作者：${by}` }]).catch(e => log('staff', e.message));
      }
    }, e => log(coll, '監聽中斷', e.message));
  }
  db.collection('alertcmd').onSnapshot(snap => {
    for (const ch of snap.docChanges()) {
      if (ch.type !== 'added') continue;
      const c = ch.doc.data(); ch.doc.ref.delete().catch(() => { });
      if (c.op !== 'test' || Date.now() - toMs(c.at) > 10 * MIN) continue;
      (async () => {
        const cfg = await CFG.load(db);
        const a = { key: 'test', level: 'warn', title: '測試通知', body: `${c.by} 在後台按了「發送測試」。收到這則就代表這個管道設定正確。`, first: Date.now(), test: true };
        const r = await N.dispatch(db, a, sec, cfg, c.by);
        health.lastTest = { by: c.by, at: Date.now(), tg: r.tg, mail: r.mail, err: r.err.slice(0, 3) };
        await writeHealth(); log('測試通知', c.by, `tg=${r.tg} mail=${r.mail}`, r.err.join('；'));
      })().catch(e => log('test', e.message));
    }
  }, e => log('alertcmd 監聽中斷', e.message));
}

async function writeHealth() {
  Object.assign(health, { mode: 'local', version: VERSION, lastRun: Date.now(), startedAt: st.startedAt, tg: usable(sec.tg), mail: usable(sec.mailUser) && usable(sec.mailPass), mailFrom: usable(sec.mailUser) ? sec.mailUser : '', heartbeat: HEARTBEAT, host: require('os').hostname() });
  try { await db.doc('alertcfg/health').set(health, { merge: true }); } catch (e) { log('health', e.message); }
}

const sleep = ms => new Promise(r => setTimeout(r, ms));
async function safe(name, fn) { try { await fn(); } catch (e) { log(name, '失敗：', e.message); } }

async function main() {
  st.startedAt = Date.now();
  if (!st.lastDigest && slotOf(Date.now()).hhmm >= HEARTBEAT) st.lastDigest = slotOf(Date.now()).day;   // 第一次啟動：今天的摘要不補發
  save();
  log(`啟動 v${VERSION}，專案 ${PROJECT}，每 ${POLL_MS / 1000} 秒檢查，心跳 ${HEARTBEAT}`);
  watchAdmin();
  tgLoop();
  await safe('首次檢查', async () => { await pollTrouble(); await pollReports(); await watchdog(); });
  await writeHealth();
  if (!process.argv.includes('--quiet-start')) await safe('啟動通知', () => digest(true));
  let lastWatch = Date.now(), lastHealth = Date.now();
  for (;;) {
    await sleep(POLL_MS);
    await safe('卡住事件', pollTrouble);
    await safe('問題回報', pollReports);
    save();
    const now = Date.now(), s = slotOf(now);
    if (now - lastWatch >= 15 * MIN) { lastWatch = now; await safe('15 分鐘檢查', watchdog); }
    if (s.hhmm >= HEARTBEAT && st.lastDigest !== s.day) await safe('每日摘要', () => digest(false));
    if (now - lastHealth >= 5 * MIN) { lastHealth = now; await writeHealth(); }
  }
}
process.on('unhandledRejection', e => log('未處理的錯誤', e && e.message));
main();
