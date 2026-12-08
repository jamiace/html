#!/usr/bin/env bash
# 在模擬器上檢查更新的兩種情況，最後全部移除，讓後面的介面測試從乾淨狀態開始。
#  A. 同一個 App 直接蓋過去：舊版 v1.3.57 開著的時候安裝新版，再從桌面圖示打開、回桌面再打開，都要是新介面。
#  B. 手機上還有 12/6 以前的舊套件（tw.speakbible.app）：兩個同名 App 並存，新版要跳出「移除舊版」提醒。
set -u
PKG=tw.speechbible.app
OLD_PKG=tw.speakbible.app
SAME_RUN="${SAME_RUN:-47805462642}"   # v1.3.57，新套件名稱
OLDPKG_RUN="${OLDPKG_RUN:-47643170356}"  # 12/6 改名前的最後一版，舊套件名稱
NEW_APK="${1:-app/build/outputs/apk/debug/app-debug.apk}"
mkdir -p shots
dump() { adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb shell cat /sdcard/ui.xml; }
tap_text() {
  local xy; xy=$(dump | python3 -c "
import sys,re
x=sys.stdin.read()
m=re.search(r'text=\"$1\"[^>]*bounds=\"\[(\d+),(\d+)\]\[(\d+),(\d+)\]\"',x)
print((int(m[1])+int(m[3]))//2,(int(m[2])+int(m[4]))//2) if m else print('')")
  [ -n "$xy" ] && adb shell input tap $xy
}
# 發布的 APK 只有 arm64，模擬器要經 ARM 轉譯，啟動較慢：最多等 60 秒到畫面出現
open_app() {
  adb logcat -c
  adb shell monkey -p "$1" -c android.intent.category.LAUNCHER 1 2>&1 | grep -v "^  " | tail -2
  for i in $(seq 1 30); do
    sleep 2
    if adb shell dumpsys window | grep -m1 mCurrentFocus | grep -q "$1"; then
      for j in $(seq 1 15); do sleep 2; dump | grep -q "package=\"$1\"" && dump | grep -q 'text="[^"]' && return 0; done
      return 0
    fi
  done
  echo "UPGRADE 打不開 $1：$(adb shell dumpsys window | grep -m1 mCurrentFocus)"
  adb logcat -d | grep -E "FATAL|AndroidRuntime|$1|Abort|ActivityManager: (Start|Process)" | tail -40
}
ver() { adb shell dumpsys package "$1" | grep -m1 versionName | tr -d ' '; }
shot() { adb shell screencap -p /sdcard/Download/u.png; adb pull /sdcard/Download/u.png "shots/$1.png" >/dev/null 2>&1; }
fetch() { rm -rf "/tmp/run$1"; gh run download "$1" -n SpeakBible-debug-apk -D "/tmp/run$1" -R "$GITHUB_REPOSITORY" >/dev/null 2>&1 && ls /tmp/run$1/*.apk; }
check_new() { local u; u=$(dump); if echo "$u" | grep -q '字體大小'; then echo "UPGRADE $1：新介面 OK"; else echo "UPGRADE $1：不是新介面！畫面文字：$(echo "$u" | grep -o 'text="[^"]\+"\|content-desc="[^"]\+"' | head -15 | tr '\n' ' ')"; FAIL=1; fi; }
FAIL=0
adb uninstall $PKG >/dev/null 2>&1; adb uninstall $OLD_PKG >/dev/null 2>&1

# A
if A=$(fetch "$SAME_RUN"); then
  adb install "$A" && open_app $PKG && tap_text "略過"; sleep 3
  echo "UPGRADE A 舊版：$(ver $PKG)（App 開在前景）"
  adb install -r "$NEW_APK" || { echo "UPGRADE A 蓋過安裝失敗"; FAIL=1; }
  echo "UPGRADE A 新版：$(ver $PKG)"
  open_app $PKG; check_new "A 從桌面圖示打開"
  adb shell input keyevent KEYCODE_HOME; sleep 2; open_app $PKG; check_new "A 回桌面後再打開"
  shot 00_upgrade
  adb uninstall $PKG >/dev/null 2>&1
else echo "UPGRADE A 下載 v1.3.57 失敗，略過"; fi

# B
if B=$(fetch "$OLDPKG_RUN"); then
  adb install "$B" && echo "UPGRADE B 舊套件：$(ver $OLD_PKG)"
  adb install "$NEW_APK" || echo "UPGRADE B 新版裝不上去"
  echo "UPGRADE B 手機上的套件：$(adb shell pm list packages | grep -i speak | tr -d '\r' | tr '\n' ' ')"
  open_app $PKG; tap_text "略過"; sleep 3
  if dump | grep -q '還有一個舊版'; then echo "UPGRADE B：新版有跳出「移除舊版」提醒 OK"; else echo "UPGRADE B：沒有跳出提醒！"; FAIL=1; fi
  shot 00b_oldapp
  adb uninstall $OLD_PKG >/dev/null 2>&1; open_app $PKG
  if dump | grep -q '還有一個舊版'; then echo "UPGRADE B：移除舊版後提醒還在！"; FAIL=1; else echo "UPGRADE B：移除舊版後提醒消失 OK"; fi
  adb uninstall $PKG >/dev/null 2>&1
else echo "UPGRADE B 下載舊套件版失敗，略過"; fi
exit $FAIL
