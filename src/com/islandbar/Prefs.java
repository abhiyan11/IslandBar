package com.islandbar;

import android.content.Context;
import android.content.SharedPreferences;

final class Prefs {
    // Look
    static final String THEME = "theme", ACCENT = "accent", EFFECT = "effect", MOTION = "motion",
        BAR_STYLE = "barStyle", BATT_STYLE = "battStyle", ISLAND_POS = "islandPos",
        BAR_ADJ = "barAdj", SIDE_PAD = "sidePad", SIZE = "size";
    // Status bar content
    static final String SECONDS = "seconds", DATE = "date", H24 = "h24", NOTIF_ICONS = "notifIcons",
        NET_SPEED = "netSpeed", NET_LABEL = "netLabel";
    // Island
    static final String PEEKS = "peeks", CHARGING = "charging", PRIVACY = "privacy", ADAPTIVE = "adaptive", MEDIA = "media";
    // Behaviour
    static final String HIDE_FULL = "hideFull", SPLIT_SWIPE = "splitSwipe", TAP_CARD = "tapCard",
        DOUBLE_LOCK = "doubleLock", HAPTICS = "haptics", ECO = "eco", AUTO_ECO = "autoEco", KEEP_ALIVE = "keepAlive", OWN_PANEL = "ownPanel", MINIMAL = "minimal";

    static SharedPreferences get(Context c) {
        return c.getApplicationContext().getSharedPreferences("island", Context.MODE_PRIVATE);
    }
}
