#!/bin/zsh
set -eu
cd "${0:A:h}"
project=$PWD
workspace="$project/../../work"
apk="$project/../Dhan-Folio-Android-Offline-Foreign-Correction-Preview.apk"
checksum="$apk.sha256"
if [[ -x "$workspace/android-sdk/platform-tools/adb" ]]; then
  adb="$workspace/android-sdk/platform-tools/adb"
else
  adb="${ANDROID_HOME:-$HOME/Library/Android/sdk}/platform-tools/adb"
fi
if [[ ! -x "$adb" || ! -f "$apk" ]]; then
  print "Keep the preview APK beside the project folder and install Android platform tools."
  exit 1
fi
if [[ ! -f "$checksum" ]] || ! read -r expected_hash expected_file < "$checksum"; then
  print "The preview APK checksum is missing or unreadable. Keep the existing Dhan Folio app installed."
  exit 1
fi
actual_hash=$(shasum -a 256 "$apk" | awk '{print $1}')
if [[ "$expected_file" != "${apk:t}" || "$expected_hash" != "$actual_hash" ]]; then
  print "The preview APK does not match its checksum. Keep the existing Dhan Folio app installed."
  exit 1
fi
sdk="${ANDROID_HOME:-$HOME/Library/Android/sdk}"
if [[ -x "$workspace/android-sdk/build-tools/37.0.0/aapt" ]]; then
  sdk="$workspace/android-sdk"
fi
aapt="$sdk/build-tools/37.0.0/aapt"
apksigner="$sdk/build-tools/37.0.0/apksigner"
if [[ ! -x "$aapt" || ! -x "$apksigner" ]]; then
  print "Install Android build tools 37.0.0 to verify the preview APK before updating."
  exit 1
fi
package_line=$("$aapt" dump badging "$apk" | head -n 1)
if [[ "$package_line" != *"name='dev.dhanfolio.lesson'"* ]]; then
  print "This APK has a different application ID. Keep the existing Dhan Folio app installed."
  exit 1
fi
if ! signer=$("$apksigner" verify --print-certs "$apk" 2>&1); then
  print "The APK signature could not be verified. Keep the existing app installed."
  exit 1
fi
if [[ "$signer" != *"certificate SHA-256 digest: fac61745dc0903786fb9ede62a962b399f7348f0bb6f899b8332667591033b9c"* ]]; then
  print "This APK uses a different signing key. Keep the existing app installed."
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
