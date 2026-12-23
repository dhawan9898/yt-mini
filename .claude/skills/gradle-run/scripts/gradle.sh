#!/usr/bin/env bash
# Runs a Gradle task and prints only what matters: one line on success, the errors on failure.
set -uo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
root="$(git -C "$here" rev-parse --show-toplevel)" || exit 1
cd "$root" || exit 1

if [ $# -eq 0 ]; then
  echo "usage: gradle.sh <task> [options]" >&2
  exit 2
fi

# Use the machine's Android SDK, or install one.
sdk="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
if [ -z "$sdk" ] && ! grep -qs '^sdk\.dir=' local.properties; then
  for dir in "$HOME/Library/Android/sdk" "$HOME/Android/Sdk"; do
    [ -d "$dir/platforms" ] && sdk="$dir" && break
  done
  if [ -z "$sdk" ]; then
    "$here/install-android-sdk.sh" "$HOME/Android/Sdk" >&2 || exit 1
    sdk="$HOME/Android/Sdk"
  fi
fi
[ -n "$sdk" ] && export ANDROID_HOME="$sdk"

mirror=()
[ "${CLAUDE_CODE_REMOTE:-}" = true ] && mirror=(--init-script "$here/maven-mirror.init.gradle")

log="$(mktemp "${TMPDIR:-/tmp}/gradle-run.XXXXXX")"
start=$SECONDS
./gradlew ${mirror[@]+"${mirror[@]}"} "$@" --console=plain >"$log" 2>&1
status=$?
took=$((SECONDS - start))

if [ $status -eq 0 ]; then
  echo "PASSED in ${took}s: $*  (log: $log)"
else
  echo "FAILED in ${took}s: $*  (log: $log)"
  if grep -qE 'Could not (GET|HEAD) ' "$log"; then
    # One blocked or busy server fails dozens of libraries: name each server once.
    echo "Libraries could not be downloaded:"
    grep -oE "Could not (GET|HEAD) '[^']+'\.( Received status code [0-9]+)?" "$log" \
      | sed -E "s#.*'https?://([^/']+)[^']*'\.#  \1#" | sort | uniq -c | sort -rn | head -n 5
  else
    # Compiler errors, failed tests with their cause, and Gradle's own explanation.
    grep -E -A2 '^e: |^error:| FAILED$|^\* What went wrong:' "$log" \
      | grep -vE '^--$|^[[:space:]]*$|^Picked up |^FAILURE: ' | awk '!seen[$0]++' | cut -c1-300 | head -n 60
  fi
fi
exit $status
