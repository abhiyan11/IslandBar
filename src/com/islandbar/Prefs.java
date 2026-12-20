package com.islandbar;

import android.content.Context;
import android.content.SharedPreferences;

final class Prefs {
    static final String THEME = "theme", EFFECT = "effect", MOTION = "motion", AUTO_HIDE = "autoHide",
        SIZE = "size", PILL_H = "pillH", IDLE_W = "idleW", Y_OFF = "yOff", X_OFF = "xOff",
        CHARGING = "charging", PEEKS = "peeks", PRIVACY = "privacy", ADAPTIVE = "adaptive",
        HIDE_FULL = "hideFull", HIDE_LAND = "hideLand", HAPTICS = "haptics", H24 = "h24",
        ECO = "eco", AUTO_ECO = "autoEco", SWIPE_SHADE = "swipeShade", ENABLED = "enabled";

    static SharedPreferences get(Context c) {
        return c.getApplicationContext().getSharedPreferences("island", Context.MODE_PRIVATE);
    }
}
