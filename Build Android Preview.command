#!/bin/zsh
set -eu
cd "${0:A:h}"
project=$PWD
workspace="$project/../../work"
export JAVA_HOME=$(/usr/libexec/java_home -v 21)
export PATH="$JAVA_HOME/bin:/opt/homebrew/bin:/usr/local/bin:$PATH"

if [[ -d "$workspace/android-sdk/ndk/28.2.13676358" ]]; then
  export ANDROID_HOME="$workspace/android-sdk"
else
  export ANDROID_HOME="${ANDROID_HOME:-$HOME/Library/Android/sdk}"
fi
if [[ ! -d "$ANDROID_HOME/ndk/28.2.13676358" ]]; then
  print "Install Android NDK 28.2.13676358 in your SDK before building."
  exit 1
fi
if [[ -d "$workspace/gradle9" ]]; then
  export GRADLE_USER_HOME="$workspace/gradle9"
  export ANDROID_USER_HOME="$workspace/android-user"
else
  export GRADLE_USER_HOME="$project/.native-build/gradle"
  export ANDROID_USER_HOME="$project/.native-build/android-user"
fi
export ANDROID_SDK_ROOT="$ANDROID_HOME"
export CI=1 EXPO_NO_TELEMETRY=1 EXPO_NO_DOTENV=1
export EXPO_PUBLIC_LESSON=11 EXPO_PUBLIC_API_URL=http://127.0.0.1:8092
export FOLIO_LOCAL_PREVIEW=true
mkdir -p "$ANDROID_USER_HOME"
# Expo prebuild can regenerate android/, so retain the signing key for updates.
key="$project/mobile/android/app/debug.keystore"
key_backup="$project/.native-build/signing/debug.keystore"
mkdir -p "${key_backup:h}"
if [[ -f "$key" ]]; then
  cp -p "$key" "$key_backup"
elif [[ ! -f "$key_backup" ]]; then
  print "The existing signing key is missing. An update would lose app data."
  exit 1
fi
cd mobile
if [[ ! -x node_modules/.bin/expo ]]; then
  npm ci --cache "$project/.native-build/npm"
fi
./node_modules/.bin/expo prebuild --platform android --no-install
cp -p "$key_backup" android/app/debug.keystore
cd android
./gradlew :app:assembleRelease -PndkVersion=28.2.13676358   -PreactNativeArchitectures=arm64-v8a -Pkotlin.compiler.execution.strategy=in-process   --no-daemon --max-workers=2
apk_name=Dhan-Folio-Android-Offline-Foreign-Correction-Preview.apk
apk="$project/../$apk_name"
cp app/build/outputs/apk/release/app-release.apk "$apk.tmp"
mv "$apk.tmp" "$apk"
(cd "$project/.." && shasum -a 256 "$apk_name") > "$apk.sha256.tmp"
mv "$apk.sha256.tmp" "$apk.sha256"
print "Created $apk_name and its SHA-256 checksum beside the project folder."
