#!/usr/bin/env bash
# Runs on a booted emulator (see .github/workflows/build.yml): the Android instrumented tests
# (database upgrade, stress, backup/restore, PDF/CSV export, read/write timings).
set -u
chmod +x ./gradlew
adb logcat -c
./gradlew connectedDebugAndroidTest -Pabis=x86_64 --stacktrace
RC=$?
mkdir -p /tmp/instrumented
adb logcat -d -v raw -s PUMPPERF:I | tee /tmp/instrumented/pumpperf.txt
exit $RC
