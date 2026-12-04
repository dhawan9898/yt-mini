#!/usr/bin/env bash
# Launch smoke test for a built APK on a running emulator: the release is only published when the
# app starts, survives a cold restart and opens a video link without crashing or freezing.
set -uo pipefail
APK="$1"
PKG=com.nexusstream.app
fail=0

adb wait-for-device
adb install -r -g "$APK" || { echo "::error::The APK did not install"; exit 1; }
adb logcat -c

check_alive() {
  local step="$1"
  if [ -z "$(adb shell pidof "$PKG" | tr -d '\r')" ]; then
    echo "::error::yt-mini is not running after: $step"
    fail=1
  fi
}

# 1. First start.
adb shell am start -W -n "$PKG/.MainActivity"
sleep 25
check_alive "first start"

# 2. Cold restart (reads the snapshots the first start saved).
adb shell am force-stop "$PKG"
sleep 2
adb shell am start -W -n "$PKG/.MainActivity"
sleep 20
check_alive "cold restart"

# 3. Open a video link (watch page and player; the network may be refused, which must not crash).
adb shell am start -W -a android.intent.action.VIEW -d "https://www.youtube.com/watch?v=jNQXAC9IVRw" "$PKG"
sleep 25
check_alive "opening a video link"

# 4. Back to the background (player keeps going in the service) and to the front again.
adb shell input keyevent KEYCODE_HOME
sleep 5
adb shell am start -W -n "$PKG/.MainActivity"
sleep 8
check_alive "going to the background and back"

adb logcat -d > smoke-logcat.txt
if grep -n -A 30 "FATAL EXCEPTION" smoke-logcat.txt | grep -q "Process: $PKG"; then
  echo "::error::yt-mini crashed during the smoke test"
  grep -n -A 40 "FATAL EXCEPTION" smoke-logcat.txt | head -80
  fail=1
fi
if grep -q "ANR in $PKG" smoke-logcat.txt; then
  echo "::error::yt-mini froze (ANR) during the smoke test"
  grep -n -A 20 "ANR in $PKG" smoke-logcat.txt | head -40
  fail=1
fi
if [ "$fail" -ne 0 ]; then exit 1; fi
echo "Smoke test passed."
