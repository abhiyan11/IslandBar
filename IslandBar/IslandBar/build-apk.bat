@echo off
REM Builds a debug APK. Needs JDK 17 and the Android SDK.
cd /d "%~dp0"
call gradlew.bat assembleDebug || exit /b 1
echo APK ready: app\build\outputs\apk\debug\app-debug.apk
