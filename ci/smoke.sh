#!/usr/bin/env bash
# Runs on a booted emulator (see .github/workflows/build.yml). Usage: ci/smoke.sh <apk>
set -u
APK="$1"; PKG=com.pumpset.manager; SHOTS=/tmp/shots; mkdir -p "$SHOTS"
FAIL=0

adb install -r "$APK" || { echo "install failed"; exit 1; }
adb shell settings put global window_animation_scale 0
adb shell settings put global transition_animation_scale 0
adb shell settings put global animator_duration_scale 0

# phone, small phone, tablet
for profile in "phone:1080x2400:420" "small:720x1280:320" "tablet:1600x2560:320"; do
  IFS=: read -r name size density <<<"$profile"
  adb shell wm size "$size"; adb shell wm density "$density"
  adb shell am force-stop "$PKG"; adb logcat -c
  python3 ci/ui_walk.py "$name-$size" "$SHOTS" || FAIL=1
done
adb shell wm size reset; adb shell wm density reset

# random input for crashes / ANRs
adb shell am force-stop "$PKG"; adb logcat -c
adb shell am start -n "$PKG/.MainActivity"; sleep 8
adb shell monkey -p "$PKG" --throttle 120 --monitor-native-crashes -s 42 400 | tail -5 | tee /tmp/monkey.txt
grep -q "Monkey finished" /tmp/monkey.txt || { echo "monkey did not finish cleanly"; FAIL=1; }
if adb logcat -d | grep -E "FATAL EXCEPTION|ANR in $PKG"; then echo "crash during monkey run"; FAIL=1; fi
adb shell pidof "$PKG" >/dev/null || { echo "process not alive after monkey"; FAIL=1; }

adb logcat -d -t 400 | grep -iE "$PKG|Resources\\\$NotFound|OutOfMemory" | tail -20
exit $FAIL
