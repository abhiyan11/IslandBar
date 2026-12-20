package com.islandbar;

import android.app.Notification;
import android.content.ComponentName;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.Icon;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Bundle;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

/** Tracks the active media session and turns new notifications into island "peeks". */
public class MediaListener extends NotificationListenerService
        implements MediaSessionManager.OnActiveSessionsChangedListener {

    private MediaSessionManager msm;
    private ComponentName cn;
    private final List<MediaController> watched = new ArrayList<>();
    private final HashMap<String, String> lastText = new HashMap<>();
    private Bitmap lastSourceArt;

    private final MediaController.Callback cb = new MediaController.Callback() {
        @Override public void onPlaybackStateChanged(PlaybackState state) { repick(); }
        @Override public void onMetadataChanged(MediaMetadata metadata) { repick(); }
        @Override public void onSessionDestroyed() { refresh(); }
    };

    @Override public void onListenerConnected() {
        IslandState.listener = this;
        msm = getSystemService(MediaSessionManager.class);
        cn = new ComponentName(this, MediaListener.class);
        try {
            msm.addOnActiveSessionsChangedListener(this, cn, IslandState.H);
        } catch (SecurityException ignored) { }
        refresh();
        rescan();
    }

    /**
     * Rescans active notifications: keeps the list used for per-app counts, and picks up the
     * ongoing activities AQUA shows (calls, ringing alarms, timers and stopwatches from the Clock app).
     */
    private void rescan() {
        IslandState.notifs.clear();
        StatusBarNotification call = null, clock = null;
        int clockKind = 0;
        try {
            StatusBarNotification[] arr = getActiveNotifications();
            if (arr != null) {
                java.util.Arrays.sort(arr, (x, y) -> Long.compare(y.getPostTime(), x.getPostTime()));
                for (StatusBarNotification sbn : arr) {
                    Notification n = sbn.getNotification();
                    if (n == null || getPackageName().equals(sbn.getPackageName())) continue;
                    Bundle ex = n.extras;
                    if (Notification.CATEGORY_CALL.equals(n.category) && (sbn.isOngoing() || n.fullScreenIntent != null)) {
                        if (call == null) call = sbn;
                        continue;
                    }
                    boolean chrono = ex != null && ex.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER);
                    if (sbn.isOngoing() && (Notification.CATEGORY_ALARM.equals(n.category) || "stopwatch".equals(n.category) || chrono)) {
                        int k = Notification.CATEGORY_ALARM.equals(n.category) && !chrono ? 1
                                : ex != null && ex.getBoolean(Notification.EXTRA_CHRONOMETER_COUNT_DOWN) ? 2 : chrono ? 3 : 1;
                        if (clock == null || k < clockKind) { clock = sbn; clockKind = k; }
                        continue;
                    }
                    if ((n.flags & Notification.FLAG_GROUP_SUMMARY) != 0) continue;
                    if (ex != null && ex.containsKey(Notification.EXTRA_MEDIA_SESSION)) continue;
                    IslandState.notifs.add(sbn);
                }
            }
        } catch (Exception ignored) { }

        if (call != null) {
            CharSequence t = call.getNotification().extras.getCharSequence(Notification.EXTRA_TITLE);
            IslandState.callName = t != null ? t.toString() : null;
            IslandState.callIntent = call.getNotification().contentIntent;
            IslandState.callNotif = true;
        } else IslandState.callNotif = false;

        if (clock != null) {
            Notification n = clock.getNotification();
            CharSequence t = n.extras.getCharSequence(Notification.EXTRA_TITLE);
            CharSequence x = n.extras.getCharSequence(Notification.EXTRA_TEXT);
            IslandState.clockKind = clockKind;
            IslandState.clockLabel = t != null ? t.toString() : clockKind == 1 ? "Alarm" : clockKind == 2 ? "Timer" : "Stopwatch";
            IslandState.clockText = x != null ? x.toString() : null;
            IslandState.clockBase = n.when;
            IslandState.clockCountDown = clockKind == 2;
            IslandState.clockIntent = n.contentIntent;
        } else IslandState.clockKind = 0;
        IslandState.changed();
    }

    @Override public void onListenerDisconnected() {
        if (IslandState.listener == this) IslandState.listener = null;
        IslandState.notifs.clear();
        if (msm != null) msm.removeOnActiveSessionsChangedListener(this);
        unwatchAll();
        IslandState.controller = null;
        IslandState.title = null;
        IslandState.changed();
    }

    private void refresh() {
        try { onActiveSessionsChanged(msm.getActiveSessions(cn)); }
        catch (Exception e) { onActiveSessionsChanged(null); }
    }

    private void unwatchAll() {
        for (MediaController c : watched) c.unregisterCallback(cb);
        watched.clear();
    }

    @Override public void onActiveSessionsChanged(List<MediaController> list) {
        unwatchAll();
        if (list != null) for (MediaController c : list) {
            c.registerCallback(cb, IslandState.H);
            watched.add(c);
        }
        repick();
    }

    private static boolean isPlaying(MediaController c) {
        PlaybackState s = c.getPlaybackState();
        return s != null && (s.getState() == PlaybackState.STATE_PLAYING
                || s.getState() == PlaybackState.STATE_BUFFERING);
    }

    private void repick() {
        MediaController best = null;
        for (MediaController c : watched) {
            if (c.getMetadata() == null) continue;
            if (isPlaying(c)) { best = c; break; }
            if (best == null) best = c;
        }
        // Stay on the current session unless another one is actually playing.
        MediaController cur = IslandState.controller;
        if (best != null && cur != null && !isPlaying(best)) {
            for (MediaController c : watched)
                if (c.getSessionToken().equals(cur.getSessionToken()) && c.getMetadata() != null) { best = c; break; }
        }
        apply(best);
    }

    private void apply(MediaController c) {
        if (c == null) {
            IslandState.controller = null;
            IslandState.title = null;
            IslandState.art = null;
            IslandState.setPlaying(false);
            IslandState.changed();
            return;
        }
        IslandState.demo = false;
        MediaMetadata md = c.getMetadata();
        String title = md.getString(MediaMetadata.METADATA_KEY_TITLE);
        if (title == null) title = md.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE);
        String artist = md.getString(MediaMetadata.METADATA_KEY_ARTIST);
        if (artist == null) artist = md.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST);
        if (artist == null) artist = md.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE);

        if (title != null && !title.equals(IslandState.title)) IslandState.mediaDismissed = false;

        Bitmap src = md.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
        if (src == null) src = md.getBitmap(MediaMetadata.METADATA_KEY_ART);
        if (src == null) src = md.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON);
        if (src != lastSourceArt) {
            lastSourceArt = src;
            if (src != null) {
                int s = 160;
                IslandState.art = (src.getWidth() > s) ? Bitmap.createScaledBitmap(src, s, s * src.getHeight() / Math.max(1, src.getWidth()), true) : src;
                IslandState.artColor = IslandState.vividColor(IslandState.art);
            } else {
                IslandState.art = null;
                IslandState.artColor = 0;
            }
        }
        IslandState.controller = c;
        IslandState.title = title;
        IslandState.artist = artist;
        IslandState.mediaPkg = c.getPackageName();
        IslandState.duration = md.getLong(MediaMetadata.METADATA_KEY_DURATION);
        IslandState.pstate = c.getPlaybackState();
        IslandState.setPlaying(isPlaying(c));
        IslandState.changed();
    }

    @Override public void onNotificationPosted(StatusBarNotification sbn, RankingMap rm) {
        rescan();
        if (sbn == null || getPackageName().equals(sbn.getPackageName())) return;
        android.content.SharedPreferences prefs = Prefs.get(this);
        if (!prefs.getBoolean(Prefs.NOTIFS, true)) return;
        if (prefs.getStringSet(Prefs.BLOCKED, java.util.Collections.emptySet()).contains(sbn.getPackageName())) return;
        Ranking r = new Ranking();
        if (rm != null && rm.getRanking(sbn.getKey(), r) && r.getImportance() < android.app.NotificationManager.IMPORTANCE_DEFAULT) return;
        Notification n = sbn.getNotification();
        if (n == null) return;
        if (sbn.isOngoing() || (n.flags & Notification.FLAG_GROUP_SUMMARY) != 0) return;
        if ((n.flags & Notification.FLAG_ONLY_ALERT_ONCE) != 0 && lastText.containsKey(sbn.getKey())) return;
        Bundle ex = n.extras;
        if (ex == null || ex.containsKey(Notification.EXTRA_MEDIA_SESSION)) return;
        String cat = n.category;
        if (Notification.CATEGORY_TRANSPORT.equals(cat) || Notification.CATEGORY_PROGRESS.equals(cat)
                || Notification.CATEGORY_CALL.equals(cat) || Notification.CATEGORY_SERVICE.equals(cat)) return;
        CharSequence t = ex.getCharSequence(Notification.EXTRA_TITLE);
        CharSequence txt = ex.getCharSequence(Notification.EXTRA_TEXT);
        if (t == null && txt == null) return;
        String line = (t != null ? t : "") + "|" + (txt != null ? txt : "");
        String prev = lastText.put(sbn.getKey(), line);
        if (line.equals(prev)) return;
        if (lastText.size() > 200) lastText.clear();

        String app = sbn.getPackageName();
        Drawable icon = null; boolean photo = false;
        try {
            PackageManager pm = getPackageManager();
            ApplicationInfo ai = pm.getApplicationInfo(app, 0);
            app = String.valueOf(pm.getApplicationLabel(ai));
        } catch (Exception ignored) {
            int dot = app.lastIndexOf('.');
            if (dot >= 0) app = app.substring(dot + 1);
        }
        int privacy = prefs.getInt(Prefs.PREVIEW, 1);
        android.app.KeyguardManager km = getSystemService(android.app.KeyguardManager.class);
        boolean locked = km != null && km.isKeyguardLocked() && km.isDeviceSecure();
        boolean hide = privacy == 2 || (privacy == 1 && locked);
        try {
            Icon large = hide ? null : n.getLargeIcon();
            if (large != null) { icon = large.loadDrawable(this); photo = icon != null; }
            if (icon == null && n.getSmallIcon() != null) {
                Context pc = createPackageContext(sbn.getPackageName(), 0);
                icon = n.getSmallIcon().loadDrawable(pc);
            }
        } catch (Exception ignored) { }
        String title = hide ? null : (t != null ? t.toString() : null);
        String text = hide ? "New notification" : (txt != null ? txt.toString() : null);
        IslandState.peek(icon, photo, app, title, text, sbn.getPackageName(), sbn.getKey(), n.contentIntent, sbn.isClearable());
    }

    /** Dismisses one notification (only clearable ones) or all of them. */
    static void dismiss(StatusBarNotification sbn) {
        MediaListener l = IslandState.listener;
        if (l != null && sbn != null && sbn.isClearable()) l.cancelNotification(sbn.getKey());
    }

    static void dismissKey(String key) {
        MediaListener l = IslandState.listener;
        if (l != null && key != null) try { l.cancelNotification(key); } catch (Exception ignored) { }
    }

    @Override public void onNotificationRemoved(StatusBarNotification sbn, RankingMap rm) {
        if (sbn != null) lastText.remove(sbn.getKey());
        rescan();
    }
}
