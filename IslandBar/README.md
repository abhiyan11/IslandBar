# IslandBar (Android · Kotlin · Jetpack Compose)

A minimalistic Dynamic-Island-style status pill and custom status bar replacement.

## Quick Setup
1. Unzip and open the folder in **Android Studio Ladybug** (or newer).
2. Let Gradle sync (uses AGP 8.7.3, Kotlin 2.1.0, Compose BOM 2024.12.01, CameraX 1.4.1, Haze 1.3.1).
3. Run on a physical device or emulator running **Android 8.0+ (API 26+)**.
   - Real frosted-glass backdrop blur via Haze activates automatically on **Android 12+ (API 31+)**.
   - Older versions use the smooth translucent fallback fill.

## Permissions
- `CAMERA` — requested when opening the live CameraX preview.
- `ACCESS_FINE_LOCATION` / `ACCESS_COARSE_LOCATION` — requested when starting LocationManager updates.
- `RECORD_AUDIO` — requested when enabling the live microphone amplitude monitor.
- `ACCESS_NETWORK_STATE` — used by ConnectivityManager.registerDefaultNetworkCallback.

## Themes
Switch anytime between **Glass**, **Obsidian**, **Frost** (light mode with automatic dark ink), **Midnight**, **Moss**, and **Amber**. Preferences persist in SharedPreferences via `ThemeStore`.

## Building an Installable APK
- **Option 1 (No Android Studio — GitHub Actions)**: Push this unzipped folder to a GitHub repo. The included `.github/workflows/build-apk.yml` workflow runs automatically and publishes `IslandBar-debug.apk` under **Actions → Artifacts**.
- **Option 2 (Local)**: Open in Android Studio and click **Build → Build Bundle(s) / APK(s) → Build APK(s)**, or run `./build-apk.sh` (macOS/Linux) / `build-apk.bat` (Windows).
