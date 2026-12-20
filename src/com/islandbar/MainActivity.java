package com.islandbar;

import android.Manifest;
import android.app.Activity;
import android.content.ComponentName;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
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

/** AQUA settings: setup checklist, live preview and every customisation option. */
public class MainActivity extends Activity {

    // Dark glass palette for the settings screen itself
    private static final int BG = 0xFF07080D, CARD = 0xFF12141C, CHIP = 0xFF1C1F2A, LINE = 0xFF272B38,
            TEXT = 0xFFF3F5FA, SUB = 0xFF8B92A5, ACC = 0xFF6C8BFF, OK = 0xFF34C77B, WARN = 0xFFFFA733;

    private SharedPreferences prefs;
    private float dp;
    private LinearLayout col;
    private final List<Runnable> refreshers = new ArrayList<>();
    private final List<View> animated = new ArrayList<>();
    private AquaView preview;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = Prefs.get(this);
        dp = getResources().getDisplayMetrics().density;
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);

        ScrollView scroll = new ScrollView(this);
        scroll.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{0xFF0B0F1C, 0xFF07080D, 0xFF110A1A}));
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
        for (int i = 0; i < animated.size(); i++) {
            View v = animated.get(i);
            v.setAlpha(0f);
            v.setTranslationY(px(18));
            v.animate().alpha(1f).translationY(0).setStartDelay(35L * Math.min(i, 8)).setDuration(420)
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
        refreshAll();
    }

    @Override public void onRequestPermissionsResult(int code, String[] perms, int[] res) {
        super.onRequestPermissionsResult(code, perms, res);
        refreshAll();
    }

    // ================================================================ layout

    private void build() {
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(px(4), px(10), px(4), px(14));
        LinearLayout ht = new LinearLayout(this);
        ht.setOrientation(LinearLayout.VERTICAL);
        TextView title = text("AQUA", 34, TEXT, Typeface.create("sans-serif-light", Typeface.NORMAL));
        title.setLetterSpacing(0.12f);
        ht.addView(title);
        ht.addView(text("Liquid glass island", 14, SUB, null));
        head.addView(ht, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        Switch master = new Switch(this);
        master.setChecked(prefs.getBoolean(Prefs.ENABLED, true));
        tint(master);
        master.setOnCheckedChangeListener((v, on) -> prefs.edit().putBoolean(Prefs.ENABLED, on).apply());
        head.addView(master);
        add(head);

        add(previewCard());

        // ---- Setup
        LinearLayout setup = card("Setup");
        setup.addView(step("Island overlay", "Accessibility → Downloaded apps → AQUA → On. Lets AQUA draw at the top of the screen",
                this::accEnabled, () -> open(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))));
        setup.addView(step("Music & notifications", "Notification access, for media sessions and message previews",
                this::notifEnabled, () -> open(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))));
        setup.addView(step("Keep running", "Allow AQUA to run in the background (battery optimisation)",
                this::batteryOk, this::askBattery));
        setup.addView(step("Autostart (Xiaomi)", "Security → Permissions → Autostart → AQUA", null, this::openAutostart));
        setup.addView(step("Battery saver: No restrictions (Xiaomi)", "App battery saver → AQUA → No restrictions", null, this::openMiuiBattery));
        if (Build.VERSION.SDK_INT >= 31)
            setup.addView(step("Calls", "Phone permission, so the island can show calls",
                    () -> checkSelfPermission(Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED,
                    () -> requestPermissions(new String[]{Manifest.permission.READ_PHONE_STATE}, 1)));
        setup.addView(step("Live equaliser (optional)", "The equaliser follows your actual music. Android calls this the microphone permission; AQUA never records",
                () -> checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED,
                () -> requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 2)));
        setup.addView(step("Allow icon hiding (optional)", "Needs a computer once:\n" + IconHider.ADB + "\nTap to copy the command",
                () -> IconHider.canWrite(this),
                () -> {
                    android.content.ClipboardManager cm = getSystemService(android.content.ClipboardManager.class);
                    android.widget.Toast.makeText(this, "Command copied", android.widget.Toast.LENGTH_SHORT).show();
                }));
        TextView tip = text("Switch greyed out? Open App info → ⋮ → Allow restricted settings. On Xiaomi, also lock AQUA in Recents.", 12.5f, SUB, null);
        tip.setPadding(0, px(12), 0, px(10));
        setup.addView(tip);
        setup.addView(pillButton("Open App info", false, v -> open(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName())))));

        // ---- Look
        LinearLayout look = card("Look");
        look.addView(label("Theme"));
        look.addView(chips(new String[]{"Light glass", "Dark glass", "AMOLED"}, Prefs.THEME, 1));
        look.addView(label("Colours"));
        look.addView(chips(Glass.PALETTE_NAMES, Prefs.PALETTE, 0));
        look.addView(toggle("Colours from album art", "The island tints itself with the cover's colour", Prefs.ADAPTIVE, true));
        look.addView(slider("Glass opacity", Prefs.GLASS, 55, 0, 100, "%", false));
        look.addView(slider("Border glow", Prefs.GLOW, 50, 0, 100, "%", false));
        look.addView(label("Equaliser"));
        look.addView(chips(new String[]{"Glass bars", "Liquid wave"}, Prefs.EQ, 0));

        // ---- Size & position
        LinearLayout size = card("Size & position");
        size.addView(slider("Width", Prefs.WIDTH, 100, 70, 140, "%", false));
        size.addView(slider("Height", Prefs.HEIGHT, 0, -6, 10, "dp", true));
        size.addView(slider("Gap from top", Prefs.Y_OFF, 6, 0, 40, "dp", false));
        size.addView(slider("Left / right", Prefs.X_OFF, 0, -60, 60, "dp", true));
        size.addView(slider("Roundness", Prefs.RADIUS, 100, 30, 100, "%", false));
        size.addView(label("When nothing is happening"));
        size.addView(chips(new String[]{"Hide", "Tiny orb"}, Prefs.IDLE, 0));

        // ---- Show
        LinearLayout show = card("Show on the island");
        show.addView(toggle("Music", "Album orb and equaliser while something plays", Prefs.MEDIA, true));
        show.addView(toggle("Playback controls", "Previous, play/pause and next in the expanded card", Prefs.CONTROLS, true));
        show.addView(toggle("Song title", "For a few seconds when a song starts", Prefs.SONG_TITLE, true));
        show.addView(toggle("Audio device", "Headphones or speaker in the expanded card", Prefs.DEVICE, true));
        show.addView(divider());
        show.addView(toggle("Notifications", "App icon, count and a short preview", Prefs.NOTIFS, true));
        View apps = pillButton("Choose apps", false, v -> open(new Intent(this, AppsActivity.class)));
        show.addView(apps);
        show.addView(label("Message previews"));
        show.addView(chips(new String[]{"Show", "Hide when locked", "Always hide"}, Prefs.PREVIEW, 1));
        show.addView(divider());
        show.addView(toggle("Charging", "Liquid fill with battery percentage", Prefs.CHARGING, true));
        show.addView(toggle("Volume", "Glass slider when you change the volume", Prefs.VOLUME, true));
        show.addView(toggle("Calls", "Incoming and ongoing calls with duration", Prefs.CALLS, true));
        show.addView(toggle("Timers, stopwatch, alarms", "From your Clock app", Prefs.CLOCK, true));
        show.addView(toggle("Microphone in use", "Orange wave while an app listens", Prefs.MIC, true));
        show.addView(toggle("Flashlight", "Shows while the torch is on. Tap to turn it off", Prefs.TORCH, true));
        show.addView(toggle("Silent / vibrate", "When you switch the ringer mode", Prefs.RINGER, true));
        show.addView(toggle("Earbuds & headphones", "When they connect", Prefs.DEVICE_ALERT, true));

        // ---- Behaviour
        LinearLayout beh = card("Behaviour");
        beh.addView(label("Animation speed"));
        beh.addView(chips(new String[]{"Gentle", "Normal", "Brisk"}, Prefs.SPEED, 1));
        beh.addView(label("Double tap on music"));
        beh.addView(chips(new String[]{"Off", "Play / pause", "Next track"}, Prefs.DOUBLE_TAP, 1));
        beh.addView(toggle("Haptics", null, Prefs.HAPTICS, true));
        beh.addView(toggle("Sounds", "Soft click on taps", Prefs.SOUNDS, false));
        beh.addView(divider());
        beh.addView(toggle("Battery saver mode", "No looping motion; everything still works", Prefs.SAVER, false));
        beh.addView(toggle("Automatic below 20%", "Also follows Android's battery saver", Prefs.AUTO_SAVER, true));
        beh.addView(toggle("Reduced motion", "Gentle fades instead of spinning and flowing", Prefs.REDUCED, false));
        beh.addView(toggle("Hide in fullscreen", "Videos and games get the whole screen", Prefs.HIDE_FULL, true));
        beh.addView(toggle("Keep-alive notification", "A silent notification that stops Android closing AQUA", Prefs.KEEP_ALIVE, true));
        beh.addView(toggle("Hide Android's icons", "Needs 'Allow icon hiding' above. Turn off before uninstalling", Prefs.HIDE_ICONS, false));
        beh.addView(divider());
        beh.addView(pillButton("Reset look to defaults", false, v -> { Prefs.reset(this); recreate(); }));

        // ---- Help
        LinearLayout help = card("How to use");
        help.addView(text("Tap the island: open music controls or the message\n"
                + "Swipe down on it: expand · Swipe up: collapse\n"
                + "Swipe sideways on music: next / previous track\n"
                + "Swipe sideways on anything else: dismiss\n"
                + "Double tap music: play / pause (configurable)\n"
                + "Long-press: these settings", 13.5f, SUB, null));

        TextView foot = text("AQUA 7.0 · small when idle, informative when active", 12, 0xFF9AA3B8, null);
        foot.setGravity(Gravity.CENTER);
        foot.setPadding(0, px(20), 0, 0);
        add(foot);
    }

    private View previewCard() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        FrameLayout f = new FrameLayout(this);
        GradientDrawable wall = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{0xFF0E1630, 0xFF1A1240, 0xFF2A0F35});
        wall.setCornerRadius(28 * dp);
        f.setBackground(wall);
        f.setClipToOutline(true);
        preview = new AquaView(this, true, null);
        preview.setDemo(0);
        f.addView(preview, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(230)));
        box.addView(f, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(230)));
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout r = new LinearLayout(this);
        hs.addView(r);
        List<TextView> all = new ArrayList<>();
        for (int i = 0; i < AquaView.DEMOS.length; i++) {
            final int idx = i;
            TextView c = text(AquaView.DEMOS[i], 13, TEXT, Typeface.create("sans-serif-medium", Typeface.NORMAL));
            c.setPadding(px(14), px(8), px(14), px(8));
            c.setOnClickListener(v -> {
                preview.setDemo(idx);
                for (int k = 0; k < all.size(); k++) { all.get(k).setBackground(round(k == idx ? ACC : CARD, 18)); all.get(k).setTextColor(k == idx ? 0xFFFFFFFF : TEXT); }
            });
            pressable(c);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = px(8);
            r.addView(c, lp);
            all.add(c);
            c.setBackground(round(i == 0 ? ACC : CARD, 18));
            c.setTextColor(i == 0 ? 0xFFFFFFFF : TEXT);
        }
        LinearLayout.LayoutParams hl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hl.topMargin = px(10);
        box.addView(hs, hl);
        return box;
    }

    private void tint(Switch s) {
        int[][] states = {{android.R.attr.state_checked}, {}};
        s.setThumbTintList(new ColorStateList(states, new int[]{0xFFFFFFFF, 0xFFFFFFFF}));
        s.setTrackTintList(new ColorStateList(states, new int[]{ACC, 0xFFC9D1E3}));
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
                .putExtra("package_name", getPackageName()).putExtra("package_label", "AQUA");
        if (!open(i)) open(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName())));
    }

    private boolean open(Intent i) {
        try { startActivity(i); return true; } catch (Exception e) { return false; }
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
        TextView b = text(s, 14, primary ? 0xFFFFFFFF : TEXT, Typeface.create("sans-serif-medium", Typeface.NORMAL));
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
        TextView dot = text("", 13, 0xFFFFFFFF, Typeface.create("sans-serif", Typeface.BOLD));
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
                all.get(i).setTextColor(i == sel ? 0xFFFFFFFF : TEXT);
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
        sb.setThumbTintList(ColorStateList.valueOf(ACC));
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
        tint(s);
        s.setOnCheckedChangeListener((v, on) -> prefs.edit().putBoolean(key, on).apply());
        r.addView(s);
        r.setOnClickListener(v -> s.toggle());
        return r;
    }
}
