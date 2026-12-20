# IslandBar

A living, glass "island" that sits around your phone's camera hole and morphs to show what is happening: music, notifications, timers, charging and privacy indicators. Native Android, plain Java, no libraries, ~54 KB.

## ⬇️ Download

**[Download IslandBar.apk](https://github.com/abhiyan11/IslandBar/releases/latest/download/IslandBar.apk)** (Android 9 or newer)

### Install
1. Open the APK on your phone and allow installing from unknown sources.
2. Open IslandBar and switch on **Island overlay** (Accessibility) and **Media & notifications** (Notification access).
3. Android 13+: if those switches are greyed out, open **App info → ⋮ → Allow restricted settings**, then turn them on.

## Features
- **8 themes**: Glass, Obsidian, Frost, Midnight, Moss, Amber, Neon, Sakura
- **7 glass effects**: Glass, Crystal, Freeze, Liquid, Shimmer, Aurora, Ripple
- **Spring motion**: Bouncy, Snappy or Gentle morphing between states
- **Music**: spinning cover art, live equalizer, progress line; expanded player with play/pause, skip and drag-to-seek; accent colour taken from the album art
- **Control card**: clock, battery ring, torch, timer, screenshot, lock screen, settings
- **Notification peeks**, **charging animation**, **low-battery alert**, **timer countdown** with vibration
- **Privacy dots**: green for camera, orange for microphone
- **Gestures**: tap / swipe down to expand, swipe down again for the notification shade, swipe up to dismiss, long-press to open the playing app
- **Fit to your phone**: size, height, idle width and position sliders; auto-centres on the camera cutout
- Hides in fullscreen and landscape

## Battery
The island draws nothing while nothing changes. Looping effects are throttled (equalizer ~24 fps), everything stops when the screen is off, and **Eco mode** (automatic below 20%) turns all looping effects off.

## Build
Needs JDK 17 and Android SDK `platforms;android-35` + `build-tools;35.0.0`. No Gradle:

```bash
ANDROID_HOME=/path/to/sdk ./build.sh
```

The script runs aapt2 → javac → d8 → zipalign → apksigner and writes `IslandBar.apk`. It creates a signing key on first run if none exists (`ISLANDBAR_KEYSTORE` to choose one).

## How it works
Android does not let normal apps replace the system status bar, so IslandBar draws over it with an accessibility overlay (`IslandService`). Media and notifications come from a notification listener (`MediaListener`). It reads no screen content and sends no data anywhere.
