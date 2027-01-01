#!/bin/bash
# Three model-free presses through the captured-target path, on the Settings list.
# aim:Display must open the Display screen; gone:Display must refuse after the screen
# has moved away; empty:Display must refuse a target with no size.
set -u
adb shell am start -a android.settings.SETTINGS
sleep 8
adb exec-out screencap -p > frames/01-settings.png
adb shell am broadcast -n com.skyagent/.DebugRun --es goal aim:Display
sleep 5
adb exec-out screencap -p > frames/02-aim.png
sleep 6
adb exec-out screencap -p > frames/03-after-aim.png
adb shell dumpsys window | grep mCurrentFocus > frames/focus-after-aim.txt
adb shell am start -a android.settings.SETTINGS
sleep 8
adb exec-out screencap -p > frames/04-settings-again.png
adb shell am broadcast -n com.skyagent/.DebugRun --es goal gone:Display
sleep 7
adb exec-out screencap -p > frames/05-gone.png
adb shell dumpsys window | grep mCurrentFocus > frames/focus-after-gone.txt
adb shell am start -a android.settings.SETTINGS
sleep 8
adb exec-out screencap -p > frames/06-empty.png.before
adb shell am broadcast -n com.skyagent/.DebugRun --es goal empty:Display
sleep 5
adb exec-out screencap -p > frames/06-empty.png
adb logcat -d -v threadtime | grep -i skyagentprobe > frames/probe.txt || true
echo "probe done"
