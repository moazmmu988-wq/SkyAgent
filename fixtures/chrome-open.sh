#!/bin/bash
# A fresh emulator's Chrome greets you with a stack of promos before any page loads.
# Get past them, then make sure the page the run asked for is on screen.
set -u
URL="${1:-https://example.com}"
page_up() { grep -q 'text="Tap fixture"' /tmp/u.xml 2>/dev/null; }
for i in 1 2 3 4 5 6; do
  sleep 4
  timeout 30 adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1 || true
  timeout 30 adb pull /sdcard/u.xml /tmp/u.xml >/dev/null 2>&1 || true
  if page_up; then echo "page up on try $i"; exit 0; fi
  XY=$(sed -n 's/.*text="\(No thanks\|Continue\|Got it\|Not now\|Turn on\|Skip\|Accept & continue\|Use without an account\|Yes, I.m in\)"[^>]*bounds="\[\([0-9]*\),\([0-9]*\)\]\[\([0-9]*\),\([0-9]*\)\]".*/\2 \3 \4 \5/p' /tmp/u.xml | head -1 | awk '{print int(($1+$3)/2)" "int(($2+$4)/2)}')
  if [ -n "${XY// /}" ]; then
    adb shell input tap $XY
    echo "try $i: tapped a promo at $XY"
  else
    adb shell am start -a android.intent.action.VIEW -d "$URL" >/dev/null 2>&1
    echo "try $i: no promo found, re-opened the url"
  fi
done
adb shell am start -a android.intent.action.VIEW -d "$URL" >/dev/null 2>&1
echo "gave up waiting for the page"
exit 0
