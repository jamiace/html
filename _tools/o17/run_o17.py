#!/usr/bin/env python3
"""46.39：外圈（本體 ±64.8 km 以外）z17 航照，整條流程在 ROG 上跑（雲端擋 nlsc 網域；檔案太大不進 git）。
每組 4×4 格（每格 4032 遊戲 m）：下載圖磚（快取）→ 拼圖 → 去浮水印（nlsc_dewm.py，DEWM_P）→ 補馬賽克（patch_mosaic17.py）
→ 切格＋低頻色彩對衛星底色（同 nlsc17_tiles.py：medc 固定 46.31 值）→ ktx2_enc.mjs（品質 200）→ <out>/q_i_j.ktx2。
可中斷重跑（已有 ktx2 的格、已下載的圖磚都跳過）。最後寫 <out>/list.json（有哪些格）。
用法：python run_o17.py <工具資料夾> <暫存資料夾> <輸出資料夾> [並行編碼數=4]
工具資料夾要有：groups.json、nlsc_dewm.py、patch_mosaic17.py、tpl.npy、sat.jpg（本體衛星）、sb/sb_i_j.jpg（外圈衛星）、ktxenc/（npm i ktx2-encoder sharp）
資料來源：內政部國土測繪中心（政府資料開放授權條款第 1 版），使用者 2026-12-09 授權用於遊戲。"""
import sys, os, io, json, math, time, subprocess, urllib.request, concurrent.futures as cf
import numpy as np
from PIL import Image
from scipy.ndimage import map_coordinates, gaussian_filter
Image.MAX_IMAGE_PIXELS = None
TOOLS, WORK, OUT = (os.path.abspath(a) for a in sys.argv[1:4])
NENC = int(sys.argv[4]) if len(sys.argv) > 4 else 4
URL = 'https://wmts.nlsc.gov.tw/wmts/PHOTO2/default/GoogleMapsCompatible/17/{row}/{col}'
LAT0, LON0, S = 25.178, 121.410, 2.0
COS0 = math.cos(math.radians(LAT0)); Z = 17; NN = 256 * 2 ** Z
CELL = 4032; T = 2048; G = 16; PX = CELL / (T - 2 * G)
MEDC = np.array([1.7074, 1.9077, 1.6275], np.float32)
TC = os.path.join(WORK, 'tiles'); os.makedirs(TC, exist_ok=True); os.makedirs(OUT, exist_ok=True)
LOG = open(os.path.join(WORK, 'run_o17.log'), 'a', encoding='utf-8')
def log(*a):
    s = time.strftime('%H:%M:%S ') + ' '.join(str(x) for x in a); print(s, flush=True); LOG.write(s + '\n'); LOG.flush()

def lon2px(lon): return (lon + 180) / 360 * NN
def lat2py(lat): return (1 - np.arcsinh(np.tan(np.radians(lat))) / math.pi) / 2 * NN
def py2lat(py): return np.degrees(np.arctan(np.sinh(math.pi * (1 - 2 * py / NN))))
def srgb2lin(a):
    a = a / 255.0
    return np.where(a <= 0.04045, a / 12.92, ((a + 0.055) / 1.055) ** 2.4)

def get(c, r):
    p = os.path.join(TC, f'{c}_{r}.jpg')
    if os.path.exists(p): return p
    if os.path.exists(p + '.404'): return None
    for k in range(5):
        try:
            req = urllib.request.Request(URL.format(row=r, col=c), headers={'User-Agent': 'Mozilla/5.0'})
            with urllib.request.urlopen(req, timeout=30) as f: b = f.read()
            Image.open(io.BytesIO(b)).verify()
            open(p, 'wb').write(b); return p
        except urllib.error.HTTPError as e:
            if e.code == 404: open(p + '.404', 'w').close(); return None
        except Exception: pass
        time.sleep(1.5 * (k + 1))
    return 'fail'

# 衛星參考（低頻色彩對齊用）
SAT = np.asarray(Image.open(os.path.join(TOOLS, 'sat.jpg')).convert('RGB')).astype(np.float32)
SB = {}
def sb(i, j):
    if (i, j) not in SB:
        p = os.path.join(TOOLS, 'sb', f'sb_{i}_{j}.jpg')
        SB[(i, j)] = np.asarray(Image.open(p).convert('RGB')).astype(np.float32) if os.path.exists(p) else None
    return SB[(i, j)]
def refcolor(GX, GZ):
    """遊戲座標陣列 → 衛星底色（本體 sat.jpg、外圈 43.2 km 大塊 sb_i_j.jpg），沒有資料處 NaN"""
    out = np.full(GX.shape + (3,), np.nan, np.float32)
    body = (np.abs(GX) < 64800) & (np.abs(GZ) < 64800)
    if body.any():
        SH = SAT.shape[0]
        sx = (GX[body] + 64800) / 129600 * SH - 0.5; sz = (GZ[body] + 64800) / 129600 * SH - 0.5
        out[body] = np.stack([map_coordinates(SAT[..., c], [sz, sx], order=1, mode='nearest') for c in range(3)], -1)
    oi = np.floor((GX + 194400) / 43200).astype(int); oj = np.floor((GZ + 194400) / 43200).astype(int)
    for i, j in set(zip(oi[~body].ravel().tolist(), oj[~body].ravel().tolist())):
        im = sb(i, j)
        if im is None: continue
        m = (~body) & (oi == i) & (oj == j); SH = im.shape[0]
        SBX, SBZ = -194400 + i * 43200, -194400 + j * 43200
        out[m] = np.stack([map_coordinates(im[..., c], [(GZ[m] - SBZ) / 43200 * (SH - 1), (GX[m] - SBX) / 43200 * (SH - 1)], order=1, mode='nearest') for c in range(3)], -1)
    return out

def encode(jpg, ktx):
    kw = {}
    if os.name == 'nt': kw['creationflags'] = 0x00004000      # BELOW_NORMAL_PRIORITY_CLASS（不搶使用者的電腦）
    r = subprocess.run(['node', os.path.join(TOOLS, "ktxenc", "ktx2_enc.mjs"), jpg, ktx, '200'], capture_output=True, text=True, **kw)
    if r.returncode != 0 or not os.path.exists(ktx): log('ENCODE FAIL', jpg, r.stderr[-300:]); return False
    if not os.environ.get('O17_KEEP'): os.remove(jpg)
    return True

def py(script, *args):
    kw = {}
    if os.name == 'nt': kw['creationflags'] = 0x00004000
    env = dict(os.environ, DEWM_P='155.125,112.25')
    r = subprocess.run([sys.executable, os.path.join(TOOLS, script), *args], capture_output=True, text=True, env=env, **kw)
    log(script, 'rc', r.returncode, (r.stdout.strip().splitlines() or [''])[-1][:200], r.stderr.strip()[-300:] if r.returncode else '')
    return r.returncode == 0

def group(g, enc):
    cells = [tuple(c) for c in g['cells']]
    todo = [c for c in cells if not os.path.exists(os.path.join(OUT, f'q_{c[0]}_{c[1]}'.replace('-', 'm') + '.ktx2'))]
    if not todo: return
    c0, c1, r0, r1 = g['c0'], g['c1'], g['r0'], g['r1']
    tl = [(t // 1000000, t % 1000000) for t in g['tiles']]
    t0 = time.time()
    with cf.ThreadPoolExecutor(8) as ex: res = list(ex.map(lambda t: get(*t), tl))
    nf = sum(1 for r in res if r == 'fail'); n404 = sum(1 for r in res if r is None)
    W, H = (c1 - c0 + 1) * 256, (r1 - r0 + 1) * 256
    mos = Image.new('RGB', (W, H))
    for (c, r), p in zip(tl, res):
        if p and p != 'fail':
            try: mos.paste(Image.open(p).convert('RGB'), ((c - c0) * 256, (r - r0) * 256))
            except Exception: log('bad tile', p)
    log('group', g['g'], 'tiles', len(tl), '404', n404, 'fail', nf, round(time.time() - t0), 's')
    raw = os.path.join(WORK, f'm_{g["g"]}.jpg'); dw = os.path.join(WORK, f'd_{g["g"]}.jpg'); pm = os.path.join(WORK, f'p_{g["g"]}.jpg')
    mos.save(raw, quality=95); del mos
    src = raw
    if py('nlsc_dewm.py', raw, dw, os.path.join(TOOLS, 'tpl.npy'), '0.5'): src = dw
    if py('patch_mosaic17.py', src, pm): src = pm
    im = np.asarray(Image.open(src).convert('RGB'))
    mx, my = c0 * 256, r0 * 256
    # 低頻色彩場（同 nlsc17_tiles.py：線性空間 σ≈150 m 模糊後 衛星/航照，除以固定 medc，夾 0.55–1.8）
    D = 8
    sm = im[::D, ::D].astype(np.float32)
    yy, xx = np.mgrid[0:sm.shape[0], 0:sm.shape[1]]
    GX = ((mx + (xx + 0.5) * D) / NN * 360 - 180 - LON0) * 111320 * COS0 * S
    GZ = -(py2lat(my + (yy + 0.5) * D) - LAT0) * 111320 * S
    ref = refcolor(GX.astype(np.float64), GZ.astype(np.float64))
    ok = (sm.sum(2) > 6) & np.isfinite(ref).all(2)
    ref = np.nan_to_num(ref)
    pl = srgb2lin(sm); rl = srgb2lin(ref)
    SIG = 150 / (D * PX * 1.19)
    def blur(a): return np.stack([gaussian_filter(a[..., c] * ok, SIG) for c in range(3)], -1) / np.maximum(gaussian_filter(ok.astype(np.float32), SIG), 1e-3)[..., None]
    if ok.mean() > 0.002:
        ratio = blur(rl) / np.maximum(blur(pl), 1e-4)
        corr = np.clip(ratio / MEDC, 0.55, 1.8).astype(np.float32)
    else: corr = np.ones(sm.shape, np.float32)
    lw = np.array([0.2126, 0.7152, 0.0722], np.float32)
    Hh, Ww = im.shape[:2]
    for i, j in todo:
        ox = i * CELL - G * PX; oz = j * CELL - G * PX
        xs = ox + (np.arange(T) + 0.5) * PX; zs = oz + (np.arange(T) + 0.5) * PX
        lon = LON0 + xs / S / (111320 * COS0); lat = LAT0 - zs / S / 111320
        cx = lon2px(lon) - mx - 0.5; cy = lat2py(lat) - my - 0.5
        PY, PXg = np.meshgrid(cy, cx, indexing='ij')
        inside = (PY >= -0.5) & (PY <= Hh - 0.5) & (PXg >= -0.5) & (PXg <= Ww - 0.5)
        o = np.stack([map_coordinates(im[..., c], [PY, PXg], order=1, mode='nearest') for c in range(3)], -1)
        valid = inside & (o.astype(np.int32).sum(2) > 6)
        f = f'q_{i}_{j}'.replace('-', 'm')
        if valid.mean() < 0.02:
            open(os.path.join(OUT, f + '.none'), 'w').close(); continue
        lin = srgb2lin(o.astype(np.float32))
        CY, CX = (PY + 0.5) / D - 0.5, (PXg + 0.5) / D - 0.5
        lin = lin * np.stack([map_coordinates(corr[..., c], [CY, CX], order=1, mode='nearest') for c in range(3)], -1)
        lu = lin @ lw
        k = 0.3 + 0.6 * np.clip((0.06 - lu) / 0.05, 0, 1)
        lin = lin + (lu[..., None] - lin) * k[..., None]
        o2 = np.clip(np.where(lin <= 0.0031308, lin * 12.92, 1.055 * np.power(np.maximum(lin, 0), 1 / 2.4) - 0.055) * 255 + 0.5, 0, 255).astype(np.uint8)
        o2[~valid] = 0
        jp = os.path.join(WORK, f + '.jpg'); Image.fromarray(o2).save(jp, quality=92)
        enc.append(EX.submit(encode, jp, os.path.join(OUT, f + '.ktx2')))
    for p in (raw, dw, pm):
        if os.path.exists(p): os.remove(p)
    log('group', g['g'], 'cells', len(todo), 'done', round(time.time() - t0), 's')

EX = cf.ThreadPoolExecutor(NENC)
def main():
    groups = json.load(open(os.path.join(TOOLS, 'groups.json')))
    only = os.environ.get('O17_ONLY')      # 例：O17_ONLY=10_3,11_3 只跑這些組（試跑）
    if only: groups = [g for g in groups if g['g'] in only.split(',')]
    enc = []
    for k, g in enumerate(groups):
        try: group(g, enc)
        except Exception as e: log('GROUP FAIL', g['g'], repr(e))
        enc = [f for f in enc if not f.done()]
        while len(enc) > NENC * 6: time.sleep(2); enc = [f for f in enc if not f.done()]
        log('progress', k + 1, '/', len(groups))
    EX.shutdown(wait=True)
    have = sorted(f[:-5] for f in os.listdir(OUT) if f.endswith('.ktx2'))
    json.dump({'cells': have, 'source': 'NLSC PHOTO2 z17'}, open(os.path.join(OUT, 'list.json'), 'w'))
    tot = sum(os.path.getsize(os.path.join(OUT, f + '.ktx2')) for f in have)
    log('ALL DONE', len(have), 'cells', round(tot / 1e6), 'MB')

if __name__ == '__main__':
    main()
