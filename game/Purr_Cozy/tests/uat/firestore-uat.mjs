// firebase/firestore 的替身：doc()、collection()、collectionGroup() 換成 UAT 路徑，規則與 js/firebase-config.js 的 PurrEnv.wrap 相同。
import * as F from 'firebase/firestore';
export * from 'firebase/firestore';
const SHARED = new Set(['admins', 'staff', 'roles']), GROUPS = new Set(['lsess', 'bday']);
const seg = p => GROUPS.has(p) ? 'uat_' + p : p;
const isDb = a => !!a && (a.type === 'firestore' || (a._delegate && a._delegate.type === 'firestore'));
const fix = (a, rest) => {
  const parts = rest.flatMap(p => typeof p === 'string' ? p.split('/').filter(Boolean) : [p]).map(seg);
  return isDb(a) && parts.length && !SHARED.has(parts[0]) ? [a, 'env', 'uat', ...parts] : [a, ...parts];
};
export const doc = (a, ...r) => r.length ? F.doc(...fix(a, r)) : F.doc(a);
export const collection = (a, ...r) => F.collection(...fix(a, r));
export const collectionGroup = (a, id) => F.collectionGroup(a, seg(id));
