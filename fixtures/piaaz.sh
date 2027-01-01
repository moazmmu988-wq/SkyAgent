#!/bin/bash
# Install the public piaaz build on the emulator and photograph what it shows, with the
# view tree beside each picture so the next run knows what to tap.
set -u
curl -sL --fail -o /tmp/piaaz.apk https://piaaz.com/download/Piaaz-v1.0.apk || { echo "download failed"; exit 0; }
ls -l /tmp/piaaz.apk
adb install -r /tmp/piaaz.apk || { echo "install failed"; exit 0; }
PKG=$(adb shell pm list packages | grep -i piaaz | head -1 | sed 's/package://' | tr -d '\r')
echo "package: $PKG"
[ -z "$PKG" ] && { echo "no package found"; exit 0; }
adb shell monkey -p "$PKG" -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1
for i in 1 2 3 4 5; do
  sleep 7
  adb exec-out screencap -p > frames/p0$i.png
  adb shell uiautomator dump /sdcard/p.xml >/dev/null 2>&1
  adb pull /sdcard/p.xml frames/p0$i-tree.xml >/dev/null 2>&1 || true
  echo "shot $i"
done
adb logcat -d -v threadtime | grep -i "$PKG" | tail -40 > frames/piaaz-log.txt || true
echo done
