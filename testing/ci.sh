#!/usr/bin/env bash
# Runs inside the emulator-runner step: one plan, results into test-results/<device>-<plan>.
set -u
export APK="$1" DEVICE="$2"
cd "$(dirname "$0")"
for plan in $(cat plan.txt | grep "^$DEVICE:" | cut -d: -f2); do
  export OUT="../test-results/$DEVICE-$plan"
  rm -rf "$OUT"
  timeout 2400 python3 run.py "$plan" || echo "plan $plan ended with $?"
done
exit 0
