// usage: node run.js <page> <prefix> <iIntervalSec> <fly 0|1> <port>
const { chromium } = require('playwright-core');
const { spawn } = require('child_process');
const fs = require('fs'), path = require('path'), os = require('os');
const [pageName, prefix, iIntS, flyS, portS, noShotsS, uddArg] = process.argv.slice(2);
const noShots = noShotsS === '1';
const iInt = +iIntS * 1000, doFly = flyS === '1', port = +portS;
const OUT = 'D:/Dropbox/Github/html/game/Azure_Requiem/_shots4558';
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
const log = (...a) => console.log(new Date().toISOString().slice(11, 19), ...a);

(async () => {
  const udd = uddArg || fs.mkdtempSync(path.join(os.tmpdir(), 'azr-chrome-'));
  const chrome = spawn('C:/Program Files/Google/Chrome/Application/chrome.exe', [
    `--user-data-dir=${udd}`, `--remote-debugging-port=${port}`, '--window-size=1600,900', '--window-position=40,40',
    '--no-first-run', '--no-default-browser-check', '--disable-background-timer-throttling',
    '--disable-renderer-backgrounding', '--disable-backgrounding-occluded-windows', '--disable-extensions', 'about:blank',
  ], { stdio: 'ignore' });
  let browser;
  for (let i = 0; i < 60 && !browser; i++) { try { browser = await chromium.connectOverCDP(`http://127.0.0.1:${port}`); } catch { await sleep(500); } }
  const ctx = browser.contexts()[0];
  const page = ctx.pages()[0] || (await ctx.newPage());
  const consoleMsgs = [];
  page.on('console', (m) => { const t = m.type(); if (t === 'error' || t === 'warning') consoleMsgs.push(`[${t}] ${m.text()}`); });
  page.on('pageerror', (e) => consoleMsgs.push(`[pageerror] ${e.message}`));
  await page.bringToFront();
  await page.goto(`http://localhost:8000/${pageName}?clouds=volumetric`);
  log('loaded', pageName);
  const boxText = () => page.evaluate(() => { const d = [...document.querySelectorAll('div')].find((x) => x.textContent.startsWith('AUTOLOOK')); return d ? d.textContent : ''; });
  const shot = async (file, hide = true) => {
    if (noShots && !file.startsWith('fly')) return;
    if (hide) await page.evaluate(() => { const d = [...document.querySelectorAll('div')].find((x) => x.textContent.startsWith('AUTOLOOK')); if (d) d.style.display = 'none'; });
    await page.screenshot({ path: path.join(OUT, file), type: 'jpeg', quality: 88 });
    if (hide) await page.evaluate(() => { const d = [...document.querySelectorAll('div')].find((x) => x.textContent.startsWith('AUTOLOOK')); if (d) d.style.display = ''; });
  };
  const stats = []; let cur = null, t0 = 0, shotDone = false, iN = 0, nextI = 0, last = '';
  const T0 = Date.now();
  while (Date.now() - T0 < 30 * 60 * 1000) {
    const txt = await boxText();
    if (txt.startsWith('AUTOLOOK 完成')) break;
    const m = txt.match(/^AUTOLOOK  (\S+) (.*?)  地面/);
    if (m) {
      if (!cur || cur.code !== m[1]) {
        cur = { code: m[1], label: m[1] + ' ' + m[2], secs: +((txt.match(/\/(\d+)s/) || [])[1] || 16) };
        stats.push(cur); t0 = Date.now(); shotDone = false; iN = 0; nextI = 0; log('step', cur.label, cur.secs);
      }
      const f = txt.match(/FPS ([\d.]+)  最慢 (\d+)ms  超過20ms (\d+) 幀／超過34ms (\d+)/);
      if (f) { cur.fps = +f[1]; cur.worst = +f[2]; cur.gt20 = +f[3]; cur.gt34 = +f[4]; }
      const el = Date.now() - t0;
      if (cur.code === 'I') {
        if (el >= nextI && el < cur.secs * 1000 - 100) { iN++; await shot(`${prefix}_I_${String(iN).padStart(2, '0')}.jpg`); nextI += iInt; }
      } else if (!shotDone && el >= cur.secs * 1000 - 2000) { shotDone = true; await shot(`${prefix}_${cur.code}.jpg`); log('shot', cur.code); }
    }
    last = txt;
    await sleep(100);
  }
  log('autolook done');
  const fin = await boxText();
  const result = { pageName, stats, final: fin };
  if (doFly) {
    await page.evaluate(async () => {
      const g = window.__game; g.debug.timeScale = 1; const sm = g.sim; sm.result = null; sm.freeFlight = true; sm.spawnWave = () => {}; sm.finish = (...a) => { window.__blockedResult = (window.__blockedResult || 0) + 1; window.__blockedWhy = String(a[1] || a[0]); }; delete g.camCtl.update;
      for (const c of document.querySelectorAll('canvas')) c.style.opacity = '1';
      const d = [...document.querySelectorAll('div')].find((x) => x.textContent.startsWith('AUTOLOOK')); if (d) d.style.display = 'none';
      eval(await (await fetch('./_tunnel_fly_test.js', { cache: 'no-store' })).text());
    });
    result.camRestored = await page.evaluate(() => typeof window.__game.camCtl.update + ' own=' + Object.prototype.hasOwnProperty.call(window.__game.camCtl, 'update'));
    const flights = [[0, 1, 6, 0, 180], [0, -1, 6, 0, 180], [1, 1, 6, 0, 180], [1, -1, 6, 0, 180], [0, 1, 12, 8, 260]];
    result.fly = [];
    for (let k = 0; k < flights.length; k++) {
      const a = flights[k];
      await page.evaluate((a) => { window.__frDone = undefined; window.__flyTest(...a).then((r) => (window.__frDone = r), (e) => (window.__frDone = { err: String(e) })); }, a);
      const ts = Date.now(); let n = 0, nextS = 0;
      for (;;) {
        const r = await page.evaluate(() => window.__frDone);
        if (r) { result.fly.push({ args: a, res: r, sec: (Date.now() - ts) / 1000, blocked: await page.evaluate(() => (window.__blockedResult || 0) + ' ' + (window.__blockedWhy || '')), mode: await page.evaluate(() => window.__game.mode) }); log('fly', a, JSON.stringify(r)); break; }
        if (k === 0 && Date.now() - ts >= nextS) { n++; await shot(`fly_${String(n).padStart(2, '0')}.jpg`, false); nextS += 2000; }
        if (Date.now() - ts > 120000) { result.fly.push({ args: a, res: 'timeout', mode: await page.evaluate(() => window.__game.mode) }); break; }
        await sleep(100);
      }
      await sleep(1500);
    }
  }
  result.console = consoleMsgs;
  fs.writeFileSync(path.join(__dirname, `result_${prefix}.json`), JSON.stringify(result, null, 1));
  log('stats', JSON.stringify(stats));
  await browser.close().catch(() => {});
  try { chrome.kill(); } catch {}
  process.exit(0);
})().catch((e) => { console.error(e); process.exit(1); });
