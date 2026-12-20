package com.islandbar;

import android.accessibilityservice.AccessibilityService;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.media.AudioManager;
import android.media.session.MediaController;
import android.os.Build;
import android.os.SystemClock;
import android.provider.Settings;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.Choreographer;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * The whole top bar: clock, notification icons, status icons and the island, which morphs into
 * peek banners and the control card. Drawn on one Canvas. Springs tick only while something moves;
 * the clock wakes the view once a minute (or second); looping effects are throttled or off in eco.
 */
public class BarView extends View implements IslandState.Listener,
        SharedPreferences.OnSharedPreferenceChangeListener, Choreographer.FrameCallback {

    public interface Host {
        void onWindowHeight(int h, boolean touchable);
        void globalAction(int action);
        void startActivitySafe(Intent i);
        void launch(PendingIntent pi);
        void openPanel();
    }

    static final int HIDDEN = 0, MEDIA = 1, PEEK = 2, ALERT = 3, TIMER = 4, EXPANDED = 5;

    // Right-side items in priority order (rightmost first).
    static final int I_BATT = 0, I_WIFI = 1, I_CELL = 2, I_AIR = 3, I_PRIV = 4, I_VPN = 5, I_HEAD = 6,
            I_BT = 7, I_DND = 8, I_RING = 9, I_ALARM = 10, I_SPEED = 11, N_ITEMS = 12;

    private final float dp;
    private final boolean preview;
    private final Host host;
    private final SharedPreferences prefs;
    private final float statusBarPx;

    // Prefs
    private Themes.T theme, prevTheme;
    private int accentOverride, effect, motion, barStyle, battStyle, islandPos;
    private boolean seconds, showDate, h24, notifIconsOn, netLabelOn, peeksOn, privacyOn, adaptive, mediaOn,
            hideFull, splitSwipe, tapCard, ownPanel, minimal, doubleLock, haptics, ecoPref, autoEco;
    private float barH, sidePad, scale, pillH, iconS, clockSize;

    // Springs
    private final List<Spring> springs = new ArrayList<>();
    private final Spring sw = spring(0.4f), sh = spring(0.4f), sx = spring(0.4f), sa = spring(0.004f), sc = spring(0.004f),
            sp = spring(0.002f), sfill = spring(0.004f), sBar = spring(0.004f), sTheme = spring(0.004f), sBatt = spring(0.002f),
            sWifi = spring(0.01f), sCell = spring(0.01f);
    private final Spring[] itemA = new Spring[N_ITEMS];
    private final Spring[] notifA = new Spring[8];

    private Spring spring(float eps) { Spring s = new Spring(eps); springs.add(s); return s; }

    private int mode = -1;
    private boolean expanded, fullscreen;
    private final Themes.Pal pal = new Themes.Pal();

    // Clock roll
    private String curTime, prevTime;
    private long rollStart;

    // Effects
    private long sheenStart, rippleStart;
    private float rippleX, rippleY;
    private Bitmap frost;

    // Touch
    private float downX, downY;
    private boolean tracking, longFired, seeking, volDrag, inCard;
    private float seekFrac;
    private long lastTapAt;
    private final Runnable longPress = this::onLongPress;
    private final Runnable singleTap = this::onSingleTap;
    private final Runnable tick = this::invalidate;

    // Hit areas
    private final RectF hitPrev = new RectF(), hitPlay = new RectF(), hitNext = new RectF(), hitArt = new RectF(),
            hitBar = new RectF(), hitVol = new RectF(), card = new RectF(), pill = new RectF();
    private final RectF[] hitTile = new RectF[8];

    // Paint
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), stroke = new Paint(Paint.ANTI_ALIAS_FLAG),
            fx = new Paint(Paint.ANTI_ALIAS_FLAG), shadow = new Paint(Paint.ANTI_ALIAS_FLAG),
            bmp = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final TextPaint tp = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF(), tmp = new RectF();
    private final Path clip = new Path(), path = new Path();
    private final Typeface medium = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    private final Typeface regular = Typeface.create("sans-serif", Typeface.NORMAL);
    private final Typeface light = Typeface.create("sans-serif-light", Typeface.NORMAL);
    private final Typeface bold = Typeface.create("sans-serif", Typeface.BOLD);

    private boolean frameQueued;
    private long lastNanos;
    private float leftEnd, rightStart;

    public BarView(Context c, boolean preview, Host host) {
        super(c);
        this.preview = preview;
        this.host = host;
        dp = c.getResources().getDisplayMetrics().density;
        prefs = Prefs.get(c);
        int id = c.getResources().getIdentifier("status_bar_height", "dimen", "android");
        statusBarPx = id > 0 ? c.getResources().getDimensionPixelSize(id) : 24 * dp;
        for (int i = 0; i < N_ITEMS; i++) itemA[i] = spring(0.004f);
        for (int i = 0; i < 8; i++) { notifA[i] = spring(0.004f); }
        for (int i = 0; i < 8; i++) hitTile[i] = new RectF();
        stroke.setStyle(Paint.Style.STROKE);
        tp.setFontFeatureSettings("tnum");
        loadPrefs();
        prevTheme = theme;
        sTheme.snap(1);
        sBar.snap(0);
    }

    // ================================================================ lifecycle

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        IslandState.add(this);
        prefs.registerOnSharedPreferenceChangeListener(this);
        sBar.to(1); // entrance: bar slides in
        update(true);
    }

    @Override protected void onDetachedFromWindow() {
        IslandState.remove(this);
        prefs.unregisterOnSharedPreferenceChangeListener(this);
        Choreographer.getInstance().removeFrameCallback(this);
        removeCallbacks(tick);
        frameQueued = false;
        super.onDetachedFromWindow();
    }

    @Override public void onSharedPreferenceChanged(SharedPreferences s, String key) {
        Themes.T old = theme;
        loadPrefs();
        if (old != theme) {
            // Cross-fade from whatever is on screen now.
            prevTheme = old;
            sTheme.snap(0);
            sTheme.to(1);
        }
        sheenStart = SystemClock.uptimeMillis();
        update(true);
    }

    @Override public void onIslandChanged() { update(true); }

    int barHeightPx() { return Math.round(barH); }

    void setFullscreen(boolean fs) {
        if (fs == fullscreen) return;
        fullscreen = fs;
        update(true);
    }

    private void loadPrefs() {
        theme = Themes.get(prefs.getInt(Prefs.THEME, 0));
        int ai = prefs.getInt(Prefs.ACCENT, 0);
        accentOverride = ai > 0 && ai < Themes.ACCENTS.length ? Themes.ACCENTS[ai] : 0;
        effect = prefs.getInt(Prefs.EFFECT, 1);
        motion = prefs.getInt(Prefs.MOTION, 0);
        barStyle = prefs.getInt(Prefs.BAR_STYLE, 0);
        battStyle = prefs.getInt(Prefs.BATT_STYLE, 0);
        islandPos = prefs.getInt(Prefs.ISLAND_POS, 0);
        seconds = prefs.getBoolean(Prefs.SECONDS, false);
        showDate = prefs.getBoolean(Prefs.DATE, false);
        h24 = prefs.getBoolean(Prefs.H24, false);
        notifIconsOn = prefs.getBoolean(Prefs.NOTIF_ICONS, true);
        netLabelOn = prefs.getBoolean(Prefs.NET_LABEL, true);
        peeksOn = prefs.getBoolean(Prefs.PEEKS, true);
        privacyOn = prefs.getBoolean(Prefs.PRIVACY, true);
        adaptive = prefs.getBoolean(Prefs.ADAPTIVE, true);
        mediaOn = prefs.getBoolean(Prefs.MEDIA, true);
        hideFull = prefs.getBoolean(Prefs.HIDE_FULL, true);
        splitSwipe = prefs.getBoolean(Prefs.SPLIT_SWIPE, true);
        ownPanel = prefs.getBoolean(Prefs.OWN_PANEL, true);
        minimal = prefs.getBoolean(Prefs.MINIMAL, true);
        tapCard = prefs.getBoolean(Prefs.TAP_CARD, true);
        doubleLock = prefs.getBoolean(Prefs.DOUBLE_LOCK, false);
        haptics = prefs.getBoolean(Prefs.HAPTICS, true);
        ecoPref = prefs.getBoolean(Prefs.ECO, false);
        autoEco = prefs.getBoolean(Prefs.AUTO_ECO, true);
        scale = prefs.getInt(Prefs.SIZE, 100) / 100f;
        barH = Math.max(16 * dp, statusBarPx + prefs.getInt(Prefs.BAR_ADJ, 0) * dp);
        sidePad = prefs.getInt(Prefs.SIDE_PAD, 14) * dp;
        pillH = Math.max(14 * dp, barH - 5 * dp);
        iconS = Math.round(Math.max(9 * dp, Math.min(14 * dp, barH * 0.44f)));
        clockSize = Math.max(11 * dp, Math.min(17 * dp, barH * 0.52f));

        float stiff, ratio;
        if (motion == 1) { stiff = 900; ratio = 0.86f; }
        else if (motion == 2) { stiff = 170; ratio = 0.92f; }
        else { stiff = 420; ratio = 0.62f; }
        sw.config(stiff, ratio); sh.config(stiff, ratio * 1.08f); sx.config(stiff, Math.min(1f, ratio * 1.15f));
        sa.config(stiff * 0.8f, 1f); sc.config(stiff * 0.6f, 1f); sp.config(700, 0.5f); sfill.config(60, 1f);
        sBar.config(260, 0.9f); sTheme.config(120, 1f); sBatt.config(120, 1f); sWifi.config(160, 1f); sCell.config(160, 1f);
        for (Spring s : itemA) s.config(300, 0.85f);
        for (Spring s : notifA) s.config(380, 0.7f);
    }

    private boolean eco() {
        return ecoPref || (autoEco && !IslandState.charging && IslandState.battery >= 0 && IslandState.battery <= 20);
    }

    private boolean barVisible() {
        if (preview) return true;
        return IslandState.screenOn && !(hideFull && fullscreen);
    }

    // ================================================================ state machine

    private int computeMode() {
        if (!barVisible()) return HIDDEN;
        long now = IslandState.now();
        if (expanded) return EXPANDED;
        if (IslandState.alertType != 0 && now < IslandState.alertUntil) return ALERT;
        if (peeksOn && IslandState.peekUntil > now) return PEEK;
        if (IslandState.timerRunning()) return TIMER;
        if (mediaOn && IslandState.mediaActive()) return MEDIA;
        return HIDDEN;
    }

    private float viewW() {
        return getWidth() > 0 ? getWidth() : getResources().getDisplayMetrics().widthPixels;
    }

    private float cardW() { return Math.min(viewW() - 16 * dp, 420 * dp); }

    private float cardH() {
        float h = 16 + 62 + 14 + 40 + 14 + 140 + 16;
        if (IslandState.hasMedia()) h += 156 + 14;
        return h * dp;
    }

    private float pillTop() { return (barH - pillH) / 2f; }

    private float compactCenterX(float w) {
        if (islandPos == 1) {
            tp.setTypeface(medium);
            tp.setTextSize(clockSize);
            String t = curTime != null ? curTime : "00:00";
            return sidePad + tp.measureText(t) + 8 * dp + w / 2f;
        }
        return viewW() / 2f;
    }

    private final float[] tgt = new float[4];

    private void targetFor(int m) {
        float w, h = pillH, a = 1f;
        switch (m) {
            case MEDIA: w = 104 * dp * scale; break;
            case TIMER: w = 112 * dp * scale; break;
            case ALERT: w = 112 * dp * scale; break;
            case PEEK: w = cardW(); h = 66 * dp; break;
            case EXPANDED: w = cardW(); h = cardH(); break;
            default: w = pillH; a = 0f;
        }
        float x = (m == PEEK || m == EXPANDED) ? viewW() / 2f : compactCenterX(w);
        tgt[0] = w; tgt[1] = h; tgt[2] = x; tgt[3] = a;
    }

    void update(boolean animate) {
        int m = computeMode();
        targetFor(m);
        if (m != mode) {
            int old = mode;
            mode = m;
            if (old != -1 && animate) { sc.snap(0); sc.to(1); } else sc.snap(1);
            sheenStart = SystemClock.uptimeMillis();
            if (effect == 6 && old != -1) { rippleStart = sheenStart; rippleX = -1; }
            if (m == ALERT && IslandState.alertType == 1) { sfill.snap(0); sfill.to(Math.max(0, IslandState.battery) / 100f); }
            if (haptics && old != -1 && !preview && (m == PEEK || m == ALERT)) performHapticFeedback(HapticFeedbackConstants.CONFIRM);
            if (old == HIDDEN || old == -1) { sx.snap(tgt[2]); sw.snap(pillH); sh.snap(pillH); }
        }
        sw.to(tgt[0]); sh.to(tgt[1]); sx.to(tgt[2]); sa.to(tgt[3]);
        sBar.to(barVisible() ? 1 : 0);
        sBatt.to(Math.max(0, IslandState.battery) / 100f);
        sWifi.to(IslandState.wifiLevel);
        sCell.to(IslandState.cellLevel);
        if (sBatt.v == 0 && IslandState.battery > 0 && !animate) sBatt.snap(IslandState.battery / 100f);
        if (!animate) for (Spring s : new Spring[]{sw, sh, sx, sa, sc}) s.snap(s.target);
        if (sp.target == 0) sp.snap(1);
        requestWindow();
        kick();
        invalidate();
        if (minimal && !preview) {
            boolean wantViz = IslandState.playing && IslandState.screenOn && barVisible() && !eco();
            AudioViz.sync(getContext(), wantViz);
        }
    }

    private void requestWindow() {
        if (host == null) return;
        if (sBar.target == 0 && sBar.v < 0.02f) { host.onWindowHeight(1, false); return; }
        if (minimal) { host.onWindowHeight((int) Math.ceil(barH), true); return; }
        float islandBottom = pillTop() + Math.max(sh.v, sh.target) + (sh.target > pillH * 1.5f || sh.v > pillH * 1.5f ? 24 * dp : 0);
        host.onWindowHeight((int) Math.ceil(Math.max(barH, islandBottom)), true);
    }

    private void kick() {
        if (frameQueued) return;
        frameQueued = true;
        lastNanos = 0;
        Choreographer.getInstance().postFrameCallback(this);
    }

    @Override public void doFrame(long now) {
        frameQueued = false;
        float dt = lastNanos == 0 ? 1 / 60f : Math.min((now - lastNanos) / 1e9f, 1 / 24f);
        lastNanos = now;
        boolean moving = false;
        for (int i = 0, n = springs.size(); i < n; i++) moving |= springs.get(i).step(dt);
        invalidate();
        if (moving) {
            frameQueued = true;
            Choreographer.getInstance().postFrameCallback(this);
        } else requestWindow();
    }

    private void retarget(Spring s, float t) {
        if (s.target != t) { s.to(t); kick(); }
    }

    // ================================================================ drawing

    private int accent() {
        if (adaptive && IslandState.hasMedia() && IslandState.artColor != 0) return IslandState.artColor;
        return pal.accent;
    }

    private long nextWake;

    private void wakeIn(long ms) { if (ms >= 0 && ms < nextWake) nextWake = ms; }

    @Override protected void onDraw(Canvas c) {
        nextWake = Long.MAX_VALUE;
        pal.set(prevTheme, theme, Math.max(0, Math.min(1, sTheme.v)), accentOverride);
        float barA = Math.max(0, Math.min(1, sBar.v));
        if (minimal) {
            if (barA > 0.005f) {
                int save = c.save();
                c.translate(0, -(1 - barA) * barH);
                drawOrbPill(c);
                c.restoreToCount(save);
            }
            removeCallbacks(tick);
            if (barVisible() && IslandState.screenOn && audioActive()) {
                if (eco()) postDelayed(tick, 1000); else postInvalidateOnAnimation();
            }
            return;
        }
        if (barA > 0.005f) {
            int save = c.save();
            c.translate(0, -(1 - barA) * barH);
            drawBar(c);
            c.restoreToCount(save);
        }
        if (barA > 0.005f) drawIsland(c, barA);
        if (barVisible() && IslandState.screenOn) {
            long now = System.currentTimeMillis();
            wakeIn(seconds || (mode == EXPANDED) ? 1000 - now % 1000 + 5 : 60000 - now % 60000 + 5);
            wakeIn(loopDelay());
        }
        removeCallbacks(tick);
        if (nextWake != Long.MAX_VALUE) {
            if (nextWake <= 17) postInvalidateOnAnimation();
            else postDelayed(tick, nextWake);
        }
    }

    // ---------------------------------------------------------------- orb pill (minimal mode)

    private final Paint op = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF orb = new RectF();
    private Shader pillFill, pillRim, orbShader, orbShine, glowShader, orbBlob;
    private int glowCol;
    private float glowR;
    private float shaderW = -1, shaderH = -1, orbAt = -1;
    private final float[] dotLv = new float[AudioViz.BANDS];
    private long lastDotT;

    private boolean audioActive() {
        return (IslandState.hasMedia() && IslandState.playing) || IslandState.mic;
    }

    private void drawOrbPill(Canvas c) {
        float W = getWidth(), H = barH;
        float top = 1.5f * dp, bot = H - 1.5f * dp, ph = bot - top, r = ph / 2f;
        // Compact centred pill with the reference's proportions (about 5.6 : 1), sized by "Island size".
        float pw = Math.min(W - 16 * dp, ph * 5.6f * scale);
        float L = (W - pw) / 2f, R = L + pw;
        // Opaque base: nothing of the system bar shows through.
        c.drawColor(0xFF000000);
        if (shaderW != W || shaderH != H) {
            shaderW = W; shaderH = H;
            pillFill = new LinearGradient(0, top, 0, bot, new int[]{0xFF2A2D35, 0xFF15171C, 0xFF0B0C0F}, new float[]{0, 0.45f, 1}, Shader.TileMode.CLAMP);
            pillRim = new LinearGradient(0, top, 0, bot, 0x66FFFFFF, 0x0DFFFFFF, Shader.TileMode.CLAMP);
            orbAt = -1;
        }
        // Glass body
        op.setStyle(Paint.Style.FILL);
        op.setShader(pillFill);
        c.drawRoundRect(L, top, R, bot, r, r, op);
        op.setShader(null);
        // Rim light
        op.setStyle(Paint.Style.STROKE);
        op.setStrokeWidth(Math.max(1f, 0.8f * dp));
        op.setShader(pillRim);
        c.drawRoundRect(L + 0.5f, top + 0.5f, R - 0.5f, bot - 0.5f, r, r, op);
        op.setShader(null);
        op.setStyle(Paint.Style.FILL);

        long now = SystemClock.uptimeMillis();
        boolean playing = IslandState.hasMedia() && IslandState.playing;
        boolean mic = IslandState.mic;
        // Neon blue like the reference, unless the user picked an accent or album-art colour is on.
        int blue = accentOverride != 0 ? accentOverride
                : adaptive && IslandState.hasMedia() && IslandState.artColor != 0 ? IslandState.artColor : 0xFF2F7BFF;

        // Orb (album art while music plays, glowing gradient sphere otherwise)
        float ocx = L + r, ocy = top + r, orad = ph * 0.36f;
        float glow = playing ? 0.55f + 0.45f * dotAvg() : mic ? 0.6f : 0.35f;
        if (glowShader == null || glowCol != blue || glowR != orad) {
            glowCol = blue; glowR = orad;
            glowShader = new RadialGradient(0, 0, orad * 2.1f, new int[]{withAlpha(blue, 120), 0x00000000}, null, Shader.TileMode.CLAMP);
        }
        int gs = c.save();
        c.translate(ocx, ocy);
        op.setShader(glowShader);
        op.setAlpha((int) (255 * glow));
        c.drawCircle(0, 0, orad * 2.1f, op);
        c.restoreToCount(gs);
        op.setShader(null);
        op.setAlpha(255);
        if (IslandState.hasMedia() && IslandState.art != null) {
            float rot = playing && !eco() ? (now % 16000) / 16000f * 360f : 0;
            int sv = c.save();
            c.rotate(rot, ocx, ocy);
            drawBitmapRounded(c, IslandState.art, ocx - orad, ocy - orad, orad * 2, orad);
            c.restoreToCount(sv);
        } else {
            if (orbAt != orad) {
                orbAt = orad;
                orbShader = new RadialGradient(-orad * 0.3f, -orad * 0.3f, orad * 1.45f,
                        new int[]{0xFF9DB8FF, 0xFF4F6DFF, 0xFF7A4FE6, 0xFFC45CC0}, new float[]{0, 0.35f, 0.7f, 1}, Shader.TileMode.CLAMP);
                orbBlob = new RadialGradient(orad * 0.42f, orad * 0.38f, orad * 0.75f, new int[]{0xCCFF6FB5, 0x00FF6FB5}, null, Shader.TileMode.CLAMP);
                orbShine = new RadialGradient(-orad * 0.35f, -orad * 0.4f, orad * 1.1f, new int[]{0xCCFFFFFF, 0x33FFFFFF, 0x00FFFFFF}, new float[]{0, 0.35f, 1}, Shader.TileMode.CLAMP);
            }
            float spin = (playing || mic) && !eco() ? (now % 7000) / 7000f * 360f : 20f;
            int sv = c.save();
            c.translate(ocx, ocy);
            c.save();
            c.rotate(spin);
            op.setShader(orbShader);
            c.drawCircle(0, 0, orad, op);
            op.setShader(orbBlob);
            c.drawCircle(0, 0, orad, op);
            c.restore();
            op.setShader(orbShine);
            c.drawCircle(0, 0, orad, op);
            c.restoreToCount(sv);
            op.setShader(null);
        }
        op.setStyle(Paint.Style.STROKE);
        op.setStrokeWidth(0.8f * dp);
        op.setColor(0x40FFFFFF);
        c.drawCircle(ocx, ocy, orad, op);
        op.setStyle(Paint.Style.FILL);

        // Progress line along the bottom edge: song progress, else battery level.
        float frac;
        int lineCol = blue;
        if (IslandState.hasMedia() && IslandState.duration > 0) frac = clamp01(IslandState.position() / (float) IslandState.duration);
        else {
            frac = Math.max(0, IslandState.battery) / 100f;
            if (IslandState.charging) lineCol = 0xFF34C759;
            else if (IslandState.battery >= 0 && IslandState.battery <= 15) lineCol = 0xFFFF453A;
        }
        float lx0 = L + r * 1.1f, lx1 = R - r * 1.1f, ly = bot - 1.3f * dp;
        op.setStrokeCap(Paint.Cap.ROUND);
        op.setStyle(Paint.Style.STROKE);
        op.setStrokeWidth(1.2f * dp);
        op.setColor(0x0FFFFFFF);
        c.drawLine(lx0, ly, lx1, ly, op);
        if (frac > 0.005f) {
            op.setColor(withAlpha(lineCol, 45));
            op.setStrokeWidth(2.6f * dp);
            c.drawLine(lx0, ly, lx0 + (lx1 - lx0) * frac, ly, op);
            op.setColor(lineCol);
            op.setStrokeWidth(1.2f * dp);
            c.drawLine(lx0, ly, lx0 + (lx1 - lx0) * frac, ly, op);
        }
        op.setStyle(Paint.Style.FILL);

        // Dots: still when quiet, live audio bars while music plays, voice wave while the mic is in use.
        stepDots(now, playing, mic);
        int dotCol = mic ? 0xFFFF9F0A : IslandState.camera ? 0xFF34C759 : blue;
        float dr = ph * 0.085f, gap = ph * 0.28f;
        float x = R - r * 0.85f;
        for (int i = AudioViz.BANDS - 1; i >= 0; i--) {
            float base = i == 0 ? dr * 0.8f : dr;
            float hh = base + dotLv[i] * ph * 0.22f;
            op.setColor(withAlpha(dotCol, 38));
            c.drawRoundRect(x - base * 1.45f, ocy - hh - base * 0.45f, x + base * 1.45f, ocy + hh + base * 0.45f, base * 1.45f, base * 1.45f, op);
            op.setColor(dotCol);
            c.drawRoundRect(x - base, ocy - hh, x + base, ocy + hh, base, base, op);
            x -= gap;
        }
    }

    private void stepDots(long now, boolean playing, boolean mic) {
        float dt = lastDotT == 0 ? 0.016f : Math.min(0.1f, (now - lastDotT) / 1000f);
        lastDotT = now;
        double t = now / 1000.0;
        for (int i = 0; i < AudioViz.BANDS; i++) {
            float target;
            if (eco()) target = 0;
            else if (mic && !playing) // speech-like envelope
                target = (float) Math.max(0, Math.sin(t * 7.3 + i * 0.9) * 0.5 + Math.sin(t * 3.1 + i * 1.7) * 0.35 + 0.15) * (0.55f + 0.45f * (float) Math.abs(Math.sin(t * 1.3)));
            else if (playing && AudioViz.hasSignal()) target = AudioViz.levels[i];
            else if (playing)
                target = (float) (0.25 + 0.75 * Math.abs(Math.sin(t * (3.1 + i * 0.83) + i * 1.7) * 0.6 + Math.sin(t * (5.3 + i * 0.37) + i) * 0.4));
            else target = 0;
            target = clamp01(target);
            float k = 1f - (float) Math.exp(-dt * (target > dotLv[i] ? 28 : 10));
            dotLv[i] += (target - dotLv[i]) * k;
        }
    }

    private float dotAvg() {
        float s = 0;
        for (float v : dotLv) s += v;
        return s / dotLv.length;
    }

    private static int withAlpha(int c, int a) { return (c & 0x00FFFFFF) | (Math.max(0, Math.min(255, a)) << 24); }

    // ---------------------------------------------------------------- bar

    private void drawBar(Canvas c) {
        float W = getWidth(), cy = barH / 2f;
        fill.setShader(null);
        fill.setColor(pal.bar);
        c.drawRect(0, 0, W, barH, fill);
        if (barStyle == 1) {
            fill.setShader(new LinearGradient(0, 0, 0, barH, pal.light ? 0x0A000000 : 0x14FFFFFF, 0, Shader.TileMode.CLAMP));
            c.drawRect(0, 0, W, barH, fill);
            fill.setShader(null);
        } else if (barStyle == 2) {
            fill.setColor(accent());
            fill.setAlpha(170);
            c.drawRect(0, barH - Math.max(1, dp * 0.9f), W, barH, fill);
            fill.setAlpha(255);
        }

        // Left: clock (+ date)
        float x = sidePad;
        x += drawClock(c, x, cy);
        if (showDate) {
            String d = new SimpleDateFormat("EEE d", Locale.getDefault()).format(new Date());
            x += 6 * dp;
            x += drawText(c, d, x, cy, clockSize * 0.86f, pal.sub, medium);
        }
        leftEnd = x;

        // Island occupies the bar when compact
        boolean compact = mode == MEDIA || mode == TIMER || mode == ALERT;
        float pillL = sx.v - sw.v / 2f, pillR = sx.v + sw.v / 2f;

        // Right items
        float limit = compact && islandPos == 0 ? pillR + 8 * dp : (compact ? pillR + 8 * dp : leftEnd + 16 * dp);
        float xr = W - sidePad, gap = 5.5f * dp;
        for (int i = 0; i < N_ITEMS; i++) {
            boolean want = itemWanted(i);
            float w = itemWidth(i);
            if (want && xr - w < limit) want = false;
            retarget(itemA[i], want ? 1 : 0);
            float a = Math.max(0, Math.min(1, itemA[i].v));
            if (a <= 0.01f) continue;
            int s = c.saveLayerAlpha(xr - w - 2 * dp, 0, xr + 2 * dp, barH, (int) (255 * a));
            float k = 0.7f + 0.3f * a;
            c.scale(k, k, xr - w / 2f, cy);
            drawItem(c, i, xr - w, cy, w);
            c.restoreToCount(s);
            xr -= (w + gap) * a;
        }
        rightStart = xr;

        // Notification icons after the clock
        float nl = leftEnd + 9 * dp;
        float nr = (compact && islandPos == 0) ? pillL - 8 * dp : rightStart - 10 * dp;
        if (compact && islandPos == 1) nl = pillR + 9 * dp;
        float ns = iconS * 1.08f, step = ns + 5 * dp;
        int count = notifIconsOn && mode != EXPANDED ? IslandState.notifIcons.size() : 0;
        int fit = (int) Math.max(0, Math.floor((nr - nl + 5 * dp) / step));
        boolean more = count > fit;
        int shown = more ? Math.max(0, fit - 1) : count;
        for (int i = 0; i < 8; i++) {
            retarget(notifA[i], i < shown ? 1 : 0);
            float a = Math.max(0, Math.min(1.2f, notifA[i].v));
            if (a <= 0.01f || i >= IslandState.notifIcons.size()) continue;
            Drawable d = IslandState.notifIcons.get(i);
            float ix = nl + i * step;
            float k = Math.min(1f, a);
            int sz = (int) (ns * a);
            d.setTint(pal.text);
            d.setAlpha((int) (235 * k));
            d.setBounds((int) (ix + ns / 2 - sz / 2f), (int) (cy - sz / 2f), (int) (ix + ns / 2 + sz / 2f), (int) (cy + sz / 2f));
            d.draw(c);
        }
        if (more && fit > 0) {
            fill.setColor(pal.sub);
            c.drawCircle(nl + shown * step + 3 * dp, cy, 2.2f * dp, fill);
        }
    }

    private float drawClock(Canvas c, float x, float cy) {
        Date now = new Date();
        String pattern = h24 ? (seconds ? "HH:mm:ss" : "HH:mm") : (seconds ? "h:mm:ss" : "h:mm");
        String t = new SimpleDateFormat(pattern, Locale.getDefault()).format(now);
        if (!t.equals(curTime)) {
            prevTime = curTime;
            curTime = t;
            rollStart = SystemClock.uptimeMillis();
        }
        tp.setTypeface(medium);
        tp.setTextSize(clockSize);
        tp.setColor(pal.text);
        float base = cy + clockSize * 0.36f;
        long el = SystemClock.uptimeMillis() - rollStart;
        float f = prevTime == null || eco() ? 1f : Math.min(1f, el / 420f);
        f = 1 - (1 - f) * (1 - f) * (1 - f);
        float cx = x, h = clockSize * 0.9f;
        c.save();
        c.clipRect(x - 2 * dp, 0, x + tp.measureText(t) + 30 * dp, barH);
        for (int i = 0; i < t.length(); i++) {
            String ch = t.substring(i, i + 1);
            float cw = tp.measureText(ch);
            boolean changed = f < 1f && prevTime != null && (i >= prevTime.length() || prevTime.charAt(i) != t.charAt(i));
            if (changed) {
                if (i < prevTime.length()) {
                    tp.setAlpha((int) (255 * (1 - f)));
                    c.drawText(prevTime.substring(i, i + 1), cx, base - f * h, tp);
                }
                tp.setAlpha((int) (255 * f));
                c.drawText(ch, cx, base + (1 - f) * h, tp);
                tp.setAlpha(255);
            } else c.drawText(ch, cx, base, tp);
            cx += cw;
        }
        c.restore();
        if (f < 1f) wakeIn(16);
        return cx - x;
    }

    private float drawText(Canvas c, String s, float x, float cy, float size, int color, Typeface tf) {
        tp.setTypeface(tf);
        tp.setTextSize(size);
        tp.setColor(color);
        c.drawText(s, x, cy + size * 0.36f, tp);
        return tp.measureText(s);
    }

    private boolean itemWanted(int i) {
        switch (i) {
            case I_BATT: return IslandState.battery >= 0;
            case I_WIFI: return IslandState.wifi && !IslandState.airplane;
            case I_CELL: return IslandState.cellSim && !IslandState.airplane;
            case I_AIR: return IslandState.airplane;
            case I_PRIV: return privacyOn && (IslandState.camera || IslandState.mic);
            case I_VPN: return IslandState.vpn;
            case I_HEAD: return IslandState.headset;
            case I_BT: return IslandState.bt && !IslandState.headset;
            case I_DND: return IslandState.dnd;
            case I_RING: return !IslandState.dnd && IslandState.ringer != AudioManager.RINGER_MODE_NORMAL;
            case I_ALARM: return IslandState.alarm;
            case I_SPEED: return IslandState.netSpeed >= 1024;
        }
        return false;
    }

    private String battText() { return IslandState.battery + (battStyle == 3 ? "" : "%"); }

    private String speedText() {
        long b = IslandState.netSpeed;
        if (b >= 1024 * 1024) return String.format(Locale.US, b >= 10 * 1024 * 1024 ? "%.0f MB/s" : "%.1f MB/s", b / 1048576f);
        return (b / 1024) + " KB/s";
    }

    private float itemWidth(int i) {
        float s = iconS;
        switch (i) {
            case I_BATT: {
                tp.setTypeface(medium);
                tp.setTextSize(clockSize * 0.9f);
                float icon = s * 2.05f + 2.5f * dp, text = tp.measureText(battText());
                if (battStyle == 1) return icon;
                if (battStyle == 2) return text;
                if (battStyle == 3) return s * 2.6f + 2.5f * dp;
                return icon + 3.5f * dp + text;
            }
            case I_WIFI: return s * 1.35f;
            case I_CELL: {
                float w = s * 1.15f;
                if (netLabelOn && IslandState.cellData && IslandState.netLabel != null) {
                    tp.setTypeface(bold);
                    tp.setTextSize(s * 0.78f);
                    w += tp.measureText(IslandState.netLabel) + 2 * dp;
                }
                return w;
            }
            case I_PRIV: return (IslandState.camera && IslandState.mic ? 15 : 7) * dp;
            case I_VPN: { tp.setTypeface(bold); tp.setTextSize(s * 0.66f); return tp.measureText("VPN") + 6 * dp; }
            case I_BT: return s * 0.75f;
            case I_SPEED: { tp.setTypeface(medium); tp.setTextSize(clockSize * 0.74f); return tp.measureText(speedText()); }
            default: return s * 1.1f;
        }
    }

    private void drawItem(Canvas c, int i, float x, float cy, float w) {
        float s = iconS;
        int col = pal.text;
        switch (i) {
            case I_BATT: drawBattery(c, x, cy, w); break;
            case I_WIFI: {
                float lvl = Math.max(0, Math.min(4, sWifi.v));
                float bx = x + w / 2f, by = cy + s * 0.52f, R = s * 1.12f;
                tmp.set(bx - R, by - R, bx + R, by + R);
                fill.setShader(null);
                fill.setColor(col);
                fill.setAlpha(IslandState.wifiValidated ? 70 : 45);
                c.drawArc(tmp, 225, 90, true, fill);
                fill.setAlpha(IslandState.wifiValidated ? 255 : 130);
                float r = R * (0.3f + 0.7f * lvl / 4f);
                tmp.set(bx - r, by - r, bx + r, by + r);
                c.drawArc(tmp, 225, 90, true, fill);
                fill.setAlpha(255);
                break;
            }
            case I_CELL: {
                float lx = x;
                if (netLabelOn && IslandState.cellData && IslandState.netLabel != null) {
                    tp.setTypeface(bold);
                    tp.setTextSize(s * 0.78f);
                    tp.setColor(col);
                    c.drawText(IslandState.netLabel, lx, cy + s * 0.3f, tp);
                    lx += tp.measureText(IslandState.netLabel) + 2 * dp;
                }
                float bw = s * 1.15f / 5.2f, lvl = Math.max(0, Math.min(4, sCell.v));
                fill.setShader(null);
                for (int k = 0; k < 4; k++) {
                    float bh = s * (0.34f + 0.22f * k);
                    float bx = lx + k * bw * 1.4f;
                    fill.setColor(col);
                    float on = Math.max(0, Math.min(1, lvl - k));
                    fill.setAlpha((int) (70 + 185 * on));
                    c.drawRoundRect(bx, cy + s / 2f - bh, bx + bw, cy + s / 2f, bw / 3, bw / 3, fill);
                }
                fill.setAlpha(255);
                break;
            }
            case I_AIR: iconPlane(c, x + w / 2, cy, s * 1.05f, col); break;
            case I_PRIV: {
                float dx = x + w - 3.5f * dp;
                if (IslandState.mic) { dot(c, dx, cy, 3 * dp, 0xFFFF9F0A); dx -= 8 * dp; }
                if (IslandState.camera) dot(c, dx, cy, 3 * dp, 0xFF30D158);
                break;
            }
            case I_VPN: {
                tp.setTypeface(bold); tp.setTextSize(s * 0.66f); tp.setColor(col);
                stroke.setShader(null); stroke.setColor(col); stroke.setStrokeWidth(1.1f * dp);
                tmp.set(x + 0.5f * dp, cy - s * 0.5f, x + w - 0.5f * dp, cy + s * 0.5f);
                c.drawRoundRect(tmp, 3 * dp, 3 * dp, stroke);
                c.drawText("VPN", x + 3 * dp, cy + s * 0.24f, tp);
                break;
            }
            case I_HEAD: iconHeadphones(c, x + w / 2, cy, s, col); break;
            case I_BT: iconBt(c, x + w / 2, cy, s, col, IslandState.btConnected); break;
            case I_DND: {
                fill.setShader(null); fill.setColor(col);
                c.drawCircle(x + w / 2, cy, s * 0.48f, fill);
                fill.setColor(pal.bar);
                c.drawRoundRect(x + w / 2 - s * 0.26f, cy - s * 0.07f, x + w / 2 + s * 0.26f, cy + s * 0.07f, s * 0.07f, s * 0.07f, fill);
                break;
            }
            case I_RING:
                if (IslandState.ringer == AudioManager.RINGER_MODE_VIBRATE) iconVibrate(c, x + w / 2, cy, s, col);
                else iconSilent(c, x + w / 2, cy, s, col);
                break;
            case I_ALARM: iconAlarm(c, x + w / 2, cy, s, col); break;
            case I_SPEED: drawText(c, speedText(), x, cy, clockSize * 0.74f, pal.sub, medium); break;
        }
    }

    private void drawBattery(Canvas c, float x, float cy, float w) {
        float s = iconS;
        int lvl = IslandState.battery;
        float f = Math.max(0, Math.min(1, sBatt.v));
        int fillCol = IslandState.charging ? 0xFF34C759 : lvl <= 15 ? 0xFFFF453A : IslandState.powerSave ? 0xFFFFB547 : pal.text;
        tp.setTypeface(medium);
        tp.setTextSize(clockSize * 0.9f);
        if (battStyle == 2) {
            drawText(c, battText(), x, cy, clockSize * 0.9f, IslandState.charging ? 0xFF34C759 : pal.text, medium);
            return;
        }
        float bw = battStyle == 3 ? s * 2.6f : s * 2.05f, bh = battStyle == 3 ? s * 1.08f : s * 0.98f;
        float bx = x;
        if (battStyle == 0) {
            drawText(c, battText(), x, cy, clockSize * 0.9f, pal.text, medium);
            bx = x + tp.measureText(battText()) + 3.5f * dp;
        }
        tmp.set(bx, cy - bh / 2, bx + bw, cy + bh / 2);
        float r = bh * 0.3f;
        stroke.setShader(null);
        stroke.setStrokeWidth(Math.max(1f, 1.05f * dp));
        stroke.setColor(pal.text);
        stroke.setAlpha(battStyle == 3 ? 255 : 110);
        c.drawRoundRect(tmp.left + 0.5f, tmp.top + 0.5f, tmp.right - 0.5f, tmp.bottom - 0.5f, r, r, stroke);
        stroke.setAlpha(255);
        fill.setShader(null);
        fill.setColor(pal.text);
        fill.setAlpha(battStyle == 3 ? 255 : 110);
        c.drawRoundRect(tmp.right + 1.1f * dp, cy - bh * 0.2f, tmp.right + 2.5f * dp, cy + bh * 0.2f, dp, dp, fill);
        float in = 2f * dp;
        fill.setColor(fillCol);
        fill.setAlpha(battStyle == 3 ? 80 : 255);
        c.drawRoundRect(tmp.left + in, tmp.top + in, tmp.left + in + (tmp.width() - 2 * in) * f, tmp.bottom - in, r * 0.6f, r * 0.6f, fill);
        fill.setAlpha(255);
        if (battStyle == 3) {
            tp.setTypeface(bold);
            tp.setTextSize(bh * 0.78f);
            tp.setColor(IslandState.charging ? 0xFF34C759 : pal.text);
            String t = battText();
            c.drawText(t, tmp.centerX() - tp.measureText(t) / 2f, cy + bh * 0.28f, tp);
        } else if (IslandState.charging) {
            boltOutlined(c, tmp.centerX(), cy, bh * 1.05f, pal.text, pal.bar);
        }
    }

    // ---------------------------------------------------------------- island

    private long loopDelay() {
        if (!IslandState.screenOn || !barVisible()) return -1;
        boolean eco = eco();
        long now = SystemClock.uptimeMillis();
        if (!eco && now - sheenStart < 1300 && (effect == 4 || effect == 1) && mode != HIDDEN) return 16;
        if (now - rippleStart < 700) return 16;
        boolean media = IslandState.hasMedia() && IslandState.playing && (mode == MEDIA || mode == EXPANDED);
        if (media) return eco ? 1000 : 42;
        if (!eco && mode == EXPANDED && (effect == 3 || effect == 5)) return 33;
        if (mode == TIMER) return 1000 - (IslandState.now() % 1000) + 5;
        return -1;
    }

    private void drawIsland(Canvas c, float barA) {
        float a = Math.max(0, Math.min(1, sa.v)) * barA;
        if (a <= 0.01f) { pill.setEmpty(); card.setEmpty(); return; }
        float w = Math.max(sh.v, sw.v), h = Math.max(1, sh.v);
        float big = Math.max(0, Math.min(1, (h - pillH) / (60 * dp)));
        float r = Math.min(h / 2f, pillH / 2f + (30 * dp - pillH / 2f) * big);
        float cx = sx.v, top = pillTop() - (1 - barA) * barH;
        int saved = c.save();
        float press = sp.v;
        c.scale(press, press, cx, top + h / 2f);
        rect.set(cx - w / 2f, top, cx + w / 2f, top + h);
        if (mode == EXPANDED || mode == PEEK) card.set(rect); else card.setEmpty();
        pill.set(rect);

        if (big > 0.05f && !eco()) {
            shadow.setShadowLayer(20 * dp, 0, 8 * dp, Color.argb((int) (120 * big * a), 0, 0, 0));
            shadow.setColor(Color.argb((int) (255 * a * big), 0, 0, 0));
            c.drawRoundRect(rect.left + 8 * dp, rect.top + 6 * dp, rect.right - 8 * dp, rect.bottom, r, r, shadow);
        }

        int acc = accent();
        fill.setShader(null);
        fill.setColor(pal.island);
        fill.setAlpha((int) (255 * a));
        c.drawRoundRect(rect, r, r, fill);

        clip.reset();
        clip.addRoundRect(rect, r, r, Path.Direction.CW);
        c.save();
        c.clipPath(clip);
        drawEffect(c, rect, a, acc);

        float ca = Math.max(0, Math.min(1, sc.v)) * a;
        if (ca > 0.01f) {
            int layer = ca < 0.99f ? c.saveLayerAlpha(rect, (int) (255 * ca)) : -1;
            float off = (1 - Math.max(0, Math.min(1, sc.v))) * 5 * dp;
            c.translate(0, off);
            switch (mode) {
                case MEDIA: drawMediaPill(c, acc); break;
                case PEEK: drawPeek(c, acc); break;
                case ALERT: drawAlert(c, acc); break;
                case TIMER: drawTimerPill(c, acc); break;
                case EXPANDED: drawCard(c, acc); break;
                default: break;
            }
            c.translate(0, -off);
            if (layer >= 0) c.restoreToCount(layer);
        }

        long rt = SystemClock.uptimeMillis() - rippleStart;
        if (rt < 700) {
            float f = rt / 700f;
            float rx = rippleX < 0 ? rect.centerX() : rippleX, ry = rippleX < 0 ? rect.centerY() : rippleY;
            fx.setShader(null);
            fx.setColor(pal.light ? 0xFF000000 : 0xFFFFFFFF);
            fx.setAlpha((int) ((effect == 6 ? 60 : 28) * (1 - f) * a));
            c.drawCircle(rx, ry, (float) Math.sqrt(f) * Math.max(rect.width(), 120 * dp), fx);
        }
        c.restore();

        // Rim
        stroke.setShader(null);
        stroke.setStrokeWidth(Math.max(1f, dp * 0.9f));
        if (effect == 5) {
            float ang = eco() ? 0 : (SystemClock.uptimeMillis() % 6000) / 6000f * 360f;
            SweepGradient sg = new SweepGradient(rect.centerX(), rect.centerY(), new int[]{acc, 0xFF5CE1E6, 0xFFB388FF, 0xFFFF7EB6, acc}, null);
            Matrix m = new Matrix();
            m.setRotate(ang, rect.centerX(), rect.centerY());
            sg.setLocalMatrix(m);
            stroke.setShader(sg);
            stroke.setAlpha((int) (210 * a));
            stroke.setStrokeWidth(1.5f * dp);
        } else if (theme.name.equals("Neon")) {
            stroke.setColor(acc);
            stroke.setAlpha((int) (170 * a));
        } else {
            stroke.setColor(pal.stroke);
            stroke.setAlpha((int) (Color.alpha(pal.stroke) * a));
        }
        tmp.set(rect);
        tmp.inset(stroke.getStrokeWidth() / 2, stroke.getStrokeWidth() / 2);
        c.drawRoundRect(tmp, r, r, stroke);
        c.restoreToCount(saved);
    }

    private void drawEffect(Canvas c, RectF r, float a, int acc) {
        boolean lightT = pal.light;
        long now = SystemClock.uptimeMillis();
        boolean eco = eco();
        fx.setShader(new LinearGradient(0, r.top, 0, r.top + Math.max(r.height() * 0.7f, 1),
                Color.argb((int) ((lightT ? 60 : 22) * a), 255, 255, 255), 0, Shader.TileMode.CLAMP));
        c.drawRect(r, fx);
        switch (effect) {
            case 1:
                fx.setShader(new LinearGradient(r.left, r.top, r.left + r.width() * 0.6f, r.bottom,
                        new int[]{0, Color.argb((int) (26 * a), 255, 255, 255), 0}, new float[]{0.25f, 0.45f, 0.65f}, Shader.TileMode.CLAMP));
                c.drawRect(r, fx);
                sweep(c, r, a, now, 26);
                break;
            case 2:
                if (frost == null) frost = makeFrost();
                fx.setShader(new BitmapShader(frost, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT));
                fx.setAlpha((int) ((lightT ? 110 : 60) * a));
                c.drawRect(r, fx);
                fx.setAlpha(255);
                break;
            case 3: {
                float t = eco ? 0 : (now % 12000) / 12000f * (float) (Math.PI * 2);
                float bx = r.left + r.width() * (0.3f + 0.2f * (float) Math.sin(t));
                float by = r.top + r.height() * (0.3f + 0.15f * (float) Math.cos(t * 1.3));
                float rr = Math.max(r.height(), 60 * dp);
                fx.setShader(new RadialGradient(bx, by, rr, Color.argb((int) (55 * a), Color.red(acc), Color.green(acc), Color.blue(acc)), 0, Shader.TileMode.CLAMP));
                c.drawRect(r, fx);
                break;
            }
            case 4: sweep(c, r, a, now, 55); break;
            case 5:
                fx.setShader(new LinearGradient(r.left, r.bottom, r.right, r.top,
                        new int[]{Color.argb((int) (36 * a), 92, 225, 230), Color.argb((int) (26 * a), 179, 136, 255), Color.argb((int) (32 * a), 255, 126, 182)},
                        null, Shader.TileMode.CLAMP));
                c.drawRect(r, fx);
                break;
            default: break;
        }
        fx.setShader(null);
    }

    private void sweep(Canvas c, RectF r, float a, long now, int strength) {
        long t = now - sheenStart;
        if (t > 1300 || eco()) return;
        float f = t / 1300f;
        f = f < .5f ? 2 * f * f : 1 - (float) Math.pow(-2 * f + 2, 2) / 2;
        float x = r.left - r.width() * 0.4f + r.width() * 1.8f * f;
        float bw = Math.max(40 * dp, r.width() * 0.25f);
        fx.setShader(new LinearGradient(x - bw, r.top, x + bw, r.bottom,
                new int[]{0, Color.argb((int) (strength * a), 255, 255, 255), 0}, null, Shader.TileMode.CLAMP));
        c.drawRect(r, fx);
    }

    private Bitmap makeFrost() {
        Bitmap b = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888);
        java.util.Random rnd = new java.util.Random(7);
        for (int i = 0; i < 64 * 64; i++) {
            int v = rnd.nextInt(100) < 18 ? rnd.nextInt(70) : 0;
            b.setPixel(i % 64, i / 64, Color.argb(v, 255, 255, 255));
        }
        return b;
    }

    // ----- compact

    private void drawMediaPill(Canvas c, int acc) {
        float h = rect.height(), ic = h - 7 * dp, cy = rect.centerY();
        float rot = IslandState.playing && !eco() ? (SystemClock.uptimeMillis() % 12000) / 12000f * 360f : 0;
        drawArt(c, rect.left + 3.5f * dp, cy - ic / 2, ic, ic / 2, rot, acc);
        float eqW = 22 * dp * scale;
        drawEq(c, rect.right - h / 2f - eqW + 5 * dp, cy, eqW, h * 0.62f, acc, 5);
        if (IslandState.duration > 0) {
            float f = clamp01(IslandState.position() / (float) IslandState.duration);
            fill.setShader(null);
            fill.setColor(acc);
            fill.setAlpha(140);
            c.drawRect(rect.left, rect.bottom - 1.5f * dp, rect.left + rect.width() * f, rect.bottom, fill);
            fill.setAlpha(255);
        }
    }

    private void drawTimerPill(Canvas c, int acc) {
        float h = rect.height(), cy = rect.centerY(), rr = h * 0.28f, x = rect.left + h / 2f;
        long left = Math.max(0, IslandState.timerEnd - IslandState.now());
        float f = IslandState.timerTotal > 0 ? left / (float) IslandState.timerTotal : 0;
        ring(c, x, cy, rr, 2.2f * dp, f, acc);
        String s = fmt(left);
        tp.setTypeface(medium);
        tp.setTextSize(Math.min(14 * dp, h * 0.55f));
        tp.setColor(acc);
        c.drawText(s, rect.right - h / 2f - tp.measureText(s), cy + tp.getTextSize() * 0.36f, tp);
    }

    private void drawAlert(Canvas c, int acc) {
        float h = rect.height(), cy = rect.centerY(), x = rect.left + h / 2f;
        int type = IslandState.alertType;
        int col = type == 1 ? 0xFF34C759 : type == 2 ? 0xFFFF453A : acc;
        float ts = Math.min(13.5f * dp, h * 0.52f);
        if (type == 1 || type == 2) {
            float bw = h * 0.95f, bh = h * 0.46f;
            float frac = type == 1 ? clamp01(sfill.v) : IslandState.battery / 100f;
            tmp.set(x - h * 0.2f, cy - bh / 2, x - h * 0.2f + bw, cy + bh / 2);
            stroke.setShader(null); stroke.setStrokeWidth(1.2f * dp); stroke.setColor(pal.iSub);
            c.drawRoundRect(tmp, bh * 0.3f, bh * 0.3f, stroke);
            fill.setShader(null); fill.setColor(col);
            float in = 2 * dp;
            c.drawRoundRect(tmp.left + in, tmp.top + in, tmp.left + in + (tmp.width() - 2 * in) * frac, tmp.bottom - in, bh * 0.2f, bh * 0.2f, fill);
            if (type == 1) boltOutlined(c, tmp.centerX(), cy, bh * 1.1f, pal.iText, pal.island);
            String p = IslandState.battery + "%";
            tp.setTypeface(medium); tp.setTextSize(ts); tp.setColor(col);
            c.drawText(p, rect.right - h / 2f - tp.measureText(p), cy + ts * 0.36f, tp);
        } else {
            if (type == 3) iconTimer(c, x, cy, h * 0.28f, col);
            else { fill.setShader(null); fill.setColor(col); c.drawCircle(x, cy, h * 0.16f, fill); }
            String t = type == 3 ? "Done" : IslandState.alertText;
            String sub = type == 3 ? null : IslandState.alertSub;
            tp.setTypeface(medium); tp.setTextSize(ts);
            float avail = rect.right - h / 2f - (x + h * 0.45f);
            if (sub != null) {
                tp.setColor(col);
                float sw2 = tp.measureText(sub);
                c.drawText(sub, rect.right - h / 2f - sw2, cy + ts * 0.36f, tp);
                avail -= sw2 + 4 * dp;
            }
            text(c, t, x + h * 0.45f, cy + ts * 0.36f, ts, pal.iText, medium, avail);
        }
    }

    private void drawPeek(Canvas c, int acc) {
        float h = rect.height(), ic = 38 * dp, x = rect.left + 14 * dp, cy = rect.centerY();
        Drawable d = IslandState.peekIcon;
        if (IslandState.peekIconIsPhoto && d != null) {
            drawBitmapRounded(c, drawableBitmap(d, (int) ic), x, cy - ic / 2, ic, ic / 2);
        } else {
            fill.setShader(null);
            fill.setColor(acc);
            c.drawCircle(x + ic / 2, cy, ic / 2, fill);
            if (d != null) {
                int s = (int) (ic * 0.52f);
                Drawable dd = d.mutate();
                dd.setTint(pal.light ? 0xFFFFFFFF : 0xFF000000);
                dd.setAlpha(255);
                dd.setBounds((int) (x + ic / 2 - s / 2f), (int) (cy - s / 2f), (int) (x + ic / 2 + s / 2f), (int) (cy + s / 2f));
                dd.draw(c);
            }
        }
        float tx = x + ic + 12 * dp, avail = rect.right - tx - 18 * dp;
        text(c, IslandState.peekApp, tx, cy - 3 * dp, 12 * dp, pal.iSub, medium, avail - 34 * dp);
        tp.setTextSize(11 * dp);
        tp.setColor(pal.iSub);
        c.drawText("now", rect.right - 16 * dp - tp.measureText("now"), cy - 3 * dp, tp);
        text(c, IslandState.peekText, tx, cy + 15 * dp, 14 * dp, pal.iText, medium, avail);
    }

    // ----- control card

    private void drawCard(Canvas c, int acc) {
        float p = 16 * dp, L = rect.left + p, R = rect.right - p;
        float y = rect.top + p;
        float st = clamp01(sc.v);

        // Header: clock, date, battery ring
        section(c, st, 0);
        Date now = new Date();
        text(c, new SimpleDateFormat(h24 ? "HH:mm" : "h:mm", Locale.getDefault()).format(now), L, y + 36 * dp, 38 * dp, pal.iText, light, R - L - 60 * dp);
        String sub;
        if (IslandState.timerRunning()) sub = "Timer · " + fmt(IslandState.timerEnd - IslandState.now());
        else sub = new SimpleDateFormat("EEEE, d MMMM", Locale.getDefault()).format(now);
        text(c, sub, L, y + 56 * dp, 13 * dp, IslandState.timerRunning() ? acc : pal.iSub, medium, R - L - 70 * dp);
        if (IslandState.battery >= 0) {
            float bx = R - 26 * dp, by = y + 28 * dp;
            int col = IslandState.charging ? 0xFF34C759 : IslandState.battery <= 15 ? 0xFFFF453A : acc;
            ring(c, bx, by, 24 * dp, 3.4f * dp, IslandState.battery / 100f, col);
            String bs = String.valueOf(IslandState.battery);
            tp.setTypeface(medium); tp.setTextSize(13 * dp); tp.setColor(pal.iText);
            c.drawText(bs, bx - tp.measureText(bs) / 2, by + 4.6f * dp, tp);
            String bsub = null;
            if (IslandState.charging && IslandState.chargeLeftMs > 0) bsub = "Full in " + dur(IslandState.chargeLeftMs);
            else if (IslandState.charging) bsub = "Charging";
            else if (IslandState.powerSave) bsub = "Saver on";
            if (bsub != null) {
                tp.setTextSize(10.5f * dp); tp.setTypeface(medium); tp.setColor(pal.iSub);
                float tw = tp.measureText(bsub);
                c.drawText(bsub, bx - tw / 2, by + 38 * dp, tp);
            }
        }
        endSection(c);
        y += 62 * dp + 14 * dp;

        // Media
        if (IslandState.hasMedia()) {
            section(c, st, 1);
            float art = 60 * dp;
            drawArt(c, L, y, art, 14 * dp, 0, acc);
            hitArt.set(L, y, L + art, y + art);
            float tx = L + art + 14 * dp, eqW = 26 * dp;
            drawEq(c, R - eqW, y + 14 * dp, eqW, 16 * dp, acc, 5);
            text(c, IslandState.title, tx, y + 24 * dp, 16 * dp, pal.iText, medium, R - eqW - 8 * dp - tx);
            text(c, IslandState.artist != null ? IslandState.artist : "", tx, y + 45 * dp, 13 * dp, pal.iSub, medium, R - tx);
            float by = y + art + 20 * dp;
            long duration = IslandState.duration, pos = IslandState.position();
            float f = seeking ? seekFrac : duration > 0 ? clamp01(pos / (float) duration) : 0;
            hitBar.set(L, by - 14 * dp, R, by + 14 * dp);
            float bh = seeking ? 6 * dp : 4 * dp;
            fill.setShader(null);
            fill.setColor(pal.light ? 0x1F000000 : 0x2EFFFFFF);
            c.drawRoundRect(L, by - bh / 2, R, by + bh / 2, bh, bh, fill);
            fill.setColor(acc);
            c.drawRoundRect(L, by - bh / 2, L + (R - L) * f, by + bh / 2, bh, bh, fill);
            if (duration > 0) {
                long shownPos = seeking ? (long) (duration * seekFrac) : pos;
                text(c, fmt(shownPos), L, by + 17 * dp, 11 * dp, pal.iSub, medium, 80 * dp);
                String ds = "-" + fmt(Math.max(0, duration - shownPos));
                tp.setTextSize(11 * dp);
                text(c, ds, R - tp.measureText(ds), by + 17 * dp, 11 * dp, pal.iSub, medium, 80 * dp);
            }
            float cy = by + 46 * dp, cx = rect.centerX(), gap = 66 * dp, s = 10 * dp;
            iconSkip(c, cx - gap, cy, s, false, pal.iText);
            iconSkip(c, cx + gap, cy, s, true, pal.iText);
            fill.setShader(null);
            fill.setColor(pal.iText);
            c.drawCircle(cx, cy, 22 * dp, fill);
            int inner = pal.island | 0xFF000000;
            if (IslandState.playing) iconPause(c, cx, cy, 8 * dp, inner); else iconPlay(c, cx + 1.5f * dp, cy, 9 * dp, inner);
            hitPrev.set(cx - gap - 26 * dp, cy - 26 * dp, cx - gap + 26 * dp, cy + 26 * dp);
            hitPlay.set(cx - 28 * dp, cy - 28 * dp, cx + 28 * dp, cy + 28 * dp);
            hitNext.set(cx + gap - 26 * dp, cy - 26 * dp, cx + gap + 26 * dp, cy + 26 * dp);
            endSection(c);
            y += 156 * dp + 14 * dp;
        } else {
            hitArt.setEmpty(); hitPrev.setEmpty(); hitPlay.setEmpty(); hitNext.setEmpty(); hitBar.setEmpty();
        }

        // Volume
        section(c, st, 2);
        AudioManager am = getContext().getSystemService(AudioManager.class);
        int max = am != null ? am.getStreamMaxVolume(AudioManager.STREAM_MUSIC) : 1;
        int vol = am != null ? am.getStreamVolume(AudioManager.STREAM_MUSIC) : 0;
        float vf = max > 0 ? vol / (float) max : 0;
        float vy = y + 20 * dp, vl = L + 30 * dp;
        iconSpeaker(c, L + 9 * dp, vy, 8 * dp, pal.iText, vf);
        hitVol.set(vl - 8 * dp, vy - 20 * dp, R + 8 * dp, vy + 20 * dp);
        float vh = 30 * dp;
        fill.setShader(null);
        fill.setColor(pal.light ? 0x14000000 : 0x1AFFFFFF);
        c.drawRoundRect(vl, vy - vh / 2, R, vy + vh / 2, vh / 2, vh / 2, fill);
        fill.setColor(acc);
        float fillW = Math.max(vh, (R - vl) * vf);
        if (vf > 0) c.drawRoundRect(vl, vy - vh / 2, vl + fillW, vy + vh / 2, vh / 2, vh / 2, fill);
        endSection(c);
        y += 40 * dp + 14 * dp;

        // Tiles
        section(c, st, 3);
        String[] labels = {"Wi-Fi", "Bluetooth", "Torch", "Focus", "Timer", "Screenshot", "Lock", "Settings"};
        boolean[] on = {IslandState.wifi, IslandState.bt, IslandState.torch, IslandState.dnd, IslandState.timerRunning(), false, false, false};
        float tg = 8 * dp, tw = (R - L - 3 * tg) / 4f, th = 66 * dp;
        for (int i = 0; i < 8; i++) {
            float tx = L + (i % 4) * (tw + tg), ty = y + (i / 4) * (th + tg);
            hitTile[i].set(tx, ty, tx + tw, ty + th);
            fill.setShader(null);
            fill.setColor(on[i] ? acc : pal.light ? 0x0F000000 : 0x14FFFFFF);
            c.drawRoundRect(hitTile[i], 18 * dp, 18 * dp, fill);
            int ic = on[i] ? (isLight(acc) ? 0xFF111111 : 0xFFFFFFFF) : pal.iText;
            float icx = tx + tw / 2, icy = ty + 24 * dp, s = 8.5f * dp;
            switch (i) {
                case 0: iconWifiTile(c, icx, icy, s, ic); break;
                case 1: iconBt(c, icx, icy, s * 2, ic, false); break;
                case 2: iconTorch(c, icx, icy, s, ic); break;
                case 3: iconMoon(c, icx, icy, s, ic); break;
                case 4: iconTimer(c, icx, icy, s, ic); break;
                case 5: iconShot(c, icx, icy, s, ic); break;
                case 6: iconLock(c, icx, icy, s, ic); break;
                default: iconGear(c, icx, icy, s, ic);
            }
            String lb = i == 4 && IslandState.timerRunning() ? fmt(IslandState.timerEnd - IslandState.now()) : labels[i];
            tp.setTypeface(medium);
            tp.setTextSize(10.5f * dp);
            tp.setColor(on[i] ? ic : pal.iSub);
            CharSequence e = TextUtils.ellipsize(lb, tp, tw - 6 * dp, TextUtils.TruncateAt.END);
            c.drawText(e, 0, e.length(), icx - tp.measureText(e, 0, e.length()) / 2, ty + th - 13 * dp, tp);
        }
        endSection(c);
    }

    private int sectionSave = -1;

    /** Staggered entrance: each card section fades and rises a little after the previous one. */
    private void section(Canvas c, float st, int idx) {
        float f = clamp01((st - idx * 0.12f) / 0.64f);
        sectionSave = c.saveLayerAlpha(rect, (int) (255 * f));
        c.translate(0, (1 - f) * 10 * dp);
    }

    private void endSection(Canvas c) { if (sectionSave >= 0) c.restoreToCount(sectionSave); sectionSave = -1; }

    // ================================================================ primitives

    private void text(Canvas c, CharSequence s, float x, float y, float sizePx, int color, Typeface tf, float avail) {
        if (s == null || avail <= 4) return;
        tp.setTypeface(tf);
        tp.setTextSize(sizePx);
        tp.setColor(color);
        CharSequence e = TextUtils.ellipsize(s, tp, avail, TextUtils.TruncateAt.END);
        c.drawText(e, 0, e.length(), x, y, tp);
    }

    private static boolean isLight(int c) {
        return (0.299 * Color.red(c) + 0.587 * Color.green(c) + 0.114 * Color.blue(c)) > 150;
    }

    private void dot(Canvas c, float x, float y, float r, int col) {
        fill.setShader(null);
        fill.setColor(col);
        c.drawCircle(x, y, r, fill);
    }

    private void drawArt(Canvas c, float x, float y, float s, float r, float rot, int acc) {
        Bitmap b = IslandState.art;
        if (b == null) {
            fill.setShader(new LinearGradient(x, y, x + s, y + s, acc, 0xFF1A1F2B, Shader.TileMode.CLAMP));
            c.drawRoundRect(x, y, x + s, y + s, r, r, fill);
            fill.setShader(null);
            iconNote(c, x + s / 2, y + s / 2, s * 0.22f, 0xFFFFFFFF);
            return;
        }
        if (rot != 0) { c.save(); c.rotate(rot, x + s / 2, y + s / 2); }
        drawBitmapRounded(c, b, x, y, s, r);
        if (rot != 0) c.restore();
    }

    private void drawBitmapRounded(Canvas c, Bitmap b, float x, float y, float s, float r) {
        if (b == null) return;
        BitmapShader bs = new BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        Matrix m = new Matrix();
        float k = s / Math.min(b.getWidth(), b.getHeight());
        m.setScale(k, k);
        m.postTranslate(x - (b.getWidth() * k - s) / 2, y - (b.getHeight() * k - s) / 2);
        bs.setLocalMatrix(m);
        bmp.setShader(bs);
        c.drawRoundRect(x, y, x + s, y + s, r, r, bmp);
    }

    private Bitmap peekCache;
    private Drawable peekCacheSrc;

    private Bitmap drawableBitmap(Drawable d, int size) {
        if (d == peekCacheSrc && peekCache != null) return peekCache;
        Bitmap b = Bitmap.createBitmap(Math.max(1, size), Math.max(1, size), Bitmap.Config.ARGB_8888);
        Canvas cc = new Canvas(b);
        d.setBounds(0, 0, size, size);
        d.draw(cc);
        peekCache = b;
        peekCacheSrc = d;
        return b;
    }

    private void drawEq(Canvas c, float x, float cy, float w, float maxH, int col, int n) {
        boolean anim = IslandState.playing && !eco();
        double t = SystemClock.uptimeMillis() / 1000.0;
        float bw = w / (n * 1.8f);
        fill.setShader(null);
        fill.setColor(col);
        for (int i = 0; i < n; i++) {
            float amp;
            if (anim) amp = (float) (0.3 + 0.7 * Math.abs(Math.sin(t * (3.1 + i * 0.83) + i * 1.7) * 0.6 + Math.sin(t * (5.3 + i * 0.37) + i) * 0.4));
            else amp = IslandState.playing ? 0.45f + 0.25f * (i % 3) / 2f : 0.18f;
            float bh = Math.max(bw, maxH * Math.min(1f, amp));
            float bx = x + i * bw * 1.8f;
            c.drawRoundRect(bx, cy - bh / 2, bx + bw, cy + bh / 2, bw / 2, bw / 2, fill);
        }
    }

    private void ring(Canvas c, float x, float y, float r, float sw, float f, int col) {
        stroke.setShader(null);
        stroke.setStrokeWidth(sw);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        stroke.setColor(pal.light ? 0x1A000000 : 0x26FFFFFF);
        c.drawCircle(x, y, r, stroke);
        stroke.setColor(col);
        tmp.set(x - r, y - r, x + r, y + r);
        c.drawArc(tmp, -90, 360 * clamp01(f), false, stroke);
        stroke.setStrokeCap(Paint.Cap.BUTT);
    }

    private void boltOutlined(Canvas c, float x, float y, float s, int col, int outline) {
        path.reset();
        path.moveTo(x + 0.1f * s, y - 0.5f * s);
        path.lineTo(x - 0.3f * s, y + 0.08f * s);
        path.lineTo(x - 0.02f * s, y + 0.08f * s);
        path.lineTo(x - 0.1f * s, y + 0.5f * s);
        path.lineTo(x + 0.3f * s, y - 0.08f * s);
        path.lineTo(x + 0.02f * s, y - 0.08f * s);
        path.close();
        stroke.setShader(null);
        stroke.setColor(outline);
        stroke.setStrokeWidth(1.6f * dp);
        stroke.setStrokeJoin(Paint.Join.ROUND);
        c.drawPath(path, stroke);
        fill.setShader(null);
        fill.setColor(col);
        c.drawPath(path, fill);
    }

    private void line(Canvas c, float x1, float y1, float x2, float y2) { c.drawLine(x1, y1, x2, y2, stroke); }

    private void strokeOf(int col, float w) {
        stroke.setShader(null);
        stroke.setColor(col);
        stroke.setStrokeWidth(w);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        stroke.setStrokeJoin(Paint.Join.ROUND);
    }

    private void iconPlane(Canvas c, float x, float y, float s, int col) {
        float[] pts = {0, -0.5f, 0.06f, -0.42f, 0.06f, -0.12f, 0.48f, 0.1f, 0.48f, 0.2f, 0.06f, 0.06f, 0.06f, 0.3f, 0.18f, 0.4f,
                0.18f, 0.48f, 0, 0.43f, -0.18f, 0.48f, -0.18f, 0.4f, -0.06f, 0.3f, -0.06f, 0.06f, -0.48f, 0.2f, -0.48f, 0.1f, -0.06f, -0.12f, -0.06f, -0.42f};
        path.reset();
        for (int i = 0; i < pts.length; i += 2) {
            if (i == 0) path.moveTo(x + pts[i] * s, y + pts[i + 1] * s); else path.lineTo(x + pts[i] * s, y + pts[i + 1] * s);
        }
        path.close();
        fill.setShader(null);
        fill.setColor(col);
        c.drawPath(path, fill);
    }

    private void iconBt(Canvas c, float x, float y, float s, int col, boolean connected) {
        strokeOf(col, Math.max(1.2f * dp, s * 0.11f));
        path.reset();
        path.moveTo(x - 0.28f * s, y - 0.22f * s);
        path.lineTo(x + 0.26f * s, y + 0.24f * s);
        path.lineTo(x, y + 0.48f * s);
        path.lineTo(x, y - 0.48f * s);
        path.lineTo(x + 0.26f * s, y - 0.24f * s);
        path.lineTo(x - 0.28f * s, y + 0.22f * s);
        c.drawPath(path, stroke);
        if (connected) {
            fill.setShader(null); fill.setColor(col);
            c.drawCircle(x - 0.42f * s, y, s * 0.07f, fill);
            c.drawCircle(x + 0.42f * s, y, s * 0.07f, fill);
        }
    }

    private void iconHeadphones(Canvas c, float x, float y, float s, int col) {
        strokeOf(col, 1.3f * dp);
        tmp.set(x - 0.42f * s, y - 0.45f * s, x + 0.42f * s, y + 0.4f * s);
        c.drawArc(tmp, 180, 180, false, stroke);
        fill.setShader(null); fill.setColor(col);
        c.drawRoundRect(x - 0.48f * s, y, x - 0.22f * s, y + 0.45f * s, 0.08f * s, 0.08f * s, fill);
        c.drawRoundRect(x + 0.22f * s, y, x + 0.48f * s, y + 0.45f * s, 0.08f * s, 0.08f * s, fill);
    }

    private void iconAlarm(Canvas c, float x, float y, float s, int col) {
        strokeOf(col, 1.25f * dp);
        c.drawCircle(x, y + 0.06f * s, 0.38f * s, stroke);
        line(c, x, y + 0.06f * s, x, y - 0.14f * s);
        line(c, x, y + 0.06f * s, x + 0.14f * s, y + 0.14f * s);
        line(c, x - 0.46f * s, y - 0.3f * s, x - 0.3f * s, y - 0.46f * s);
        line(c, x + 0.46f * s, y - 0.3f * s, x + 0.3f * s, y - 0.46f * s);
    }

    private void iconVibrate(Canvas c, float x, float y, float s, int col) {
        strokeOf(col, 1.2f * dp);
        c.drawRoundRect(x - 0.2f * s, y - 0.42f * s, x + 0.2f * s, y + 0.42f * s, 0.08f * s, 0.08f * s, stroke);
        line(c, x - 0.38f * s, y - 0.2f * s, x - 0.38f * s, y + 0.2f * s);
        line(c, x + 0.38f * s, y - 0.2f * s, x + 0.38f * s, y + 0.2f * s);
    }

    private void iconSilent(Canvas c, float x, float y, float s, int col) {
        strokeOf(col, 1.2f * dp);
        path.reset();
        path.moveTo(x - 0.34f * s, y + 0.24f * s);
        path.lineTo(x - 0.26f * s, y + 0.1f * s);
        path.lineTo(x - 0.26f * s, y - 0.06f * s);
        path.cubicTo(x - 0.26f * s, y - 0.44f * s, x + 0.26f * s, y - 0.44f * s, x + 0.26f * s, y - 0.06f * s);
        path.lineTo(x + 0.26f * s, y + 0.1f * s);
        path.lineTo(x + 0.34f * s, y + 0.24f * s);
        path.close();
        c.drawPath(path, stroke);
        line(c, x - 0.42f * s, y - 0.42f * s, x + 0.42f * s, y + 0.42f * s);
    }

    private void iconPlay(Canvas c, float x, float y, float s, int col) {
        path.reset();
        path.moveTo(x - s * 0.7f, y - s);
        path.lineTo(x + s, y);
        path.lineTo(x - s * 0.7f, y + s);
        path.close();
        fill.setShader(null); fill.setColor(col);
        c.drawPath(path, fill);
    }

    private void iconPause(Canvas c, float x, float y, float s, int col) {
        fill.setShader(null); fill.setColor(col);
        float bw = s * 0.42f;
        c.drawRoundRect(x - s * 0.75f, y - s, x - s * 0.75f + bw, y + s, bw / 3, bw / 3, fill);
        c.drawRoundRect(x + s * 0.75f - bw, y - s, x + s * 0.75f, y + s, bw / 3, bw / 3, fill);
    }

    private void iconSkip(Canvas c, float x, float y, float s, boolean next, int col) {
        int d = next ? 1 : -1;
        fill.setShader(null); fill.setColor(col);
        for (int k = 0; k < 2; k++) {
            float ox = x + d * (k == 0 ? -s * 0.55f : s * 0.45f);
            path.reset();
            path.moveTo(ox - d * s * 0.5f, y - s * 0.75f);
            path.lineTo(ox + d * s * 0.5f, y);
            path.lineTo(ox - d * s * 0.5f, y + s * 0.75f);
            path.close();
            c.drawPath(path, fill);
        }
    }

    private void iconNote(Canvas c, float x, float y, float s, int col) {
        fill.setShader(null); fill.setColor(col);
        c.drawCircle(x - s * 0.35f, y + s * 0.7f, s * 0.42f, fill);
        c.drawRect(x - s * 0.02f, y - s, x + s * 0.12f, y + s * 0.7f, fill);
        c.drawRect(x - s * 0.02f, y - s, x + s * 0.7f, y - s * 0.7f, fill);
    }

    private void iconSpeaker(Canvas c, float x, float y, float s, int col, float level) {
        fill.setShader(null); fill.setColor(col);
        path.reset();
        path.moveTo(x - s, y - s * 0.35f);
        path.lineTo(x - s * 0.45f, y - s * 0.35f);
        path.lineTo(x + s * 0.1f, y - s * 0.85f);
        path.lineTo(x + s * 0.1f, y + s * 0.85f);
        path.lineTo(x - s * 0.45f, y + s * 0.35f);
        path.lineTo(x - s, y + s * 0.35f);
        path.close();
        c.drawPath(path, fill);
        strokeOf(col, 1.4f * dp);
        if (level > 0) { tmp.set(x - s * 0.2f, y - s * 0.5f, x + s * 0.6f, y + s * 0.5f); c.drawArc(tmp, -50, 100, false, stroke); }
        if (level > 0.5f) { tmp.set(x - s * 0.4f, y - s * 0.9f, x + s * 1.0f, y + s * 0.9f); c.drawArc(tmp, -50, 100, false, stroke); }
    }

    private void iconWifiTile(Canvas c, float x, float y, float s, int col) {
        float by = y + s * 0.6f, R = s * 1.25f;
        tmp.set(x - R, by - R, x + R, by + R);
        fill.setShader(null); fill.setColor(col);
        c.drawArc(tmp, 225, 90, true, fill);
    }

    private void iconTorch(Canvas c, float x, float y, float s, int col) {
        fill.setShader(null); fill.setColor(col);
        path.reset();
        path.moveTo(x - s * 0.6f, y - s);
        path.lineTo(x + s * 0.6f, y - s);
        path.lineTo(x + s * 0.32f, y - s * 0.3f);
        path.lineTo(x - s * 0.32f, y - s * 0.3f);
        path.close();
        c.drawPath(path, fill);
        c.drawRoundRect(x - s * 0.3f, y - s * 0.22f, x + s * 0.3f, y + s, s * 0.12f, s * 0.12f, fill);
    }

    private void iconMoon(Canvas c, float x, float y, float s, int col) {
        path.reset();
        path.addCircle(x, y, s * 0.85f, Path.Direction.CW);
        Path cut = new Path();
        cut.addCircle(x + s * 0.45f, y - s * 0.35f, s * 0.7f, Path.Direction.CW);
        path.op(cut, Path.Op.DIFFERENCE);
        fill.setShader(null); fill.setColor(col);
        c.drawPath(path, fill);
    }

    private void iconTimer(Canvas c, float x, float y, float s, int col) {
        strokeOf(col, 1.6f * dp);
        c.drawCircle(x, y + s * 0.12f, s * 0.82f, stroke);
        line(c, x, y + s * 0.12f, x, y - s * 0.36f);
        line(c, x - s * 0.3f, y - s, x + s * 0.3f, y - s);
    }

    private void iconShot(Canvas c, float x, float y, float s, int col) {
        strokeOf(col, 1.6f * dp);
        float k = s * 0.45f;
        float[][] corners = {{-1, -1}, {1, -1}, {-1, 1}, {1, 1}};
        for (float[] q : corners) {
            float cx = x + q[0] * s, cy = y + q[1] * s;
            line(c, cx, cy, cx - q[0] * k, cy);
            line(c, cx, cy, cx, cy - q[1] * k);
        }
        fill.setShader(null); fill.setColor(col);
        c.drawCircle(x, y, s * 0.28f, fill);
    }

    private void iconLock(Canvas c, float x, float y, float s, int col) {
        fill.setShader(null); fill.setColor(col);
        c.drawRoundRect(x - s * 0.7f, y - s * 0.1f, x + s * 0.7f, y + s, s * 0.2f, s * 0.2f, fill);
        strokeOf(col, 1.6f * dp);
        tmp.set(x - s * 0.45f, y - s, x + s * 0.45f, y + s * 0.1f);
        c.drawArc(tmp, 180, 180, false, stroke);
        line(c, x - s * 0.45f, y - s * 0.45f, x - s * 0.45f, y - s * 0.1f);
        line(c, x + s * 0.45f, y - s * 0.45f, x + s * 0.45f, y - s * 0.1f);
    }

    private void iconGear(Canvas c, float x, float y, float s, int col) {
        strokeOf(col, 2.2f * dp);
        for (int i = 0; i < 6; i++) {
            double an = i * Math.PI / 3;
            line(c, x + (float) Math.cos(an) * s * 0.62f, y + (float) Math.sin(an) * s * 0.62f,
                    x + (float) Math.cos(an) * s * 0.95f, y + (float) Math.sin(an) * s * 0.95f);
        }
        stroke.setStrokeWidth(1.6f * dp);
        c.drawCircle(x, y, s * 0.55f, stroke);
    }

    // ================================================================ touch

    @Override public boolean onTouchEvent(MotionEvent e) {
        float x = e.getX(), y = e.getY();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_OUTSIDE:
                if (expanded) collapse();
                return true;
            case MotionEvent.ACTION_DOWN:
                if (sBar.target == 0) return false;
                tracking = true; longFired = false; seeking = false; volDrag = false;
                downX = x; downY = y;
                inCard = !card.isEmpty() && card.contains(x, y);
                if (expanded && !inCard) { collapse(); tracking = false; return true; }
                if (inCard || pill.contains(x, y)) { sp.to(0.975f); kick(); }
                if (expanded && hitBar.contains(x, y) && IslandState.duration > 0) {
                    seeking = true;
                    seekFrac = clamp01((x - hitBar.left) / hitBar.width());
                } else if (expanded && hitVol.contains(x, y)) {
                    volDrag = true;
                    setVolume(x);
                } else postDelayed(longPress, 450);
                return true;
            case MotionEvent.ACTION_MOVE:
                if (!tracking) return false;
                if (seeking) { seekFrac = clamp01((x - hitBar.left) / hitBar.width()); invalidate(); return true; }
                if (volDrag) { setVolume(x); return true; }
                if (Math.abs(y - downY) > 10 * dp || Math.abs(x - downX) > 10 * dp) removeCallbacks(longPress);
                return true;
            case MotionEvent.ACTION_CANCEL:
                tracking = false; seeking = false; volDrag = false;
                removeCallbacks(longPress);
                sp.to(1); kick();
                return true;
            case MotionEvent.ACTION_UP: {
                if (!tracking) return false;
                tracking = false;
                removeCallbacks(longPress);
                sp.to(1); kick();
                if (longFired) return true;
                if (volDrag) { volDrag = false; return true; }
                if (seeking) {
                    seeking = false;
                    MediaController mc = IslandState.controller;
                    if (mc != null) mc.getTransportControls().seekTo((long) (IslandState.duration * seekFrac));
                    else if (IslandState.demo) { IslandState.demoPos = (long) (IslandState.duration * seekFrac); IslandState.demoPosAt = IslandState.now(); }
                    tick();
                    return true;
                }
                float dy = y - downY;
                if (dy > 18 * dp && Math.abs(dy) > Math.abs(x - downX)) {
                    // Swipe down: open the system shade (left half = notifications, right half = quick settings).
                    if (expanded) collapse();
                    if (mode == PEEK) IslandState.clearPeek();
                    tick();
                    if (host != null) {
                        if (ownPanel) host.openPanel();
                        else host.globalAction(splitSwipe && downX > getWidth() * 0.5f
                                ? AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS : AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS);
                    }
                } else if (dy < -18 * dp) {
                    if (expanded) collapse();
                    else if (mode == PEEK) IslandState.clearPeek();
                    else if (mode == ALERT) IslandState.clearAlert();
                    else if (mode == MEDIA) { IslandState.mediaDismissed = true; IslandState.changed(); }
                } else {
                    rippleStart = SystemClock.uptimeMillis(); rippleX = x; rippleY = y;
                    if (expanded) { tick(); tapCard(x, y); }
                    else if (doubleLock && !inCard) {
                        long now = SystemClock.uptimeMillis();
                        if (now - lastTapAt < 300) {
                            removeCallbacks(singleTap);
                            lastTapAt = 0;
                            if (host != null) host.globalAction(AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN);
                        } else { lastTapAt = now; postDelayed(singleTap, 260); }
                    } else onSingleTap();
                    invalidate();
                }
                return true;
            }
        }
        return false;
    }

    private void onSingleTap() {
        tick();
        if (minimal) { if (host != null) host.openPanel(); return; }
        if (mode == PEEK) {
            PendingIntent pi = IslandState.peekIntent;
            IslandState.clearPeek();
            if (pi != null && host != null) host.launch(pi);
            return;
        }
        if (mode == ALERT) { IslandState.clearAlert(); return; }
        if (sa.v > 0.5f && pill.contains(downX, downY)) expand();
        else if (tapCard && host != null) { if (ownPanel) host.openPanel(); else expand(); }
    }

    private void tick() { if (haptics) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); }

    private void setVolume(float x) {
        AudioManager am = getContext().getSystemService(AudioManager.class);
        if (am == null) return;
        float vl = hitVol.left + 8 * dp, vr = hitVol.right - 8 * dp;
        int max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
        int v = Math.round(clamp01((x - vl) / Math.max(1, vr - vl)) * max);
        if (v != am.getStreamVolume(AudioManager.STREAM_MUSIC)) {
            try { am.setStreamVolume(AudioManager.STREAM_MUSIC, v, 0); } catch (Exception ignored) { }
            if (haptics) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        }
        invalidate();
    }

    private void onLongPress() {
        longFired = true;
        sp.to(1); kick();
        if (haptics) performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        if (expanded) {
            if (hitTile[4].contains(downX, downY)) { IslandState.cancelTimer(); return; }
            if (hitTile[0].contains(downX, downY)) { collapse(); start(new Intent(Settings.ACTION_WIFI_SETTINGS)); return; }
            if (hitTile[1].contains(downX, downY)) { collapse(); start(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS)); return; }
        }
        if (mode == TIMER) { IslandState.cancelTimer(); return; }
        MediaController mc = IslandState.controller;
        if ((mode == MEDIA || (expanded && hitArt.contains(downX, downY))) && mc != null && mc.getSessionActivity() != null && host != null) {
            collapse();
            host.launch(mc.getSessionActivity());
            return;
        }
        collapse();
        start(new Intent(getContext(), MainActivity.class));
    }

    private void start(Intent i) {
        if (host != null) host.startActivitySafe(i);
    }

    private void tapCard(float x, float y) {
        MediaController mc = IslandState.controller;
        if (IslandState.hasMedia()) {
            if (hitPlay.contains(x, y)) {
                if (mc != null) {
                    if (IslandState.playing) mc.getTransportControls().pause(); else mc.getTransportControls().play();
                } else if (IslandState.demo) {
                    IslandState.demoPos = IslandState.position(); IslandState.demoPosAt = IslandState.now();
                    IslandState.setPlaying(!IslandState.playing); IslandState.changed();
                }
                return;
            }
            if (hitPrev.contains(x, y)) { if (mc != null) mc.getTransportControls().skipToPrevious(); return; }
            if (hitNext.contains(x, y)) { if (mc != null) mc.getTransportControls().skipToNext(); return; }
            if (hitArt.contains(x, y)) {
                if (mc != null && mc.getSessionActivity() != null && host != null) { collapse(); host.launch(mc.getSessionActivity()); }
                return;
            }
        }
        for (int i = 0; i < 8; i++) {
            if (!hitTile[i].contains(x, y)) continue;
            switch (i) {
                case 0:
                    collapse();
                    start(Actions.wifiPanel());
                    break;
                case 1: collapse(); start(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS)); break;
                case 2: toggleTorch(); break;
                case 3: toggleDnd(); break;
                case 4: IslandState.addTimer(getContext(), 60_000); break;
                case 5:
                    collapse();
                    if (host != null) postDelayed(() -> host.globalAction(AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT), 500);
                    break;
                case 6:
                    collapse();
                    if (host != null) postDelayed(() -> host.globalAction(AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN), 250);
                    break;
                default: collapse(); start(new Intent(getContext(), MainActivity.class));
            }
            invalidate();
            return;
        }
    }

    private void toggleDnd() {
        if (!Actions.toggleDnd(getContext())) { collapse(); start(Actions.dndSettings()); }
    }

    private void toggleTorch() { Actions.toggleTorch(getContext()); }

    void expand() {
        if (expanded || preview) return;
        expanded = true;
        update(true);
    }

    void collapse() {
        if (!expanded) return;
        expanded = false;
        update(true);
    }

    // ================================================================ utils

    private static float clamp01(float f) { return f < 0 ? 0 : f > 1 ? 1 : f; }

    private static String fmt(long ms) {
        long s = Math.max(0, (ms + 999) / 1000);
        long h = s / 3600, m = (s % 3600) / 60, sec = s % 60;
        return h > 0 ? String.format(Locale.US, "%d:%02d:%02d", h, m, sec) : String.format(Locale.US, "%d:%02d", m, sec);
    }

    private static String dur(long ms) {
        long m = Math.max(1, ms / 60000);
        return m >= 60 ? (m / 60) + "h " + (m % 60) + "m" : m + " min";
    }
}
