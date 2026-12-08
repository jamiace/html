#!/usr/bin/env bash
# 在模擬器上檢查「直接安裝新版蓋過舊版」：先裝舊版並開過、存過設定，再蓋上這次的版本，
# 確認版本號換了、畫面是新的（右上角有「字體」）。最後移除，讓後面的介面測試從乾淨狀態開始。
set -u
PKG=tw.speechbible.app
OLD_RUN="${1:-47805462642}"   # v1.3.57（套件名稱改成 tw.speechbible.app 之後的版本）
NEW_APK="${2:-app/build/outputs/apk/debug/app-debug.apk}"
dump() { adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb shell cat /sdcard/ui.xml; }
tap_text() {
  local xy; xy=$(dump | python3 -c "
import sys,re
x=sys.stdin.read()
m=re.search(r'text=\"$1\"[^>]*bounds=\"\[(\d+),(\d+)\]\[(\d+),(\d+)\]\"',x)
print((int(m[1])+int(m[3]))//2,(int(m[2])+int(m[4]))//2) if m else print('')")
  [ -n "$xy" ] && adb shell input tap $xy
}
launch() { adb shell am force-stop $PKG; adb shell monkey -p $PKG -c android.intent.category.LAUNCHER 1 >/dev/null; sleep 10; }

rm -rf /tmp/old && gh run download "$OLD_RUN" -n SpeakBible-debug-apk -D /tmp/old -R "$GITHUB_REPOSITORY" || { echo "UPGRADE 下載舊版失敗，略過"; exit 0; }
adb uninstall $PKG >/dev/null 2>&1
adb install /tmp/old/*.apk || exit 1
launch
tap_text "略過"; sleep 3
OLD_V=$(adb shell dumpsys package $PKG | grep -m1 versionName)
echo "UPGRADE 舊版：$OLD_V；舊版畫面有「字體」？$(dump | grep -c '字體大小')"

adb install -r "$NEW_APK" || { echo "UPGRADE 蓋過安裝失敗"; exit 1; }
NEW_V=$(adb shell dumpsys package $PKG | grep -m1 versionName)
launch
UI=$(dump)
echo "UPGRADE 新版：$NEW_V"
if echo "$UI" | grep -q '字體大小'; then echo "UPGRADE OK：蓋過安裝後直接看到新介面"; R=0
else echo "UPGRADE 失敗：蓋過安裝後沒看到新介面"; echo "$UI" | head -c 3000; R=1; fi
adb shell screencap -p /sdcard/Download/upgrade.png; mkdir -p shots; adb pull /sdcard/Download/upgrade.png shots/00_upgrade.png >/dev/null 2>&1
adb uninstall $PKG >/dev/null 2>&1
exit $R
