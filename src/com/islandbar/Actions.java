package com.islandbar;

import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.os.Build;
import android.provider.Settings;
import android.util.Log;

/** Quick actions shared by the island card and the panel. */
final class Actions {
    private static final String TAG = "IslandBar";

    static void toggleTorch(Context ctx) {
        try {
            CameraManager cm = ctx.getSystemService(CameraManager.class);
            for (String id : cm.getCameraIdList()) {
                CameraCharacteristics ch = cm.getCameraCharacteristics(id);
                Boolean fl = ch.get(CameraCharacteristics.FLASH_INFO_AVAILABLE);
                Integer face = ch.get(CameraCharacteristics.LENS_FACING);
                if (Boolean.TRUE.equals(fl) && face != null && face == CameraCharacteristics.LENS_FACING_BACK) {
                    cm.setTorchMode(id, !IslandState.torch);
                    IslandState.torch = !IslandState.torch;
                    break;
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "torch toggle failed", e);
        }
        IslandState.changed();
    }

    /** Toggles Do Not Disturb. Returns false (and the caller should open settings) if access is missing. */
    static boolean toggleDnd(Context ctx) {
        NotificationManager nm = ctx.getSystemService(NotificationManager.class);
        if (nm == null || !nm.isNotificationPolicyAccessGranted()) return false;
        boolean on = nm.getCurrentInterruptionFilter() != NotificationManager.INTERRUPTION_FILTER_ALL;
        nm.setInterruptionFilter(on ? NotificationManager.INTERRUPTION_FILTER_ALL : NotificationManager.INTERRUPTION_FILTER_PRIORITY);
        IslandState.dnd = !on;
        IslandState.changed();
        return true;
    }

    static Intent wifiPanel() {
        return new Intent(Build.VERSION.SDK_INT >= 29 ? Settings.Panel.ACTION_INTERNET_CONNECTIVITY : Settings.ACTION_WIFI_SETTINGS);
    }

    static Intent dndSettings() { return new Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS); }
}
