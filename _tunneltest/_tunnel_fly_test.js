// 45.58 隧道飛行測試（在遊戲頁面的主控台／CDP 執行）：用搖桿輸入（不直接設定姿態）讓玩家機從洞口外 500 m 正常飛過整條隧道。
// 用法：await window.__flyTest(bore, dir, 離路面高度, 橫向偏移, 速度 m/s) → 回傳 { 誤撞, 擦牆, 離開斷面, 穿出另一端, 離路面最低, 最高 }
//   bore = 0 或 1（南北兩管），dir = 1（從第 0 點那一端進）或 -1（從另一端進）
window.__flyTest = (bore, dir, hy, lo, spd) => new Promise((resolve) => {
  const g = window.__game, sim = g.sim, pl = sim.player, st = pl.state, TU = window.__tun;
  const T = TU.D03_TUNNELS[bore], P = T.pts, n = P.length / 3, k0 = dir > 0 ? 0 : n - 1;
  const t0 = TU.tunnelOnBore(P[k0 * 3], P[k0 * 3 + 1], bore);
  g.cheats.noDamage = true; pl.invulUntil = 0; pl.tunBore = -1; g.debug.timeScale = 1;
  st.pos.set(P[k0 * 3] - t0.dx * dir * 500 - t0.dz * lo, P[k0 * 3 + 2] + hy, P[k0 * 3 + 1] - t0.dz * dir * 500 + t0.dx * lo);
  st.setHeading((Math.atan2(t0.dx * dir, -t0.dz * dir) * 180 / Math.PI + 360) % 360, 0); st.vel.copy(st.fwd).multiplyScalar(spd); st.speed = spd;
  const res = { 誤撞: 0, 擦牆: 0, 離開斷面: false, 穿出另一端: false, 離路面最低: 99, 離路面最高: -99 };
  let inside = 0; const DEG = Math.PI / 180, step0 = sim.step.bind(sim), T0 = performance.now();
  sim.step = (dt) => {
    const tt = TU.tunnelOnBore(st.pos.x, st.pos.z, bore), fx = tt.dx * dir, fz = tt.dz * dir, nx = -tt.dz, nz = tt.dx;
    const lv = (st.vel.x * nx + st.vel.z * nz) / Math.max(1, Math.hypot(st.vel.x, st.vel.z)), cor = (tt.lat - lo) * 0.006 + lv * 0.9;
    const wx = fx - nx * cor, wz = fz - nz * cor, err = Math.atan2(st.vel.x * wz - st.vel.z * wx, st.vel.x * wx + st.vel.z * wz);
    const wantBank = Math.max(-80 * DEG, Math.min(80 * DEG, err * 8)), cb = Math.max(0.2, Math.cos(st.bank));
    const inp = { ...pl.input, throttle: st.speed < spd * 0.95 ? 0.9 : st.speed > spd * 1.05 ? 0.2 : 0.55, brake: 0, highG: false, autoLevel: false, psm: false };
    inp.roll = Math.max(-1, Math.min(1, (wantBank - st.bank) * 2.5 - st.rollRate * 0.3));
    inp.pitch = Math.max(-1, Math.min(1, ((tt.deck + hy - st.pos.y) * 0.06 - st.vel.y * 0.05) / cb + (1 / cb - 1) * 0.35));
    inp.yaw = Math.max(-1, Math.min(1, err * 3));
    pl.input = inp;
    const iv = pl.invulUntil, p0 = st.pos.clone();
    step0(dt);
    if (pl.invulUntil !== iv) { const q = TU.tunnelOnBore(p0.x, p0.z, bore); if (Math.abs(q.lat) < q.hw - 4.5 && p0.y > q.deck + 4 && p0.y < q.ceil - 6) res.誤撞++; else res.擦牆++; }
    const t2 = TU.tunnelOnBore(st.pos.x, st.pos.z, bore);
    if (t2.out === 0) { inside++; const a = st.pos.y - t2.deck; res.離路面最低 = Math.min(res.離路面最低, +a.toFixed(1)); res.離路面最高 = Math.max(res.離路面最高, +a.toFixed(1)); if (!TU.tunnelInside(st.pos.x, st.pos.y, st.pos.z, true, 1)) res.離開斷面 = true; }
    else if (inside > 10) { res.穿出另一端 = true; }
    if (res.穿出另一端 || performance.now() - T0 > 90000 || !pl.alive) { sim.step = step0; resolve(res); }
  };
});
