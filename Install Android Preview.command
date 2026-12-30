#!/bin/zsh
set -eu
cd "${0:A:h}"
project=$PWD
workspace="$project/../../work"
apk="$project/../Dhan-Folio-Android-Partial-Reimbursements-Preview.apk"
if [[ -x "$workspace/android-sdk/platform-tools/adb" ]]; then
  adb="$workspace/android-sdk/platform-tools/adb"
else
  adb="${ANDROID_HOME:-$HOME/Library/Android/sdk}/platform-tools/adb"
fi
if [[ ! -x "$adb" || ! -f "$apk" ]]; then
  print "Keep the preview APK beside the project folder and install Android platform tools."
  exit 1
fi
export ANDROID_USER_HOME="$project/.native-build/android-user"
mkdir -p "$ANDROID_USER_HOME"
if ! "$adb" -P 5038 get-state >/dev/null 2>&1; then
  "$adb" -P 5038 devices
  print "Connect one Android phone with USB debugging enabled and approve its USB debugging prompt."
  exit 1
fi
"$adb" -P 5038 install -r "$apk"
"$adb" -P 5038 reverse tcp:8092 tcp:8092
print "Installed the preview. Start Lesson 11 on this Mac and open Dhan Folio on the phone."
