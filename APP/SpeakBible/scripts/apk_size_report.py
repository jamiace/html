#!/usr/bin/env python3
"""列出 APK 各部分佔用（APK 內壓縮後大小），輸出 Markdown 表格。"""
import sys, zipfile, collections

def group(name):
    if name.startswith('lib/'):
        return 'native: ' + name.rsplit('/', 1)[-1]
    if name.startswith('assets/tts/kokoro/'):
        rest = name[len('assets/tts/kokoro/'):]
        if '/' in rest:
            return 'tts: ' + rest.split('/')[0] + '/'
        return 'tts: ' + rest
    if name.startswith('assets/asr/'):
        return 'asr: ' + name.rsplit('/', 1)[-1]
    if name.startswith('assets/bible/'):
        return 'bible: ' + name.rsplit('/', 1)[-1]
    if name.endswith('.dex'):
        return 'dex (程式碼)'
    if name.startswith('res/') or name == 'resources.arsc':
        return 'res (圖片、介面資源)'
    return '其他'

z = zipfile.ZipFile(sys.argv[1])
sizes = collections.Counter()
for i in z.infolist():
    sizes[group(i.filename)] += i.compress_size
total = sum(sizes.values())
import os
print(f'### APK 大小：{os.path.getsize(sys.argv[1]) / 1e6:.1f} MB\n')
print('| 部分 | MB |\n|---|---:|')
for k, v in sorted(sizes.items(), key=lambda kv: -kv[1]):
    print(f'| {k} | {v / 1e6:.2f} |')
