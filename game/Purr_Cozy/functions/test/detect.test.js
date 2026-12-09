'use strict';
const test = require('node:test');
const assert = require('node:assert');
const D = require('../lib/detect');
const { DEFAULTS: cfg, merge } = require('../lib/config');
const now = Date.parse('2026-12-04T06:00:00Z');
const ev = (by, kind, o = {}) => Object.assign({ by, kind, code: 'x', active: true, atMs: now - 60e3, acct: by + '@x', ver: '0.93' }, o);

test('AFK（沒有操作）不通知', () => {
  assert.deepStrictEqual(D.evalTrouble(ev('a', 'save', { active: false, n: 3 }), [], cfg, now), []);
});
test('單人存檔失敗 → 警告；多人同代碼 → 緊急', () => {
  const r = D.evalTrouble(ev('a', 'save', { n: 3 }), [ev('a', 'save')], cfg, now);
  assert.strictEqual(r[0].level, 'warn'); assert.strictEqual(r[0].key, 'p:save:a');
  const many = ['a', 'b', 'c'].map(p => ev(p, 'save'));
  assert.strictEqual(D.evalTrouble(many[0], many, cfg, now)[0].level, 'urgent');
});
test('toobig 即使沒操作也是緊急', () => {
  assert.strictEqual(D.evalTrouble(ev('a', 'toobig', { active: false }), [], cfg, now)[0].level, 'urgent');
});
test('載入卡住：1 人不通知、3 人緊急', () => {
  assert.deepStrictEqual(D.evalTrouble(ev('a', 'load'), [ev('a', 'load')], cfg, now), []);
  const rows = ['a', 'b', 'c'].map(p => ev(p, 'load'));
  assert.strictEqual(D.evalTrouble(rows[0], rows, cfg, now)[0].key, 'g:load');
  const old = ['a', 'b', 'c'].map((p, i) => ev(p, 'load', { atMs: now - (i ? 20 : 1) * 60e3 }));
  assert.deepStrictEqual(D.evalTrouble(old[0], old, cfg, now), []);
});
test('登入：同人 3 次警告', () => {
  const rows = [1, 2, 3].map(() => ev('a', 'auth'));
  assert.strictEqual(D.evalTrouble(rows[0], rows, cfg, now)[0].level, 'warn');
});
test('enter 不即時通知；中位數', () => {
  assert.deepStrictEqual(D.evalTrouble(ev('a', 'enter'), [], cfg, now), []);
  assert.strictEqual(D.evalEnter([40e3, 50e3, 31e3, 60e3, 35e3], cfg).length, 1);
  assert.strictEqual(D.evalEnter([4e3, 5e3, 3e3, 6e3, 50e3], cfg).length, 0);
  assert.strictEqual(D.evalEnter([90e3], cfg).length, 0);
});
test('學習回合歸零與暴增', () => {
  assert.strictEqual(D.evalSessRate(0, 8, cfg)[0].level, 'urgent');
  assert.deepStrictEqual(D.evalSessRate(0, 2, cfg), []);
  assert.deepStrictEqual(D.evalSessRate(0, null, cfg), []);
  assert.strictEqual(D.evalSessRate(300, 40, cfg)[0].key, 'm:sessSpike');
  assert.deepStrictEqual(D.evalSessRate(150, 10, cfg), []);
});
test('回合異常與灌資料', () => {
  const rows = [{ lid: 'a', n: 10, dur: -5 }, { lid: 'b', n: 999 }, { lid: 'c', coins: 9999 }];
  assert.strictEqual(D.evalSessions(rows, cfg).length, 3);
  const flood = Array.from({ length: 501 }, () => ({ lid: 'z', n: 5, dur: 10 }));
  assert.strictEqual(D.evalSessions(flood, cfg)[0].key, 'm:flood:z');
});
test('讀寫量', () => {
  assert.strictEqual(D.evalDayUsage(36000, 1000, cfg)[0].level, 'warn');
  assert.strictEqual(D.evalDayUsage(10, 20000, cfg)[0].level, 'urgent');
  assert.deepStrictEqual(D.evalDayUsage(null, null, cfg), []);
  assert.strictEqual(D.evalBurst('讀取', 30000, 100, cfg).length, 1);
  assert.strictEqual(D.evalBurst('讀取', 1500, 10, cfg).length, 0);
});
test('答對率下降', () => {
  const h = [1, 2, 3].map(() => ({ q: 400, right: 320 }));
  assert.strictEqual(D.evalLearnDay({ q: 400, right: 240 }, h, cfg).length, 1);
  assert.strictEqual(D.evalLearnDay({ q: 100, right: 10 }, h, cfg).length, 0);
});
test('預算', () => {
  assert.strictEqual(D.evalBudget({ costAmount: 4.6, budgetAmount: 5, alertThresholdExceeded: 0.9 })[0].level, 'urgent');
  assert.strictEqual(D.evalBudget({ costAmount: 1, budgetAmount: 5 }).length, 0);
});
test('勿擾時段與管道', () => {
  const q = { from: '00:00', to: '08:00' };
  assert.strictEqual(D.inQuiet(q, new Date('2026-12-04T17:30:00Z')), true);   // 台灣 01:30
  assert.strictEqual(D.inQuiet(q, new Date('2026-12-04T03:00:00Z')), false);  // 台灣 11:00
  assert.strictEqual(D.inQuiet({ from: '22:00', to: '07:00' }, new Date('2026-12-04T14:30:00Z')), true); // 22:30
  const sub = { min: 'warn' };
  assert.deepStrictEqual(D.channelsFor(sub, 'warn', false), ['tg', 'mail']);
  assert.deepStrictEqual(D.channelsFor(sub, 'urgent', true), ['tg', 'mail', 'line']);
  assert.deepStrictEqual(D.channelsFor(sub, 'warn', true), []);
  assert.deepStrictEqual(D.channelsFor({ min: 'urgent' }, 'warn', false), []);
  assert.deepStrictEqual(D.channelsFor({ min: 'warn', lineWarn: true, mailOn: false }, 'warn', false), ['tg', 'line']);
});
test('設定合併只收數字', () => {
  const m = merge({ loadPeople: '5', cooldownMin: -3, adminUrl: 'javascript:x', junk: 1 });
  assert.strictEqual(m.loadPeople, 5); assert.strictEqual(m.cooldownMin, 30); assert.strictEqual(m.adminUrl, ''); assert.ok(!('junk' in m));
});
