#!/usr/bin/env bash
# Runs inside the emulator-runner step: one plan, results into test-results/<device>-<plan>.
set -u
export APK="$1" DEVICE="$2" PLAN="$3"
cd "$(dirname "$0")"
adb root || true
adb wait-for-device
sleep 5
export OUT="../test-results/$DEVICE-$PLAN"
rm -rf "$OUT"
timeout 2400 python3 run.py "$PLAN" || echo "plan $PLAN ended with $?"
exit 0
