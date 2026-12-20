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
        rebuildIcons();
    }

    /** One icon per app, newest first, like the system status bar. Low-importance (silent) ones are skipped. */
    private void rebuildIcons() {
        IslandState.notifIcons.clear();
        IslandState.notifs.clear();
        try {
            StatusBarNotification[] arr = getActiveNotifications();
            if (arr != null) {
                java.util.Arrays.sort(arr, (a, b) -> Long.compare(b.getPostTime(), a.getPostTime()));
                for (StatusBarNotification sbn : arr) {
                    Notification n = sbn.getNotification();
                    if (n == null || getPackageName().equals(sbn.getPackageName())) continue;
                    if ((n.flags & Notification.FLAG_GROUP_SUMMARY) != 0) continue;
                    if (n.extras != null && n.extras.containsKey(Notification.EXTRA_MEDIA_SESSION)) continue;
                    IslandState.notifs.add(sbn);
                }
                RankingMap rm = getCurrentRanking();
                Ranking r = new Ranking();
                java.util.HashSet<String> seen = new java.util.HashSet<>();
                for (StatusBarNotification sbn : arr) {
                    if (getPackageName().equals(sbn.getPackageName()) || seen.contains(sbn.getPackageName())) continue;
                    if (rm != null && rm.getRanking(sbn.getKey(), r) && r.getImportance() <= android.app.NotificationManager.IMPORTANCE_MIN) continue;
                    Notification n = sbn.getNotification();
                    if (n == null || n.getSmallIcon() == null) continue;
                    Drawable d = null;
                    try { d = n.getSmallIcon().loadDrawable(this); } catch (Exception ignored) { }
                    if (d == null) continue;
                    seen.add(sbn.getPackageName());
                    IslandState.notifIcons.add(d.mutate());
                    if (IslandState.notifIcons.size() >= 8) break;
                }
            }
        } catch (Exception ignored) { }
        IslandState.changed();
    }

    @Override public void onListenerDisconnected() {
        if (IslandState.listener == this) IslandState.listener = null;
        IslandState.notifs.clear();
        if (msm != null) msm.removeOnActiveSessionsChangedListener(this);
        unwatchAll();
        IslandState.controller = null;
        IslandState.title = null;
        IslandState.notifIcons.clear();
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
        rebuildIcons();
        if (sbn == null || getPackageName().equals(sbn.getPackageName())) return;
        Ranking r = new Ranking();
        if (rm != null && rm.getRanking(sbn.getKey(), r) && r.getImportance() < android.app.NotificationManager.IMPORTANCE_DEFAULT) return;
        Notification n = sbn.getNotification();
        if (n == null) return;
        if (sbn.isOngoing() || (n.flags & Notification.FLAG_GROUP_SUMMARY) != 0) return;
        if ((n.flags & Notification.FLAG_ONLY_ALERT_ONCE) != 0 && lastText.containsKey(sbn.getKey())) return;
        Bundle ex = n.extras;
        if (ex == null || ex.containsKey(Notification.EXTRA_MEDIA_SESSION)) return;
        if (Notification.CATEGORY_TRANSPORT.equals(n.category) || Notification.CATEGORY_PROGRESS.equals(n.category)) return;
        CharSequence t = ex.getCharSequence(Notification.EXTRA_TITLE);
        CharSequence txt = ex.getCharSequence(Notification.EXTRA_TEXT);
        if (t == null && txt == null) return;
        String line = (t != null ? t : "") + (t != null && txt != null ? " · " : "") + (txt != null ? txt : "");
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
        try {
            Icon large = n.getLargeIcon();
            if (large != null) { icon = large.loadDrawable(this); photo = icon != null; }
            if (icon == null && n.getSmallIcon() != null) {
                Context pc = createPackageContext(sbn.getPackageName(), 0);
                icon = n.getSmallIcon().loadDrawable(pc);
            }
        } catch (Exception ignored) { }
        android.app.KeyguardManager km = getSystemService(android.app.KeyguardManager.class);
        if (km != null && km.isKeyguardLocked() && km.isDeviceSecure()) {
            // Locked: never show message contents or contact photos over the lock screen.
            line = "New notification · Unlock to view";
            if (photo) { icon = null; photo = false; }
        }
        IslandState.peek(icon, photo, app, line, n.contentIntent);
    }

    /** Dismisses one notification (only clearable ones) or all of them. */
    static void dismiss(StatusBarNotification sbn) {
        MediaListener l = IslandState.listener;
        if (l != null && sbn != null && sbn.isClearable()) l.cancelNotification(sbn.getKey());
    }

    static void dismissAll() {
        MediaListener l = IslandState.listener;
        if (l != null) l.cancelAllNotifications();
    }

    @Override public void onNotificationRemoved(StatusBarNotification sbn, RankingMap rm) {
        if (sbn != null) lastText.remove(sbn.getKey());
        rebuildIcons();
    }
}
