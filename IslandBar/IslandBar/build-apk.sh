#!/usr/bin/env bash
# Builds a debug APK. Needs JDK 17 and the Android SDK (ANDROID_HOME or local.properties).
set -euo pipefail
cd "$(dirname "$0")"
chmod +x gradlew
./gradlew assembleDebug
echo "APK ready: app/build/outputs/apk/debug/app-debug.apk"
