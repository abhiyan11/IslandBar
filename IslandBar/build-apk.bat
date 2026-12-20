@echo off
if exist gradlew.bat (
  call gradlew.bat assembleDebug
) else (
  where gradle >nul 2>nul
  if errorlevel 1 (
    echo Install Gradle or open this project in Android Studio to generate gradlew.bat.
    exit /b 1
  )
  call gradle assembleDebug
)
echo APK ready: app\build\outputs\apk\debug\app-debug.apk
