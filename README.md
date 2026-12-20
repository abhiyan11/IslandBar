# AQUA: Liquid Glass Island for Android

A small liquid-glass capsule at the top centre of the screen. It stays hidden (or shows a tiny orb) while nothing is happening, then flows open for music, messages, charging, calls, timers and volume. Tap it for a frosted media card. Native Android, plain Java, no libraries, under 100 KB. Tuned for phones without a notch, such as the Redmi K20 Pro.

<p align="center"><img src="docs/states.png" width="49%"> <img src="docs/expanded.png" width="49%"></p>

## ⬇️ Download

**[Download AQUA.apk](https://github.com/abhiyan11/IslandBar/releases/latest/download/AQUA.apk)** (Android 9 or newer)

> Coming from IslandBar 4.0 or older? Uninstall it first: AQUA is signed with a new key.

### Setup
1. Install the APK and open **AQUA**.
2. Follow the **Setup** list in the app:
   - **Island overlay**: Accessibility → Downloaded apps → AQUA → On
   - **Music & notifications**: notification access
   - **Keep running**: ignore battery optimisation
   - **Xiaomi / MIUI**: Autostart → AQUA on, App battery saver → No restrictions, and lock AQUA in Recents
3. Android 13+: if a switch is greyed out, open **App info → ⋮ → Allow restricted settings**.

## What it shows
| State | On the island |
|---|---|
| Music | Iridescent orb (album art when available) and a glass equaliser that follows your actual music |
| New song | Title and artist for a few seconds |
| Notification | App icon, count badge and a short preview. Tap to open, or swipe it away |
| Charging | Liquid fill rising to your battery level, "Fully charged" at 100%, red on low battery |
| Volume | Glass slider with percentage |
| Calls | Incoming and ongoing calls with duration. Tap to return to the call |
| Clock | Timer, stopwatch and alarm from your Clock app |
| Microphone | Orange wave while an app is listening |

Priority: calls → alarms → volume → messages → charging → timers → music.

## Gestures
Tap: open the media card or the message · Swipe down: expand · Swipe up: collapse · Swipe sideways: dismiss · Double tap music: play/pause or next track · Long-press: settings

## Make it yours
Light glass, dark glass or AMOLED · 5 colour palettes (Aqua, Ocean, Sunset, Mint, Pearl) or colours from the album art · glass opacity, border glow · bubble count and size · width, height, position and roundness · glass bars or liquid wave equaliser · animation speed · choose which apps can notify · message privacy on the lock screen · haptics and sounds · reset to defaults.

## Battery
AQUA does nothing while idle: no timers, no polling, and its window shrinks to 1 pixel. It only draws while something moves, caps animation at 30 fps, stops completely with the screen off, and switches to **battery saver mode** (no looping motion) below 20 % or with Android's battery saver on. **Reduced motion** is also available.

## Optional: hide Android's own icons
Run once from a computer, then turn on **Hide Android's icons** in AQUA (turn it off again before uninstalling):
```
adb shell pm grant com.islandbar android.permission.WRITE_SECURE_SETTINGS
```

## Privacy
AQUA reads no screen content and sends no data anywhere; it has no internet permission. The microphone permission is only used by Android's audio visualiser to animate the equaliser: nothing is recorded.

## Build from source
Needs JDK 17 and Android SDK build-tools 35 and platform 35 (no Gradle):
```
ANDROID_HOME=/path/to/sdk JAVA_HOME=/path/to/jdk ./build.sh
```
