package com.islandbar;

import android.accessibilityservice.AccessibilityService;
import android.app.ActivityOptions;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.graphics.PixelFormat;
import android.os.Build;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;

/**
 * Runs for as long as the phone is on: Android restarts enabled accessibility services after boot
 * and after the process dies. Draws the bar in an accessibility overlay, the only window type a
 * normal app may place over the system status bar.
 */
public class IslandService extends AccessibilityService implements BarView.Host, PanelView.Host,
        SharedPreferences.OnSharedPreferenceChangeListener {

    private static final String CHANNEL = "keepalive";
    private static final int NOTIF_ID = 7;

    private WindowManager wm;
    private BarView bar;
    private Probe probe;
    private PanelView panel;
    private WindowManager.LayoutParams lp;
    private SharedPreferences prefs;
    private boolean foreground;

    @Override protected void onServiceConnected() {
        prefs = Prefs.get(this);
        prefs.registerOnSharedPreferenceChangeListener(this);
        wm = getSystemService(WindowManager.class);
        StatusMonitor.acquire(this);

        bar = new BarView(this, false, this);
        lp = new WindowManager.LayoutParams(WindowManager.LayoutParams.MATCH_PARENT, 1,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
                        | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        lp.x = 0;
        lp.y = 0;
        lp.layoutInDisplayCutoutMode = Build.VERSION.SDK_INT >= 30
                ? WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                : WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        lp.windowAnimations = 0;
        lp.setTitle("IslandBar");
        try { wm.addView(bar, lp); } catch (Exception e) { bar = null; }

        // Probe: an invisible 1 px window laid out like an app, so it moves when the status bar hides.
        probe = new Probe(this);
        WindowManager.LayoutParams plp = new WindowManager.LayoutParams(1, WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
                PixelFormat.TRANSPARENT);
        plp.gravity = Gravity.TOP | Gravity.START;
        plp.setTitle("IslandBarProbe");
        try { wm.addView(probe, plp); } catch (Exception e) { probe = null; }

        updateForeground();
    }

    /** Fullscreen detector. Each signal only counts after it has been seen in its normal state once. */
    private final class Probe extends View {
        private final int[] loc = new int[2];
        private boolean seenInset, seenVisible, locFs, insFs, sysFs;

        Probe(Context c) {
            super(c);
            setOnSystemUiVisibilityChangeListener(v -> {
                sysFs = (v & View.SYSTEM_UI_FLAG_FULLSCREEN) != 0;
                report();
            });
        }

        @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
            super.onLayout(changed, l, t, r, b);
            getLocationOnScreen(loc);
            if (loc[1] > 0) seenInset = true;
            locFs = seenInset && loc[1] == 0;
            report();
        }

        @Override public WindowInsets onApplyWindowInsets(WindowInsets in) {
            if (Build.VERSION.SDK_INT >= 30) {
                boolean vis = in.isVisible(WindowInsets.Type.statusBars());
                if (vis) seenVisible = true;
                insFs = seenVisible && !vis;
                report();
            }
            return super.onApplyWindowInsets(in);
        }

        private void report() {
            if (bar != null) bar.setFullscreen(locFs || insFs || sysFs);
        }
    }

    private void updateForeground() {
        boolean want = prefs.getBoolean(Prefs.KEEP_ALIVE, true);
        if (want && !foreground) {
            try {
                NotificationManager nm = getSystemService(NotificationManager.class);
                NotificationChannel ch = new NotificationChannel(CHANNEL, "Keeps IslandBar running", NotificationManager.IMPORTANCE_MIN);
                ch.setShowBadge(false);
                nm.createNotificationChannel(ch);
                PendingIntent pi = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class),
                        PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
                Notification n = new Notification.Builder(this, CHANNEL)
                        .setSmallIcon(R.drawable.ic_stat)
                        .setContentTitle("IslandBar is running")
                        .setContentText("Tap to customise")
                        .setContentIntent(pi)
                        .setOngoing(true)
                        .setShowWhen(false)
                        .setCategory(Notification.CATEGORY_SERVICE)
                        .build();
                if (Build.VERSION.SDK_INT >= 34) startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
                else startForeground(NOTIF_ID, n);
                foreground = true;
            } catch (Exception ignored) { }
        } else if (!want && foreground) {
            stopForeground(true);
            foreground = false;
        }
    }

    @Override public void onSharedPreferenceChanged(SharedPreferences s, String key) {
        if (Prefs.KEEP_ALIVE.equals(key)) updateForeground();
    }

    // ---------------------------------------------------------------- BarView.Host

    @Override public void onWindowHeight(int h, boolean touchable) {
        if (lp == null || bar == null) return;
        int flags = touchable ? lp.flags & ~WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                : lp.flags | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
        if (lp.height == h && lp.flags == flags) return;
        lp.height = h;
        lp.flags = flags;
        try { wm.updateViewLayout(bar, lp); } catch (Exception ignored) { }
    }

    @Override public void globalAction(int action) { performGlobalAction(action); }

    /** Opens IslandBar's own panel in place of Android's notification shade. */
    @Override public void openPanel() {
        if (panel != null || bar == null) return;
        bar.collapse();
        panel = new PanelView(this, this, bar.barHeightPx());
        WindowManager.LayoutParams p = new WindowManager.LayoutParams(WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                        | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                PixelFormat.TRANSLUCENT);
        p.gravity = Gravity.TOP | Gravity.START;
        p.layoutInDisplayCutoutMode = lp.layoutInDisplayCutoutMode;
        p.windowAnimations = 0;
        p.setTitle("IslandBarPanel");
        try { wm.addView(panel, p); } catch (Exception e) { panel = null; }
    }

    @Override public void closePanel() {
        if (panel == null) return;
        try { wm.removeView(panel); } catch (Exception ignored) { }
        panel = null;
    }

    @Override public void startActivitySafe(Intent i) {
        try {
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Exception e) {
            try { startActivity(new Intent(android.provider.Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
            catch (Exception ignored) { }
        }
    }

    @Override public void launch(PendingIntent pi) {
        try {
            if (Build.VERSION.SDK_INT >= 34) {
                ActivityOptions o = ActivityOptions.makeBasic();
                o.setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED);
                pi.send(this, 0, null, null, null, null, o.toBundle());
            } else pi.send();
        } catch (Exception ignored) { }
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent event) { }

    @Override public void onInterrupt() { }

    @Override public void onDestroy() {
        AudioViz.sync(this, false);
        if (prefs != null) prefs.unregisterOnSharedPreferenceChangeListener(this);
        if (bar != null) try { wm.removeView(bar); } catch (Exception ignored) { }
        if (probe != null) try { wm.removeView(probe); } catch (Exception ignored) { }
        closePanel();
        bar = null;
        probe = null;
        StatusMonitor.release();
        if (foreground) stopForeground(true);
        super.onDestroy();
    }
}
