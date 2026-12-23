#!/usr/bin/env bash
# Installs the Android SDK parts yt-mini builds with (compileSdk 35, AGP 8.7) on Linux.
set -euo pipefail
sdk="${1:?usage: install-android-sdk.sh <directory>}"
tools=commandlinetools-linux-9862592_latest.zip

if [ "$(uname -s)" != Linux ]; then
  echo "No Android SDK found. Install Android Studio or set ANDROID_HOME." >&2
  exit 1
fi

tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT
echo "Installing the Android SDK in $sdk (first build on this machine)..."
curl -fsSL --retry 3 -o "$tmp/tools.zip" "https://dl.google.com/android/repository/$tools"
unzip -q "$tmp/tools.zip" -d "$tmp"

manager="$tmp/cmdline-tools/bin/sdkmanager"
# `yes` ends with SIGPIPE once the licences are accepted, so its status is ignored.
(yes || true) | "$manager" --sdk_root="$sdk" --licenses >/dev/null
"$manager" --sdk_root="$sdk" "platform-tools" "platforms;android-35" "build-tools;34.0.0" >/dev/null
echo "Android SDK ready."
