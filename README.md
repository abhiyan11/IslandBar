# AQUA: Liquid Glass Island for Android

A small liquid-glass capsule floating just below the top of the screen. Smoked dark glass with a neon edge by default (light glass and AMOLED too). It stays hidden while nothing is happening, then flows open for music, messages, charging, calls, timers, volume, earbuds, ringer mode and the flashlight. Tap it for a glass media card. Native Android, plain Java, no libraries, under 100 KB. Tuned for phones without a notch, such as the Redmi K20 Pro.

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
| Flashlight | Yellow orb while the torch is on. Tap to turn it off |
| Silent / vibrate | When you switch the ringer mode |
| Earbuds | "Connected" with the device name when headphones connect |

Priority: calls → alarms → ringer → volume → messages → charging → earbuds → timers → music → microphone → flashlight.

## Animations
Liquid "jelly" morph between states · light sweep and accent halo when something new arrives · content slides in as it changes · touch ripple · song-progress ring around the album orb · liquid charging fill · spinning iridescent orb and live equaliser. All animation stops in battery saver and reduced-motion modes.

## Gestures
Tap: open the media card or the message · Swipe down: expand · Swipe up: collapse · Swipe sideways on music: next / previous track · Swipe sideways on anything else: dismiss · Double tap music: play/pause or next track · Long-press: settings

## Make it yours
Dark glass (default), AMOLED or light glass · 12 colour themes (Aqua, Ocean, Sunset, Mint, Pearl, Neon, Aurora, Ember, Gold, Crimson, Cyber, Graphite) or colours from the album art · glass opacity, neon edge glow · width, height, gap from the top, left/right position and roundness · glass bars or liquid wave equaliser · animation speed · choose which apps can notify · message privacy on the lock screen · haptics and sounds · reset to defaults.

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
