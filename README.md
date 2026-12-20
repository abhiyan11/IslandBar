# IslandBar

A complete replacement for Android's status bar and notification shade. Clean, minimal and animated, with a live "island" for music, timers, charging and messages. Native Android, plain Java, no libraries, ~80 KB. Tuned for phones without a notch, such as the Redmi K20 Pro.

## ⬇️ Download

**[Download IslandBar.apk](https://github.com/abhiyan11/IslandBar/releases/latest/download/IslandBar.apk)** (Android 9 or newer)

### Setup
1. Install the APK and open IslandBar.
2. Follow the **Setup** list in the app:
   - **Status bar overlay**: Accessibility → Downloaded apps → IslandBar → On
   - **Music & notifications**: notification access
   - **Never close it**: ignore battery optimisation
   - **Xiaomi / MIUI**: Autostart → IslandBar on, and App battery saver → No restrictions. Lock IslandBar in Recents.
3. Android 13+: if a switch is greyed out, open **App info → ⋮ → Allow restricted settings**.

## What you get
**Orb pill (default)**: the top of the screen is just one glass pill. A glowing orb (album art while music plays), a progress line (song progress, or battery level), and five neon dots. The dots dance to your actual music, and turn into an orange voice wave while an app uses the microphone (green while the camera is in use). Turn off "Orb pill only" in settings for the full status bar below.

**Glass bubble panel**: swipe down or tap the pill. Futuristic glass sheet with glowing bubble toggles (Wi-Fi, Bluetooth, Torch, Focus, Timer, Screenshot, Lock, Settings), music, volume and notifications.

**Status bar**: clock (optional seconds and date, with a rolling-digit animation), notification icons, Wi-Fi, signal with 4G/5G, battery (4 styles, charging and power-saver colours), Bluetooth, headphones, alarm, Do Not Disturb, silent/vibrate, VPN, airplane mode, privacy dots for camera and mic, optional network speed. Icons slide in and out when they change.

**IslandBar panel** (replaces Android's notification shade): swipe down or tap the bar.
- Notifications: tap to open, swipe sideways to dismiss, Clear all
- Music player, 8 quick tiles (Wi-Fi, Bluetooth, Torch, Focus, Timer, Screenshot, Lock, Settings) and a volume slider
- Hides notification contents while the phone is locked

**Island**: music pill with spinning cover art and equaliser, timer countdown, charging animation, low-battery alert, notification banners. Tap the island for the island card with seek bar and controls.

**Look**: 8 themes (Obsidian, Glass, Frost, Midnight, Moss, Amber, Neon, Sakura) with animated cross-fades, 9 accents or colour from the album art, 3 bar styles, 7 island effects, Bouncy / Snappy / Gentle motion, adjustable bar height, margins and island size.

**Behaviour**: hides in fullscreen video and games; double-tap to lock (optional); haptics.

## Battery
Everything is event driven: the bar redraws only when something changes, plus once a minute for the clock. Looping effects are throttled, everything stops when the screen is off, and **Eco mode** (automatic below 20%) turns all looping effects off.

## Always running
IslandBar runs as an accessibility service, which Android restarts after reboots. A silent keep-alive notification stops MIUI from closing it. You can hide that notification by long-pressing it in Android's shade and turning it off; the bar keeps running.

## Limits
Without root, no app can uninstall Android's own status bar. IslandBar covers it completely and replaces the shade, so you only ever see IslandBar. Android's panel is still one tap away ("Android panel" at the bottom of the IslandBar panel) for things like brightness.

## Build
Needs JDK 17 and Android SDK `platforms;android-35` + `build-tools;35.0.0`. No Gradle:

```bash
ANDROID_HOME=/path/to/sdk ./build.sh
```
