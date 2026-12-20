# Preserve CameraX reflective APIs
-keep class androidx.camera.** { *; }
-dontwarn androidx.camera.**

# Preserve Haze RenderEffect classes
-keep class dev.chrisbanes.haze.** { *; }
