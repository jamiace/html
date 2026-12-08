// 自動警報（trouble、alerts、alertsub、alertcode、alertlink、alertcfg）的安全規則測試。npm run test:rules 會一起執行。
import { initializeTestEnvironment, assertSucceeds, assertFails } from '@firebase/rules-unit-testing';
import { readFileSync } from 'fs';
import { doc, getDoc, setDoc, updateDoc, deleteDoc, collection, getDocs, serverTimestamp } from 'firebase/firestore';
import test from 'node:test';
const env = await initializeTestEnvironment({ projectId: 'demo-alert-rules', firestore: { rules: readFileSync(new URL('../firestore.rules', import.meta.url), 'utf8'), host: '127.0.0.1', port: 8080 } });
const as = (email, verified = true) => env.authenticatedContext(email, { email, email_verified: verified }).firestore();
const anon = uid => env.authenticatedContext(uid).firestore();
await env.withSecurityRulesDisabled(async c => {
  const d = c.firestore();
  await setDoc(doc(d, 'admins/boss@gmail.com'), { name: '' });
  const st = (role, active = true) => ({ role, active, name: '', note: '', createdBy: 'boss@gmail.com', createdAt: new Date(), updatedBy: 'boss@gmail.com', updatedAt: new Date() });
  await setDoc(doc(d, 'staff/mgr@gmail.com'), st('manager')); await setDoc(doc(d, 'staff/ana@gmail.com'), st('analyst'));
  await setDoc(doc(d, 'staff/off@gmail.com'), st('manager', false));
  await setDoc(doc(d, 'alerts/a1'), { key: 'g:load', level: 'urgent', kind: 'load', title: 't', body: 'b', count: 1, suppressed: 0, first: 1, last: 1, status: 'new', note: '', by2: '', at2: 0, sent: {} });
  await setDoc(doc(d, 'alertlink/mgr@gmail.com'), { tg: '12345', tgAt: 1, line: 'U1', lineAt: 1 });
  await setDoc(doc(d, 'alertstate/g_load'), { lastSent: 1 });
});
const tr = (by, over = {}) => ({ v: 1, by, acct: 'a@b.c', test: false, kind: 'save', code: 'unavailable', msg: '連不上', ms: 0, n: 3, active: true, ver: '0.93.9',
  dev: { ua: 'x', w: 390, h: 844 }, t: Date.now(), at: serverTimestamp(), ...over });
const sub = (over = {}) => ({ on: true, min: 'warn', mail: '', mailOn: true, tgOn: true, lineOn: true, lineWarn: false, digest: true, quiet: { from: '00:00', to: '08:00' }, at: serverTimestamp(), ...over });

test('玩家可以送出卡住事件，不能讀、改、刪', async () => {
  await assertSucceeds(setDoc(doc(anon('p1'), 'trouble/t1'), tr('p1')));
  await assertSucceeds(setDoc(doc(anon('p1'), 'trouble/t2'), tr('p1', { kind: 'enter', code: 'ok', ms: 4200, n: 1, active: false })));
  await assertFails(getDoc(doc(anon('p1'), 'trouble/t1')));
  await assertFails(updateDoc(doc(anon('p1'), 'trouble/t1'), { n: 9 }));
  await assertFails(deleteDoc(doc(anon('p1'), 'trouble/t1')));
});
test('卡住事件：冒名、格式錯、未登入都會被拒', async () => {
  await assertFails(setDoc(doc(anon('p1'), 'trouble/t3'), tr('p2')));
  await assertFails(setDoc(doc(anon('p1'), 'trouble/t4'), tr('p1', { kind: 'hack' })));
  await assertFails(setDoc(doc(anon('p1'), 'trouble/t5'), tr('p1', { msg: 'x'.repeat(301) })));
  await assertFails(setDoc(doc(anon('p1'), 'trouble/t6'), tr('p1', { extra: 1 })));
  await assertFails(setDoc(doc(anon('p1'), 'trouble/t7'), tr('p1', { at: 5 })));
  await assertFails(setDoc(doc(anon('p1'), 'trouble/t8'), tr('p1', { ms: 1.5 })));
  await assertFails(setDoc(doc(anon('p1'), 'trouble/' + 'x'.repeat(41)), tr('p1')));
  await assertFails(setDoc(doc(env.unauthenticatedContext().firestore(), 'trouble/t9'), tr('p1')));
});
test('後台：分析者可看警報與事件，不能改狀態；管理者可以改狀態', async () => {
  await assertSucceeds(getDocs(collection(as('ana@gmail.com'), 'trouble')));
  await assertSucceeds(getDocs(collection(as('ana@gmail.com'), 'alerts')));
  await assertFails(getDocs(collection(as('nobody@gmail.com'), 'alerts')));
  await assertFails(getDocs(collection(as('off@gmail.com'), 'alerts')));
  await assertFails(updateDoc(doc(as('ana@gmail.com'), 'alerts/a1'), { status: 'ack', note: '', by2: 'ana@gmail.com', at2: serverTimestamp() }));
  await assertSucceeds(updateDoc(doc(as('mgr@gmail.com'), 'alerts/a1'), { status: 'ack', note: '我來看', by2: 'mgr@gmail.com', at2: serverTimestamp() }));
  await assertFails(updateDoc(doc(as('mgr@gmail.com'), 'alerts/a1'), { status: 'done', note: '', by2: 'boss@gmail.com', at2: serverTimestamp() }));
  await assertFails(updateDoc(doc(as('mgr@gmail.com'), 'alerts/a1'), { title: '改標題', status: 'done', note: '', by2: 'mgr@gmail.com', at2: serverTimestamp() }));
  await assertFails(setDoc(doc(as('boss@gmail.com'), 'alerts/a2'), { title: 'x' }));
  await assertSucceeds(getDoc(doc(as('ana@gmail.com'), 'alertstate/g_load')));
  await assertFails(setDoc(doc(as('mgr@gmail.com'), 'alertstate/g_load'), { lastSent: 0 }));
});
test('接收設定：只能改自己的；停用的帳號不行', async () => {
  await assertSucceeds(setDoc(doc(as('ana@gmail.com'), 'alertsub/ana@gmail.com'), sub()));
  await assertSucceeds(setDoc(doc(as('ana@gmail.com'), 'alertsub/ana@gmail.com'), sub({ mail: 'ana.alerts@example.com', min: 'urgent' })));
  await assertFails(setDoc(doc(as('ana@gmail.com'), 'alertsub/mgr@gmail.com'), sub()));
  await assertFails(setDoc(doc(as('off@gmail.com'), 'alertsub/off@gmail.com'), sub()));
  await assertFails(setDoc(doc(as('nobody@gmail.com'), 'alertsub/nobody@gmail.com'), sub()));
  await assertFails(setDoc(doc(as('ana@gmail.com', false), 'alertsub/ana@gmail.com'), sub()));
  await assertFails(setDoc(doc(as('ana@gmail.com'), 'alertsub/ana@gmail.com'), sub({ min: 'all' })));
  await assertFails(setDoc(doc(as('ana@gmail.com'), 'alertsub/ana@gmail.com'), sub({ mail: 'not-an-email' })));
  await assertFails(setDoc(doc(as('ana@gmail.com'), 'alertsub/ana@gmail.com'), sub({ tg: '999' })));
});
test('綁定代碼：只能新增自己的，只有最高管理者（監控）能讀和刪', async () => {
  await assertSucceeds(setDoc(doc(as('ana@gmail.com'), 'alertcode/AB12CD34'), { email: 'ana@gmail.com', at: serverTimestamp() }));
  await assertFails(setDoc(doc(as('ana@gmail.com'), 'alertcode/ZZ12CD34'), { email: 'mgr@gmail.com', at: serverTimestamp() }));
  await assertFails(setDoc(doc(as('ana@gmail.com'), 'alertcode/short'), { email: 'ana@gmail.com', at: serverTimestamp() }));
  await assertFails(setDoc(doc(as('nobody@gmail.com'), 'alertcode/QQ12CD34'), { email: 'nobody@gmail.com', at: serverTimestamp() }));
  await assertFails(getDoc(doc(as('ana@gmail.com'), 'alertcode/AB12CD34')));
  await assertFails(getDoc(doc(as('mgr@gmail.com'), 'alertcode/AB12CD34')));
  await assertSucceeds(getDoc(doc(as('boss@gmail.com'), 'alertcode/AB12CD34')));
  await assertSucceeds(deleteDoc(doc(as('boss@gmail.com'), 'alertcode/AB12CD34')));
});
test('綁定結果：本人只能清空，不能改成別的 chat', async () => {
  await assertSucceeds(getDoc(doc(as('mgr@gmail.com'), 'alertlink/mgr@gmail.com')));
  await assertFails(updateDoc(doc(as('mgr@gmail.com'), 'alertlink/mgr@gmail.com'), { tg: '666', tgAt: 2 }));
  await assertFails(updateDoc(doc(as('ana@gmail.com'), 'alertlink/mgr@gmail.com'), { tg: '', tgAt: 2 }));
  await assertSucceeds(updateDoc(doc(as('mgr@gmail.com'), 'alertlink/mgr@gmail.com'), { tg: '', tgAt: 2 }));
  await assertFails(setDoc(doc(as('ana@gmail.com'), 'alertlink/ana@gmail.com'), { tg: '1' }));
});
test('門檻設定：只有最高管理者能改', async () => {
  const c = { loadPeople: 4, adminUrl: 'https://x.example/tools/admin.html', updatedAt: serverTimestamp() };
  await assertSucceeds(setDoc(doc(as('boss@gmail.com'), 'alertcfg/main'), { ...c, updatedBy: 'boss@gmail.com' }));
  await assertFails(setDoc(doc(as('mgr@gmail.com'), 'alertcfg/main'), { ...c, updatedBy: 'mgr@gmail.com' }));
  await assertFails(setDoc(doc(as('boss@gmail.com'), 'alertcfg/main'), { ...c, junk: 1, updatedBy: 'boss@gmail.com' }));
  // 0.5.21 新門檻
  await assertSucceeds(setDoc(doc(as('boss@gmail.com'), 'alertcfg/main'), { ...c, fallbackPeople: 3, cloudPeople: 3, quizRepPeople: 2, nolearnPeople: 5, quizLowPct: 25, quizLowMin: 40, monFailMin: 10, updatedBy: 'boss@gmail.com' }));
  await assertFails(setDoc(doc(as('mgr@gmail.com'), 'alertcfg/health'), { mode: 'browser', lastRun: 1 }));
  await assertFails(setDoc(doc(as('boss@gmail.com'), 'alertcfg/other'), { mode: 'browser' }));
  await assertSucceeds(getDoc(doc(as('ana@gmail.com'), 'alertcfg/main')));
});
test('後台指令：後台帳號只能用自己的名義要求發送測試，誰都不能讀', async () => {
  await assertSucceeds(setDoc(doc(as('ana@gmail.com'), 'alertcmd/c1'), { op: 'test', by: 'ana@gmail.com', at: serverTimestamp() }));
  await assertFails(setDoc(doc(as('ana@gmail.com'), 'alertcmd/c2'), { op: 'test', by: 'mgr@gmail.com', at: serverTimestamp() }));
  await assertFails(setDoc(doc(as('ana@gmail.com'), 'alertcmd/c3'), { op: 'wipe', by: 'ana@gmail.com', at: serverTimestamp() }));
  await assertFails(setDoc(doc(as('nobody@gmail.com'), 'alertcmd/c4'), { op: 'test', by: 'nobody@gmail.com', at: serverTimestamp() }));
  await assertFails(setDoc(doc(anon('p1'), 'alertcmd/c5'), { op: 'test', by: 'p1', at: serverTimestamp() }));
  await assertFails(getDoc(doc(as('boss@gmail.com'), 'alertcmd/c1')));
});
test('監控（最高管理者開著後台）：可以寫警報、冷卻、狀態、綁定結果；其他人不行', async () => {
  const B = as('boss@gmail.com'), M = as('mgr@gmail.com');
  const a = { key: 'p:save:x', level: 'warn', kind: 'save', title: 't', body: 'b', count: 1, suppressed: 0, first: 2, last: 2, status: 'new', note: '', by2: '', at2: 0, sent: {} };
  await assertSucceeds(setDoc(doc(B, 'alerts/m1'), a));
  await assertFails(setDoc(doc(M, 'alerts/m2'), a));
  await assertFails(setDoc(doc(B, 'alerts/m3'), { ...a, status: 'done' }));
  await assertFails(setDoc(doc(B, 'alerts/m4'), { ...a, level: 'boom' }));
  await assertSucceeds(updateDoc(doc(B, 'alerts/m1'), { count: 2, last: 3, sent: { tg: 1 } }));
  await assertFails(updateDoc(doc(M, 'alerts/m1'), { count: 9 }));
  await assertSucceeds(setDoc(doc(B, 'alertstate/p_save_x'), { lastSent: 2, last: 2, alertId: 'm1', pending: 0, level: 'warn' }));
  await assertFails(setDoc(doc(M, 'alertstate/p_save_x'), { lastSent: 0 }));
  await assertSucceeds(setDoc(doc(B, 'alertcfg/health'), { mode: 'browser', lastRun: 1, tg: true }, { merge: true }));
  await assertSucceeds(setDoc(doc(B, 'alertlink/ana@gmail.com'), { tg: '888', tgAt: 1 }, { merge: true }));
  await assertFails(setDoc(doc(B, 'alertlink/ana@gmail.com'), { tg: '888', junk: 1 }, { merge: true }));
  await assertFails(setDoc(doc(M, 'alertlink/mgr@gmail.com'), { tg: '999', tgAt: 1 }, { merge: true }));
  await assertSucceeds(getDocs(collection(B, 'alertcmd')));
  await assertFails(getDocs(collection(M, 'alertcmd')));
  await assertSucceeds(getDoc(doc(B, 'admins/boss@gmail.com')));
  await assertFails(getDoc(doc(M, 'admins/boss@gmail.com')));
});
test.after(() => env.cleanup());
