package com.islandbar;

import android.accessibilityservice.AccessibilityService;
import android.animation.ValueAnimator;
import android.app.Notification;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.Icon;
import android.media.AudioManager;
import android.media.session.MediaController;
import android.os.Bundle;
import android.provider.Settings;
import android.service.notification.StatusBarNotification;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.animation.AccelerateInterpolator;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * IslandBar's own notification panel: replaces Android's shade so the top of the screen is
 * always IslandBar. Slides down from the bar with media, quick tiles, volume and notifications
 * (tap to open, swipe sideways to dismiss).
 */
public class PanelView extends FrameLayout implements IslandState.Listener {

    public interface Host {
        void closePanel();
        void launch(PendingIntent pi);
        void startActivitySafe(Intent i);
        void globalAction(int action);
    }

    private final float dp;
    private final Host host;
    private final int topPx;
    private final Themes.T th;
    private final int accent, chipBg;
    private final Typeface medium = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    private final Typeface light = Typeface.create("sans-serif-light", Typeface.NORMAL);
    private final Map<String, String> labels = new HashMap<>();

    private final View dim;
    private final LinearLayout sheet, content, list;
    private TextView clock, date, batt, empty, clearAll;
    private LinearLayout mediaCard;
    private ImageView mediaArt;
    private TextView mediaTitle, mediaArtist;
    private IconView playBtn;
    private final Bubble[] tileIcons = new Bubble[8];
    private final TextView[] tileLabels = new TextView[8];
    private final View[] tiles = new View[8];
    private SeekBar volume;
    private String notifSig = "";
    private boolean closing;
    /** Locked with a PIN/pattern: hide notification contents, like Android's own lock screen. */
    private final boolean locked;
    private final Runnable minuteTick = new Runnable() {
        @Override public void run() {
            refresh();
            postDelayed(this, 60_000 - System.currentTimeMillis() % 60_000 + 50);
        }
    };

    public PanelView(Context c, Host host, int topPx) {
        super(c);
        this.host = host;
        this.topPx = topPx;
        dp = c.getResources().getDisplayMetrics().density;
        SharedPreferences prefs = Prefs.get(c);
        th = Themes.get(prefs.getInt(Prefs.THEME, 0));
        int ai = prefs.getInt(Prefs.ACCENT, 0);
        int ta = th.accent;
        float[] hsv = new float[3];
        Color.colorToHSV(ta, hsv);
        // Colourless theme accents (white/grey) become the pill's neon blue so the panel matches it.
        accent = ai > 0 && ai < Themes.ACCENTS.length ? Themes.ACCENTS[ai] : hsv[1] < 0.25f ? 0xFF2F7BFF : ta;
        chipBg = th.light ? 0x12000000 : 0x12FFFFFF;
        android.app.KeyguardManager km = c.getSystemService(android.app.KeyguardManager.class);
        locked = km != null && km.isKeyguardLocked() && km.isDeviceSecure();
        setFocusable(true);
        setFocusableInTouchMode(true);

        dim = new View(c);
        dim.setBackgroundColor(0xB3000000);
        dim.setOnClickListener(v -> close());
        LayoutParams dlp = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT);
        dlp.topMargin = topPx;
        addView(dim, dlp);
        // Touches on the bar area above the sheet also close the panel.
        View top = new View(c);
        top.setOnClickListener(v -> close());
        addView(top, new LayoutParams(LayoutParams.MATCH_PARENT, topPx));

        sheet = new LinearLayout(c);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setBackground(glassSheet());
        sheet.setElevation(16 * dp);
        sheet.setClickable(true);
        LayoutParams slp = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.TOP);
        slp.topMargin = topPx + px(6);
        slp.leftMargin = slp.rightMargin = px(8);
        addView(sheet, slp);

        MaxScroll scroll = new MaxScroll(c);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(OVER_SCROLL_NEVER);
        content = new LinearLayout(c);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(px(18), px(18), px(18), px(6));
        scroll.addView(content);
        sheet.addView(scroll, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        buildHeader();
        buildMedia();
        buildTiles();
        buildVolume();
        buildNotifHeader();
        list = new LinearLayout(c);
        list.setOrientation(LinearLayout.VERTICAL);
        content.addView(list);
        empty = text("No notifications", 14, th.iSub, null);
        empty.setGravity(Gravity.CENTER);
        empty.setPadding(0, px(18), 0, px(18));
        content.addView(empty);
        buildFooter();
        refresh();
    }

    // ================================================================ build

    private void buildHeader() {
        LinearLayout r = new LinearLayout(getContext());
        r.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout left = new LinearLayout(getContext());
        left.setOrientation(LinearLayout.VERTICAL);
        clock = text("", 40, th.iText, light);
        clock.setIncludeFontPadding(false);
        date = text("", 13.5f, th.iSub, medium);
        left.addView(clock);
        left.addView(date);
        r.addView(left, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        batt = text("", 14, th.iText, medium);
        batt.setGravity(Gravity.END);
        batt.setOnClickListener(v -> { host.startActivitySafe(new Intent(Intent.ACTION_POWER_USAGE_SUMMARY)); close(); });
        r.addView(batt);
        content.addView(r);
    }

    private void buildMedia() {
        Context c = getContext();
        mediaCard = new LinearLayout(c);
        mediaCard.setOrientation(LinearLayout.HORIZONTAL);
        mediaCard.setGravity(Gravity.CENTER_VERTICAL);
        mediaCard.setBackground(round(chipBg, 20));
        mediaCard.setPadding(px(10), px(10), px(12), px(10));
        mediaArt = new ImageView(c);
        mediaArt.setScaleType(ImageView.ScaleType.CENTER_CROP);
        mediaArt.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View v, Outline o) { o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), 12 * dp); }
        });
        mediaArt.setClipToOutline(true);
        mediaArt.setBackgroundColor(accent);
        mediaArt.setOnClickListener(v -> {
            MediaController mc = IslandState.controller;
            if (mc != null && mc.getSessionActivity() != null) { host.launch(mc.getSessionActivity()); close(); }
        });
        mediaCard.addView(mediaArt, new LinearLayout.LayoutParams(px(52), px(52)));
        LinearLayout t = new LinearLayout(c);
        t.setOrientation(LinearLayout.VERTICAL);
        t.setPadding(px(12), 0, px(6), 0);
        mediaTitle = text("", 15, th.iText, medium);
        mediaTitle.setSingleLine(true);
        mediaTitle.setEllipsize(TextUtils.TruncateAt.END);
        mediaArtist = text("", 13, th.iSub, null);
        mediaArtist.setSingleLine(true);
        mediaArtist.setEllipsize(TextUtils.TruncateAt.END);
        t.addView(mediaTitle);
        t.addView(mediaArtist);
        mediaCard.addView(t, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        IconView prev = new IconView(c, Icons.PREV, th.iText, 9);
        prev.setOnClickListener(v -> { MediaController mc = IslandState.controller; if (mc != null) mc.getTransportControls().skipToPrevious(); });
        playBtn = new IconView(c, Icons.PLAY, th.iText, 10);
        playBtn.setOnClickListener(v -> {
            MediaController mc = IslandState.controller;
            if (mc != null) { if (IslandState.playing) mc.getTransportControls().pause(); else mc.getTransportControls().play(); }
            else if (IslandState.demo) {
                IslandState.demoPos = IslandState.position(); IslandState.demoPosAt = IslandState.now();
                IslandState.setPlaying(!IslandState.playing); IslandState.changed();
            }
        });
        IconView next = new IconView(c, Icons.NEXT, th.iText, 9);
        next.setOnClickListener(v -> { MediaController mc = IslandState.controller; if (mc != null) mc.getTransportControls().skipToNext(); });
        for (IconView iv : new IconView[]{prev, playBtn, next}) mediaCard.addView(iv, new LinearLayout.LayoutParams(px(40), px(44)));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = px(16);
        content.addView(mediaCard, lp);
    }

    private static final String[] TILE_NAMES = {"Wi-Fi", "Bluetooth", "Torch", "Focus", "Timer", "Screenshot", "Lock", "Settings"};
    private static final int[] TILE_ICONS = {Icons.WIFI, Icons.BT, Icons.TORCH, Icons.MOON, Icons.TIMER, Icons.SHOT, Icons.LOCK, Icons.GEAR};

    private void buildTiles() {
        Context c = getContext();
        LinearLayout grid = new LinearLayout(c);
        grid.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        glp.topMargin = px(18);
        glp.bottomMargin = px(4);
        content.addView(grid, glp);
        LinearLayout row = null;
        for (int i = 0; i < 8; i++) {
            if (i % 4 == 0) {
                row = new LinearLayout(c);
                LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                if (i > 0) rl.topMargin = px(14);
                grid.addView(row, rl);
            }
            final int idx = i;
            LinearLayout tile = new LinearLayout(c);
            tile.setOrientation(LinearLayout.VERTICAL);
            tile.setGravity(Gravity.CENTER_HORIZONTAL);
            Bubble iv = new Bubble(c, TILE_ICONS[i]);
            tile.addView(iv, new LinearLayout.LayoutParams(px(58), px(58)));
            TextView lb = text(TILE_NAMES[i], 11, th.iSub, medium);
            lb.setSingleLine(true);
            lb.setEllipsize(TextUtils.TruncateAt.END);
            lb.setGravity(Gravity.CENTER);
            lb.setPadding(0, px(6), 0, 0);
            tile.addView(lb, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
            iv.setOnClickListener(v -> { iv.pop(); onTile(idx); });
            iv.setOnLongClickListener(v -> onTileLong(idx));
            LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1);
            row.addView(tile, tl);
            tiles[i] = tile; tileIcons[i] = iv; tileLabels[i] = lb;
        }
    }

    private void buildVolume() {
        Context c = getContext();
        LinearLayout r = new LinearLayout(c);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setBackground(round(chipBg, 22));
        r.setPadding(px(12), px(4), px(6), px(4));
        r.addView(new IconView(c, Icons.SPEAKER, th.iText, 7.5f), new LinearLayout.LayoutParams(px(26), px(36)));
        volume = new SeekBar(c);
        AudioManager am = c.getSystemService(AudioManager.class);
        if (am != null) {
            volume.setMax(am.getStreamMaxVolume(AudioManager.STREAM_MUSIC));
            volume.setProgress(am.getStreamVolume(AudioManager.STREAM_MUSIC));
        }
        volume.setProgressTintList(ColorStateList.valueOf(accent));
        volume.setThumbTintList(ColorStateList.valueOf(th.iText));
        volume.setProgressBackgroundTintList(ColorStateList.valueOf(th.light ? 0x33000000 : 0x33FFFFFF));
        volume.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean user) {
                if (user && am != null) try { am.setStreamVolume(AudioManager.STREAM_MUSIC, p, 0); } catch (Exception ignored) { }
            }
            @Override public void onStartTrackingTouch(SeekBar s) { }
            @Override public void onStopTrackingTouch(SeekBar s) { }
        });
        r.addView(volume, new LinearLayout.LayoutParams(0, px(36), 1));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = px(12);
        content.addView(r, lp);
    }

    private void buildNotifHeader() {
        LinearLayout r = new LinearLayout(getContext());
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(px(2), px(20), 0, px(8));
        TextView t = text("Notifications", 13, th.iSub, medium);
        t.setAllCaps(true);
        t.setLetterSpacing(0.08f);
        r.addView(t, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        clearAll = text("Clear all", 13, th.iText, medium);
        clearAll.setBackground(round(chipBg, 14));
        clearAll.setPadding(px(12), px(6), px(12), px(6));
        clearAll.setOnClickListener(v -> clearAllAnimated());
        pressable(clearAll);
        r.addView(clearAll);
        content.addView(r);
    }

    private void buildFooter() {
        LinearLayout f = new LinearLayout(getContext());
        f.setGravity(Gravity.CENTER);
        f.setPadding(0, px(6), 0, px(4));
        TextView sys = text("Android panel", 12.5f, th.iSub, medium);
        sys.setPadding(px(12), px(8), px(12), px(8));
        sys.setOnClickListener(v -> { close(); host.globalAction(AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS); });
        f.addView(sys);
        TextView set = text("IslandBar settings", 12.5f, th.iSub, medium);
        set.setPadding(px(12), px(8), px(12), px(8));
        set.setOnClickListener(v -> { host.startActivitySafe(new Intent(getContext(), MainActivity.class)); close(); });
        f.addView(set);
        content.addView(f);
        // Grab handle: swipe up anywhere on it to close.
        View handle = new View(getContext()) {
            final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            @Override protected void onDraw(Canvas c) {
                p.setColor(th.iSub);
                p.setAlpha(110);
                float w = 36 * dp, h = 4 * dp;
                c.drawRoundRect(getWidth() / 2f - w / 2, getHeight() / 2f - h / 2, getWidth() / 2f + w / 2, getHeight() / 2f + h / 2, h, h, p);
            }
        };
        handle.setOnTouchListener(new OnTouchListener() {
            float y0;
            @Override public boolean onTouch(View v, MotionEvent e) {
                if (e.getActionMasked() == MotionEvent.ACTION_DOWN) y0 = e.getRawY();
                else if (e.getActionMasked() == MotionEvent.ACTION_MOVE) sheet.setTranslationY(Math.min(0, e.getRawY() - y0));
                else if (e.getActionMasked() == MotionEvent.ACTION_UP || e.getActionMasked() == MotionEvent.ACTION_CANCEL) {
                    if (e.getRawY() - y0 < -40 * dp || Math.abs(e.getRawY() - y0) < 8 * dp) close();
                    else sheet.animate().translationY(0).setDuration(220).start();
                }
                return true;
            }
        });
        sheet.addView(handle, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, px(26)));
    }

    // ================================================================ state

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        IslandState.add(this);
        requestFocus();
        postDelayed(minuteTick, 60_000 - System.currentTimeMillis() % 60_000 + 50);
        // Entrance: sheet drops from the bar, dim fades in, sections cascade.
        dim.setAlpha(0f);
        dim.animate().alpha(1f).setDuration(260).start();
        sheet.setAlpha(0f);
        post(() -> {
            sheet.setTranslationY(-sheet.getHeight() * 0.35f);
            sheet.setScaleY(0.96f);
            sheet.setPivotY(0);
            sheet.animate().alpha(1f).translationY(0).scaleY(1f).setDuration(380).setInterpolator(new DecelerateInterpolator(2.4f)).start();
            for (int i = 0; i < content.getChildCount(); i++) {
                View v = content.getChildAt(i);
                v.setAlpha(0f);
                v.setTranslationY(-10 * dp);
                v.animate().alpha(1f).translationY(0).setStartDelay(60 + 28L * i).setDuration(300).setInterpolator(new DecelerateInterpolator(2f)).start();
            }
        });
    }

    @Override protected void onDetachedFromWindow() {
        IslandState.remove(this);
        removeCallbacks(minuteTick);
        super.onDetachedFromWindow();
    }

    @Override public void onIslandChanged() {
        if (!IslandState.screenOn) { closeNow(); return; }
        refresh();
    }

    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        if (e.getKeyCode() == KeyEvent.KEYCODE_BACK) {
            if (e.getAction() == KeyEvent.ACTION_UP) close();
            return true;
        }
        return super.dispatchKeyEvent(e);
    }

    private void refresh() {
        Date now = new Date();
        boolean h24 = Prefs.get(getContext()).getBoolean(Prefs.H24, false);
        clock.setText(new SimpleDateFormat(h24 ? "HH:mm" : "h:mm", Locale.getDefault()).format(now));
        date.setText(new SimpleDateFormat("EEEE, d MMMM", Locale.getDefault()).format(now));
        if (IslandState.battery >= 0) {
            String b = IslandState.battery + "%";
            if (IslandState.charging) b += IslandState.chargeLeftMs > 0 ? "\nFull in " + dur(IslandState.chargeLeftMs) : "\nCharging";
            batt.setText(b);
            batt.setTextColor(IslandState.charging ? 0xFF34C759 : IslandState.battery <= 15 ? 0xFFFF453A : th.iText);
        }

        boolean media = IslandState.hasMedia();
        mediaCard.setVisibility(media ? VISIBLE : GONE);
        if (media) {
            mediaTitle.setText(IslandState.title);
            mediaArtist.setText(IslandState.artist != null ? IslandState.artist : "");
            mediaArt.setImageBitmap(IslandState.art);
            playBtn.setType(IslandState.playing ? Icons.PAUSE : Icons.PLAY);
        }

        boolean[] on = {IslandState.wifi, IslandState.bt, IslandState.torch, IslandState.dnd, IslandState.timerRunning(), false, false, false};
        for (int i = 0; i < 8; i++) {
            tileIcons[i].setOn(on[i]);
            tileLabels[i].setTextColor(on[i] ? th.iText : th.iSub);
        }
        tileLabels[4].setText(IslandState.timerRunning() ? fmt(IslandState.timerEnd - IslandState.now()) : TILE_NAMES[4]);

        rebuildNotifications();
    }

    private void rebuildNotifications() {
        List<StatusBarNotification> ns = IslandState.notifs;
        StringBuilder sig = new StringBuilder();
        for (StatusBarNotification s : ns) sig.append(s.getKey()).append(s.getPostTime()).append('|');
        if (IslandState.listener == null) sig.append("nolistener");
        String sg = sig.toString();
        if (sg.equals(notifSig)) return;
        notifSig = sg;
        list.removeAllViews();
        boolean any = false;
        for (StatusBarNotification s : ns) { View row = row(s); if (row != null) { list.addView(row); any = true; } }
        boolean clearable = false;
        for (StatusBarNotification s : ns) clearable |= s.isClearable();
        clearAll.setVisibility(clearable ? VISIBLE : GONE);
        empty.setVisibility(any ? GONE : VISIBLE);
        if (IslandState.listener == null) {
            empty.setText("Allow \"Music & notifications\" in IslandBar to see notifications here");
            empty.setOnClickListener(v -> { host.startActivitySafe(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)); close(); });
        } else {
            empty.setText("No notifications");
            empty.setOnClickListener(null);
        }
    }

    private View row(StatusBarNotification sbn) {
        Notification n = sbn.getNotification();
        Bundle ex = n.extras;
        CharSequence title = ex != null ? ex.getCharSequence(Notification.EXTRA_TITLE) : null;
        CharSequence body = ex != null ? ex.getCharSequence(Notification.EXTRA_TEXT) : null;
        if (ex != null && ex.getCharSequence(Notification.EXTRA_BIG_TEXT) != null) body = ex.getCharSequence(Notification.EXTRA_BIG_TEXT);
        if (title == null && body == null) return null;
        if (locked) { title = label(sbn.getPackageName()); body = "Unlock to view"; }
        Context c = getContext();

        LinearLayout r = new LinearLayout(c);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setBackground(round(chipBg, 20));
        r.setPadding(px(12), px(12), px(14), px(12));
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        rlp.bottomMargin = px(8);
        r.setLayoutParams(rlp);

        ImageView icon = new ImageView(c);
        int isz = px(38);
        Drawable large = null;
        try { Icon li = locked ? null : n.getLargeIcon(); if (li != null) large = li.loadDrawable(c); } catch (Exception ignored) { }
        if (large != null) {
            icon.setImageDrawable(large);
            icon.setScaleType(ImageView.ScaleType.CENTER_CROP);
            icon.setOutlineProvider(ViewOutlineProvider.BACKGROUND);
            GradientDrawable bg = new GradientDrawable();
            bg.setShape(GradientDrawable.OVAL);
            bg.setColor(chipBg);
            icon.setBackground(bg);
            icon.setClipToOutline(true);
        } else {
            Drawable small = null;
            try { if (n.getSmallIcon() != null) small = n.getSmallIcon().loadDrawable(c); } catch (Exception ignored) { }
            GradientDrawable bg = new GradientDrawable();
            bg.setShape(GradientDrawable.OVAL);
            bg.setColor(n.color != 0 && n.color != Notification.COLOR_DEFAULT ? (n.color | 0xFF000000) : accent);
            icon.setBackground(bg);
            if (small != null) {
                small = small.mutate();
                small.setTint(isLight(n.color != 0 && n.color != Notification.COLOR_DEFAULT ? n.color | 0xFF000000 : accent) ? 0xFF111111 : 0xFFFFFFFF);
                icon.setImageDrawable(small);
            }
            icon.setPadding(px(9), px(9), px(9), px(9));
        }
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(isz, isz);
        ilp.topMargin = px(2);
        r.addView(icon, ilp);

        LinearLayout t = new LinearLayout(c);
        t.setOrientation(LinearLayout.VERTICAL);
        t.setPadding(px(12), 0, 0, 0);
        TextView app = text(label(sbn.getPackageName()) + "  ·  " + ago(sbn.getPostTime()), 11.5f, th.iSub, medium);
        app.setSingleLine(true);
        app.setEllipsize(TextUtils.TruncateAt.END);
        t.addView(app);
        if (title != null) {
            TextView tv = text(title.toString(), 15, th.iText, medium);
            tv.setSingleLine(true);
            tv.setEllipsize(TextUtils.TruncateAt.END);
            tv.setPadding(0, px(2), 0, 0);
            t.addView(tv);
        }
        if (body != null) {
            TextView bv = text(body.toString(), 13.5f, th.iSub, null);
            bv.setMaxLines(3);
            bv.setEllipsize(TextUtils.TruncateAt.END);
            bv.setPadding(0, px(1), 0, 0);
            t.addView(bv);
        }
        r.addView(t, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));

        r.setOnTouchListener(new SwipeToDismiss(sbn));
        return r;
    }

    /** Horizontal swipe dismisses; a tap opens the notification. Vertical drags go to the ScrollView. */
    private final class SwipeToDismiss implements OnTouchListener {
        private final StatusBarNotification sbn;
        private final int slop = ViewConfiguration.get(getContext()).getScaledTouchSlop();
        private float x0, y0;
        private boolean dragging, moved;

        SwipeToDismiss(StatusBarNotification sbn) { this.sbn = sbn; }

        @Override public boolean onTouch(View v, MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    x0 = e.getRawX(); y0 = e.getRawY(); dragging = false; moved = false;
                    v.animate().scaleX(0.98f).scaleY(0.98f).setDuration(90).start();
                    return true;
                case MotionEvent.ACTION_MOVE: {
                    float dx = e.getRawX() - x0, dy = e.getRawY() - y0;
                    if (!dragging && Math.abs(dx) > slop && Math.abs(dx) > Math.abs(dy)) {
                        dragging = true;
                        v.getParent().requestDisallowInterceptTouchEvent(true);
                    }
                    if (Math.abs(dx) > slop || Math.abs(dy) > slop) moved = true;
                    if (dragging) {
                        float k = sbn.isClearable() ? 1f : 0.25f;
                        v.setTranslationX(dx * k);
                        v.setAlpha(1f - Math.min(0.8f, Math.abs(dx * k) / v.getWidth()));
                    }
                    return true;
                }
                case MotionEvent.ACTION_UP: {
                    v.animate().scaleX(1f).scaleY(1f).setDuration(160).start();
                    float dx = e.getRawX() - x0;
                    if (dragging) {
                        if (sbn.isClearable() && Math.abs(dx) > v.getWidth() * 0.3f) dismissRow(v, sbn, Math.signum(dx));
                        else v.animate().translationX(0).alpha(1f).setDuration(220).setInterpolator(new DecelerateInterpolator()).start();
                    } else if (!moved) open(sbn);
                    return true;
                }
                case MotionEvent.ACTION_CANCEL:
                    v.animate().translationX(0).alpha(1f).scaleX(1f).scaleY(1f).setDuration(200).start();
                    return true;
            }
            return false;
        }
    }

    private void dismissRow(View v, StatusBarNotification sbn, float dir) {
        v.animate().translationX(dir * v.getWidth()).alpha(0f).setDuration(200).withEndAction(() -> {
            int h = v.getHeight();
            ValueAnimator va = ValueAnimator.ofInt(h, 0);
            va.setDuration(200);
            va.addUpdateListener(a -> {
                ViewGroup.LayoutParams lp = v.getLayoutParams();
                lp.height = (int) a.getAnimatedValue();
                v.setLayoutParams(lp);
            });
            va.addListener(new android.animation.AnimatorListenerAdapter() {
                @Override public void onAnimationEnd(android.animation.Animator a) { MediaListener.dismiss(sbn); }
            });
            va.start();
        }).start();
    }

    private void clearAllAnimated() {
        int n = list.getChildCount();
        for (int i = 0; i < n; i++) {
            View v = list.getChildAt(i);
            v.animate().translationX(v.getWidth()).alpha(0f).setStartDelay(35L * i).setDuration(220).start();
        }
        postDelayed(MediaListener::dismissAll, 35L * n + 230);
    }

    private void open(StatusBarNotification sbn) {
        Notification n = sbn.getNotification();
        if (n.contentIntent != null) host.launch(n.contentIntent);
        if ((n.flags & Notification.FLAG_AUTO_CANCEL) != 0) MediaListener.dismiss(sbn);
        close();
    }

    private void onTile(int i) {
        switch (i) {
            case 0: host.startActivitySafe(Actions.wifiPanel()); close(); break;
            case 1: host.startActivitySafe(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS)); close(); break;
            case 2: Actions.toggleTorch(getContext()); break;
            case 3: if (!Actions.toggleDnd(getContext())) { host.startActivitySafe(Actions.dndSettings()); close(); } break;
            case 4: IslandState.addTimer(getContext(), 60_000); break;
            case 5: close(); postDelayed(() -> host.globalAction(AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT), 450); break;
            case 6: close(); postDelayed(() -> host.globalAction(AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN), 300); break;
            default: host.startActivitySafe(new Intent(Settings.ACTION_SETTINGS)); close();
        }
    }

    private boolean onTileLong(int i) {
        switch (i) {
            case 0: host.startActivitySafe(new Intent(Settings.ACTION_WIFI_SETTINGS)); close(); return true;
            case 1: host.startActivitySafe(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS)); close(); return true;
            case 3: host.startActivitySafe(new Intent(Settings.ACTION_ZEN_MODE_PRIORITY_SETTINGS)); close(); return true;
            case 4: IslandState.cancelTimer(); return true;
            case 7: host.startActivitySafe(new Intent(getContext(), MainActivity.class)); close(); return true;
            default: return false;
        }
    }

    void close() {
        if (closing) return;
        closing = true;
        dim.animate().alpha(0f).setDuration(200).start();
        sheet.animate().alpha(0f).translationY(-sheet.getHeight() * 0.3f).scaleY(0.97f).setDuration(220)
                .setInterpolator(new AccelerateInterpolator(1.6f)).withEndAction(host::closePanel).start();
    }

    private void closeNow() {
        if (closing) return;
        closing = true;
        host.closePanel();
    }

    // ================================================================ helpers

    private final class MaxScroll extends ScrollView {
        MaxScroll(Context c) { super(c); }
        @Override protected void onMeasure(int w, int h) {
            int max = getResources().getDisplayMetrics().heightPixels - topPx - px(96);
            super.onMeasure(w, MeasureSpec.makeMeasureSpec(max, MeasureSpec.AT_MOST));
        }
    }

    /** Small view that draws one of the shared vector icons. */
    private final class IconView extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private int type, color;
        private final float size;

        IconView(Context c, int type, int color, float sizeDp) {
            super(c);
            this.type = type; this.color = color; this.size = sizeDp * dp;
            pressable(this);
        }

        void setType(int t) { if (t != type) { type = t; invalidate(); } }
        void setColor(int c) { if (c != color) { color = c; invalidate(); } }

        @Override protected void onDraw(Canvas c) {
            Icons.draw(c, p, type, getWidth() / 2f, getHeight() / 2f, size, color, dp);
        }
    }

    private void pressable(View v) {
        v.setOnTouchListener((view, e) -> {
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN)
                view.animate().scaleX(0.94f).scaleY(0.94f).setDuration(80).start();
            else if (e.getActionMasked() == MotionEvent.ACTION_UP || e.getActionMasked() == MotionEvent.ACTION_CANCEL)
                view.animate().scaleX(1f).scaleY(1f).setDuration(260).setInterpolator(new android.view.animation.OvershootInterpolator(3f)).start();
            return false;
        });
    }

    private String label(String pkg) {
        String l = labels.get(pkg);
        if (l != null) return l;
        try {
            PackageManager pm = getContext().getPackageManager();
            l = String.valueOf(pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)));
        } catch (Exception e) {
            int dot = pkg.lastIndexOf('.');
            l = dot >= 0 ? pkg.substring(dot + 1) : pkg;
        }
        labels.put(pkg, l);
        return l;
    }

    private TextView text(String s, float size, int color, Typeface tf) {
        TextView t = new TextView(getContext());
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(color);
        t.setTypeface(tf != null ? tf : Typeface.create("sans-serif", Typeface.NORMAL));
        return t;
    }

    private GradientDrawable round(int color, float r) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(r * dp);
        if (color == chipBg) g.setStroke(Math.max(1, px(0.8f)), th.light ? 0x14000000 : 0x1AFFFFFF);
        return g;
    }

    /** Frosted-glass sheet: translucent dark gradient, rim light and an accent haze in the corner. */
    private android.graphics.drawable.Drawable glassSheet() {
        final float rad = 30 * dp;
        return new android.graphics.drawable.Drawable() {
            final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            final android.graphics.RectF r = new android.graphics.RectF();
            android.graphics.Shader body, rim, haze, haze2;
            int lw = -1, lh = -1;
            @Override public void draw(Canvas c) {
                android.graphics.Rect b = getBounds();
                if (b.width() != lw || b.height() != lh) {
                    lw = b.width(); lh = b.height();
                    int base = th.light ? 0xF2F4F6FA : 0xEE101218;
                    int base2 = th.light ? 0xF2E9ECF2 : 0xF2080A0E;
                    body = new android.graphics.LinearGradient(0, 0, 0, lh, base, base2, android.graphics.Shader.TileMode.CLAMP);
                    rim = new android.graphics.LinearGradient(0, 0, 0, lh, th.light ? 0x33000000 : 0x55FFFFFF, 0x0AFFFFFF, android.graphics.Shader.TileMode.CLAMP);
                    haze = new android.graphics.RadialGradient(lw * 0.85f, 0, lw * 0.75f, (accent & 0xFFFFFF) | 0x30000000, 0, android.graphics.Shader.TileMode.CLAMP);
                    haze2 = new android.graphics.RadialGradient(0, lh * 0.55f, lw * 0.7f, 0x18B06BFF, 0, android.graphics.Shader.TileMode.CLAMP);
                }
                r.set(b);
                p.setStyle(Paint.Style.FILL);
                p.setShader(body); c.drawRoundRect(r, rad, rad, p);
                p.setShader(haze); c.drawRoundRect(r, rad, rad, p);
                p.setShader(haze2); c.drawRoundRect(r, rad, rad, p);
                p.setShader(rim); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.2f * dp);
                r.inset(0.6f * dp, 0.6f * dp);
                c.drawRoundRect(r, rad, rad, p);
                p.setShader(null);
            }
            @Override public void setAlpha(int a) { }
            @Override public void setColorFilter(android.graphics.ColorFilter f) { }
            @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
            @Override public void getOutline(Outline o) { o.setRoundRect(getBounds(), rad); }
        };
    }

    /**
     * Glass bubble toggle: translucent sphere with specular highlight and rim; when on it fills
     * with the accent, glows, and the colour change is animated. Tapping pops it with a spring.
     */
    private final class Bubble extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int type;
        private float onT, onTarget;
        private ValueAnimator anim;
        private android.graphics.Shader shine;
        private float shineR = -1;

        Bubble(Context c, int type) {
            super(c);
            this.type = type;
            setClickable(true);
            setLayerType(LAYER_TYPE_HARDWARE, null);
        }

        void setOn(boolean on) {
            float t = on ? 1 : 0;
            if (t == onTarget) return;
            onTarget = t;
            if (anim != null) anim.cancel();
            if (!isAttachedToWindow()) { onT = t; invalidate(); return; }
            anim = ValueAnimator.ofFloat(onT, t);
            anim.setDuration(320);
            anim.setInterpolator(new DecelerateInterpolator(1.8f));
            anim.addUpdateListener(a -> { onT = (float) a.getAnimatedValue(); invalidate(); });
            anim.start();
        }

        void pop() {
            animate().cancel();
            setScaleX(0.86f); setScaleY(0.86f);
            animate().scaleX(1f).scaleY(1f).setDuration(420).setInterpolator(new android.view.animation.OvershootInterpolator(3.2f)).start();
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) animate().scaleX(0.9f).scaleY(0.9f).setDuration(90).start();
            else if (e.getActionMasked() == MotionEvent.ACTION_CANCEL) animate().scaleX(1f).scaleY(1f).setDuration(200).start();
            return super.onTouchEvent(e);
        }

        @Override protected void onDraw(Canvas c) {
            float cx = getWidth() / 2f, cy = getHeight() / 2f, r = Math.min(cx, cy) - 4 * dp;
            // Outer glow when on
            if (onT > 0.01f) {
                p.setShader(new android.graphics.RadialGradient(cx, cy, r + 4 * dp, new int[]{(accent & 0xFFFFFF) | ((int) (onT * 110) << 24), 0}, new float[]{0.7f, 1f}, android.graphics.Shader.TileMode.CLAMP));
                c.drawCircle(cx, cy, r + 4 * dp, p);
            }
            // Body: glass when off, accent sphere when on
            int off = th.light ? 0x16000000 : 0x1CFFFFFF;
            int fill = Themes.lerp(off, accent, onT);
            int deep = Themes.lerp(th.light ? 0x26000000 : 0x0AFFFFFF, darker(accent), onT);
            p.setShader(new android.graphics.LinearGradient(cx, cy - r, cx, cy + r, fill, deep, android.graphics.Shader.TileMode.CLAMP));
            c.drawCircle(cx, cy, r, p);
            // Specular highlight
            if (shineR != r) {
                shineR = r;
                shine = new android.graphics.RadialGradient(cx - r * 0.35f, cy - r * 0.55f, r * 0.9f, new int[]{0x55FFFFFF, 0x10FFFFFF, 0}, new float[]{0, 0.4f, 1}, android.graphics.Shader.TileMode.CLAMP);
            }
            p.setShader(shine);
            c.drawCircle(cx, cy, r, p);
            p.setShader(null);
            // Rim
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(1f * dp);
            p.setColor(Themes.lerp(th.light ? 0x22000000 : 0x33FFFFFF, 0x66FFFFFF, onT));
            c.drawCircle(cx, cy, r - 0.5f * dp, p);
            p.setStyle(Paint.Style.FILL);
            int fg = Themes.lerp(th.iText, isLight(accent) ? 0xFF111111 : 0xFFFFFFFF, onT);
            Icons.draw(c, p, type, cx, cy, r * 0.36f, fg, dp);
        }
    }

    private static int darker(int c) {
        return Color.rgb((int) (Color.red(c) * 0.55f), (int) (Color.green(c) * 0.55f), (int) (Color.blue(c) * 0.55f));
    }

    private int px(float v) { return Math.round(v * dp); }

    private static boolean isLight(int c) {
        return (0.299 * Color.red(c) + 0.587 * Color.green(c) + 0.114 * Color.blue(c)) > 150;
    }

    private static String ago(long t) {
        long m = (System.currentTimeMillis() - t) / 60000;
        if (m < 1) return "now";
        if (m < 60) return m + "m";
        if (m < 24 * 60) return (m / 60) + "h";
        return (m / 1440) + "d";
    }

    private static String fmt(long ms) {
        long s = Math.max(0, (ms + 999) / 1000);
        return String.format(Locale.US, "%d:%02d", s / 60, s % 60);
    }

    private static String dur(long ms) {
        long m = Math.max(1, ms / 60000);
        return m >= 60 ? (m / 60) + "h " + (m % 60) + "m" : m + " min";
    }
}
