// 自動警報偵測規則（tools/admin.html 裡的 AMD）的單元測試：node --test tests/alert-detect.test.mjs
import { readFileSync } from 'fs';
import test from 'node:test';
import assert from 'node:assert/strict';
const html = readFileSync(new URL(process.env.ADMIN_HTML || '../tools/admin.html', import.meta.url), 'utf8');
const a = html.indexOf('const AM_DEF='), b = html.indexOf('})();', html.indexOf('const AMD=(()=>{')) + 5;
const { AMD, AM_DEF } = new Function(html.slice(a, b) + '\nreturn {AMD,AM_DEF};')();
const cfg = { ...AM_DEF }, now = 1_800_000_000_000, M = 60e3;
const ev = (by, kind, o = {}) => ({ by, kind, code: '', msg: '', active: true, ver: '0.93.12', atMs: now, ...o });
const keys = r => r.map(x => x.key);

test('多人卡在載入：不需要正在操作，不含 fallback', () => {
  const rows = [ev('a', 'load', { code: 'slow60', active: false }), ev('b', 'load', { code: 'slow60', active: false, atMs: now - 5 * M }), ev('c', 'load', { code: 'x', atMs: now - 9 * M })];
  assert.deepEqual(keys(AMD.trouble(rows[0], rows, cfg, now)), ['g:load']);
  assert.deepEqual(AMD.trouble(rows[0], rows.slice(0, 2), cfg, now), []);
  const fb = [ev('a', 'load', { code: 'fallback' }), ev('b', 'enter', { code: 'fallback' }), ev('c', 'load', { code: 'slow60', atMs: now - 20 * M })];
  assert.deepEqual(AMD.trouble(fb[2], fb, cfg, now), []);   // c 超過 10 分鐘，fallback 不算卡住
});
test('拿不到新版本：30 分鐘 3 人（load 和 enter 的 fallback 都算，同一人只算一次）', () => {
  const rows = [ev('a', 'load', { code: 'fallback', atMs: now - 25 * M }), ev('a', 'enter', { code: 'fallback', atMs: now - 25 * M }), ev('b', 'enter', { code: 'fallback' })];
  assert.deepEqual(AMD.trouble(rows[2], rows, cfg, now), []);
  rows.push(ev('c', 'enter', { code: 'fallback' }));
  assert.deepEqual(keys(AMD.trouble(rows[3], rows, cfg, now)), ['g:fallback']);
});
test('連不上雲端存檔：15 分鐘 3 人', () => {
  const rows = ['a', 'b', 'c'].map(p => ev(p, 'enter', { code: 'cloud-timeout', active: false, ms: 40000 }));
  assert.deepEqual(keys(AMD.trouble(rows[2], rows, cfg, now)), ['g:cloud']);
  assert.deepEqual(AMD.trouble(ev('d', 'enter', { code: 'ok' }), rows, cfg, now), []);
});
test('Firestore 額度用完：任何一筆就緊急', () => {
  const r = AMD.trouble(ev('a', 'save', { code: 'resource-exhausted', active: false }), [], cfg, now);
  assert.equal(r[0].key, 'q:quota'); assert.equal(r[0].level, 'urgent');
  assert.equal(AMD.monFail('resource-exhausted', 0, cfg)[0].key, 'q:quota');
});
test('登入失敗：只看多人，不再有同一人幾次', () => {
  const two = [ev('a', 'auth'), ev('b', 'auth')];
  assert.deepEqual(AMD.trouble(two[0], two, cfg, now), []);
  const three = [...two, ev('c', 'auth', { atMs: now - 8 * M })];
  assert.deepEqual(keys(AMD.trouble(three[2], three, cfg, now)), ['g:auth']);
});
test('存檔：一直失敗要正在操作；權限被拒不管有沒有操作都是緊急', () => {
  assert.deepEqual(AMD.trouble(ev('a', 'save', { code: 'unavailable', active: false }), [], cfg, now), []);
  assert.equal(AMD.trouble(ev('a', 'save', { code: 'unavailable', n: 3 }), [], cfg, now)[0].level, 'warn');
  const p = AMD.trouble(ev('a', 'perm', { code: 'permission-denied', active: false }), [], cfg, now);
  assert.equal(p[0].key, 'p:perm:a'); assert.equal(p[0].level, 'urgent');
  const rows = ['a', 'b', 'c'].map(x => ev(x, 'perm', { code: 'permission-denied' }));
  assert.deepEqual(keys(AMD.trouble(rows[0], rows, cfg, now)), ['g:perm:permission-denied']);
});
test('問題回報：進度不見緊急、同一題兩人回報、暴增', () => {
  const lab = (q, v) => v;
  assert.equal(AMD.report({ by: 'a', cat: 'stuck', ans: { where: 'learn', what: 'frozen,lost' } }, { hour: 1, quizN: 0, lab }, cfg)[0].level, 'urgent');
  assert.equal(AMD.report({ by: 'a', cat: 'stuck', ans: { what: 'frozen' } }, { hour: 1, quizN: 0, lab }, cfg)[0].key, 'r:stuck:a');
  assert.deepEqual(AMD.report({ by: 'a', cat: 'quiz', ans: { item: 'Moon' } }, { hour: 1, quizN: 1, lab }, cfg), []);
  assert.deepEqual(keys(AMD.report({ by: 'b', cat: 'quiz', ans: { item: 'Moon' } }, { hour: 2, quizN: 2, lab }, cfg)), ['r:quiz:moon']);
  assert.deepEqual(keys(AMD.report({ by: 'b', cat: 'idea', ans: {} }, { hour: 5, quizN: 0, lab }, cfg)), ['r:surge']);
  assert.deepEqual(keys(AMD.report({ by: 'b', cat: 'money', ans: { moneyKind: 'missing' } }, { hour: 1, quizN: 0, lab }, cfg)), ['r:missing:b']);
});
test('有人在玩卻沒有學習紀錄', () => {
  assert.deepEqual(keys(AMD.nolearn(5, 0, cfg)), ['m:nolearn']);
  assert.deepEqual(AMD.nolearn(4, 0, cfg), []);
  assert.deepEqual(AMD.nolearn(30, 1, cfg), []);
});
test('單一帳號大量寫入：門檻 60', () => {
  const rows = Array.from({ length: 61 }, () => ({ lid: 'L1', acct: 'u1' }));
  assert.deepEqual(keys(AMD.flood(rows, cfg)), ['m:flood:L1']);
  assert.deepEqual(AMD.flood(rows.slice(0, 60), cfg), []);
});
test('題型答對率異常低：選擇題 25%、拼字題 12.5%、人數與題數不夠不算、一天只報一次', () => {
  const qt = { en2zh: { n: 50, ok: 10, p: ['a', 'b', 'c'] }, spell: { n: 50, ok: 10, p: ['a', 'b', 'c'] }, zh2en: { n: 30, ok: 0, p: ['a', 'b', 'c'] }, listen: { n: 80, ok: 0, p: ['a', 'b'] } };
  assert.deepEqual(AMD.quizLow(qt, cfg).map(x => x.qtype), ['en2zh']);
  assert.deepEqual(AMD.quizLow(qt, cfg, { en2zh: 1 }), []);
  assert.deepEqual(AMD.quizLow({ listenspell: { n: 50, ok: 5, p: ['a', 'b', 'c'] } }, cfg).length, 1);
});
test('監控讀不到 Firestore：持續 10 分鐘才通知，規則被拒是緊急', () => {
  assert.deepEqual(AMD.monFail('unavailable', 5, cfg), []);
  assert.equal(AMD.monFail('unavailable', 11, cfg)[0].level, 'warn');
  assert.equal(AMD.monFail('permission-denied', 11, cfg)[0].level, 'urgent');
});
test('進遊戲變慢與勿擾', () => {
  assert.deepEqual(keys(AMD.enter([40e3, 50e3, 35e3, 31e3, 60e3], cfg)), ['m:enter']);
  assert.deepEqual(AMD.enter([40e3, 50e3], cfg), []);
  assert.deepEqual(AMD.channels({ min: 'warn' }, 'warn', true), []);
  assert.deepEqual(AMD.channels({ min: 'warn' }, 'urgent', true), ['tg']);
});
