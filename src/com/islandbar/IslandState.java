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
    static String peekApp, peekTitle, peekText, peekPkg, peekKey;
    static PendingIntent peekIntent;
    static boolean peekClearable;
    static long peekUntil, peekAt;
    static int peekCount;

    // Calls: 0 idle, 1 ringing, 2 in call. voip = an app call (mic in communication mode).
    static int callState;
    static boolean voip;
    static long callStart;
    static String callName;
    static PendingIntent callIntent;
    static boolean callNotif;

    // Clock activity from the Clock app's notifications: 0 none, 1 alarm ringing, 2 timer, 3 stopwatch
    static int clockKind;
    static String clockLabel, clockText;
    static long clockBase;            // wall-clock "when" of a chronometer
    static boolean clockCountDown;
    static PendingIntent clockIntent;

    // Device
    static boolean screenOn = true, mic, powerSave, headset, torch;
    static String torchId;
    static String outputName;
    static int battery = -1;
    static boolean charging;
    static long chargeLeftMs = -1;

    // Volume change (shown for 2 s)
    static int volLevel, volMax = 15, volStream;
    static long volUntil;

    /** Every visible notification, newest first (for counts). */
    static final List<android.service.notification.StatusBarNotification> notifs = new ArrayList<>();
    static MediaListener listener;

    // Alerts: 1 charging, 2 low battery, 4 unplugged, 8 headphones connected, 16 silent, 32 vibrate, 64 sound on
    static int alertType;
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

    /** Playing, or paused for under 2.5 s (so skipping tracks doesn't flicker the island). */
    static boolean mediaActive() {
        return hasMedia() && (playing || now() - lastPlayAt < 2500);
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
            changedLater(2600);
        }
        if (p) lastPlayAt = now();
        playing = p;
    }

    static void alert(int type, long ms) {
        alertType = type; alertUntil = now() + ms;
        changed();
        changedLater(ms + 30);
    }

    static void clearAlert() { alertType = 0; alertUntil = 0; changed(); }

    static void peek(Drawable icon, boolean photo, String app, String title, String text, String pkg, String key,
                     PendingIntent pi, boolean clearable) {
        peekIcon = icon; peekIconIsPhoto = photo; peekApp = app; peekTitle = title; peekText = text;
        peekPkg = pkg; peekKey = key; peekIntent = pi; peekClearable = clearable;
        int n = 0;
        for (android.service.notification.StatusBarNotification s : notifs) if (s.getPackageName().equals(pkg)) n++;
        peekCount = Math.max(1, n);
        peekAt = now();
        peekUntil = peekAt + 4500;
        changed();
        changedLater(4530);
    }

    static void clearPeek() { peekUntil = 0; changed(); }

    static void volume(int stream, int level, int max) {
        volStream = stream; volLevel = level; volMax = Math.max(1, max); volUntil = now() + 2500;
        changed();
        changedLater(2530);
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
