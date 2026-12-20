package com.islandbar;

import android.accessibilityservice.AccessibilityService;
import android.app.ActivityOptions;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.hardware.camera2.CameraManager;
import android.media.AudioManager;
import android.media.AudioRecordingConfiguration;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Bundle;
import android.view.DisplayCutout;
import android.view.Gravity;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Hosts the island in an accessibility overlay, which is allowed to sit on top of the status bar. */
public class IslandService extends AccessibilityService implements IslandView.Host,
        SharedPreferences.OnSharedPreferenceChangeListener {

    static IslandService instance;

    private WindowManager wm;
    private IslandView view;
    private WindowManager.LayoutParams lp;
    private SharedPreferences prefs;
    private CameraManager cameraManager;
    private AudioManager audio;
    private final Set<String> camsInUse = new HashSet<>();
    private int lastLevel = -1;
    private boolean lowWarned;

    private final BroadcastReceiver rx = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            String a = i.getAction();
            if (a == null) return;
            switch (a) {
                case Intent.ACTION_SCREEN_OFF: if (view != null) view.setScreenOn(false); break;
                case Intent.ACTION_SCREEN_ON: if (view != null) view.setScreenOn(true); break;
                case Intent.ACTION_BATTERY_CHANGED: onBattery(i); break;
            }
        }
    };

    private final CameraManager.AvailabilityCallback camCb = new CameraManager.AvailabilityCallback() {
        @Override public void onCameraAvailable(String id) { camsInUse.remove(id); setCam(); }
        @Override public void onCameraUnavailable(String id) { camsInUse.add(id); setCam(); }
    };

    private final CameraManager.TorchCallback torchCb = new CameraManager.TorchCallback() {
        @Override public void onTorchModeChanged(String id, boolean enabled) {
            if (IslandState.torch != enabled) { IslandState.torch = enabled; IslandState.changed(); }
        }
    };

    private final AudioManager.AudioRecordingCallback micCb = new AudioManager.AudioRecordingCallback() {
        @Override public void onRecordingConfigChanged(List<AudioRecordingConfiguration> configs) {
            boolean m = configs != null && !configs.isEmpty();
            if (m != IslandState.mic) { IslandState.mic = m; IslandState.changed(); }
        }
    };

    private void setCam() {
        boolean c = !camsInUse.isEmpty() && !IslandState.torch;
        if (c != IslandState.camera) { IslandState.camera = c; IslandState.changed(); }
    }

    private void onBattery(Intent i) {
        int level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1), scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
        int status = i.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
        boolean ch = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL;
        int pct = level < 0 ? -1 : Math.round(level * 100f / Math.max(1, scale));
        boolean wasCharging = IslandState.charging;
        boolean first = lastLevel == -1;
        IslandState.battery = pct;
        IslandState.charging = ch;
        if (!first && ch && !wasCharging && prefs.getBoolean(Prefs.CHARGING, true)) {
            IslandState.alert(1, "Charging", null, 3500);
        } else if (!first && !ch && wasCharging && prefs.getBoolean(Prefs.CHARGING, true)) {
            IslandState.alert(4, "Unplugged", pct + "%", 2200);
        }
        if (ch || pct > 20) lowWarned = false;
        if (!ch && pct >= 0 && pct <= 15 && !lowWarned && !first) {
            lowWarned = true;
            IslandState.alert(2, "Battery low", null, 4500);
        }
        if (pct != lastLevel || ch != wasCharging) IslandState.changed();
        lastLevel = pct;
    }

    @Override protected void onServiceConnected() {
        instance = this;
        prefs = Prefs.get(this);
        prefs.registerOnSharedPreferenceChangeListener(this);
        wm = getSystemService(WindowManager.class);

        view = new IslandView(this, false, this);
        lp = new WindowManager.LayoutParams(1, 1,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
                        | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        lp.layoutInDisplayCutoutMode = Build.VERSION.SDK_INT >= 30
                ? WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                : WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        lp.setTitle("IslandBar");
        lp.windowAnimations = 0;
        position();
        wm.addView(view, lp);

        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_SCREEN_ON);
        f.addAction(Intent.ACTION_SCREEN_OFF);
        f.addAction(Intent.ACTION_BATTERY_CHANGED);
        registerReceiver(rx, f);

        cameraManager = getSystemService(CameraManager.class);
        try {
            cameraManager.registerAvailabilityCallback(camCb, IslandState.H);
            cameraManager.registerTorchCallback(torchCb, IslandState.H);
        } catch (Exception ignored) { }
        audio = getSystemService(AudioManager.class);
        try {
            audio.registerAudioRecordingCallback(micCb, IslandState.H);
            micCb.onRecordingConfigChanged(audio.getActiveRecordingConfigurations());
        } catch (Exception ignored) { }

        IslandState.alert(4, "IslandBar is on", "✓", 2200);
    }

    /** Centres the pill on the camera cutout when there is one, else on the status bar. */
    private void position() {
        float dp = getResources().getDisplayMetrics().density;
        int screenW = getResources().getDisplayMetrics().widthPixels;
        float pillH = prefs.getInt(Prefs.PILL_H, 34) * dp * prefs.getInt(Prefs.SIZE, 100) / 100f;
        int centerX = screenW / 2;
        float centerY = -1;
        if (Build.VERSION.SDK_INT >= 30) {
            try {
                DisplayCutout dc = wm.getCurrentWindowMetrics().getWindowInsets().getDisplayCutout();
                if (dc != null) for (Rect r : dc.getBoundingRects()) {
                    if (r.top <= 0 && r.height() > 0 && r.width() < screenW / 2) {
                        centerX = r.centerX();
                        centerY = r.exactCenterY();
                        break;
                    }
                }
            } catch (Exception ignored) { }
        }
        if (centerY < 0) {
            int id = getResources().getIdentifier("status_bar_height", "dimen", "android");
            int sb = id > 0 ? getResources().getDimensionPixelSize(id) : (int) (24 * dp);
            centerY = sb / 2f;
        }
        float pad = 14 * dp;
        lp.x = (centerX - screenW / 2) + (int) (prefs.getInt(Prefs.X_OFF, 0) * dp);
        lp.y = (int) (centerY - pillH / 2f - pad + prefs.getInt(Prefs.Y_OFF, 0) * dp);
    }

    @Override public void onSharedPreferenceChanged(SharedPreferences s, String key) {
        if (lp == null) return;
        position();
        try { wm.updateViewLayout(view, lp); } catch (Exception ignored) { }
    }

    @Override public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        if (lp == null) return;
        position();
        try { wm.updateViewLayout(view, lp); } catch (Exception ignored) { }
    }

    @Override public void onWindowSize(int w, int h) {
        if (lp == null || view == null || (lp.width == w && lp.height == h)) return;
        lp.width = w;
        lp.height = h;
        try { wm.updateViewLayout(view, lp); } catch (Exception ignored) { }
    }

    @Override public void globalAction(int action) { performGlobalAction(action); }

    @Override public void openSettings() {
        startActivity(new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP));
    }

    @Override public void launch(PendingIntent pi) {
        try {
            if (Build.VERSION.SDK_INT >= 34) {
                ActivityOptions o = ActivityOptions.makeBasic();
                o.setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED);
                pi.send(this, 0, null, null, null, null, o.toBundle());
            } else {
                pi.send();
            }
        } catch (Exception ignored) { }
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent event) { }

    @Override public void onInterrupt() { }

    @Override public void onDestroy() {
        instance = null;
        try { unregisterReceiver(rx); } catch (Exception ignored) { }
        try { cameraManager.unregisterAvailabilityCallback(camCb); cameraManager.unregisterTorchCallback(torchCb); } catch (Exception ignored) { }
        try { audio.unregisterAudioRecordingCallback(micCb); } catch (Exception ignored) { }
        if (prefs != null) prefs.unregisterOnSharedPreferenceChangeListener(this);
        if (view != null) try { wm.removeView(view); } catch (Exception ignored) { }
        view = null;
        super.onDestroy();
    }
}
