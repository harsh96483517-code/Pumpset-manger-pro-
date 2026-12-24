#!/usr/bin/env bash
# Runs on a booted *rooted* (google_apis) emulator. Usage: ci/perf_compare.sh <baseline.apk> <new.apk>
#
# Installs each build on the same emulator with the same seeded database (80 customers, 2,400 pump records,
# one pump running), then measures: cold start time, frame times while scrolling the Dashboard (dumpsys gfxinfo),
# memory (dumpsys meminfo), and CPU use while the Dashboard just sits there and while the app is in the background.
# The new build is measured in every performance mode. A CI emulator renders in software, so absolute numbers are
# far worse than on a phone: only the differences between rows are meaningful.
set -u
BASE="$1"; NEW="$2"; PKG=com.pumpset.manager; OUT=/tmp/perf; mkdir -p "$OUT"
RESULTS="$OUT/results.tsv"; : > "$RESULTS"
SEED=/tmp/seed.db
python3 ci/make_seed_db.py "$SEED" > "$OUT/seed.txt"

timeout 60 adb root >/dev/null 2>&1; sleep 4
adb shell settings put global hide_error_dialogs 1
adb shell settings put system screen_off_timeout 1800000
adb shell input keyevent KEYCODE_WAKEUP; adb shell wm dismiss-keyguard
sleep 15

pid() { adb shell pidof "$PKG" | tr -d '\r' | awk '{print $1}'; }
median() { sort -n | awk '{a[NR]=$1} END {if (NR==0) print "n/a"; else print a[int((NR+1)/2)]}'; }
cpu_ticks() { adb shell "cat /proc/$1/stat" | tr -d '\r' | awk '{print $14 + $15}'; }

install_seed() {   # fresh install, then replace the database with the seeded v1 one
  adb uninstall "$PKG" >/dev/null 2>&1
  adb install -r "$1" >/dev/null || { echo "install of $1 failed"; return 1; }
  adb shell am start -n "$PKG/.MainActivity" >/dev/null; sleep 8
  adb shell am force-stop "$PKG"
  adb push "$SEED" /data/local/tmp/seed.db >/dev/null
  local uid; uid=$(adb shell stat -c %u "/data/data/$PKG" | tr -d '\r')
  adb shell "rm -f /data/data/$PKG/databases/pumpset_manager.db-wal /data/data/$PKG/databases/pumpset_manager.db-shm /data/data/$PKG/databases/pumpset_manager.db-journal;
    cp /data/local/tmp/seed.db /data/data/$PKG/databases/pumpset_manager.db &&
    chown $uid:$uid /data/data/$PKG/databases/pumpset_manager.db && chmod 660 /data/data/$PKG/databases/pumpset_manager.db &&
    restorecon -R /data/data/$PKG/databases"
}

set_mode() {   # writes the app's own preference file: auto | high | balanced | performance
  adb shell am force-stop "$PKG"
  local uid; uid=$(adb shell stat -c %u "/data/data/$PKG" | tr -d '\r')
  adb shell "mkdir -p /data/data/$PKG/shared_prefs &&
    printf '%s' '<?xml version=\"1.0\" encoding=\"utf-8\" standalone=\"yes\" ?><map><string name=\"mode\">$1</string></map>' > /data/data/$PKG/shared_prefs/performance.xml &&
    chown $uid:$uid /data/data/$PKG/shared_prefs /data/data/$PKG/shared_prefs/performance.xml &&
    chmod 660 /data/data/$PKG/shared_prefs/performance.xml && restorecon -R /data/data/$PKG/shared_prefs"
}

measure() {   # $1 = label
  local label="$1" starts="" t
  adb shell am start -n "$PKG/.MainActivity" >/dev/null; sleep 12          # warm-up (first run after the seed also upgrades the database)
  for i in 1 2 3 4 5 6; do
    adb shell am force-stop "$PKG"; adb shell "echo 3 > /proc/sys/vm/drop_caches" 2>/dev/null; sleep 3
    t=$(adb shell am start -W -n "$PKG/.MainActivity" | tr -d '\r' | awk '/TotalTime/ {print $2}')
    starts="$starts $t"; sleep 6
  done
  local start_ms; start_ms=$(printf '%s\n' $starts | median)

  adb shell am force-stop "$PKG"; sleep 2
  adb shell am start -n "$PKG/.MainActivity" >/dev/null; sleep 14          # splash is over, Dashboard is on screen
  local P; P=$(pid)
  adb shell dumpsys gfxinfo "$PKG" reset >/dev/null
  timeout 120 adb shell 'i=0; while [ $i -lt 8 ]; do input swipe 540 1900 540 600 300; input swipe 540 600 540 1900 300; i=$((i+1)); done'
  adb shell dumpsys gfxinfo "$PKG" > "$OUT/gfx-$label.txt"
  local frames janky p50 p90 p95 p99
  frames=$(awk '/Total frames rendered:/ {print $4}' "$OUT/gfx-$label.txt" | head -1)
  janky=$(grep -m1 '^Janky frames:' "$OUT/gfx-$label.txt" | sed -E 's/.*\(([0-9.]+)%\).*/\1/')
  p50=$(awk '/^50th percentile:/ {gsub("ms","",$3); print $3}' "$OUT/gfx-$label.txt" | head -1)
  p90=$(awk '/^90th percentile:/ {gsub("ms","",$3); print $3}' "$OUT/gfx-$label.txt" | head -1)
  p95=$(awk '/^95th percentile:/ {gsub("ms","",$3); print $3}' "$OUT/gfx-$label.txt" | head -1)
  p99=$(awk '/^99th percentile:/ {gsub("ms","",$3); print $3}' "$OUT/gfx-$label.txt" | head -1)

  adb shell dumpsys meminfo "$PKG" > "$OUT/mem-$label.txt"
  local pss gfxmem
  pss=$(awk '/TOTAL PSS:/ {print $3; exit} /^ *TOTAL +[0-9]/ {print $2; exit}' "$OUT/mem-$label.txt")
  gfxmem=$(awk '/^ *Graphics:/ {print $2; exit}' "$OUT/mem-$label.txt")

  sleep 3; P=$(pid)
  local a b; a=$(cpu_ticks "$P"); sleep 20; b=$(cpu_ticks "$P")
  local fg_cpu; fg_cpu=$(awk -v a="$a" -v b="$b" 'BEGIN {printf "%.1f", (b-a)/20}')   # 100 ticks/s -> percent of one core
  adb shell input keyevent KEYCODE_HOME; sleep 4
  a=$(cpu_ticks "$P"); sleep 30; b=$(cpu_ticks "$P")
  local bg_cpu; bg_cpu=$(awk -v a="$a" -v b="$b" 'BEGIN {printf "%.2f", (b-a)/30}')
  adb shell am force-stop "$PKG"

  printf '%s\t%s\t%s\t%s\t%s\t%s\t%s\t%s\t%s\t%s\t%s\t%s\n' "$label" "$start_ms" "$frames" "$janky" "$p50" "$p90" "$p95" "$p99" "$pss" "$gfxmem" "$fg_cpu" "$bg_cpu" | tee -a "$RESULTS"
}

# The first measurement on a cold emulator is slower (page cache, JIT), so the previous release is measured both first
# and last: if the two "before" rows differ, the difference is the size of the noise.
install_seed "$BASE" && measure "before (previous release)"
if install_seed "$NEW"; then
  for mode in high balanced performance auto; do
    set_mode "$mode"; measure "after, $mode"
  done
fi
install_seed "$BASE" && measure "before again (previous release, measured last)"

{
  echo "## Before / after on the same emulator and the same data"
  echo
  echo "Seed: $(tr '\n' ' ' < "$OUT/seed.txt")"
  echo
  echo "| build | cold start (ms, median of 6) | frames | janky % | p50 / p90 / p95 / p99 frame (ms) | memory PSS (MB) | graphics mem (MB) | idle CPU on screen (% of 1 core) | CPU in background (% of 1 core) |"
  echo "|---|---|---|---|---|---|---|---|---|"
  awk -F'\t' '{printf "| %s | %s | %s | %s | %s / %s / %s / %s | %.0f | %.0f | %s | %s |\n", $1,$2,$3,$4,$5,$6,$7,$8,$9/1024,$10/1024,$11,$12}' "$RESULTS"
  echo
  echo "_The CI emulator renders in software, so absolute numbers are much worse than on a phone; compare rows, not absolute values._"
} | tee "$OUT/summary.md" | tee -a "${GITHUB_STEP_SUMMARY:-/dev/null}"
[ "$(wc -l < "$RESULTS")" -ge 2 ]
