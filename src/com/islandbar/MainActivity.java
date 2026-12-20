package com.islandbar;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Intent;
import android.content.SharedPreferences;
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
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.Button;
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

    private static final int BG = 0xFF0B0D12, CARD = 0xFF151922, LINE = 0xFF232836, TEXT = 0xFFFFFFFF, SUB = 0xFF8A93A6, ACC = 0xFF8AB4FF;

    private SharedPreferences prefs;
    private float dp;
    private LinearLayout col;
    private TextView accStatus, notifStatus, restrictedHint;
    private Button accBtn, notifBtn, demoBtn;
    private final List<Runnable> refreshers = new ArrayList<>();

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = Prefs.get(this);
        dp = getResources().getDisplayMetrics().density;
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(BG);

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(BG);
        scroll.setClipToPadding(false);
        col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        int p = px(18);
        col.setPadding(p, p, p, p * 2);
        scroll.addView(col);
        scroll.setOnApplyWindowInsetsListener((v, in) -> {
            v.setPadding(in.getSystemWindowInsetLeft(), in.getSystemWindowInsetTop(), in.getSystemWindowInsetRight(), in.getSystemWindowInsetBottom());
            return in;
        });
        setContentView(scroll);
        build();
    }

    @Override protected void onResume() {
        super.onResume();
        IslandState.add(this);
        refreshStatus();
    }

    @Override protected void onPause() {
        IslandState.remove(this);
        super.onPause();
    }

    @Override public void onIslandChanged() {
        if (demoBtn != null) demoBtn.setText(IslandState.demo && IslandState.title != null ? "Stop demo music" : "Demo music");
    }

    // ------------------------------------------------------------------ build

    private void build() {
        TextView title = text("IslandBar", 30, TEXT, true);
        col.addView(title);
        TextView sub = text("A living island around your camera. Glass themes, fluid spring motion, media, timers, privacy dots — and it sleeps whenever nothing moves.", 14, SUB, false);
        sub.setPadding(0, px(6), 0, px(16));
        col.addView(sub);

        // Preview
        FrameLayout pv = new FrameLayout(this);
        pv.setBackground(wallpaper());
        pv.setClipToOutline(true);
        IslandView preview = new IslandView(this, true, null);
        pv.addView(preview, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(280)));
        TextView hint = text("Tap · swipe down · swipe up · long-press", 12, 0xAAFFFFFF, false);
        FrameLayout.LayoutParams hl = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        hl.bottomMargin = px(12);
        pv.addView(hint, hl);
        col.addView(pv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(300)));

        // Setup
        LinearLayout setup = card("Setup", "Two switches and you're done");
        accStatus = text("", 14, TEXT, true);
        accBtn = button("Turn on", true, v -> startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        setup.addView(row("Island overlay", "Accessibility → Installed apps → IslandBar", accStatus, accBtn));
        notifStatus = text("", 14, TEXT, true);
        notifBtn = button("Allow", true, v -> startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)));
        setup.addView(row("Media & notifications", "Lets the island show what's playing and peek new messages", notifStatus, notifBtn));
        restrictedHint = text("Greyed out? Android blocks sideloaded apps from these settings until you allow it: open App info → ⋮ (top right) → \"Allow restricted settings\", then come back.", 12.5f, 0xFFFFC66D, false);
        restrictedHint.setPadding(0, px(10), 0, px(6));
        setup.addView(restrictedHint);
        setup.addView(button("Open App info", false, v -> startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName())))));

        // Theme
        LinearLayout theme = card("Theme", "Live — watch the preview");
        theme.addView(themeGrid());

        LinearLayout look = card("Glass effect", "GPU drawn, pauses when idle");
        look.addView(chips(Themes.EFFECTS, Prefs.EFFECT, 1));
        look.addView(label("Motion"));
        look.addView(chips(Themes.MOTION, Prefs.MOTION, 0));
        look.addView(label("When nothing is happening"));
        look.addView(chips(new String[]{"Stay visible", "Auto-hide"}, Prefs.AUTO_HIDE));

        LinearLayout size = card("Size & position", "Line it up with your camera hole");
        size.addView(slider("Overall size", Prefs.SIZE, 100, 70, 140, "%"));
        size.addView(slider("Pill height", Prefs.PILL_H, 34, 22, 48, "dp"));
        size.addView(slider("Idle width", Prefs.IDLE_W, 96, 30, 220, "dp"));
        size.addView(slider("Move down / up", Prefs.Y_OFF, 0, -30, 60, "dp"));
        size.addView(slider("Move left / right", Prefs.X_OFF, 0, -160, 160, "dp"));

        LinearLayout feat = card("Features", null);
        feat.addView(toggle("Notification peeks", "New messages slide out of the island", Prefs.PEEKS, true));
        feat.addView(toggle("Charging animation", "Battery fill when you plug in, alert at 15%", Prefs.CHARGING, true));
        feat.addView(toggle("Privacy dots", "Green = camera, orange = microphone in use", Prefs.PRIVACY, true));
        feat.addView(toggle("Album colour accent", "Island accent follows the cover art", Prefs.ADAPTIVE, true));
        feat.addView(toggle("Swipe down to open shade", "On the expanded island", Prefs.SWIPE_SHADE, true));
        feat.addView(toggle("Hide in fullscreen", "Videos and games stay clean", Prefs.HIDE_FULL, true));
        feat.addView(toggle("Hide in landscape", null, Prefs.HIDE_LAND, true));
        feat.addView(toggle("Haptics", null, Prefs.HAPTICS, true));
        feat.addView(toggle("24-hour clock", null, Prefs.H24, false));

        LinearLayout eco = card("Battery", "IslandBar draws nothing while nothing changes");
        eco.addView(toggle("Eco mode", "Turns off looping effects: equalizer, liquid, aurora, shimmer", Prefs.ECO, false));
        eco.addView(toggle("Auto eco under 20%", "Switches eco on by itself when the battery is low", Prefs.AUTO_ECO, true));

        LinearLayout tryit = card("Try it", "Fires the real island too, once it is switched on");
        LinearLayout r1 = hrow();
        demoBtn = button("Demo music", false, v -> toggleDemo());
        r1.addView(demoBtn, weight());
        r1.addView(button("Charging", false, v -> { if (IslandState.battery < 0) IslandState.battery = 72; IslandState.alert(1, "Charging", null, 3500); }), weight());
        tryit.addView(r1);
        LinearLayout r2 = hrow();
        r2.addView(button("Message", false, v -> IslandState.peek(null, false, "Messages", "Sam · Rooftop at 8? Bring the speaker 🎧", null)), weight());
        r2.addView(button("Privacy", false, v -> { IslandState.camera = !IslandState.camera; IslandState.mic = IslandState.camera; IslandState.changed(); }), weight());
        tryit.addView(r2);
        tryit.addView(label("Timer"));
        LinearLayout r3 = hrow();
        r3.addView(button("1 min", false, v -> IslandState.addTimer(this, 60_000)), weight());
        r3.addView(button("5 min", false, v -> IslandState.addTimer(this, 300_000)), weight());
        r3.addView(button("15 min", false, v -> IslandState.addTimer(this, 900_000)), weight());
        r3.addView(button("Stop", false, v -> IslandState.cancelTimer()), weight());
        tryit.addView(r3);

        LinearLayout help = card("Gestures", null);
        help.addView(text("Tap — expand into the control card (media, clock, torch, timer, screenshot, lock, settings)\n"
                + "Swipe down — expand; again to open the notification shade\n"
                + "Swipe up — collapse, or dismiss a peek / the music pill\n"
                + "Long-press — open the playing app (or settings)\n"
                + "Long-press timer — cancel it\n"
                + "Drag the progress bar — seek", 13.5f, SUB, false));

        TextView foot = text("IslandBar 1.0", 12, 0xFF4A5163, false);
        foot.setGravity(Gravity.CENTER);
        foot.setPadding(0, px(18), 0, 0);
        col.addView(foot);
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

    // ------------------------------------------------------------------ status

    private boolean accEnabled() {
        String s = Settings.Secure.getString(getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        String me = new ComponentName(this, IslandService.class).flattenToString();
        String meShort = new ComponentName(this, IslandService.class).flattenToShortString();
        return s != null && (s.contains(me) || s.contains(meShort));
    }

    private boolean notifEnabled() {
        String s = Settings.Secure.getString(getContentResolver(), "enabled_notification_listeners");
        return s != null && s.contains(getPackageName());
    }

    private void refreshStatus() {
        boolean a = accEnabled(), n = notifEnabled();
        accStatus.setText(a ? "On" : "Off");
        accStatus.setTextColor(a ? 0xFF30D158 : 0xFFFF6B6B);
        accBtn.setVisibility(a ? View.GONE : View.VISIBLE);
        notifStatus.setText(n ? "On" : "Off");
        notifStatus.setTextColor(n ? 0xFF30D158 : 0xFFFF6B6B);
        notifBtn.setVisibility(n ? View.GONE : View.VISIBLE);
        restrictedHint.setVisibility(a && n ? View.GONE : View.VISIBLE);
        for (Runnable r : refreshers) r.run();
    }

    // ------------------------------------------------------------------ widgets

    private int px(float v) { return Math.round(v * dp); }

    private TextView text(String s, float size, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(color);
        t.setTypeface(Typeface.create(bold ? "sans-serif-medium" : "sans-serif", Typeface.NORMAL));
        t.setLineSpacing(0, 1.15f);
        return t;
    }

    private GradientDrawable round(int color, float r) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(r * dp);
        return g;
    }

    private GradientDrawable wallpaper() {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{0xFF1B2A5C, 0xFF0D1226, 0xFF2A1840});
        g.setCornerRadius(26 * dp);
        return g;
    }

    private LinearLayout card(String title, String subtitle) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(round(CARD, 22));
        c.setPadding(px(18), px(16), px(18), px(18));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = px(14);
        col.addView(c, lp);
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView t = text(title, 17, TEXT, true);
        head.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        if (subtitle != null) {
            TextView s = text(subtitle, 12, SUB, false);
            s.setGravity(Gravity.END);
            head.addView(s, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.3f));
        }
        head.setPadding(0, 0, 0, px(10));
        c.addView(head);
        return c;
    }

    private TextView label(String s) {
        TextView t = text(s, 13, SUB, true);
        t.setPadding(0, px(14), 0, px(8));
        return t;
    }

    private LinearLayout hrow() {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setPadding(0, px(4), 0, px(4));
        return r;
    }

    private LinearLayout.LayoutParams weight() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, px(46), 1);
        lp.setMargins(px(3), 0, px(3), 0);
        return lp;
    }

    private Button button(String s, boolean primary, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(s);
        b.setAllCaps(false);
        b.setTextSize(14);
        b.setTextColor(primary ? 0xFF0B0D12 : TEXT);
        b.setBackground(round(primary ? ACC : 0xFF222838, 14));
        b.setStateListAnimator(null);
        b.setPadding(px(14), 0, px(14), 0);
        b.setMinHeight(px(42));
        b.setMinimumHeight(px(42));
        b.setOnClickListener(l);
        return b;
    }

    private View row(String title, String sub, TextView status, Button action) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(0, px(8), 0, px(8));
        LinearLayout t = new LinearLayout(this);
        t.setOrientation(LinearLayout.VERTICAL);
        t.addView(text(title, 15, TEXT, true));
        t.addView(text(sub, 12, SUB, false));
        r.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        status.setPadding(px(10), 0, px(10), 0);
        r.addView(status);
        r.addView(action, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, px(40)));
        return r;
    }

    private View themeGrid() {
        LinearLayout grid = new LinearLayout(this);
        grid.setOrientation(LinearLayout.VERTICAL);
        final List<View> cells = new ArrayList<>();
        LinearLayout r = null;
        for (int i = 0; i < Themes.ALL.length; i++) {
            if (i % 4 == 0) { r = hrow(); grid.addView(r); }
            final int idx = i;
            Themes.T t = Themes.ALL[i];
            LinearLayout cell = new LinearLayout(this);
            cell.setOrientation(LinearLayout.VERTICAL);
            cell.setGravity(Gravity.CENTER);
            cell.setPadding(0, px(10), 0, px(8));
            View sw = new View(this);
            GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{t.bg, t.bg, t.accent});
            g.setShape(GradientDrawable.OVAL);
            g.setStroke(px(1.5f), t.accent);
            sw.setBackground(g);
            cell.addView(sw, new LinearLayout.LayoutParams(px(30), px(30)));
            TextView n = text(t.name, 12, TEXT, false);
            n.setPadding(0, px(6), 0, 0);
            cell.addView(n);
            cell.setOnClickListener(v -> { prefs.edit().putInt(Prefs.THEME, idx).apply(); refreshers.forEach(Runnable::run); });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
            lp.setMargins(px(3), 0, px(3), 0);
            r.addView(cell, lp);
            cells.add(cell);
        }
        refreshers.add(() -> {
            int sel = prefs.getInt(Prefs.THEME, 0);
            for (int i = 0; i < cells.size(); i++) {
                GradientDrawable bg = round(i == sel ? 0xFF262D3E : 0x00000000, 16);
                if (i == sel) bg.setStroke(px(1), 0xFF3A4360);
                cells.get(i).setBackground(bg);
            }
        });
        return grid;
    }

    private View chips(String[] labels, String key, int def) {
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        hs.addView(r);
        final List<TextView> all = new ArrayList<>();
        for (int i = 0; i < labels.length; i++) {
            final int idx = i;
            TextView c = text(labels[i], 13.5f, TEXT, true);
            c.setPadding(px(16), px(9), px(16), px(9));
            c.setOnClickListener(v -> { prefs.edit().putInt(key, idx).apply(); refreshers.forEach(Runnable::run); });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = px(8);
            r.addView(c, lp);
            all.add(c);
        }
        refreshers.add(() -> {
            int sel = prefs.getInt(key, def);
            for (int i = 0; i < all.size(); i++) {
                all.get(i).setBackground(round(i == sel ? ACC : 0xFF222838, 20));
                all.get(i).setTextColor(i == sel ? 0xFF0B0D12 : TEXT);
            }
        });
        return hs;
    }

    /** Boolean pref shown as two chips (index 1 = true). */
    private View chips(String[] labels, String boolKey) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        final List<TextView> all = new ArrayList<>();
        for (int i = 0; i < 2; i++) {
            final boolean val = i == 1;
            TextView c = text(labels[i], 13.5f, TEXT, true);
            c.setGravity(Gravity.CENTER);
            c.setPadding(px(16), px(10), px(16), px(10));
            c.setOnClickListener(v -> { prefs.edit().putBoolean(boolKey, val).apply(); refreshers.forEach(Runnable::run); });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
            lp.setMargins(i == 0 ? 0 : px(4), 0, i == 0 ? px(4) : 0, 0);
            r.addView(c, lp);
            all.add(c);
        }
        refreshers.add(() -> {
            int sel = prefs.getBoolean(boolKey, false) ? 1 : 0;
            for (int i = 0; i < 2; i++) {
                all.get(i).setBackground(round(i == sel ? ACC : 0xFF222838, 20));
                all.get(i).setTextColor(i == sel ? 0xFF0B0D12 : TEXT);
            }
        });
        return r;
    }

    private View slider(String title, String key, int def, int min, int max, String unit) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(0, px(6), 0, px(2));
        LinearLayout head = new LinearLayout(this);
        head.addView(text(title, 14, TEXT, false), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView val = text("", 13, SUB, false);
        head.addView(val);
        c.addView(head);
        SeekBar sb = new SeekBar(this);
        sb.setMax(max - min);
        int cur = prefs.getInt(key, def);
        sb.setProgress(cur - min);
        val.setText(cur + " " + unit);
        sb.setProgressTintList(ColorStateList.valueOf(ACC));
        sb.setThumbTintList(ColorStateList.valueOf(TEXT));
        sb.setProgressBackgroundTintList(ColorStateList.valueOf(LINE));
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean user) {
                val.setText((p + min) + " " + unit);
                if (user) prefs.edit().putInt(key, p + min).apply();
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
        r.setPadding(0, px(9), 0, px(9));
        LinearLayout t = new LinearLayout(this);
        t.setOrientation(LinearLayout.VERTICAL);
        t.addView(text(title, 15, TEXT, false));
        if (sub != null) t.addView(text(sub, 12, SUB, false));
        r.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        Switch s = new Switch(this);
        s.setChecked(prefs.getBoolean(key, def));
        int[][] states = {{android.R.attr.state_checked}, {}};
        s.setThumbTintList(new ColorStateList(states, new int[]{TEXT, 0xFF9AA3B5}));
        s.setTrackTintList(new ColorStateList(states, new int[]{ACC, LINE}));
        s.setOnCheckedChangeListener((v, on) -> prefs.edit().putBoolean(key, on).apply());
        r.addView(s);
        r.setOnClickListener(v -> s.toggle());
        return r;
    }
}
