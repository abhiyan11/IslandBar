package com.islandbar;

import android.Manifest;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.provider.Settings;
import android.util.Log;

/**
 * Hides Android's own status bar icons (clock, Wi-Fi, signal, battery…) so only the pill is left,
 * using the system "icon_blacklist" setting. Needs WRITE_SECURE_SETTINGS, granted once over ADB:
 * The user's previous value is saved and restored when the option is turned off or the service stops.
 */
final class IconHider {
    static final String ADB = "adb shell pm grant com.islandbar android.permission.WRITE_SECURE_SETTINGS";
    private static final String KEY = "icon_blacklist", SAVED = "savedIconBlacklist", APPLIED = "iconsHidden";
    private static final String ICONS = "clock,wifi,mobile,battery,bluetooth,volume,zen,alarm_clock,headset,location,"
            + "hotspot,airplane,cast,vpn,rotate,nfc,data_saver,ethernet,managed_profile,speakerphone,mute,"
            + "sync_active,sync_failing,phone_signal,cell,ime,battery_saver,dnd,call_strength,wifi_calling,"
            + "volte,vowifi,hd,no_sim,network_speed,bluetooth_handsfree_battery,gps,ble_unlock_mode";

    static boolean canWrite(Context c) {
        return c.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED;
    }

    /** Applies or restores, according to the preference. Safe to call often. */
    static void sync(Context c, boolean hide) {
        if (!canWrite(c)) return;
        SharedPreferences p = Prefs.get(c);
        boolean applied = p.getBoolean(APPLIED, false);
        try {
            if (hide && !applied) {
                String cur = Settings.Secure.getString(c.getContentResolver(), KEY);
                p.edit().putString(SAVED, cur == null ? "" : cur).putBoolean(APPLIED, true).apply();
                Settings.Secure.putString(c.getContentResolver(), KEY, merge(cur));
            } else if (!hide && applied) {
                String saved = p.getString(SAVED, "");
                Settings.Secure.putString(c.getContentResolver(), KEY, saved.isEmpty() ? null : saved);
                p.edit().putBoolean(APPLIED, false).apply();
            }
        } catch (Exception e) {
            Log.w("IslandBar", "icon_blacklist update failed", e);
        }
    }

    private static String merge(String cur) {
        if (cur == null || cur.isEmpty()) return ICONS;
        StringBuilder b = new StringBuilder(ICONS);
        for (String s : cur.split(",")) if (!s.isEmpty() && !("," + ICONS + ",").contains("," + s + ",")) b.append(',').append(s);
        return b.toString();
    }
}
