// 45.61 真實性能速度測試（在遊戲頁面執行，出擊後）。用操縱輸入（不直接設速度）讓玩家機定高平飛，量後燃器／軍用推力加速與極速、放開油門的巡航。
// 用法：await window.__speedTest(['F-14','F/A-18','F-22','F-35'])  → 回傳每機種的量測結果（kt、秒）
window.__speedTest = async (ids) => {
  const g = window.__game, sim = g.sim, pl = sim.player, st = pl.state, KT = 1.94384, FT = 0.3048;
  g.cheats.noDamage = true; g.cheats.freezeEnemies = true; g.applyCheats(); pl.ai = null; g.debug && (g.debug.timeScale = 1);
  const step0 = sim.step.bind(sim), out = [];
  const run = (def, altFt, v0, thr, secs, marks) => new Promise((res) => {
    pl.def = def; const h = altFt * FT;
    st.pos.set(pl.pos.x, h, pl.pos.z); st.setHeading(0, 0); st.vel.copy(st.fwd).multiplyScalar(v0 / KT); st.speed = v0 / KT;
    let t = 0; const r = { alt: altFt, thr, v0, marks: {} }; let mi = 0;
    sim.step = (dt) => {
      pl.input = { ...pl.input, pitch: 0, roll: 0, yaw: 0, throttle: thr, brake: 0, highG: false, autoLevel: false, psm: false };
      step0(dt); t += dt;
      st.pos.y = h; st.vel.y = 0; st.vel.setLength(st.speed); st.setHeading(Math.atan2(st.vel.x, -st.vel.z) * 180 / Math.PI, 0);
      while (mi < marks.length && t >= marks[mi]) { r.marks[marks[mi] + 's'] = Math.round(st.speed * KT); mi++; }
      if (t >= secs || !pl.alive) { sim.step = step0; r.end = Math.round(st.speed * KT); r.hud = document.title; res(r); }
    };
  });
  for (const id of ids) {
    const def = window.__acReg.get(id), row = { id };
    row.slAB = await run(def, 1000, 250, 1, 150, [10, 20, 30, 60, 150]);
    row.slMIL = await run(def, 1000, 250, 0.89, 150, [10, 30, 60, 150]);
    row.hiAB = await run(def, 20000, 450, 1, 240, [30, 60, 120, 240]);
    row.cruise = await run(def, 5000, 300, 0, 40, [20, 40]);
    out.push(row); console.log('[speedTest]', JSON.stringify(row));
  }
  return out;
};
