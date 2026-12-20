package com.islandbar;

import android.app.PendingIntent;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.media.session.MediaController;
import android.media.session.PlaybackState;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.os.VibrationEffect;
import android.os.Vibrator;

import java.util.ArrayList;
import java.util.List;

/** Single in-process source of truth shared by the overlay, the listener and the settings screen. */
final class IslandState {
    interface Listener { void onIslandChanged(); }

    static final Handler H = new Handler(Looper.getMainLooper());
    private static final List<Listener> LISTENERS = new ArrayList<>();

    // Media
    static MediaController controller;
    static String title, artist, mediaPkg;
    static Bitmap art;
    static int artColor;
    static boolean playing, mediaDismissed, demo;
    static long duration, lastPlayAt;
    static PlaybackState pstate;
    static long demoPos, demoPosAt;

    // Notification peek
    static Drawable peekIcon;
    static boolean peekIconIsPhoto;
    static String peekApp, peekText;
    static PendingIntent peekIntent;
    static long peekUntil;

    // Privacy, battery, torch
    static boolean camera, mic, torch;
    static int battery = -1;
    static boolean charging;

    // System status (filled by StatusMonitor)
    static boolean screenOn = true;
    static boolean wifi, wifiValidated, cellSim, cellData, airplane, vpn, bt, btConnected, headset, dnd, alarm, powerSave;
    static int wifiLevel = 4, cellLevel = 0, ringer = 2;
    static String netLabel;
    static long netSpeed = -1;
    static long chargeLeftMs = -1;
    static float tempC;

    // Status bar notification icons (newest first, one per app)
    static final List<Drawable> notifIcons = new ArrayList<>();
    /** Every visible notification, newest first, for the IslandBar panel. */
    static final List<android.service.notification.StatusBarNotification> notifs = new ArrayList<>();
    static MediaListener listener;

    // Timer
    static long timerEnd, timerTotal;

    // Alerts: 1 charging, 2 low battery, 3 timer done, 4 info
    static int alertType;
    static String alertText, alertSub;
    static long alertUntil;

    private static boolean posted;
    private static final Runnable NOTIFY = () -> {
        posted = false;
        for (Listener l : new ArrayList<>(LISTENERS)) l.onIslandChanged();
    };

    static void add(Listener l) { if (!LISTENERS.contains(l)) LISTENERS.add(l); }
    static void remove(Listener l) { LISTENERS.remove(l); }

    /** Coalesces bursts of changes into one redraw. */
    static void changed() {
        if (posted) return;
        posted = true;
        H.post(NOTIFY);
    }

    static void changedLater(long ms) { H.postDelayed(IslandState::changed, ms); }

    static long now() { return SystemClock.elapsedRealtime(); }

    static boolean hasMedia() { return (controller != null || demo) && title != null && !mediaDismissed; }

    static boolean mediaActive() {
        return hasMedia() && (playing || now() - lastPlayAt < 30_000);
    }

    static long position() {
        if (demo) return demoPos + (playing ? now() - demoPosAt : 0);
        PlaybackState s = pstate;
        if (s == null) return 0;
        long p = s.getPosition();
        if (s.getState() == PlaybackState.STATE_PLAYING) {
            p += (long) ((now() - s.getLastPositionUpdateTime()) * s.getPlaybackSpeed());
        }
        if (duration > 0) p = Math.min(p, duration);
        return Math.max(0, p);
    }

    static void setPlaying(boolean p) {
        if (playing && !p) {
            lastPlayAt = now();
            changedLater(30_100);
        }
        if (p) lastPlayAt = now();
        playing = p;
    }

    static void alert(int type, String text, String sub, long ms) {
        alertType = type; alertText = text; alertSub = sub; alertUntil = now() + ms;
        changed();
        changedLater(ms + 30);
    }

    static void clearAlert() { alertType = 0; alertUntil = 0; changed(); }

    static void peek(Drawable icon, boolean photo, String app, String text, PendingIntent pi) {
        peekIcon = icon; peekIconIsPhoto = photo; peekApp = app; peekText = text; peekIntent = pi;
        peekUntil = now() + 4000;
        changed();
        changedLater(4030);
    }

    static void clearPeek() { peekUntil = 0; changed(); }

    static boolean timerRunning() { return timerEnd > now(); }

    private static Context timerCtx;
    private static final Runnable TIMER_DONE = () -> {
        timerEnd = 0;
        alert(3, "Time's up", "Tap", 8000);
        if (timerCtx != null) {
            Vibrator v = timerCtx.getSystemService(Vibrator.class);
            if (v != null) v.vibrate(VibrationEffect.createWaveform(new long[]{0, 180, 120, 180, 120, 380}, -1));
        }
    };

    static void addTimer(Context c, long ms) {
        timerCtx = c.getApplicationContext();
        long n = now();
        if (timerEnd > n) { timerEnd += ms; timerTotal += ms; }
        else { timerEnd = n + ms; timerTotal = ms; }
        H.removeCallbacks(TIMER_DONE);
        H.postDelayed(TIMER_DONE, timerEnd - n);
        changed();
    }

    static void cancelTimer() {
        H.removeCallbacks(TIMER_DONE);
        timerEnd = 0;
        changed();
    }

    /** Picks the most vivid colour from album art, for the adaptive accent. */
    static int vividColor(Bitmap b) {
        if (b == null) return 0;
        Bitmap s = Bitmap.createScaledBitmap(b, 16, 16, true);
        float[] hsv = new float[3];
        float best = -1; int bestC = 0;
        for (int y = 0; y < 16; y++) for (int x = 0; x < 16; x++) {
            int c = s.getPixel(x, y);
            Color.colorToHSV(c, hsv);
            float score = hsv[1] * (hsv[2] > 0.25f ? hsv[2] : 0);
            if (score > best) { best = score; bestC = c; }
        }
        if (s != b) s.recycle();
        if (best < 0.12f) return 0;
        Color.colorToHSV(bestC, hsv);
        hsv[1] = Math.min(1f, Math.max(0.45f, hsv[1]));
        hsv[2] = Math.max(0.85f, hsv[2]);
        return Color.HSVToColor(hsv);
    }
}
