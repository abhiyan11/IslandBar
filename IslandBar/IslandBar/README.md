# IslandBar

A minimal, Dynamic-Island-style status pill and custom status bar for Android.
Kotlin + Jetpack Compose. minSdk 24, compile/target SDK 35.

## Features
- System status bar hidden (swipe to peek); edge-to-edge with `SHORT_EDGES` cutout mode.
- Custom status bar: minute-accurate clock (12/24 h), live Wi-Fi/cellular/offline icon, battery % and an animated battery glyph (green charging, red ≤ 20 %).
- Dark-glass pill (160 × 36 dp) that springs down when the camera, mic or location starts, then hides after 3 s. Real backdrop blur on Android 12+ through Haze; translucent fill on older versions.
- Real usage tracking: a CameraX preview, AudioRecord for the mic with a live level meter, and LocationManager (GPS + network).
- Name login, light/dark theme with a 500 ms cross-fade, springy press feedback throughout.

## Battery design
- Nothing animates while idle: every animation is triggered by an event (tap, sensor change, minute tick).
- Clock sleeps until the next minute boundary; network and battery use system callbacks, not polling.
- All monitors stop when the app is in the background (`collectAsStateWithLifecycle`).
- Mic and GPS are stopped on `ON_STOP`; the camera is lifecycle-bound.
- GPS is throttled to 5 s / 10 m; the mic samples at 16 kHz and its UI level is quantised to cut recompositions.
- The pill and its blur are not composed at all while hidden.
- Dark theme by default (cheaper on OLED screens).

## Build
- **Download**: every push to `main` builds the APK and publishes it under **Releases → latest** (`IslandBar.apk`). Open it on your phone and install (allow "install unknown apps").
- **GitHub Actions**: the APKs are also attached to each run under **Actions → run → Artifacts**.
- **Local**: `./build-apk.sh` (macOS/Linux) or `build-apk.bat` (Windows). Needs JDK 17 and the Android SDK.
  Output: `app/build/outputs/apk/debug/app-debug.apk`.

Stack: AGP 8.7.3 · Gradle 8.10.2 · Kotlin 2.1.0 · Compose BOM 2024.12.01 · CameraX 1.4.1 · Haze 1.3.1.

Replace `app/src/main/res/drawable/ic_app_logo.xml` with your own logo.

Note: an app can only hide the status bar inside its own window.
