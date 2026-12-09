// 0.93.16：用 UAT 路徑（env/uat/…）重跑全部規則測試。見 run-uat.mjs。
const WRAP = new URL('./firestore-uat.mjs', import.meta.url).href;
export async function resolve(spec, ctx, next) {
  if (spec === 'firebase/firestore' && ctx.parentURL !== WRAP && /\/tests\//.test(ctx.parentURL || '')) return { url: WRAP, shortCircuit: true };
  return next(spec, ctx);
}
