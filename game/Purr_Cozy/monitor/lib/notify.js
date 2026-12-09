'use strict';
/* 發送通知（Telegram／LINE／Email）＋防洗版。
   alerts/{id}       警報紀錄（後台列表）
   alertstate/{key}  每種警報最後一次通知時間（冷卻用，只有伺服器讀寫）
   alertsub/{email}  每位後台帳號自己的接收設定（後台寫）
   alertlink/{email} Telegram chat id 與 LINE userId（只有伺服器寫，綁定時寫入） */
const { FieldValue } = require('firebase-admin/firestore');
const D = require('./detect');

const ICON = { urgent: '🚨', warn: '⚠️', info: 'ℹ️' };
const stateId = key => String(key).replace(/[\/]/g, '_').replace(/^\.+/, '_').slice(0, 300);

function formatText(a, cfg) {
  const lines = [`${ICON[a.level] || ''}【${D.LEVEL_NAME[a.level]}】呼嚕小窩`, a.title, '', a.body, '', `${D.taipeiTime(new Date(a.first || Date.now()))}（台灣時間）`];
  if (a.suppressed) lines.push(`上一次通知後又發生 ${a.suppressed} 次`);
  if (a.test) lines.push('這是測試訊息，不需要處理。');
  if (cfg.adminUrl) lines.push(`後台：${cfg.adminUrl}#alerts`);
  return lines.join('\n');
}

const TG_API = process.env.TG_API || 'https://api.telegram.org';
async function sendTelegram(token, chatId, text) {
  const r = await fetch(`${TG_API}/bot${token}/sendMessage`, {
    method: 'POST', headers: { 'content-type': 'application/json' },
    body: JSON.stringify({ chat_id: chatId, text: text.slice(0, 4000), disable_web_page_preview: true }),
  });
  if (!r.ok) throw new Error(`Telegram ${r.status} ${(await r.text()).slice(0, 200)}`);
}

async function sendLine(token, to, text) {
  const r = await fetch('https://api.line.me/v2/bot/message/push', {
    method: 'POST', headers: { 'content-type': 'application/json', authorization: `Bearer ${token}` },
    body: JSON.stringify({ to, messages: [{ type: 'text', text: text.slice(0, 4900) }] }),
  });
  if (!r.ok) throw new Error(`LINE ${r.status} ${(await r.text()).slice(0, 200)}`);
}

async function replyLine(token, replyToken, text) {
  // 回覆訊息（Reply API）不計入 LINE 每月免費則數
  const r = await fetch('https://api.line.me/v2/bot/message/reply', {
    method: 'POST', headers: { 'content-type': 'application/json', authorization: `Bearer ${token}` },
    body: JSON.stringify({ replyToken, messages: [{ type: 'text', text: text.slice(0, 4900) }] }),
  });
  if (!r.ok) console.warn('LINE reply', r.status, (await r.text()).slice(0, 200));
}

let mailer = null, mailerUser = '';
async function sendMail(user, pass, to, subject, text) {
  if (!mailer || mailerUser !== user) {
    const nodemailer = require('nodemailer');
    mailer = nodemailer.createTransport({ service: 'gmail', auth: { user, pass } }); mailerUser = user;
  }
  await mailer.sendMail({ from: `呼嚕小窩警報 <${user}>`, to, subject, text });
}

const usable = v => typeof v === 'string' && v.length > 3 && v !== 'none';

/** 目前有效的後台帳號（最高管理者，或啟用中的 staff）與他們的設定 */
async function recipients(db) {
  const [subs, links] = await Promise.all([db.collection('alertsub').limit(100).get(), db.collection('alertlink').limit(100).get()]);
  const link = new Map(links.docs.map(d => [d.id, d.data()]));
  const out = [];
  for (const d of subs.docs) {
    const email = d.id, sub = d.data();
    const [adm, st] = await Promise.all([db.doc(`admins/${email}`).get(), db.doc(`staff/${email}`).get()]);
    if (!adm.exists && !(st.exists && st.data().active === true)) continue;   // 帳號停用或刪除就不再通知
    out.push({ email, sub, link: link.get(email) || {} });
  }
  return out;
}

/** 對一則警報發送給所有符合條件的人。only = 只發給這個 email（測試用） */
async function dispatch(db, a, sec, cfg, only) {
  const text = formatText(a, cfg), subject = `[呼嚕小窩][${D.LEVEL_NAME[a.level]}] ${a.title}`;
  const res = { tg: 0, line: 0, mail: 0, skipped: 0, err: [] };
  const now = new Date();
  for (const r of await recipients(db)) {
    if (only && r.email !== only) continue;
    const quiet = !a.test && D.inQuiet(r.sub.quiet, now);
    const ch = a.test ? ['tg', 'mail', 'line'].filter(c => r.sub[c + 'On'] !== false) : D.channelsFor(r.sub, a.level, quiet);
    if (!ch.length) { res.skipped++; continue; }
    const jobs = [];
    if (ch.includes('tg') && r.link.tg && usable(sec.tg)) jobs.push(['tg', () => sendTelegram(sec.tg, r.link.tg, text)]);
    if (ch.includes('line') && r.link.line && usable(sec.lineToken)) jobs.push(['line', () => sendLine(sec.lineToken, r.link.line, text)]);
    const to = r.sub.mail || r.email;
    if (ch.includes('mail') && usable(sec.mailUser) && usable(sec.mailPass)) jobs.push(['mail', () => sendMail(sec.mailUser, sec.mailPass, to, subject, text)]);
    await Promise.all(jobs.map(([c, f]) => f().then(() => { res[c]++; }, e => { res.err.push(`${r.email} ${c}: ${String(e.message).slice(0, 160)}`); })));
  }
  if (res.err.length) console.error('alert send errors', a.title, res.err);
  return res;
}

/** 記錄並（若不在冷卻中）發送。alerts = detect 回傳的陣列 */
async function raise(db, alerts, sec, cfg) {
  const results = [];
  for (const a of alerts) {
    const now = Date.now(), sref = db.doc(`alertstate/${stateId(a.key)}`), aref = db.collection('alerts').doc();
    const plan = await db.runTransaction(async t => {
      const s = await t.get(sref), st = s.exists ? s.data() : null;
      if (st && now - st.lastSent < cfg.cooldownMin * 60e3) {
        t.update(sref, { pending: FieldValue.increment(1), last: now });
        if (st.alertId) t.update(db.doc(`alerts/${st.alertId}`), { count: FieldValue.increment(1), last: now });
        return null;
      }
      const doc = { key: a.key, level: a.level, kind: a.kind || '', title: a.title, body: a.body, count: 1, suppressed: st ? st.pending || 0 : 0,
        first: now, last: now, status: 'new', note: '', by2: '', at2: 0, sent: {} };
      t.set(aref, doc);
      t.set(sref, { lastSent: now, last: now, alertId: aref.id, pending: 0, level: a.level });
      return doc;
    });
    if (!plan) { results.push({ key: a.key, sent: false }); continue; }
    const sent = await dispatch(db, plan, sec, cfg);
    await aref.update({ sent: { tg: sent.tg, line: sent.line, mail: sent.mail, err: sent.err.slice(0, 5) } });
    results.push({ key: a.key, sent: true, res: sent });
  }
  return results;
}

module.exports = { TG_API, formatText, sendTelegram, sendLine, replyLine, sendMail, recipients, dispatch, raise, stateId };
