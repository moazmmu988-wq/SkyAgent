#!/bin/bash
# Press the real button: load the model the runner fetched, tap شغّل التحكم العائم, and
# photograph the panel that comes up. This is the proof that the panel starts instead of
# killing the process - so it fails the run if the panel is not there.
set -u
PKG=com.skyagent

dump() {
  local out=""
  for _ in 1 2 3 4 5; do
    adb shell uiautomator dump --compressed /sdcard/d.xml >/dev/null 2>&1
    out=$(adb shell cat /sdcard/d.xml 2>/dev/null)
    case "$out" in *"<hierarchy"*) printf '%s' "$out"; return 0;; esac
    sleep 3
  done
  printf '%s' "$out"
}

tap_text() {
  local want="$1" xml bounds nums cx cy
  for _ in 1 2 3 4 5 6; do
    xml=$(dump)
    bounds=$(printf '%s' "$xml" | tr '>' '\n' | grep "text=\"$want\"" | grep -o 'bounds="\[[0-9]*,[0-9]*\]\[[0-9]*,[0-9]*\]"' | head -1)
    if [ -n "$bounds" ]; then
      nums=$(printf '%s' "$bounds" | grep -o '[0-9]\+' | tr '\n' ' ')
      # shellcheck disable=SC2086
      set -- $nums
      cx=$(( ($1 + $3) / 2 ))
      cy=$(( ($2 + $4) / 2 ))
      adb shell input tap "$cx" "$cy"
      echo "tapped $want at $cx,$cy"
      return 0
    fi
    sleep 3
  done
  echo "MISS: $want"
  printf '%s' "$xml" | grep -o 'text="[^"]*"' | head -30
  return 1
}

# The panel button only enables when accessibility, the overlay permission and a loaded
# model are all true, so all three are set up here, in the open, before anything is pressed.
adb shell settings put secure enabled_accessibility_services "$PKG/$PKG.AgentAccessibilityService"
adb shell settings put secure accessibility_enabled 1
adb shell appops set "$PKG" SYSTEM_ALERT_WINDOW allow
adb push hammer.gguf /data/local/tmp/hammer.gguf >/dev/null
adb shell "run-as $PKG mkdir -p files/model"
adb shell "run-as $PKG cp /data/local/tmp/hammer.gguf files/model/hammer.gguf"
adb shell "run-as $PKG ls -l files/model"

adb shell am start -n "$PKG/.MainActivity"
sleep 12

tap_text "حمّل الموديل المحفوظ" || echo "::warning::the load button was never found"
for _ in $(seq 1 30); do
  dump | grep -q "جاهز:" && break
  sleep 5
done
dump | grep -q "جاهز:" || echo "::warning::the model did not report itself ready"

# The button lives at the foot of the page.
for _ in 1 2 3; do adb shell input swipe 540 1700 540 800 300; sleep 2; done
tap_text "شغّل التحكم العائم" || echo "::warning::the panel button was never found"
sleep 10

adb exec-out screencap -p > frames/u05-panel.png
dump > frames/u05-tree.xml
adb shell dumpsys activity services "$PKG" | sed -n '/OverlayService/,+6p' > frames/u05-service.txt
adb logcat -d -v threadtime | grep -E "FATAL EXCEPTION|SkyAgent keeps stopping|com.skyagent.*BadToken" | tail -20 > frames/u05-fatal.txt || true

# Two facts decide whether this is a fix or a quieter crash: the panel is on screen with its
# own copy, and nothing died. The crashed build produced "SkyAgent keeps stopping" here, so
# this check has been seen to go red on a known-bad build.
grep -q "تحب أعمل إيه؟" frames/u05-tree.xml || { echo "::error::the panel never came up - no goal field on screen"; exit 1; }
test ! -s frames/u05-fatal.txt || { echo "::error::the app died while the panel started"; cat frames/u05-fatal.txt; exit 1; }
echo "panel up, nothing died"
