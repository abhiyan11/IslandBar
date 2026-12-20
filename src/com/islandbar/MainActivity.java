package com.islandbar;

import android.Manifest;
import android.app.Activity;
import android.app.NotificationManager;
import android.content.ComponentName;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.PowerManager;
import android.provider.Settings;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

public class MainActivity extends Activity implements IslandState.Listener {

    private static final int BG = 0xFF0A0B0E, CARD = 0xFF131519, CHIP = 0xFF1E2128, LINE = 0xFF262A33,
            TEXT = 0xFFF4F5F7, SUB = 0xFF8B919C, ACC = 0xFFFFFFFF, OK = 0xFF34C759, WARN = 0xFFFF9F0A;

    private SharedPreferences prefs;
    private float dp;
    private LinearLayout col;
    private final List<Runnable> refreshers = new ArrayList<>();
    private final List<View> animated = new ArrayList<>();
    private TextView demoBtn;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = Prefs.get(this);
        dp = getResources().getDisplayMetrics().density;
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(BG);
        scroll.setClipToPadding(false);
        scroll.setVerticalScrollBarEnabled(false);
        col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(px(16), px(12), px(16), px(40));
        scroll.addView(col);
        scroll.setOnApplyWindowInsetsListener((v, in) -> {
            v.setPadding(in.getSystemWindowInsetLeft(), in.getSystemWindowInsetTop(), in.getSystemWindowInsetRight(), in.getSystemWindowInsetBottom());
            return in;
        });
        setContentView(scroll);
        build();
        // Staggered entrance
        for (int i = 0; i < animated.size(); i++) {
            View v = animated.get(i);
            v.setAlpha(0f);
            v.setTranslationY(px(18));
            v.animate().alpha(1f).translationY(0).setStartDelay(40L * i).setDuration(420)
                    .setInterpolator(new DecelerateInterpolator(2.2f)).start();
        }
    }

    @Override protected void onStart() {
        super.onStart();
        StatusMonitor.acquire(this);
    }

    @Override protected void onStop() {
        StatusMonitor.release();
        super.onStop();
    }

    @Override protected void onResume() {
        super.onResume();
        IslandState.add(this);
        for (Runnable r : refreshers) r.run();
    }

    @Override protected void onPause() {
        IslandState.remove(this);
        super.onPause();
    }

    @Override public void onIslandChanged() {
        if (demoBtn != null) demoBtn.setText(IslandState.demo && IslandState.title != null ? "Stop music" : "Play music");
    }

    @Override public void onRequestPermissionsResult(int code, String[] perms, int[] res) {
        super.onRequestPermissionsResult(code, perms, res);
        for (Runnable r : refreshers) r.run();
        prefs.edit().putBoolean(Prefs.NET_LABEL, !prefs.getBoolean(Prefs.NET_LABEL, true)).apply();
        prefs.edit().putBoolean(Prefs.NET_LABEL, !prefs.getBoolean(Prefs.NET_LABEL, true)).apply();
    }

    // ================================================================ layout

    private void build() {
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.VERTICAL);
        head.setPadding(px(4), px(10), px(4), px(18));
        head.addView(text("IslandBar", 32, TEXT, Typeface.create("sans-serif-medium", Typeface.NORMAL)));
        TextView sub = text("Your status bar, redesigned.", 15, SUB, null);
        sub.setPadding(0, px(4), 0, 0);
        head.addView(sub);
        add(head);

        add(previewCard());

        // ---- Setup
        LinearLayout setup = card("Setup");
        setup.addView(step("Status bar overlay", "Accessibility → Downloaded apps → IslandBar → On",
                this::accEnabled, () -> open(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))));
        setup.addView(step("Music & notifications", "Shows what's playing and your notification icons",
                this::notifEnabled, () -> open(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))));
        setup.addView(step("Never close it", "Ignore battery optimisation so the bar is always on",
                this::batteryOk, this::askBattery));
        setup.addView(step("Autostart (Xiaomi)", "Security → Permissions → Autostart → IslandBar",
                null, this::openAutostart));
        setup.addView(step("Battery saver: No restrictions (Xiaomi)", "App battery saver → IslandBar → No restrictions",
                null, this::openMiuiBattery));
        setup.addView(step("4G / 5G label", "Optional: lets the bar show your network type",
                () -> checkSelfPermission(Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED,
                () -> requestPermissions(new String[]{Manifest.permission.READ_PHONE_STATE}, 1)));
        setup.addView(step("Live music dots", "Optional: the pill's dots dance to your actual music. Android calls this the microphone permission; IslandBar never records",
                () -> checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED,
                () -> requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 2)));
        setup.addView(step("Focus tile", "Optional: lets the control card toggle Do Not Disturb",
                () -> getSystemService(NotificationManager.class).isNotificationPolicyAccessGranted(),
                () -> open(new Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))));
        TextView tip = text("Switch greyed out? Open App info → ⋮ → Allow restricted settings. "
                + "Also lock IslandBar in Recents (pull its card down) so MIUI never clears it.", 12.5f, SUB, null);
        tip.setPadding(0, px(12), 0, px(10));
        setup.addView(tip);
        setup.addView(pillButton("Open App info", false, v -> open(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName())))));

        // ---- Appearance
        LinearLayout look = card("Appearance");
        look.addView(themeGrid());
        look.addView(label("Accent"));
        look.addView(accentRow());
        look.addView(label("Bar"));
        look.addView(chips(Themes.BAR_STYLE, Prefs.BAR_STYLE, 0));
        look.addView(label("Island effect"));
        look.addView(chips(Themes.EFFECTS, Prefs.EFFECT, 1));
        look.addView(label("Motion"));
        look.addView(chips(Themes.MOTION, Prefs.MOTION, 0));
        look.addView(label("Island position"));
        look.addView(chips(Themes.ISLAND_POS, Prefs.ISLAND_POS, 0));

        // ---- Status bar
        LinearLayout sb = card("Status bar");
        sb.addView(label("Battery"));
        sb.addView(chips(Themes.BATT_STYLE, Prefs.BATT_STYLE, 0));
        sb.addView(divider());
        sb.addView(toggle("Seconds on clock", null, Prefs.SECONDS, false));
        sb.addView(toggle("Date next to clock", null, Prefs.DATE, false));
        sb.addView(toggle("24-hour time", null, Prefs.H24, false));
        sb.addView(toggle("Notification icons", null, Prefs.NOTIF_ICONS, true));
        sb.addView(toggle("Network speed", "Updates every 2 s while the screen is on", Prefs.NET_SPEED, false));
        sb.addView(toggle("4G / 5G label", "Needs the optional phone permission above", Prefs.NET_LABEL, true));
        sb.addView(divider());
        sb.addView(slider("Bar height", Prefs.BAR_ADJ, 0, -6, 12, "dp", true));
        sb.addView(slider("Side margins", Prefs.SIDE_PAD, 14, 4, 32, "dp", false));

        // ---- Island
        LinearLayout isl = card("Island");
        isl.addView(toggle("Music", "Cover art and live equaliser while something plays", Prefs.MEDIA, true));
        isl.addView(toggle("Notification banners", "New messages drop out of the bar", Prefs.PEEKS, true));
        isl.addView(toggle("Charging animation", "Plus a low-battery alert at 15%", Prefs.CHARGING, true));
        isl.addView(toggle("Privacy dots", "Green camera, orange microphone", Prefs.PRIVACY, true));
        isl.addView(toggle("Colour from album art", null, Prefs.ADAPTIVE, true));
        isl.addView(slider("Island size", Prefs.SIZE, 100, 80, 130, "%", false));

        // ---- Gestures
        LinearLayout ges = card("Gestures");
        ges.addView(toggle("Orb pill only", "The top shows only the glass pill: orb, progress line and audio dots. Turn off for the full status bar", Prefs.MINIMAL, true));
        ges.addView(toggle("IslandBar panel", "Swipe down opens IslandBar's own notifications and toggles instead of Android's shade", Prefs.OWN_PANEL, true));
        ges.addView(toggle("Tap bar opens panel", "Tapping the island itself opens the island card", Prefs.TAP_CARD, true));
        ges.addView(toggle("Split swipe (Android shade only)", "Left: notifications · Right: quick settings, when the IslandBar panel is off", Prefs.SPLIT_SWIPE, true));
        ges.addView(toggle("Double-tap bar to lock", null, Prefs.DOUBLE_LOCK, false));
        ges.addView(toggle("Haptics", null, Prefs.HAPTICS, true));

        // ---- Battery
        LinearLayout bat = card("Battery & behaviour");
        bat.addView(toggle("Eco mode", "No looping effects. The bar only redraws when something changes", Prefs.ECO, false));
        bat.addView(toggle("Auto eco below 20%", null, Prefs.AUTO_ECO, true));
        bat.addView(toggle("Hide in fullscreen", "Videos and games get the whole screen", Prefs.HIDE_FULL, true));
        bat.addView(toggle("Keep-alive notification", "A silent, hidden notification that stops Android from closing the bar", Prefs.KEEP_ALIVE, true));

        // ---- Try
        LinearLayout tryit = card("Try it");
        LinearLayout r1 = row();
        demoBtn = pillButton("Play music", false, v -> toggleDemo());
        r1.addView(demoBtn, weight());
        r1.addView(pillButton("Plug in", false, v -> { if (IslandState.battery < 0) IslandState.battery = 72; IslandState.alert(1, "Charging", null, 3500); }), weight());
        r1.addView(pillButton("New message", false, v -> IslandState.peek(null, false, "Messages", "Sam: Rooftop at 8? Bring the speaker", null)), weight());
        tryit.addView(r1);
        LinearLayout r2 = row();
        r2.addView(pillButton("Timer 1 min", false, v -> IslandState.addTimer(this, 60_000)), weight());
        r2.addView(pillButton("Timer 5 min", false, v -> IslandState.addTimer(this, 300_000)), weight());
        r2.addView(pillButton("Stop timer", false, v -> IslandState.cancelTimer()), weight());
        tryit.addView(r2);

        LinearLayout help = card("How to use");
        help.addView(text("Swipe down or tap the bar — IslandBar panel: notifications, music, toggles, volume\n"
                + "Tap the island — island card · Swipe a notification sideways — dismiss\n"
                + "Swipe up on the island — dismiss\nLong-press — open the playing app, or these settings\n"
                + "Long-press Wi-Fi / Bluetooth / Timer tiles — settings / cancel\nDrag the progress or volume bar — seek / volume", 13.5f, SUB, null));

        TextView foot = text("IslandBar 4.0", 12, 0xFF4A4F59, null);
        foot.setGravity(Gravity.CENTER);
        foot.setPadding(0, px(22), 0, 0);
        add(foot);
    }

    private View previewCard() {
        FrameLayout f = new FrameLayout(this);
        GradientDrawable wall = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{0xFF2B3A67, 0xFF11131C, 0xFF3A1F3D});
        wall.setCornerRadius(28 * dp);
        f.setBackground(wall);
        f.setClipToOutline(true);
        BarView preview = new BarView(this, true, null);
        f.addView(preview, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(150)));
        TextView hint = text("Live preview · try the buttons below", 12, 0x99FFFFFF, null);
        FrameLayout.LayoutParams hl = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        hl.bottomMargin = px(14);
        f.addView(hint, hl);
        f.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(170)));
        return f;
    }

    // ================================================================ setup helpers

    interface Check { boolean ok(); }

    private boolean accEnabled() {
        String s = Settings.Secure.getString(getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        ComponentName me = new ComponentName(this, IslandService.class);
        return s != null && (s.contains(me.flattenToString()) || s.contains(me.flattenToShortString()));
    }

    private boolean notifEnabled() {
        String s = Settings.Secure.getString(getContentResolver(), "enabled_notification_listeners");
        return s != null && s.contains(getPackageName());
    }

    private boolean batteryOk() {
        PowerManager pm = getSystemService(PowerManager.class);
        return pm != null && pm.isIgnoringBatteryOptimizations(getPackageName());
    }

    private void askBattery() {
        if (!open(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + getPackageName()))))
            open(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
    }

    private void openAutostart() {
        Intent i = new Intent().setComponent(new ComponentName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"));
        if (!open(i)) open(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName())));
    }

    private void openMiuiBattery() {
        Intent i = new Intent("miui.intent.action.HIDDEN_APPS_CONFIG_ACTIVITY")
                .putExtra("package_name", getPackageName()).putExtra("package_label", "IslandBar");
        if (!open(i)) open(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName())));
    }

    private boolean open(Intent i) {
        try { startActivity(i); return true; } catch (Exception e) { return false; }
    }

    private void toggleDemo() {
        if (IslandState.demo && IslandState.title != null) {
            IslandState.demo = false;
            IslandState.title = null;
            IslandState.art = null;
            IslandState.setPlaying(false);
            IslandState.lastPlayAt = 0;
        } else {
            IslandState.demo = true;
            IslandState.controller = null;
            IslandState.title = "Glass Horizon";
            IslandState.artist = "Aether Drift";
            IslandState.duration = 214_000;
            IslandState.demoPos = 31_000;
            IslandState.demoPosAt = IslandState.now();
            IslandState.mediaDismissed = false;
            IslandState.art = demoArt();
            IslandState.artColor = IslandState.vividColor(IslandState.art);
            IslandState.setPlaying(true);
        }
        IslandState.changed();
    }

    private Bitmap demoArt() {
        Bitmap b = Bitmap.createBitmap(160, 160, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(new LinearGradient(0, 0, 160, 160, 0xFF3A7BFF, 0xFF0B1030, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, 160, 160, p);
        p.setShader(new RadialGradient(110, 50, 70, 0xCCFF7EB6, 0, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, 160, 160, p);
        p.setShader(new RadialGradient(40, 120, 60, 0xAA5CE1E6, 0, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, 160, 160, p);
        return b;
    }

    // ================================================================ widgets

    private int px(float v) { return Math.round(v * dp); }

    private void add(View v) {
        col.addView(v);
        animated.add(v);
    }

    private TextView text(String s, float size, int color, Typeface tf) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(color);
        t.setTypeface(tf != null ? tf : Typeface.create("sans-serif", Typeface.NORMAL));
        t.setLineSpacing(0, 1.18f);
        return t;
    }

    private GradientDrawable round(int color, float r) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(r * dp);
        return g;
    }

    /** Springy press feedback for anything tappable. */
    private void pressable(View v) {
        v.setOnTouchListener((view, e) -> {
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN)
                view.animate().scaleX(0.96f).scaleY(0.96f).setDuration(90).setStartDelay(0).start();
            else if (e.getActionMasked() == MotionEvent.ACTION_UP || e.getActionMasked() == MotionEvent.ACTION_CANCEL)
                view.animate().scaleX(1f).scaleY(1f).setDuration(320).setInterpolator(new OvershootInterpolator(3f)).start();
            return false;
        });
    }

    private LinearLayout card(String title) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(round(CARD, 24));
        c.setPadding(px(18), px(16), px(18), px(16));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = px(12);
        c.setLayoutParams(lp);
        TextView t = text(title, 13, SUB, Typeface.create("sans-serif-medium", Typeface.NORMAL));
        t.setAllCaps(true);
        t.setLetterSpacing(0.08f);
        t.setPadding(0, 0, 0, px(8));
        c.addView(t);
        add(c);
        return c;
    }

    private TextView label(String s) {
        TextView t = text(s, 13.5f, SUB, null);
        t.setPadding(0, px(14), 0, px(8));
        return t;
    }

    private View divider() {
        View v = new View(this);
        v.setBackgroundColor(LINE);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, px(0.6f)));
        lp.setMargins(0, px(12), 0, px(4));
        v.setLayoutParams(lp);
        return v;
    }

    private LinearLayout row() {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setPadding(0, px(4), 0, px(4));
        return r;
    }

    private LinearLayout.LayoutParams weight() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, px(44), 1);
        lp.setMargins(px(3), 0, px(3), 0);
        return lp;
    }

    private TextView pillButton(String s, boolean primary, View.OnClickListener l) {
        TextView b = text(s, 14, primary ? 0xFF0A0B0E : TEXT, Typeface.create("sans-serif-medium", Typeface.NORMAL));
        b.setGravity(Gravity.CENTER);
        b.setBackground(round(primary ? ACC : CHIP, 22));
        b.setPadding(px(16), px(11), px(16), px(11));
        b.setOnClickListener(l);
        pressable(b);
        return b;
    }

    private View step(String title, String sub, Check check, Runnable action) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(0, px(9), 0, px(9));
        TextView dot = text("", 13, 0xFF0A0B0E, Typeface.create("sans-serif", Typeface.BOLD));
        dot.setGravity(Gravity.CENTER);
        r.addView(dot, new LinearLayout.LayoutParams(px(24), px(24)));
        LinearLayout t = new LinearLayout(this);
        t.setOrientation(LinearLayout.VERTICAL);
        t.setPadding(px(12), 0, px(8), 0);
        t.addView(text(title, 15, TEXT, Typeface.create("sans-serif-medium", Typeface.NORMAL)));
        t.addView(text(sub, 12.5f, SUB, null));
        r.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView go = text("Open", 13, TEXT, Typeface.create("sans-serif-medium", Typeface.NORMAL));
        go.setBackground(round(CHIP, 16));
        go.setPadding(px(14), px(7), px(14), px(7));
        r.addView(go);
        View.OnClickListener l = v -> action.run();
        r.setOnClickListener(l);
        go.setOnClickListener(l);
        pressable(go);
        refreshers.add(() -> {
            boolean ok = check != null && check.ok();
            GradientDrawable g = new GradientDrawable();
            g.setShape(GradientDrawable.OVAL);
            if (check == null) { g.setColor(0x00000000); g.setStroke(px(1.5f), LINE); dot.setText(""); }
            else if (ok) { g.setColor(OK); dot.setText("✓"); }
            else { g.setColor(0x00000000); g.setStroke(px(1.5f), WARN); dot.setText(""); }
            dot.setBackground(g);
            go.setText(ok ? "Done" : "Open");
            go.setTextColor(ok ? SUB : TEXT);
        });
        return r;
    }

    private View themeGrid() {
        LinearLayout grid = new LinearLayout(this);
        grid.setOrientation(LinearLayout.VERTICAL);
        final List<View> cells = new ArrayList<>();
        LinearLayout r = null;
        for (int i = 0; i < Themes.ALL.length; i++) {
            if (i % 4 == 0) { r = row(); grid.addView(r); }
            final int idx = i;
            Themes.T t = Themes.ALL[i];
            LinearLayout cell = new LinearLayout(this);
            cell.setOrientation(LinearLayout.VERTICAL);
            cell.setGravity(Gravity.CENTER);
            cell.setPadding(0, px(10), 0, px(9));
            // Mini status bar swatch
            View sw = new View(this);
            GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{t.bar, t.island, t.bar});
            g.setCornerRadius(10 * dp);
            g.setStroke(px(1), t.light ? 0x33000000 : (t.accent & 0x00FFFFFF) | 0x88000000);
            sw.setBackground(g);
            cell.addView(sw, new LinearLayout.LayoutParams(px(52), px(22)));
            TextView n = text(t.name, 12, TEXT, null);
            n.setPadding(0, px(7), 0, 0);
            cell.addView(n);
            cell.setOnClickListener(v -> { prefs.edit().putInt(Prefs.THEME, idx).apply(); refreshAll(); });
            pressable(cell);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
            lp.setMargins(px(3), 0, px(3), 0);
            r.addView(cell, lp);
            cells.add(cell);
        }
        refreshers.add(() -> {
            int sel = prefs.getInt(Prefs.THEME, 0);
            for (int i = 0; i < cells.size(); i++) {
                GradientDrawable bg = round(i == sel ? CHIP : 0x00000000, 16);
                if (i == sel) bg.setStroke(px(1), 0xFF3A3F4B);
                cells.get(i).setBackground(bg);
            }
        });
        return grid;
    }

    private View accentRow() {
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        hs.addView(r);
        final List<TextView> dots = new ArrayList<>();
        for (int i = 0; i < Themes.ACCENTS.length; i++) {
            final int idx = i;
            TextView d = text(i == 0 ? "A" : "", 12, TEXT, Typeface.create("sans-serif-medium", Typeface.NORMAL));
            d.setGravity(Gravity.CENTER);
            d.setOnClickListener(v -> { prefs.edit().putInt(Prefs.ACCENT, idx).apply(); refreshAll(); });
            pressable(d);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(px(34), px(34));
            lp.rightMargin = px(10);
            r.addView(d, lp);
            dots.add(d);
        }
        refreshers.add(() -> {
            int sel = prefs.getInt(Prefs.ACCENT, 0);
            for (int i = 0; i < dots.size(); i++) {
                GradientDrawable g = new GradientDrawable();
                g.setShape(GradientDrawable.OVAL);
                g.setColor(i == 0 ? CHIP : Themes.ACCENTS[i]);
                g.setStroke(px(i == sel ? 2.5f : 0), TEXT);
                dots.get(i).setBackground(g);
                dots.get(i).animate().scaleX(i == sel ? 1.1f : 1f).scaleY(i == sel ? 1.1f : 1f).setDuration(200).start();
            }
        });
        return hs;
    }

    private void refreshAll() { for (Runnable r : refreshers) r.run(); }

    private View chips(String[] labels, String key, int def) {
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        hs.addView(r);
        final List<TextView> all = new ArrayList<>();
        for (int i = 0; i < labels.length; i++) {
            final int idx = i;
            TextView c = text(labels[i], 13.5f, TEXT, Typeface.create("sans-serif-medium", Typeface.NORMAL));
            c.setPadding(px(16), px(9), px(16), px(9));
            c.setOnClickListener(v -> { prefs.edit().putInt(key, idx).apply(); refreshAll(); });
            pressable(c);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = px(8);
            r.addView(c, lp);
            all.add(c);
        }
        refreshers.add(() -> {
            int sel = prefs.getInt(key, def);
            for (int i = 0; i < all.size(); i++) {
                all.get(i).setBackground(round(i == sel ? ACC : CHIP, 20));
                all.get(i).setTextColor(i == sel ? 0xFF0A0B0E : TEXT);
            }
        });
        return hs;
    }

    private View slider(String title, String key, int def, int min, int max, String unit, boolean signed) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(0, px(8), 0, px(2));
        LinearLayout head = new LinearLayout(this);
        head.addView(text(title, 15, TEXT, null), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView val = text("", 13, SUB, null);
        head.addView(val);
        c.addView(head);
        SeekBar sb = new SeekBar(this);
        sb.setMax(max - min);
        int cur = prefs.getInt(key, def);
        sb.setProgress(cur - min);
        val.setText(((signed && cur > 0) ? "+" : "") + cur + " " + unit);
        sb.setProgressTintList(ColorStateList.valueOf(ACC));
        sb.setThumbTintList(ColorStateList.valueOf(TEXT));
        sb.setProgressBackgroundTintList(ColorStateList.valueOf(LINE));
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean user) {
                int v = p + min;
                val.setText(((signed && v > 0) ? "+" : "") + v + " " + unit);
                if (user) prefs.edit().putInt(key, v).apply();
            }
            @Override public void onStartTrackingTouch(SeekBar s) { }
            @Override public void onStopTrackingTouch(SeekBar s) { }
        });
        c.addView(sb);
        return c;
    }

    private View toggle(String title, String sub, String key, boolean def) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(0, px(10), 0, px(10));
        LinearLayout t = new LinearLayout(this);
        t.setOrientation(LinearLayout.VERTICAL);
        t.addView(text(title, 15, TEXT, null));
        if (sub != null) t.addView(text(sub, 12.5f, SUB, null));
        r.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        Switch s = new Switch(this);
        s.setChecked(prefs.getBoolean(key, def));
        int[][] states = {{android.R.attr.state_checked}, {}};
        s.setThumbTintList(new ColorStateList(states, new int[]{0xFF0A0B0E, 0xFF9AA0AA}));
        s.setTrackTintList(new ColorStateList(states, new int[]{OK, LINE}));
        s.setOnCheckedChangeListener((v, on) -> prefs.edit().putBoolean(key, on).apply());
        r.addView(s);
        r.setOnClickListener(v -> s.toggle());
        return r;
    }
}
