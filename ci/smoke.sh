#!/usr/bin/env bash
# Runs on a booted emulator (see .github/workflows/build.yml). Usage: ci/smoke.sh <apk>
set -u
APK="$1"; PKG=com.pumpset.manager; SHOTS=/tmp/shots; mkdir -p "$SHOTS"
FAIL=0

adb install -r "$APK" || { echo "install failed"; exit 1; }
adb shell settings put global window_animation_scale 0
adb shell settings put global transition_animation_scale 0
adb shell settings put global animator_duration_scale 0
adb shell settings put global hide_error_dialogs 1
adb shell settings put secure anr_show_background 0
sleep 20  # let the freshly booted system settle

# 1) normal phone size: walk every tab and add a customer
adb shell am force-stop "$PKG"; adb logcat -c
timeout 300 python3 ci/ui_walk.py "phone-default" "$SHOTS" || FAIL=1

dump_threads() {  # main-thread stack of a hung app, from an ART SIGQUIT dump
  PID=$(timeout 20 adb shell pidof "$PKG" | tr -d '\r')
  [ -z "$PID" ] && { echo "no process to dump"; return; }
  timeout 20 adb shell kill -3 "$PID"; sleep 5
  timeout 30 adb root >/dev/null 2>&1; sleep 4
  timeout 40 adb shell 'for f in $(ls -t /data/anr/* 2>/dev/null | head -2); do echo "=== $f"; grep -n -A32 "\"main\" prio" "$f" | head -80; done'
}

# 1) realistic input: touches and swipes only (hard gate)
adb shell am force-stop "$PKG"; adb logcat -c
adb shell am start -n "$PKG/.MainActivity"; sleep 8
timeout 420 adb shell monkey -p "$PKG" --throttle 150 --pct-touch 70 --pct-motion 25 --pct-majornav 5 \
  --pct-nav 0 --pct-trackball 0 --pct-syskeys 0 --pct-appswitch 0 --pct-anyevent 0 --pct-pinchzoom 0 \
  --monitor-native-crashes -s 42 500 > /tmp/monkey.txt 2>&1
tail -4 /tmp/monkey.txt
if grep -q "Monkey aborted\|^// CRASH\|^ANR in\|^// NOT RESPONDING" /tmp/monkey.txt || ! grep -q "Events injected: 500" /tmp/monkey.txt; then
  head -c 3000 /tmp/monkey.txt | tail -c 1500
  echo "touch-only monkey run failed"; FAIL=1; dump_threads
fi
if adb logcat -d | grep -E "FATAL EXCEPTION|ANR in $PKG"; then echo "crash during touch monkey run"; FAIL=1; fi
adb shell pidof "$PKG" >/dev/null || { echo "process not alive after monkey"; FAIL=1; }

# 2) default input mix incl. DPAD / trackball keys (informational)
adb shell am force-stop "$PKG"; adb logcat -c
adb shell am start -n "$PKG/.MainActivity"; sleep 8
timeout 300 adb shell monkey -p "$PKG" --throttle 150 --monitor-native-crashes -s 7 300 > /tmp/monkey2.txt 2>&1
tail -4 /tmp/monkey2.txt
if grep -q "Monkey aborted\|^// CRASH\|^ANR in\|^// NOT RESPONDING" /tmp/monkey2.txt; then
  echo "INFO: default-mix monkey run hit a problem"; dump_threads
fi

# 3) other screen sizes, last because a runtime display resize can stall a software-rendered CI emulator
for profile in "small:720x1280:320" "tablet:1200x1920:240"; do
  IFS=: read -r name size density <<<"$profile"
  timeout 20 adb shell wm size "$size"; timeout 20 adb shell wm density "$density"
  timeout 20 adb shell am force-stop "$PKG"; timeout 20 adb logcat -c
  timeout 240 python3 ci/ui_walk.py "$name-$size" "$SHOTS" || echo "INFO: $name walk did not complete"
done
timeout 20 adb shell wm size reset; timeout 20 adb shell wm density reset

adb logcat -d -t 400 | grep -iE "$PKG|Resources\\\$NotFound|OutOfMemory" | tail -20
exit $FAIL
