#!/bin/bash
# piaaz is already installed by the previous run; open it and walk the tabs that do not
# need a key, photographing each one.
set -u
PKG=app.piaaz
tapText() {
  adb shell uiautomator dump /sdcard/t.xml >/dev/null 2>&1
  adb pull /sdcard/t.xml /tmp/t.xml >/dev/null 2>&1 || return 0
  XY=$(sed -n "s/.*text=\"$1\"[^>]*bounds=\"\[\([0-9]*\),\([0-9]*\)\]\[\([0-9]*\),\([0-9]*\)\]\".*/\1 \2 \3 \4/p" /tmp/t.xml | head -1 | awk '{print int(($1+$3)/2)" "int(($2+$4)/2)}')
  [ -n "${XY// /}" ] && adb shell input tap $XY && echo "tapped $1 at $XY"
}
shot() {
  adb exec-out screencap -p > frames/q$1.png
  adb shell uiautomator dump /sdcard/t.xml >/dev/null 2>&1
  adb pull /sdcard/t.xml frames/q$1-tree.xml >/dev/null 2>&1 || true
  echo "shot $1"
}
adb shell monkey -p $PKG -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1
sleep 6
tapText Start; sleep 6; shot 01-start
tapText Allow; sleep 6; shot 02-allow
tapText Speak; sleep 6; shot 03-speak
echo done
