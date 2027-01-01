#!/bin/bash
# Photograph our own key screen on the emulator. No model, no key needed.
set -u
adb shell am start -n com.skyagent/.MainActivity
sleep 7
adb exec-out screencap -p > frames/u01-home.png
adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1
adb pull /sdcard/u.xml frames/u01-tree.xml >/dev/null 2>&1 || true
adb shell input swipe 540 1700 540 900 300
sleep 3
adb exec-out screencap -p > frames/u02-home.png
adb shell input swipe 540 1700 540 900 300
sleep 3
adb exec-out screencap -p > frames/u03-home.png
echo done
