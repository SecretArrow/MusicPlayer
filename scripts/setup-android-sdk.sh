#!/usr/bin/env bash
# Setup minimal Android SDK for local compile verification.
set -euo pipefail
SDK=/home/z/android-sdk
mkdir -p "$SDK/cmdline-tools"
if [ ! -d "$SDK/cmdline-tools/latest" ]; then
  cd /tmp
  rm -rf cmdsdk && mkdir cmdsdk && cd cmdsdk
  curl -s -o cmdtools.zip https://dl.google.com/android/repository/commandlinetools-linux-11076708_latest.zip
  unzip -q cmdtools.zip
  mv cmdline-tools "$SDK/cmdline-tools/latest"
fi
export ANDROID_HOME="$SDK"
yes | "$SDK/cmdline-tools/latest/bin/sdkmanager" --licenses >/dev/null 2>&1 || true
"$SDK/cmdline-tools/latest/bin/sdkmanager" "platform-tools" "platforms;android-35" "build-tools;35.0.0" >/dev/null
echo "SDK ready at $SDK"
