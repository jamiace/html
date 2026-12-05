#!/usr/bin/env python3
"""由使用者提供的 App icon 原圖產生 Android adaptive icon 各密度圖檔與啟動畫面圖。

輸入：data/art/icon_source.png（正式 icon，滿版插畫）
      data/art/icon_flat_source.png（平面版，透明底；只取外形做單色主題圖示）
      data/art/watercolor.png（水彩背景）
輸出：app/src/main/res/mipmap-*/ic_launcher_{foreground,background,monochrome}.png 等
"""
import os
import sys
from PIL import Image, ImageFilter, ImageDraw, ImageChops

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
ART = os.path.join(ROOT, "data", "art")
RES = os.path.join(ROOT, "app", "src", "main", "res")
DENS = {"mdpi": 1, "hdpi": 1.5, "xhdpi": 2, "xxhdpi": 3, "xxxhdpi": 4}

# 原圖在 108dp 畫布中所佔的邊長（dp）。遮罩可見範圍約 72dp、安全區 66dp。
ART_DP = float(sys.argv[1]) if len(sys.argv) > 1 else 74.0


def layers(px):
    src = Image.open(os.path.join(ART, "icon_source.png")).convert("RGB")
    # 背景：取原圖四邊的顏色做漸層，讓外圍延續天空與山丘，不重複圖案
    small = src.resize((64, 64), Image.LANCZOS)
    col = small.crop((0, 0, 1, 64)).resize((1, px), Image.BILINEAR)
    colr = small.crop((63, 0, 64, 64)).resize((1, px), Image.BILINEAR)
    bg = Image.new("RGB", (px, px))
    for x in range(px):
        t = x / (px - 1)
        line = Image.blend(col, colr, t)
        bg.paste(line, (x, 0))
    bg = bg.filter(ImageFilter.GaussianBlur(px * 0.03))
    # 前景：原圖縮到 ART_DP，四周羽化融入背景
    s = int(round(px * ART_DP / 108))
    fg_img = src.resize((s, s), Image.LANCZOS).convert("RGBA")
    mask = Image.new("L", (s, s), 0)
    d = ImageDraw.Draw(mask)
    f = int(s * 0.035)
    d.rounded_rectangle([f, f, s - f, s - f], radius=int(s * 0.12), fill=255)
    mask = mask.filter(ImageFilter.GaussianBlur(f * 0.6))
    fg_img.putalpha(mask)
    fg = Image.new("RGBA", (px, px), (0, 0, 0, 0))
    o = (px - s) // 2
    fg.paste(fg_img, (o, o), fg_img)
    return bg, fg


def mono(px):
    flat = Image.open(os.path.join(ART, "icon_flat_source.png")).convert("RGBA")
    a = flat.split()[3]
    bbox = a.getbbox()
    a = a.crop(bbox)
    w, h = a.size
    target = px * 60 / 108  # 單色圖示放在安全區內
    k = target / max(w, h)
    a = a.resize((int(w * k), int(h * k)), Image.LANCZOS)
    out = Image.new("RGBA", (px, px), (0, 0, 0, 0))
    white = Image.new("RGBA", a.size, (255, 255, 255, 255))
    white.putalpha(a)
    out.paste(white, ((px - a.size[0]) // 2, (px - a.size[1]) // 2), white)
    return out


def main():
    for name, k in DENS.items():
        d = os.path.join(RES, f"mipmap-{name}")
        os.makedirs(d, exist_ok=True)
        px = int(108 * k)
        bg, fg = layers(px)
        bg.save(os.path.join(d, "ic_launcher_background.png"), optimize=True)
        fg.save(os.path.join(d, "ic_launcher_foreground.png"), optimize=True)
        mono(px).save(os.path.join(d, "ic_launcher_monochrome.png"), optimize=True)
    # App 內頂列與啟動畫面用的圖（不裁切的原圖）
    dn = os.path.join(RES, "drawable-nodpi")
    os.makedirs(dn, exist_ok=True)
    src = Image.open(os.path.join(ART, "icon_source.png")).convert("RGB")
    src.resize((512, 512), Image.LANCZOS).save(os.path.join(dn, "app_icon_full.png"), optimize=True)
    wc = Image.open(os.path.join(ART, "watercolor.png")).convert("RGB")
    wc.resize((1080, 1080), Image.LANCZOS).save(os.path.join(dn, "watercolor_bg.jpg"), quality=88)
    # 系統啟動畫面（Android 12+ 圓形 240dp 內 160dp 可見）：用 xxxhdpi 前景
    _, fg = layers(int(108 * 4))
    bg, _ = layers(int(108 * 4))
    comp = bg.convert("RGBA")
    comp.alpha_composite(fg)
    comp.save(os.path.join(dn, "splash_icon.png"), optimize=True)
    # Play 商店 512px
    os.makedirs(os.path.join(ROOT, "docs", "icon"), exist_ok=True)
    src.resize((512, 512), Image.LANCZOS).save(os.path.join(ROOT, "docs", "icon", "play-store-512.png"))


if __name__ == "__main__":
    main()
