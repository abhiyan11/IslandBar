#!/usr/bin/env bash
set -euo pipefail

if [ -x "./gradlew" ]; then
  ./gradlew assembleDebug
elif command -v gradle >/dev/null 2>&1; then
  gradle assembleDebug
else
  echo "Install Gradle or open this project in Android Studio to generate gradlew."
  exit 1
fi

echo "APK ready: app/build/outputs/apk/debug/app-debug.apk"
