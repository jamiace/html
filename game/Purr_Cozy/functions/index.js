'use strict';
/* ============================================================
   呼嚕小窩 後台自動警報（Firebase Cloud Functions，需要 Blaze 方案）
   onTrouble   玩家卡住事件 trouble/{id} → 立刻判斷
   onReport    問題回報 reports/{id}（「卡住」類與暴增）
   onStaff     後台帳號與角色異動
   watchdog    每 15 分鐘：學習紀錄、在線人數、進房間耗時、Firestore 讀寫量
   digest      每天 09:00（台灣）：前一天摘要信、答對率檢查、清理舊資料
   onBudget    Google Cloud 預算通知（Pub/Sub 主題 billing-alerts）
   tgHook / lineHook  Telegram 與 LINE 綁定入口
   alertAction 後台呼叫：status / test / setup
   ============================================================ */
const { initializeApp } = require('firebase-admin/app');
const { getFirestore, Timestamp } = require('firebase-admin/firestore');
const { setGlobalOptions } = require('firebase-functions/v2');
const { onDocumentCreated, onDocumentWritten } = require('firebase-functions/v2/firestore');
const { onSchedule } = require('firebase-functions/v2/scheduler');
const { onRequest, onCall, HttpsError } = require('firebase-functions/v2/https');
const { onMessagePublished } = require('firebase-functions/v2/pubsub');
const { defineSecret } = require('firebase-functions/params');
const crypto = require('crypto');
const CFG = require('./lib/config');
const D = require('./lib/detect');
const N = require('./lib/notify');

initializeApp();
const db = getFirestore();
const REGION = process.env.ALERT_REGION || 'asia-east1';
setGlobalOptions({ region: REGION, maxInstances: 3, memory: '256MiB' });

const TELEGRAM_TOKEN = defineSecret('TELEGRAM_TOKEN');
const LINE_TOKEN = defineSecret('LINE_TOKEN');
const LINE_SECRET = defineSecret('LINE_SECRET');
const MAIL_USER = defineSecret('MAIL_USER');
const MAIL_PASS = defineSecret('MAIL_PASS');
const SECRETS = [TELEGRAM_TOKEN, LINE_TOKEN, LINE_SECRET, MAIL_USER, MAIL_PASS];
const sec = () => ({ tg: TELEGRAM_TOKEN.value(), lineToken: LINE_TOKEN.value(), lineSecret: LINE_SECRET.value(), mailUser: MAIL_USER.value(), mailPass: MAIL_PASS.value() });

const MIN = 60e3, HOUR = 60 * MIN, DAY = 24 * HOUR;
const ts = ms => Timestamp.fromMillis(ms);
const toMs = v => (v && typeof v.toMillis === 'function' ? v.toMillis() : Number(v) || 0);
const projectId = () => process.env.GCLOUD_PROJECT || JSON.parse(process.env.FIREBASE_CONFIG || '{}').projectId;
const fnUrl = name => `https://${REGION}-${projectId()}.cloudfunctions.net/${name}`;
async function fire(alerts) { if (!alerts.length) return []; const cfg = await CFG.load(db); return N.raise(db, alerts, sec(), cfg); }

/* ---------- A. 玩家卡住 ---------- */
exports.onTrouble = onDocumentCreated({ document: 'trouble/{id}', secrets: SECRETS }, async ev => {
  const row = ev.data && ev.data.data(); if (!row || row.kind === 'enter') return;
  const cfg = await CFG.load(db), now = Date.now();
  const snap = await db.collection('trouble').where('at', '>=', ts(now - 30 * MIN)).limit(1000).get();
  const recent = snap.docs.map(d => Object.assign(d.data(), { atMs: toMs(d.get('at')) }));
  await fire(D.evalTrouble(Object.assign({}, row, { atMs: toMs(row.at) || now }), recent, cfg, now));
});

exports.onReport = onDocumentCreated({ document: 'reports/{id}', secrets: SECRETS }, async ev => {
  const rep = ev.data && ev.data.data(); if (!rep) return;
  const cfg = await CFG.load(db);
  const n = (await db.collection('reports').where('at', '>=', ts(Date.now() - HOUR)).count().get()).data().count;
  await fire(D.evalReport(rep, n, cfg));
});

/* 後台帳號、角色異動：通知最高管理者與其他管理員（防止帳號被盜後偷偷加人） */
const staffChange = what => async ev => {
  const before = ev.data.before.exists ? ev.data.before.data() : null, after = ev.data.after.exists ? ev.data.after.data() : null;
  const id = ev.params.id, act = !before ? '新增' : !after ? '刪除' : '修改';
  const by = (after && (after.updatedBy || after.createdBy)) || (before && before.updatedBy) || '（主控台或未知）';
  const desc = what === 'staff' ? `後台帳號 ${id}${after ? `（角色 ${after.role}、${after.active ? '啟用' : '停用'}）` : ''}` : `角色 ${id}${after ? `（${(after.p || []).length} 項權限）` : ''}`;
  await fire([{ key: `s:${what}:${id}:${Date.now()}`, level: 'warn', kind: 'admin', title: `後台權限異動：${act}${what === 'staff' ? '帳號' : '角色'}`, body: `${act}${desc}\n操作者：${by}` }]);
};
exports.onStaff = onDocumentWritten({ document: 'staff/{id}', secrets: SECRETS }, staffChange('staff'));
exports.onRole = onDocumentWritten({ document: 'roles/{id}', secrets: SECRETS }, staffChange('role'));

/* ---------- B、C. 每 15 分鐘檢查 ---------- */
function slotOf(ms) {   // 台灣時間 HHMM（15 分鐘一格），用來和過去 7 天同時段比較
  const p = Object.fromEntries(new Intl.DateTimeFormat('en-CA', { timeZone: 'Asia/Taipei', year: 'numeric', month: '2-digit', day: '2-digit', hour: '2-digit', minute: '2-digit', hourCycle: 'h23' }).formatToParts(new Date(ms)).map(x => [x.type, x.value]));
  return { day: `${p.year}${p.month}${p.day}`, hm: p.hour + String(Math.floor(+p.minute / 15) * 15).padStart(2, '0') };
}
function pacificMidnight(ms) {   // Firebase 免費額度以太平洋時間午夜重算
  const f = new Intl.DateTimeFormat('en-US', { timeZone: 'America/Los_Angeles', hour: 'numeric', minute: 'numeric', second: 'numeric', hourCycle: 'h23' });
  const p = Object.fromEntries(f.formatToParts(new Date(ms)).map(x => [x.type, +x.value || 0]));
  return ms - ((p.hour * 60 + p.minute) * 60 + p.second) * 1000 - (ms % 1000);
}

let monitoring = null;
async function metricSum(type, startMs, endMs) {
  try {
    if (!monitoring) { const { MetricServiceClient } = require('@google-cloud/monitoring'); monitoring = new MetricServiceClient(); }
    const secs = Math.max(60, Math.round((endMs - startMs) / 1000));
    const [series] = await monitoring.listTimeSeries({
      name: `projects/${projectId()}`, filter: `metric.type="${type}"`,
      interval: { startTime: { seconds: Math.floor(startMs / 1000) }, endTime: { seconds: Math.floor(endMs / 1000) } },
      aggregation: { alignmentPeriod: { seconds: secs }, perSeriesAligner: 'ALIGN_SUM', crossSeriesReducer: 'REDUCE_SUM' },
    });
    let sum = 0; for (const s of series) for (const pt of s.points || []) sum += Number(pt.value.int64Value || pt.value.doubleValue || 0);
    return sum;
  } catch (e) { console.warn('monitoring', type, e.message); return null; }
}

async function baseline(slot, field) {
  const docs = await Promise.all([1, 2, 3, 4, 5, 6, 7].map(k => db.doc(`alertstats/q-${slotOf(Date.now() - k * DAY).day}-${slot.hm}`).get()));
  const vals = docs.filter(d => d.exists && typeof d.get(field) === 'number').map(d => d.get(field));
  return vals.length >= 3 ? vals.reduce((a, b) => a + b, 0) / vals.length : null;   // 至少 3 天資料才比較
}

exports.watchdog = onSchedule({ schedule: 'every 15 minutes', timeZone: 'Asia/Taipei', secrets: SECRETS, timeoutSeconds: 120 }, async () => {
  const cfg = await CFG.load(db), now = Date.now(), slot = slotOf(now), out = [];
  const health = (await db.doc('alertcfg/health').get()).data() || {};
  const count = async q => { try { return (await q.count().get()).data().count; } catch (e) { console.warn('count', e.message); return null; } };

  // 學習回合：1 小時數量與過去 7 天同時段比較
  const sess1h = await count(db.collectionGroup('lsess').where('at', '>=', ts(now - HOUR)));
  if (sess1h != null) out.push(...D.evalSessRate(sess1h, await baseline(slot, 'sess1h'), cfg));

  // 新進回合內容（從上次檢查到現在）：異常數值、單一帳號大量寫入
  const since = Math.max(toMs(health.lastSess) || 0, now - 20 * MIN);
  const newSess = await count(db.collectionGroup('lsess').where('at', '>', ts(since)));
  let lastSess = since;
  if (newSess) {
    const snap = await db.collectionGroup('lsess').where('at', '>', ts(since)).orderBy('at').limit(3000).select('lid', 'acct', 'n', 'dur', 'coins', 'xp', 'at').get();
    const rows = snap.docs.map(d => { const x = d.data(); lastSess = Math.max(lastSess, toMs(x.at)); return x; });
    out.push(...D.evalSessions(rows, cfg));
  }

  // 同時在線（近 15 分鐘有上傳每日使用摘要的人）
  const online = await count(db.collectionGroup('bday').where('at', '>=', ts(now - 15 * MIN)));
  if (online != null) out.push(...D.evalOnline(online, cfg));

  // 進房間耗時中位數
  const tr = await db.collection('trouble').where('at', '>=', ts(now - 15 * MIN)).limit(2000).get();
  out.push(...D.evalEnter(tr.docs.filter(d => d.get('kind') === 'enter' && typeof d.get('ms') === 'number').map(d => d.get('ms')), cfg));

  // Firestore 讀寫量（Cloud Monitoring，資料約有幾分鐘延遲）
  const pm = pacificMidnight(now);
  const [readsDay, writesDay, reads15, writes15] = await Promise.all([
    metricSum('firestore.googleapis.com/document/read_count', pm, now), metricSum('firestore.googleapis.com/document/write_count', pm, now),
    metricSum('firestore.googleapis.com/document/read_count', now - 15 * MIN, now), metricSum('firestore.googleapis.com/document/write_count', now - 15 * MIN, now)]);
  out.push(...D.evalDayUsage(readsDay, writesDay, cfg));
  out.push(...D.evalBurst('讀取', reads15, await baseline(slot, 'reads15'), cfg));
  out.push(...D.evalBurst('寫入', writes15, await baseline(slot, 'writes15'), cfg));

  const stat = { t: now, sess1h, online, reads15, writes15, readsDay, writesDay };
  await db.doc(`alertstats/q-${slot.day}-${slot.hm}`).set(Object.fromEntries(Object.entries(stat).filter(([, v]) => v != null)));
  const res = await fire(out);
  await db.doc('alertcfg/health').set({ lastRun: now, lastSess, lastAlerts: res.length, online: online == null ? -1 : online, readsDay: readsDay == null ? -1 : readsDay, writesDay: writesDay == null ? -1 : writesDay }, { merge: true });
});

/* ---------- 每日摘要 ---------- */
function taipeiDayRange(ms) {   // 前一天（台灣）00:00～24:00
  const s = slotOf(ms).day, y = +s.slice(0, 4), m = +s.slice(4, 6) - 1, d = +s.slice(6, 8);
  const end = Date.UTC(y, m, d) - 8 * HOUR; return { start: end - DAY, end, key: slotOf(end - DAY).day };
}

exports.digest = onSchedule({ schedule: '0 9 * * *', timeZone: 'Asia/Taipei', secrets: SECRETS, timeoutSeconds: 300 }, async () => {
  const cfg = await CFG.load(db), now = Date.now(), { start, end, key } = taipeiDayRange(now);

  // 答對率（前一天 vs 近 7 天）
  const snap = await db.collectionGroup('lsess').where('at', '>=', ts(start)).where('at', '<', ts(end)).select('n', 'right').get();
  const day = snap.docs.reduce((a, d) => ({ q: a.q + (d.get('n') | 0), right: a.right + (d.get('right') | 0) }), { q: 0, right: 0 });
  await db.doc(`alertstats/d-${key}`).set(Object.assign({ t: start }, day));
  const hist = await Promise.all([1, 2, 3, 4, 5, 6, 7].map(k => db.doc(`alertstats/d-${slotOf(start - k * DAY).day}`).get()));
  await fire(D.evalLearnDay(day, hist.map(h => h.exists ? h.data() : null), cfg));

  // 摘要內容
  const [al, tr, rp, health] = await Promise.all([
    db.collection('alerts').where('first', '>=', now - DAY).orderBy('first', 'desc').limit(100).get(),
    db.collection('trouble').where('at', '>=', ts(now - DAY)).limit(5000).select('kind', 'by', 'active', 'ms').get(),
    db.collection('reports').where('at', '>=', ts(now - DAY)).count().get(),
    db.doc('alertcfg/health').get()]);
  const kinds = {};
  for (const d of tr.docs) { const k = d.get('kind'); if (!kinds[k]) kinds[k] = { n: 0, p: new Set() }; kinds[k].n++; kinds[k].p.add(d.get('by')); }
  const L = ['呼嚕小窩 每日警報摘要（過去 24 小時）', ''];
  L.push(`警報 ${al.size} 則${al.size ? '：' : ''}`);
  for (const d of al.docs) { const a = d.data(); L.push(`・[${D.LEVEL_NAME[a.level]}] ${D.taipeiTime(new Date(a.first))} ${a.title}${a.count > 1 ? `（共 ${a.count} 次）` : ''}${a.status === 'done' ? ' ✓已處理' : a.status === 'ack' ? ' 處理中' : ''}`); }
  L.push('', '玩家事件：');
  const ent = kinds.enter; if (ent) { const ms = tr.docs.filter(d => d.get('kind') === 'enter').map(d => d.get('ms') | 0); L.push(`・進房間 ${ent.n} 次，耗時中位數 ${(D.median(ms) / 1000).toFixed(1)} 秒`); }
  for (const [k, v] of Object.entries(kinds)) if (k !== 'enter') L.push(`・${D.KIND_NAME[k] || k}：${v.n} 次、${v.p.size} 人`);
  if (Object.keys(kinds).filter(k => k !== 'enter').length === 0) L.push('・沒有卡住事件');
  L.push(`・新問題回報 ${rp.data().count} 份`);
  L.push('', `前一天學習：${day.q} 題${day.q ? `，答對率 ${(day.right / day.q * 100).toFixed(1)}%` : ''}`);
  const h = health.data() || {};
  if (h.readsDay >= 0) L.push(`Firestore 今天（太平洋時間）讀取 ${h.readsDay}／寫入 ${h.writesDay}`);
  if (!h.lastRun || now - h.lastRun > HOUR) L.push('', '⚠️ 每 15 分鐘的檢查超過 1 小時沒有執行，請到 Google Cloud 主控台看 watchdog 的紀錄。');
  if (cfg.adminUrl) L.push('', `後台：${cfg.adminUrl}#alerts`);
  const text = L.join('\n'), s = sec();
  for (const r of await N.recipients(db)) {
    if (r.sub.on === false || r.sub.mailOn === false || r.sub.digest === false) continue;
    try { await N.sendMail(s.mailUser, s.mailPass, r.sub.mail || r.email, `[呼嚕小窩] 每日警報摘要 ${key}`, text); } catch (e) { console.error('digest mail', r.email, e.message); }
  }

  // 清理：統計 30 天、玩家事件 30 天、沒用掉的綁定代碼 1 天
  for (const [coll, field, v] of [['alertstats', 't', now - 30 * DAY], ['trouble', 'at', ts(now - 30 * DAY)], ['alertcode', 'at', ts(now - DAY)]]) {
    const old = await db.collection(coll).where(field, '<', v).limit(400).get();
    if (old.size) { const b = db.batch(); old.docs.forEach(d => b.delete(d.ref)); await b.commit(); }
  }
});

/* ---------- 費用預算 ---------- */
exports.onBudget = onMessagePublished({ topic: 'billing-alerts', secrets: SECRETS }, async ev => {
  const msg = ev.data.message.json || {};
  await fire(D.evalBudget(msg));
});

/* ---------- 綁定：後台產生 8 碼代碼（alertcode/{代碼}），在 Telegram／LINE 傳給機器人 ---------- */
async function bindByCode(code, field, value) {
  code = String(code || '').trim().toUpperCase();
  if (!/^[A-Z0-9]{8}$/.test(code)) return null;
  const ref = db.doc(`alertcode/${code}`), d = await ref.get();
  if (!d.exists) return null;
  await ref.delete();                                         // 代碼只能用一次
  if (Date.now() - toMs(d.get('at')) > 30 * MIN) return 'expired';
  const email = d.get('email');
  await db.doc(`alertlink/${email}`).set({ [field]: value, [field + 'At']: Date.now() }, { merge: true });
  return email;
}
async function unbind(field, value) {
  const q = await db.collection('alertlink').where(field, '==', value).get();
  for (const d of q.docs) await d.ref.update({ [field]: '', [field + 'At']: Date.now() });
  return q.size;
}
const tgSecretToken = tok => crypto.createHash('sha256').update('purr-alert:' + tok).digest('hex').slice(0, 48);
const HELP = '請到呼嚕小窩後台「警報」頁按「綁定」，把畫面上的代碼傳給我。傳「停止」可以解除綁定。';
const bindReply = r => r === 'expired' ? '代碼已過期（30 分鐘），請回後台重新產生。' : r ? `綁定完成：${r} 之後會在這裡收到警報。` : `找不到這個代碼。${HELP}`;

exports.tgHook = onRequest({ secrets: [TELEGRAM_TOKEN], invoker: 'public' }, async (req, res) => {
  const tok = TELEGRAM_TOKEN.value();
  if (req.method !== 'POST' || req.get('X-Telegram-Bot-Api-Secret-Token') !== tgSecretToken(tok)) { res.status(403).send('no'); return; }
  res.status(200).send('ok');
  const m = req.body && req.body.message; if (!m || !m.chat || typeof m.text !== 'string') return;
  const chat = String(m.chat.id), text = m.text.trim();
  let reply;
  if (/^\/?(stop|停止)$/i.test(text)) reply = (await unbind('tg', chat)) ? '已解除綁定，不會再收到警報。' : '這個聊天室沒有綁定。';
  else { const code = text.replace(/^\/start\s*/i, ''); reply = code ? bindReply(await bindByCode(code, 'tg', chat)) : HELP; }
  try { await N.sendTelegram(tok, chat, reply); } catch (e) { console.warn('tg reply', e.message); }
});

exports.lineHook = onRequest({ secrets: [LINE_TOKEN, LINE_SECRET], invoker: 'public' }, async (req, res) => {
  const sig = req.get('x-line-signature') || '', body = req.rawBody || Buffer.from('');
  const want = crypto.createHmac('sha256', LINE_SECRET.value()).update(body).digest('base64');
  if (req.method !== 'POST' || sig.length !== want.length || !crypto.timingSafeEqual(Buffer.from(sig), Buffer.from(want))) { res.status(403).send('no'); return; }
  res.status(200).send('ok');
  for (const e of (req.body && req.body.events) || []) {
    const uid = e.source && e.source.userId; if (!uid || !e.replyToken) continue;
    let reply = null;
    if (e.type === 'follow') reply = `你好！${HELP}`;
    else if (e.type === 'message' && e.message && e.message.type === 'text') {
      const text = e.message.text.trim();
      reply = /^(stop|停止)$/i.test(text) ? ((await unbind('line', uid)) ? '已解除綁定，不會再收到警報。' : '你還沒有綁定。') : bindReply(await bindByCode(text, 'line', uid));
    }
    if (reply) await N.replyLine(LINE_TOKEN.value(), e.replyToken, reply);
  }
});

/* ---------- 後台呼叫 ---------- */
async function staffOf(auth) {
  const t = auth && auth.token; if (!t || t.email_verified !== true || !t.email) throw new HttpsError('permission-denied', '需要已驗證的後台帳號');
  const email = String(t.email).toLowerCase();
  if ((await db.doc(`admins/${email}`).get()).exists) return { email, sup: true };
  const s = await db.doc(`staff/${email}`).get();
  if (s.exists && s.get('active') === true) return { email, sup: false };
  throw new HttpsError('permission-denied', '不是後台帳號');
}

exports.alertAction = onCall({ secrets: SECRETS }, async req => {
  const me = await staffOf(req.auth), op = req.data && req.data.op, s = sec(), cfg = await CFG.load(db);
  const usable = v => typeof v === 'string' && v.length > 3 && v !== 'none';
  if (op === 'status') {
    const out = { region: REGION, tg: usable(s.tg), line: usable(s.lineToken) && usable(s.lineSecret), mail: usable(s.mailUser) && usable(s.mailPass), mailFrom: usable(s.mailUser) ? s.mailUser : '' };
    if (out.tg) { try { const r = await (await fetch(`https://api.telegram.org/bot${s.tg}/getMe`)).json(); out.tgBot = r.result && r.result.username || ''; } catch (e) { } }
    if (out.line) { try { const r = await (await fetch('https://api.line.me/v2/bot/info', { headers: { authorization: `Bearer ${s.lineToken}` } })).json(); out.lineId = r.basicId || ''; } catch (e) { } }
    if (out.line) { try { const r = await (await fetch('https://api.line.me/v2/bot/message/quota/consumption', { headers: { authorization: `Bearer ${s.lineToken}` } })).json(); out.lineUsed = r.totalUsage; const q = await (await fetch('https://api.line.me/v2/bot/message/quota', { headers: { authorization: `Bearer ${s.lineToken}` } })).json(); out.lineQuota = q.value; } catch (e) { } }
    const h = (await db.doc('alertcfg/health').get()).data() || {};
    out.lastRun = h.lastRun || 0; out.online = h.online; out.readsDay = h.readsDay; out.writesDay = h.writesDay;
    return out;
  }
  if (op === 'test') {
    const a = { key: 'test', level: 'warn', title: '測試通知', body: `${me.email} 在後台按了「發送測試」。收到這則就代表這個管道設定正確。`, first: Date.now(), test: true };
    const r = await N.dispatch(db, a, s, cfg, me.email);
    return { tg: r.tg, line: r.line, mail: r.mail, err: r.err };
  }
  if (op === 'setup') {
    if (!me.sup) throw new HttpsError('permission-denied', '只有最高管理者可以設定機器人');
    const out = {};
    if (usable(s.tg)) {
      const r = await (await fetch(`https://api.telegram.org/bot${s.tg}/setWebhook`, { method: 'POST', headers: { 'content-type': 'application/json' },
        body: JSON.stringify({ url: fnUrl('tgHook'), secret_token: tgSecretToken(s.tg), allowed_updates: ['message'] }) })).json();
      out.tg = r.ok ? 'ok' : r.description || 'failed';
    }
    if (usable(s.lineToken)) {
      const r = await fetch('https://api.line.me/v2/bot/channel/webhook/endpoint', { method: 'PUT', headers: { 'content-type': 'application/json', authorization: `Bearer ${s.lineToken}` }, body: JSON.stringify({ endpoint: fnUrl('lineHook') }) });
      out.line = r.ok ? 'ok' : `${r.status} ${(await r.text()).slice(0, 120)}`;
    }
    return out;
  }
  throw new HttpsError('invalid-argument', 'unknown op');
});
