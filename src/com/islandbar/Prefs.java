package com.islandbar;

import android.content.Context;
import android.content.SharedPreferences;

/** AQUA settings. Every key has its default here, so "Reset" just clears the file. */
final class Prefs {
    static final String FILE = "aqua";

    // Appearance
    static final String THEME = "theme";           // 0 light glass, 1 dark glass, 2 AMOLED
    static final String PALETTE = "palette";       // Glass.PALETTE_NAMES
    static final String ADAPTIVE = "adaptive";     // colours from album art
    static final String GLASS = "glass";           // 0..100 surface opacity
    static final String GLOW = "glow";             // 0..100 border / glow intensity
    static final String BUBBLES = "bubbles";       // 0..8 floating bubbles
    static final String BUBBLE_SIZE = "bubbleSize";// 50..150 %
    static final String WIDTH = "width";           // 70..140 %
    static final String HEIGHT = "height";         // -6..+10 dp
    static final String Y_OFF = "yOff";            // 0..40 dp below the top
    static final String X_OFF = "xOff";            // -60..+60 dp from centre
    static final String RADIUS = "radius";         // 30..100 % of a full capsule
    static final String SPEED = "speed";           // 0 gentle, 1 normal, 2 brisk
    static final String EQ = "eq";                 // 0 glass bars, 1 liquid wave
    static final String IDLE = "idle";             // 0 hidden, 1 tiny orb

    // Content
    static final String MEDIA = "media", CONTROLS = "controls", SONG_TITLE = "songTitle", DEVICE = "device";
    static final String NOTIFS = "notifs", PREVIEW = "preview";  // preview: 0 show, 1 hide when locked, 2 always hide
    static final String BLOCKED = "blockedApps";
    static final String CHARGING = "charging", VOLUME = "volume", CALLS = "calls", CLOCK = "clock", MIC = "mic";

    // Behaviour
    static final String HAPTICS = "haptics", SOUNDS = "sounds", SAVER = "saver", AUTO_SAVER = "autoSaver";
    static final String REDUCED = "reducedMotion", HIDE_FULL = "hideFull", DOUBLE_TAP = "doubleTap"; // 0 off, 1 play/pause, 2 next
    static final String KEEP_ALIVE = "keepAlive", HIDE_ICONS = "hideIcons", ENABLED = "enabled";

    static SharedPreferences get(Context c) { return c.getSharedPreferences(FILE, Context.MODE_PRIVATE); }

    /** Restores the default look and behaviour (keeps the app selection and setup state). */
    static void reset(Context c) {
        SharedPreferences p = get(c);
        java.util.Set<String> blocked = p.getStringSet(BLOCKED, null);
        boolean icons = p.getBoolean("iconsHidden", false);
        String saved = p.getString("savedIconBlacklist", null);
        SharedPreferences.Editor e = p.edit().clear();
        if (blocked != null) e.putStringSet(BLOCKED, blocked);
        if (icons) e.putBoolean("iconsHidden", true).putString("savedIconBlacklist", saved).putBoolean(HIDE_ICONS, true);
        e.apply();
    }
}
