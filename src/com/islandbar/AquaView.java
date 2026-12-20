package com.islandbar;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.media.AudioManager;
import android.media.session.MediaController;
import android.os.SystemClock;
import android.provider.Settings;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.Choreographer;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * AQUA: a compact liquid-glass island at the top centre. Hidden (or a tiny orb) when idle; it grows
 * to show music, notifications, charging, volume, calls and Clock activity, and expands into a
 * media or notification card on tap.
 *
 * Battery: no timers run while idle. Frames are drawn only while a spring moves, or at 30 fps while
 * music plays (equaliser), or once a second for clocks. Saver and reduced-motion modes stop all
 * looping motion. Appear/disappear uses view alpha and scale, which costs no redraw.
 */
public class AquaView extends View implements IslandState.Listener,
        SharedPreferences.OnSharedPreferenceChangeListener, Choreographer.FrameCallback {

    public interface Host {
        void setWindow(int w, int h, boolean touchable);
        void launch(PendingIntent pi);
        void startActivitySafe(Intent i);
    }

    static final int K_NONE = 0, K_TINY = 1, K_MEDIA = 2, K_SONG = 3, K_PEEK = 4, K_CHARGE = 5,
            K_VOLUME = 6, K_CALL = 7, K_CLOCK = 8, K_MIC = 9, K_INFO = 10, K_TORCH = 11;

    /** Preview demos for the settings screen. */
    static final String[] DEMOS = {"Music", "Song", "Message", "Charging", "Call", "Timer", "Volume", "Expanded", "Idle", "Earbuds", "Silent", "Flashlight"};

    private static final int GREEN = 0xFF34C759, RED = 0xFFFF453A, ORANGE = 0xFFFF9F0A, YELLOW = 0xFFFFD60A;

    private final Host host;
    private final boolean preview;
    private final float dp;
    private final SharedPreferences prefs;
    private int demo = 0;

    // ---- settings
    private int theme, palette, eqStyle, idle, doubleTap;
    private float glassF, glowF, wScale, hAdj, yOff, radiusF, speed;
    private boolean adaptive, mediaOn, controls, songTitle, deviceOn, callsOn, clockOn, micOn,
            haptics, sounds, saverPref, autoSaver, reducedPref, hideFull, iconsHidden, torchOn;
    private int[] pal;

    // ---- geometry
    private float sbH, ph;

    // ---- springs
    private final List<Spring> springs = new ArrayList<>();
    private final Spring sW = spring(0.4f), sH = spring(0.4f), sVis = spring(0.003f), sExp = spring(0.003f),
            sFade = spring(0.004f), sVol = spring(0.003f), sPulse = spring(0.003f);

    private Spring spring(float eps) { Spring s = new Spring(eps); springs.add(s); return s; }

    // ---- state
    private int kind = -1, prevKind = K_NONE, expandedKind = K_NONE;
    private boolean expanded, fullscreen, frameQueued, attached;
    private String lastSong;
    private long songUntil, lastFrameNanos, lastPeekAt;
    private final float[] lv = new float[AudioViz.BANDS];
    private float clockPhase;
    private int winW = -1, winH = -1;

    // ---- paints and cached assets
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint shadow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint tp = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Typeface tfMed = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    private final Typeface tfReg = Typeface.create("sans-serif", Typeface.NORMAL);
    private final Matrix mx = new Matrix();
    private final RectF rf = new RectF(), card = new RectF();
    private final Path path = new Path(), clip = new Path();
    private Shader bodyV, tintH, specV, rimD, eqG, fillG, shineG;
    private Bitmap orbCoreS, orbShellS, orbCoreL, orbShellL;
    private int orbSmallD, orbBigD;
    private Bitmap artSrc;
    private BitmapShader artShader;
    private int textC, subC;

    // ---- touch
    private final RectF hitPrev = new RectF(), hitPlay = new RectF(), hitNext = new RectF(), hitBar = new RectF(),
            hitOpen = new RectF(), hitDismiss = new RectF();
    private float downX, downY;
    private long downT, lastTapT;
    private boolean tracking, longFired, seeking, showRemaining;
    private final int slop;
    private final Runnable longPress = this::onLongPress;
    private final Runnable singleTap = this::onSingleTap;
    private final Runnable collapseR = this::collapse;
    private final Runnable recheck = () -> update(true);
    private final Runnable slowTick = this::kick;

    public AquaView(Context c, boolean preview, Host host) {
        super(c);
        this.host = host;
        this.preview = preview;
        dp = c.getResources().getDisplayMetrics().density;
        prefs = Prefs.get(c);
        slop = ViewConfiguration.get(c).getScaledTouchSlop();
        int id = c.getResources().getIdentifier("status_bar_height", "dimen", "android");
        sbH = id > 0 ? c.getResources().getDimensionPixelSize(id) : 24 * dp;
        shadow.setStyle(Paint.Style.FILL);
        setLayerType(LAYER_TYPE_HARDWARE, null);
        loadPrefs();
        sVis.snap(preview ? 1 : 0);
        sFade.snap(1);
    }

    void setDemo(int d) {
        demo = d;
        expanded = d == 7;
        expandedKind = expanded ? K_MEDIA : K_NONE;
        sExp.to(expanded ? 1 : 0);
        update(true);
    }

    // =========================================================== lifecycle

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        attached = true;
        IslandState.add(this);
        prefs.registerOnSharedPreferenceChangeListener(this);
        update(false);
    }

    @Override protected void onDetachedFromWindow() {
        attached = false;
        IslandState.remove(this);
        prefs.unregisterOnSharedPreferenceChangeListener(this);
        Choreographer.getInstance().removeFrameCallback(this);
        frameQueued = false;
        removeCallbacks(recheck); removeCallbacks(slowTick); removeCallbacks(collapseR);
        if (!preview) AudioViz.sync(getContext(), false);
        super.onDetachedFromWindow();
    }

    @Override public void onSharedPreferenceChanged(SharedPreferences s, String key) {
        loadPrefs();
        update(true);
    }

    @Override public void onIslandChanged() { update(true); }

    void setFullscreen(boolean fs) {
        if (fullscreen == fs) return;
        fullscreen = fs;
        update(true);
    }

    private void loadPrefs() {
        theme = prefs.getInt(Prefs.THEME, 1);
        palette = Math.max(0, Math.min(Glass.PALETTES.length - 1, prefs.getInt(Prefs.PALETTE, 0)));
        adaptive = prefs.getBoolean(Prefs.ADAPTIVE, true);
        glassF = prefs.getInt(Prefs.GLASS, 55) / 100f;
        glowF = prefs.getInt(Prefs.GLOW, 50) / 100f;
        wScale = prefs.getInt(Prefs.WIDTH, 100) / 100f;
        hAdj = prefs.getInt(Prefs.HEIGHT, 0) * dp;
        yOff = prefs.getInt(Prefs.Y_OFF, 6) * dp;
        torchOn = prefs.getBoolean(Prefs.TORCH, true);
        radiusF = prefs.getInt(Prefs.RADIUS, 100) / 100f;
        int sp = prefs.getInt(Prefs.SPEED, 1);
        speed = sp == 0 ? 0.6f : sp == 2 ? 1.6f : 1f;
        eqStyle = prefs.getInt(Prefs.EQ, 0);
        idle = prefs.getInt(Prefs.IDLE, 0);
        mediaOn = prefs.getBoolean(Prefs.MEDIA, true);
        controls = prefs.getBoolean(Prefs.CONTROLS, true);
        songTitle = prefs.getBoolean(Prefs.SONG_TITLE, true);
        deviceOn = prefs.getBoolean(Prefs.DEVICE, true);
        callsOn = prefs.getBoolean(Prefs.CALLS, true);
        clockOn = prefs.getBoolean(Prefs.CLOCK, true);
        micOn = prefs.getBoolean(Prefs.MIC, true);
        haptics = prefs.getBoolean(Prefs.HAPTICS, true);
        sounds = prefs.getBoolean(Prefs.SOUNDS, false);
        saverPref = prefs.getBoolean(Prefs.SAVER, false);
        autoSaver = prefs.getBoolean(Prefs.AUTO_SAVER, true);
        reducedPref = prefs.getBoolean(Prefs.REDUCED, false);
        hideFull = prefs.getBoolean(Prefs.HIDE_FULL, true);
        doubleTap = prefs.getInt(Prefs.DOUBLE_TAP, 1);
        iconsHidden = prefs.getBoolean(Prefs.HIDE_ICONS, false) && IconHider.canWrite(getContext());
        ph = Math.max(22 * dp, Math.min(34 * dp, sbH - 4 * dp) + hAdj);
        float k = 560 * speed, r = 0.7f;
        sW.config(k, r); sH.config(k, 0.78f); sVis.config(440 * speed, 0.6f); sExp.config(360 * speed, 0.82f);
        sFade.config(340 * speed, 1f); sVol.config(320, 1f); sPulse.config(300 * speed, 0.28f);
        buildShaders();
        orbCoreS = orbCoreL = null;
        invalidate();
    }

    private boolean saver() {
        return saverPref || (autoSaver && (IslandState.powerSave || (!IslandState.charging && IslandState.battery >= 0 && IslandState.battery <= 20)));
    }

    private boolean reduced() {
        return reducedPref || Settings.Global.getFloat(getContext().getContentResolver(), Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f;
    }

    private boolean light() { return theme == 0; }

    private int accent() {
        if (adaptive && hasMedia() && IslandState.artColor != 0 && (kind == K_MEDIA || kind == K_SONG || expanded)) return IslandState.artColor;
        return pal[3];
    }

    // =========================================================== shaders

    private void buildShaders() {
        pal = Glass.PALETTES[palette];
        float g = glassF;
        if (theme == 0) {
            float a = 0.5f + 0.42f * g;
            bodyV = new LinearGradient(0, 0, 0, 1, new int[]{
                    Glass.withA(0xFFFFFFFF, (int) (255 * a)),
                    Glass.withA(Glass.lerp(pal[1], 0xFFFFFFFF, 0.62f), (int) (255 * a * 0.9f)),
                    Glass.withA(Glass.lerp(pal[0], 0xFFFFFFFF, 0.5f), (int) (255 * a))}, new float[]{0, 0.55f, 1}, Shader.TileMode.CLAMP);
            tintH = new LinearGradient(0, 0, 1, 0, new int[]{Glass.withA(pal[0], 70), Glass.withA(pal[1], 40), Glass.withA(pal[2], 64)}, null, Shader.TileMode.CLAMP);
            specV = new LinearGradient(0, 0, 0, 1, 0x99FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP);
            textC = 0xFF15203B; subC = 0x9915203B;
        } else {
            boolean amoled = theme == 2;
            // Smoked glass: translucent graphite with a faint palette tint; AMOLED is near-opaque black.
            float a = amoled ? 0.98f : 0.62f + 0.33f * g;
            bodyV = new LinearGradient(0, 0, 0, 1, new int[]{
                    Glass.withA(amoled ? 0xFF0A0A0D : Glass.lerp(0xFF262A38, pal[3], 0.10f), (int) (255 * a)),
                    Glass.withA(amoled ? 0xFF000000 : 0xFF12141C, (int) (255 * Math.min(1f, a + 0.04f))),
                    Glass.withA(amoled ? 0xFF000000 : 0xFF0A0B10, (int) (255 * Math.min(1f, a + 0.08f)))}, new float[]{0, 0.55f, 1}, Shader.TileMode.CLAMP);
            tintH = new LinearGradient(0, 0, 1, 0, new int[]{Glass.withA(pal[0], amoled ? 14 : 30), Glass.withA(pal[1], amoled ? 6 : 14), Glass.withA(pal[2], amoled ? 12 : 26)}, null, Shader.TileMode.CLAMP);
            specV = new LinearGradient(0, 0, 0, 1, amoled ? 0x1FFFFFFF : 0x30FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP);
            textC = 0xFFF5F7FB; subC = 0x9EE6EAF2;
        }
        int rimA = (int) (90 + 165 * glowF);
        // Light: white frosted rim. Dark: a neon edge that picks up the palette.
        rimD = light() ? new LinearGradient(0, 0, 1, 1, new int[]{
                Glass.withA(0xFFFFFFFF, rimA), Glass.withA(pal[1], rimA / 2), Glass.withA(pal[0], rimA / 2),
                Glass.withA(0xFFFFFFFF, (int) (rimA * 0.8f))}, new float[]{0, 0.4f, 0.7f, 1}, Shader.TileMode.CLAMP)
                : new LinearGradient(0, 0, 1, 0, new int[]{
                Glass.withA(pal[0], (int) (rimA * 0.85f)), Glass.withA(0xFFFFFFFF, rimA / 4), Glass.withA(pal[1], (int) (rimA * 0.55f)),
                Glass.withA(0xFFFFFFFF, rimA / 5), Glass.withA(pal[2], (int) (rimA * 0.8f))}, new float[]{0, 0.3f, 0.55f, 0.75f, 1}, Shader.TileMode.CLAMP);
        shineG = new LinearGradient(0, 0, 1, 0, new int[]{0x00FFFFFF, light() ? 0x8CFFFFFF : 0x4DFFFFFF, 0x00FFFFFF}, null, Shader.TileMode.CLAMP);
        eqG = new LinearGradient(0, 0, 1, 0, new int[]{pal[3], pal[0], pal[1], pal[2]}, null, Shader.TileMode.CLAMP);
        fillG = new LinearGradient(0, 0, 1, 0, new int[]{0x8034C759, 0x9958E0C8, 0xB38FD8FF}, null, Shader.TileMode.CLAMP);
        int shA = (int) (40 + 70 * glowF);
        shadow.setColor(light() ? 0x01FFFFFF : 0x01000000);
        // Dark themes glow softly in the accent colour instead of casting a grey shadow.
        shadow.setShadowLayer(light() ? 10 * dp : 12 * dp, 0, light() ? 3 * dp : 2 * dp,
                light() ? Glass.withA(pal[3], shA) : Glass.withA(pal[3], (int) (shA * 0.9f)));
    }

    private void ensureAssets(int smallD, int bigD) {
        if (orbCoreS == null || orbSmallD != smallD) {
            orbSmallD = smallD;
            orbCoreS = Glass.orbCore(smallD, pal);
            orbShellS = Glass.orbShell(smallD);
        }
        if (bigD > 0 && (orbCoreL == null || orbBigD != bigD)) {
            orbBigD = bigD;
            orbCoreL = Glass.orbCore(bigD, pal);
            orbShellL = Glass.orbShell(bigD);
        }
    }

    // =========================================================== what to show

    private boolean hasMedia() { return preview ? demo <= 2 || demo == 7 || demo == 8 : mediaOn && IslandState.hasMedia(); }

    private boolean playing() { return preview ? demo <= 2 || demo == 7 || demo == 8 : IslandState.playing; }

    private int pick() {
        if (preview) {
            switch (demo) {
                case 0: return K_MEDIA;
                case 1: return K_SONG;
                case 2: return K_PEEK;
                case 3: return K_CHARGE;
                case 4: return K_CALL;
                case 5: return K_CLOCK;
                case 6: return K_VOLUME;
                case 7: return K_MEDIA;
                case 9: case 10: return K_INFO;
                case 11: return K_TORCH;
                default: return K_TINY;
            }
        }
        if (!IslandState.screenOn) return K_NONE;
        long now = IslandState.now();
        boolean call = callsOn && (IslandState.callState != 0 || IslandState.voip || IslandState.callNotif);
        if (fullscreen && hideFull && !call) return K_NONE;
        if (call) return K_CALL;
        if (expanded && expandedKind == K_PEEK) return K_PEEK;
        if (clockOn && IslandState.clockKind == 1) return K_CLOCK;
        if (IslandState.alertUntil > now && IslandState.alertType >= 8) return K_INFO;
        if (IslandState.volUntil > now) return K_VOLUME;
        if (IslandState.peekUntil > now) return K_PEEK;
        if (IslandState.alertUntil > now && IslandState.alertType != 0) return K_CHARGE;
        if (clockOn && IslandState.clockKind != 0) return K_CLOCK;
        if (hasMedia() && (IslandState.mediaActive() || expanded)) {
            if (IslandState.playing && songTitle && IslandState.title != null && !IslandState.title.equals(lastSong)) {
                lastSong = IslandState.title;
                songUntil = now + 4000;
            }
            return songUntil > now && !expanded ? K_SONG : K_MEDIA;
        }
        if (micOn && IslandState.mic) return K_MIC;
        if (torchOn && IslandState.torch) return K_TORCH;
        if (idle == 1) return K_TINY;
        return K_NONE;
    }

    private long nextExpiry() {
        long now = IslandState.now(), t = Long.MAX_VALUE;
        for (long u : new long[]{IslandState.volUntil, IslandState.peekUntil, IslandState.alertUntil, songUntil,
                IslandState.playing ? 0 : IslandState.lastPlayAt + 2500})
            if (u > now) t = Math.min(t, u - now + 15);
        return t;
    }

    void update(boolean animate) {
        int k = pick();
        if (k != kind) {
            if (kind != -1) {
                prevKind = kind;
                sFade.snap(0);
                sFade.to(1);
                if (k != K_NONE) {
                    fxAt = SystemClock.uptimeMillis();
                    if (kind != K_NONE) { sPulse.snap(1); sPulse.to(0); }
                }
                if (!preview && (k == K_PEEK || k == K_CALL || k == K_CHARGE) && IslandState.peekAt != lastPeekAt) {
                    lastPeekAt = IslandState.peekAt;
                    feedback(HapticFeedbackConstants.CONFIRM);
                }
            }
            kind = k;
            if (expanded && !(k == K_MEDIA || k == K_SONG || k == K_PEEK)) collapse();
        }
        if (k == K_PEEK && !expanded) lastPeekAt = IslandState.peekAt;
        if (!animate) sFade.snap(1);

        float[] wh = targetSize(k);
        if (sW.v == 0 || !animate) { sW.snap(wh[0]); sH.snap(wh[1]); }
        sW.to(wh[0]);
        sH.to(wh[1]);
        sVis.to(k == K_NONE ? 0 : 1);
        if (!animate) sVis.snap(sVis.target);
        if (k == K_VOLUME) sVol.to(IslandState.volLevel / (float) Math.max(1, IslandState.volMax));
        if (!preview) {
            boolean wantViz = playing() && IslandState.screenOn && (k == K_MEDIA || k == K_SONG) && !saver() && !reduced();
            AudioViz.sync(getContext(), wantViz);
        }
        removeCallbacks(recheck);
        long e = nextExpiry();
        if (e != Long.MAX_VALUE && !preview) postDelayed(recheck, e);
        syncWindow(true);
        kick();
    }

    // =========================================================== sizing

    private float maxW() {
        float W = screenW();
        return iconsHidden || preview ? W - 24 * dp : Math.min(W * 0.52f, 230 * dp);
    }

    private float screenW() { return preview && getWidth() > 0 ? getWidth() : getResources().getDisplayMetrics().widthPixels; }

    private float cardW() { return Math.min(screenW() - 16 * dp, 384 * dp); }

    private float[] targetSize(int k) {
        if (expanded) {
            if (expandedKind == K_PEEK) return new float[]{cardW(), peekCardH()};
            return new float[]{cardW(), (controls ? 178 : 122) * dp};
        }
        float base;
        switch (k) {
            case K_TINY: base = ph * 1.55f; break;
            case K_MEDIA: base = ph * 4.4f * wScale; break;
            case K_MIC: base = ph * 3.0f * wScale; break;
            case K_VOLUME: base = ph * 5.8f * wScale; break;
            case K_NONE: base = sW.v > 0 ? sW.v : ph * 3; break;
            default: {
                String[] t = texts(k);
                tp.setTextSize(textSize());
                tp.setTypeface(tfMed);
                float w = t[0] != null ? tp.measureText(t[0]) : 0;
                tp.setTypeface(tfReg);
                if (t[1] != null) w += 6 * dp + Math.min(tp.measureText(t[1]), 150 * dp);
                float trail = trailingW(k);
                base = ph * 1.3f + w + trail + ph * 0.6f;
                base = Math.max(ph * 3.6f * wScale, base);
            }
        }
        return new float[]{Math.min(maxW(), base), ph};
    }

    private float trailingW(int k) {
        switch (k) {
            case K_SONG: return ph * 1.3f + 6 * dp;
            case K_PEEK: return 0;
            case K_CHARGE: case K_CALL: case K_CLOCK: {
                tp.setTypeface(tfMed);
                String r = trailing(k);
                return r == null ? 0 : tp.measureText(r) + 8 * dp;
            }
            default: return 0;
        }
    }

    private float textSize() { return Math.max(11 * dp, Math.min(15 * dp, ph * 0.46f)); }

    private float top() { return preview ? 22 * dp : yOff; }

    private float margin() { return 18 * dp; }

    /** Keeps the overlay window just big enough for the island and its glow. */
    private void syncWindow(boolean allowShrink) {
        if (host == null) return;
        boolean hidden = kind == K_NONE && sVis.v < 0.01f;
        if (hidden) {
            if (winW != 1) { winW = winH = 1; host.setWindow(1, 1, false); }
            return;
        }
        float m = margin();
        int w = (int) Math.ceil(Math.max(sW.v, sW.target) + 2 * m);
        int h = (int) Math.ceil(top() + Math.max(sH.v, sH.target) + m + 4 * dp);
        w += w & 1;
        boolean grow = w > winW || h > winH;
        boolean shrink = allowShrink && !moving() && (w < winW - 2 * dp || h < winH - 2 * dp);
        if (grow || shrink || winW == 1) {
            winW = Math.max(w, grow ? w : 0);
            winH = h;
            host.setWindow(winW, winH, true);
        }
    }

    private boolean moving() {
        for (Spring s : springs) if (Math.abs(s.v - s.target) > 0.002f || Math.abs(s.vel) > 0.01f) return true;
        return false;
    }

    // =========================================================== animation loop

    private void kick() {
        if (frameQueued || !attached) return;
        frameQueued = true;
        lastFrameNanos = 0;
        Choreographer.getInstance().postFrameCallback(this);
    }

    @Override public void doFrame(long now) {
        frameQueued = false;
        float dt = lastFrameNanos == 0 ? 1 / 60f : Math.min((now - lastFrameNanos) / 1e9f, 1 / 20f);
        lastFrameNanos = now;
        boolean mov = false;
        for (int i = 0, n = springs.size(); i < n; i++) mov |= springs.get(i).step(dt);
        // Appear / disappear on the RenderNode: no redraw needed.
        float v = Math.max(0, sVis.v);
        setAlpha(Math.min(1f, v * 1.3f));
        float sc = 0.55f + 0.45f * Math.min(1.08f, v);
        setPivotX(getWidth() / 2f);
        setPivotY(top() + ph / 2f);
        setScaleX(sc);
        setScaleY(0.7f + 0.3f * Math.min(1.08f, v));
        invalidate();
        syncWindow(!mov);
        removeCallbacks(slowTick);
        if (mov) {
            frameQueued = true;
            Choreographer.getInstance().postFrameCallback(this);
            return;
        }
        long next = loopDelay();
        if (next == 0) { frameQueued = true; Choreographer.getInstance().postFrameCallback(this); }
        else if (next > 0) postDelayed(slowTick, next);
    }

    /** -1: nothing to animate; 0: next frame; >0: redraw after that many ms. */
    private long loopDelay() {
        if (kind == K_NONE || (!preview && !IslandState.screenOn)) return -1;
        boolean still = saver() || reduced();
        long nowT = SystemClock.uptimeMillis();
        if (!still && (nowT - fxAt < FX_MS || nowT - rippleAt < RIPPLE_MS)) return 0;
        boolean musicVisible = (kind == K_MEDIA || kind == K_SONG || (expanded && expandedKind == K_MEDIA)) && playing();
        if (musicVisible) return still ? 1000 : 33;
        if (kind == K_MIC) return still ? -1 : 33;
        if (kind == K_CHARGE) return still ? -1 : 33;
        if (kind == K_CALL) return IslandState.callState == 1 && !still ? 33 : 1000 - System.currentTimeMillis() % 1000;
        if (kind == K_CLOCK) return 1000 - System.currentTimeMillis() % 1000;
        if (kind == K_PEEK && preview) return -1;
        return -1;
    }

    // =========================================================== drawing

    private static final long FX_MS = 820, RIPPLE_MS = 520;
    private long fxAt = -10_000, rippleAt = -10_000;
    private float rippleX, rippleY;

    @Override protected void onDraw(Canvas c) {
        if (kind == K_NONE && sVis.v < 0.005f) return;
        float W = getWidth();
        long t = SystemClock.uptimeMillis();
        boolean still = saver() || reduced();
        float e = clamp01(sExp.v);
        // Liquid "jelly" response when the content changes: a short wobble in height and width.
        float wob = still ? 0 : sPulse.v * (1f - e);
        float w = sW.v * (1f - 0.035f * wob), h = sH.v * (1f + 0.12f * wob);
        float cx = W / 2f, T = top() + (sH.v - h) / 2f;
        float L = cx - w / 2f, R = cx + w / 2f, B = T + h;
        float rad = Math.min(h / 2f, ph / 2f * radiusF + e * 26 * dp * radiusF);
        int smallD = Math.round(ph * 1.14f);
        ensureAssets(smallD, Math.round(58 * dp));

        if (!still || preview) stepLevels(t);

        drawMaterial(c, L, T, R, B, rad);

        float compactA = clamp01(1f - e * 2.2f), expA = clamp01((e - 0.45f) / 0.55f);
        if (compactA > 0.01f) {
            float f = clamp01(sFade.v);
            float slide = still ? 0 : 7 * dp;
            int sv = c.save();
            clip.reset();
            rf.set(L, T, R, B);
            clip.addRoundRect(rf, rad, rad, Path.Direction.CW);
            boolean sliding = prevKind != kind && f < 1f && prevKind != K_NONE;
            if (sliding) c.clipPath(clip); // keep sliding content inside the glass only while it moves
            if (sliding) {
                int s2 = c.save();
                c.translate(0, -f * slide);
                drawCompact(c, prevKind, L, T, R, B, (1 - f) * compactA, t, still, true);
                c.restoreToCount(s2);
            }
            int s3 = c.save();
            if (prevKind != K_NONE) c.translate(0, (1 - f) * slide);
            drawCompact(c, kind, L, T, R, B, (prevKind == K_NONE ? 1f : f) * compactA, t, still, false);
            c.restoreToCount(s3);
            c.restoreToCount(sv);
            sv = c.save();
            c.clipPath(clip);
            drawEffects(c, L, T, R, B, rad, t, still);
            c.restoreToCount(sv);
        }
        if (expA > 0.01f) {
            card.set(L, T, R, B);
            if (expandedKind == K_PEEK) drawPeekCard(c, expA);
            else drawMediaCard(c, expA, t, still);
        }
        drawHalo(c, L, T, R, B, rad, t, still);
    }

    /** A light sweep across the glass when something new arrives, and a ripple where you touch. */
    private void drawEffects(Canvas c, float L, float T, float R, float B, float rad, long t, boolean still) {
        if (still) return;
        float w = R - L, h = B - T;
        long dt = t - fxAt;
        if (dt >= 0 && dt < FX_MS) {
            float f = dt / (float) FX_MS;
            f = 1f - (1f - f) * (1f - f);
            float bw = Math.max(h * 1.6f, w * 0.28f);
            float x = L - bw + f * (w + bw);
            Glass.fit(shineG, mx, x, T, bw, h);
            p.setShader(shineG);
            c.drawRect(x, T, x + bw, B, p);
            p.setShader(null);
        }
        long rt = t - rippleAt;
        if (rt >= 0 && rt < RIPPLE_MS) {
            float f = rt / (float) RIPPLE_MS;
            p.setColor(Glass.withA(light() ? 0xFFFFFFFF : accent(), (int) (90 * (1 - f))));
            c.drawCircle(rippleX, rippleY, 8 * dp + f * Math.max(w, h) * 0.7f, p);
        }
    }

    /** Accent halo that expands from the glass edge and fades, so new events catch the eye. */
    private void drawHalo(Canvas c, float L, float T, float R, float B, float rad, long t, boolean still) {
        long dt = t - fxAt;
        if (still || dt < 0 || dt >= FX_MS) return;
        float f = dt / (float) FX_MS;
        float grow = (1f - (1f - f) * (1f - f)) * Math.min(6 * dp, Math.max(2 * dp, top() - 1 * dp));
        rf.set(L - grow, T - grow, R + grow, B + grow);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1.6f * dp * (1f - f) + 0.4f * dp);
        p.setColor(Glass.withA(haloColor(), (int) (200 * (1f - f))));
        c.drawRoundRect(rf, rad + grow, rad + grow, p);
        p.setStyle(Paint.Style.FILL);
    }

    private int haloColor() {
        switch (kind) {
            case K_CALL: return GREEN;
            case K_CHARGE: return (preview ? 1 : IslandState.alertType) == 2 ? RED : GREEN;
            case K_TORCH: return YELLOW;
            case K_MIC: return ORANGE;
            default: return accent();
        }
    }

    private void drawMaterial(Canvas c, float L, float T, float R, float B, float rad) {
        float w = R - L, h = B - T;
        rf.set(L, T, R, B);
        // soft diffuse shadow outside the glass only
        if (!saver()) {
            int sv = c.save();
            clip.reset();
            clip.addRoundRect(rf, rad, rad, Path.Direction.CW);
            c.clipOutPath(clip);
            c.drawRoundRect(rf, rad, rad, shadow);
            c.restoreToCount(sv);
        }
        p.setStyle(Paint.Style.FILL);
        Glass.fit(bodyV, mx, L, T, w, h); p.setShader(bodyV); c.drawRoundRect(rf, rad, rad, p);
        Glass.fit(tintH, mx, L, T, w, h); p.setShader(tintH); c.drawRoundRect(rf, rad, rad, p);
        // top specular sheen
        rf.set(L + 2 * dp, T + 1.2f * dp, R - 2 * dp, T + h * 0.5f);
        Glass.fit(specV, mx, L, T + 1.2f * dp, w, h * 0.5f);
        p.setShader(specV);
        c.drawRoundRect(rf, rad - 2 * dp, rad - 2 * dp, p);
        // luminous rim
        rf.set(L + 0.6f * dp, T + 0.6f * dp, R - 0.6f * dp, B - 0.6f * dp);
        Glass.fit(rimD, mx, L, T, w, h);
        p.setShader(rimD);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1.2f * dp);
        c.drawRoundRect(rf, rad, rad, p);
        p.setShader(null);
        // inner refraction line
        p.setStrokeWidth(0.8f * dp);
        p.setColor(light() ? 0x40FFFFFF : 0x14FFFFFF);
        rf.inset(1.6f * dp, 1.6f * dp);
        c.drawRoundRect(rf, rad - 1.6f * dp, rad - 1.6f * dp, p);
        p.setStyle(Paint.Style.FILL);
    }

    // ---- compact content

    private void drawCompact(Canvas c, int k, float L, float T, float R, float B, float a, long t, boolean still, boolean old) {
        if (a < 0.01f || k == K_NONE) return;
        float h = B - T, cy = T + h / 2f;
        float ocx = L + ph * 0.5f;
        float od = ph * 1.14f * Math.min(1f, h / ph);
        int ai = (int) (255 * a);
        float x0 = L + ph * 1.3f, x1 = R - ph * 0.5f;
        float rot = still ? 0 : (t % 14000) / 14000f * 360f;
        switch (k) {
            case K_TINY: {
                drawOrb(c, L + (R - L) / 2f, cy, od * 0.82f, still ? 0 : (t % 20000) / 20000f * 360f, 0, 0, -1, ai, false);
                break;
            }
            case K_MEDIA: {
                drawOrb(c, ocx, cy, od, playing() ? rot : 0, art() != null ? 1 : 0, 0, -1, ai, false);
                drawProgressRing(c, ocx, cy, od, ai);
                Icons.draw(c, p, Icons.NOTE, x0 + ph * 0.32f, cy, ph * 0.26f, Glass.withA(textC, (int) (ai * 0.85f)), dp);
                drawEq(c, x1 - ph * 1.5f, cy, ph * 1.5f, ph * 0.66f, ai);
                break;
            }
            case K_SONG: {
                drawOrb(c, ocx, cy, od, playing() ? rot : 0, art() != null ? 1 : 0, 0, -1, ai, false);
                drawProgressRing(c, ocx, cy, od, ai);
                float eqW = ph * 1.3f;
                drawEq(c, x1 - eqW, cy, eqW, ph * 0.6f, ai);
                drawTexts(c, k, x0, x1 - eqW - 6 * dp, cy, ai);
                break;
            }
            case K_PEEK: {
                drawOrb(c, ocx, cy, od, 0, 2, 0, -1, ai, false);
                int n = preview ? 3 : IslandState.peekCount;
                if (n > 1) drawBadge(c, ocx + od * 0.36f, cy - od * 0.36f, n, ai);
                drawTexts(c, k, x0, x1, cy, ai);
                break;
            }
            case K_CHARGE: {
                int type = preview ? 1 : IslandState.alertType;
                int col = type == 2 ? RED : type == 4 ? 0xFF9AA3B5 : GREEN;
                if (type == 1) drawLiquidFill(c, L, T, R, B, battery() / 100f, t, still, ai);
                drawOrb(c, ocx, cy, od, 0, 3, col, Icons.BOLT, ai, false);
                drawTexts(c, k, x0, x1, cy, ai);
                break;
            }
            case K_VOLUME: {
                float level = preview ? 0.6f : clamp01(sVol.v);
                int glyph = (preview ? 3 : IslandState.volStream) == AudioManager.STREAM_RING ? Icons.BELL : Icons.SPEAKER;
                Icons.draw(c, p, glyph, L + ph * 0.62f, cy, ph * 0.24f, Glass.withA(textC, ai), dp);
                float tx0 = L + ph * 1.15f, tx1 = R - ph * 1.35f;
                drawTrack(c, tx0, tx1, cy, ph * 0.2f, level, ai);
                tp.setTypeface(tfMed);
                tp.setTextSize(textSize() * 0.92f);
                tp.setColor(Glass.withA(textC, ai));
                String s = Math.round(level * 100) + "%";
                c.drawText(s, R - ph * 0.45f - tp.measureText(s), baseline(cy), tp);
                break;
            }
            case K_CALL: {
                boolean ringing = preview ? false : IslandState.callState == 1;
                if (ringing && !still) {
                    float pulse = (t % 1200) / 1200f;
                    p.setStyle(Paint.Style.STROKE);
                    p.setStrokeWidth(2 * dp);
                    p.setColor(Glass.withA(GREEN, (int) (ai * (1 - pulse) * 0.8f)));
                    c.drawCircle(ocx, cy, od / 2f + pulse * ph * 0.35f, p);
                    p.setStyle(Paint.Style.FILL);
                }
                drawOrb(c, ocx, cy, od, 0, 3, GREEN, Icons.PHONE, ai, false);
                drawTexts(c, k, x0, x1, cy, ai);
                break;
            }
            case K_CLOCK: {
                int ck = preview ? 2 : IslandState.clockKind;
                int glyph = ck == 1 ? Icons.BELL : ck == 2 ? Icons.TIMER : Icons.STOPWATCH;
                drawOrb(c, ocx, cy, od, 0, 3, ck == 1 ? ORANGE : accent(), glyph, ai, false);
                drawTexts(c, k, x0, x1, cy, ai);
                break;
            }
            case K_INFO: {
                int type = infoType();
                int col = type == 16 ? RED : type == 32 ? ORANGE : accent();
                int glyph = type == 8 ? Icons.HEADPHONES : Icons.BELL;
                drawOrb(c, ocx, cy, od, 0, 3, col, glyph, ai, false);
                if (type == 16) { // strike through the bell
                    p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.6f * dp); p.setStrokeCap(Paint.Cap.ROUND);
                    p.setColor(Glass.withA(0xFFFFFFFF, ai));
                    c.drawLine(ocx - od * 0.22f, cy - od * 0.22f, ocx + od * 0.22f, cy + od * 0.22f, p);
                    p.setStyle(Paint.Style.FILL);
                }
                drawTexts(c, k, x0, x1, cy, ai);
                break;
            }
            case K_TORCH: {
                float glow = 0.8f;
                p.setColor(Glass.withA(YELLOW, (int) (ai * 0.28f * glow)));
                c.drawCircle(ocx, cy, od * 0.5f + 3 * dp * glow, p);
                drawOrb(c, ocx, cy, od, 0, 3, YELLOW, Icons.TORCH, ai, false);
                drawTexts(c, k, x0, x1, cy, ai);
                break;
            }
            case K_MIC: {
                drawOrb(c, ocx, cy, od, 0, 3, ORANGE, Icons.MIC, ai, false);
                drawWave(c, x0 + 4 * dp, cy, x1 - x0 - 4 * dp, ph * 0.5f, ai, ORANGE);
                break;
            }
            default: break;
        }
    }

    private int infoType() { return preview ? (demo == 10 ? 16 : 8) : IslandState.alertType; }

    /** Thin accent arc around the album orb showing how far into the song you are. */
    private void drawProgressRing(Canvas c, float cx, float cy, float d, int a) {
        long dur = preview ? 214_000 : IslandState.duration;
        if (dur <= 0) return;
        float f = clamp01((preview ? 83_000 : IslandState.position()) / (float) dur);
        float r = d / 2f + 1.6f * dp;
        rf.set(cx - r, cy - r, cx + r, cy + r);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeWidth(1.6f * dp);
        p.setColor(Glass.withA(0xFFFFFFFF, (int) (a * 0.16f)));
        c.drawOval(rf, p);
        p.setColor(Glass.withA(accent(), a));
        c.drawArc(rf, -90, 360 * f, false, p);
        p.setStyle(Paint.Style.FILL);
        p.setStrokeCap(Paint.Cap.BUTT);
    }

    private float baseline(float cy) {
        Paint.FontMetrics fm = tp.getFontMetrics();
        return cy - (fm.ascent + fm.descent) / 2f;
    }

    /** Title (medium) + subtitle (regular) from x0, trailing value right-aligned at x1. */
    private void drawTexts(Canvas c, int k, float x0, float x1, float cy, int ai) {
        String[] t = texts(k);
        String trail = trailing(k);
        tp.setTextSize(textSize());
        float right = x1;
        if (trail != null) {
            tp.setTypeface(tfMed);
            tp.setColor(Glass.withA(k == K_CHARGE ? chargeColor() : textC, ai));
            float tw = tp.measureText(trail);
            c.drawText(trail, x1 - tw, baseline(cy), tp);
            right = x1 - tw - 8 * dp;
        }
        if (t[0] == null) return;
        int sv = c.save();
        c.clipRect(x0, cy - ph, right, cy + ph);
        tp.setTypeface(tfMed);
        tp.setColor(Glass.withA(textC, ai));
        String a = ell(0, t[0], right - x0);
        c.drawText(a, x0, baseline(cy), tp);
        float aw = tp.measureText(a);
        if (t[1] != null && aw + 12 * dp < right - x0) {
            tp.setTypeface(tfReg);
            tp.setColor(Glass.withA(subC, ai));
            c.drawText(ell(1, t[1], right - x0 - aw - 6 * dp), x0 + aw + 6 * dp, baseline(cy), tp);
        }
        c.restoreToCount(sv);
    }

    private int chargeColor() {
        int type = preview ? 1 : IslandState.alertType;
        return type == 2 ? RED : type == 1 && light() ? 0xFF1E9E48 : textC;
    }

    private int battery() { return preview ? 76 : Math.max(0, IslandState.battery); }

    private String[] texts(int k) {
        switch (k) {
            case K_SONG: return preview ? new String[]{"Glass Horizon", "Aether Drift"} : new String[]{IslandState.title, IslandState.artist};
            case K_PEEK: {
                if (preview) return new String[]{"Sam", "Rooftop at 8? Bring the speaker"};
                String title = IslandState.peekTitle != null ? IslandState.peekTitle : IslandState.peekApp;
                return new String[]{title, IslandState.peekText};
            }
            case K_CHARGE: {
                int type = preview ? 1 : IslandState.alertType;
                if (type == 2) return new String[]{"Battery low", null};
                if (type == 4) return new String[]{"Unplugged", null};
                return new String[]{battery() >= 100 ? "Fully charged" : "Charging", null};
            }
            case K_CALL: {
                if (preview) return new String[]{"Mia", null};
                String n = IslandState.callName;
                if (IslandState.callState == 1) return new String[]{n != null ? n : "Incoming call", null};
                return new String[]{n != null ? n : IslandState.voip ? "On a call" : "Call", null};
            }
            case K_INFO: {
                int type = infoType();
                if (type == 8) return new String[]{"Connected", preview ? "Buds Pro" : IslandState.outputName};
                if (type == 16) return new String[]{"Silent", null};
                if (type == 32) return new String[]{"Vibrate", null};
                return new String[]{"Sound on", null};
            }
            case K_TORCH: return new String[]{"Flashlight", "on"};
            case K_CLOCK: {
                if (preview) return new String[]{"Timer", null};
                return new String[]{IslandState.clockLabel, null};
            }
            default: return new String[]{null, null};
        }
    }

    private String trailing(int k) {
        switch (k) {
            case K_CHARGE: return battery() + "%";
            case K_CALL:
                if (preview) return "02:14";
                if (IslandState.callState == 1) return null;
                return mmss(IslandState.now() - IslandState.callStart);
            case K_CLOCK: {
                if (preview) return "4:59";
                if (IslandState.clockKind == 1) return IslandState.clockText;
                long now = System.currentTimeMillis();
                long ms = IslandState.clockCountDown ? IslandState.clockBase - now + 999 : now - IslandState.clockBase;
                return mmss(ms);
            }
            default: return null;
        }
    }

    // ellipsize cache (avoids allocating every frame)
    private final String[] ellSrc = new String[4], ellOut = new String[4];
    private final float[] ellW = new float[4];
    private final float[] ellSize = new float[4];

    private String ell(int slot, String s, float w) {
        if (s == null) return "";
        if (s.equals(ellSrc[slot]) && Math.abs(ellW[slot] - w) < 1 && ellSize[slot] == tp.getTextSize()) return ellOut[slot];
        ellSrc[slot] = s; ellW[slot] = w; ellSize[slot] = tp.getTextSize();
        ellOut[slot] = TextUtils.ellipsize(s, tp, Math.max(0, w), TextUtils.TruncateAt.END).toString();
        return ellOut[slot];
    }

    private static String mmss(long ms) {
        long s = Math.max(0, ms / 1000);
        if (s >= 3600) return String.format(Locale.US, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60);
        return String.format(Locale.US, "%d:%02d", s / 60, s % 60);
    }

    private Bitmap art() { return preview ? null : IslandState.art; }

    /**
     * The liquid orb. mode 0: iridescent liquid; 1: album art; 2: notification icon; 3: liquid tinted
     * with a colour and a white glyph. Always finished with the glass shell.
     */
    private void drawOrb(Canvas c, float cx, float cy, float d, float rot, int mode, int tint, int glyph, int alpha, boolean big) {
        Bitmap core = big ? orbCoreL : orbCoreS, shell = big ? orbShellL : orbShellS;
        float r = d / 2f;
        rf.set(cx - r, cy - r, cx + r, cy + r);
        p.setAlpha(alpha);
        if (mode == 1 && art() != null) {
            Bitmap a = art();
            if (a != artSrc) { artSrc = a; artShader = new BitmapShader(a, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP); }
            float s = d / Math.min(a.getWidth(), a.getHeight());
            mx.setScale(s, s);
            mx.postTranslate(cx - a.getWidth() * s / 2f, cy - a.getHeight() * s / 2f);
            mx.postRotate(rot, cx, cy);
            artShader.setLocalMatrix(mx);
            p.setShader(artShader);
            c.drawCircle(cx, cy, r, p);
            p.setShader(null);
        } else if (mode == 2) {
            Drawable ic = preview ? null : IslandState.peekIcon;
            boolean photo = !preview && IslandState.peekIconIsPhoto;
            if (ic != null && photo) {
                int sv = c.save();
                clip.reset(); clip.addCircle(cx, cy, r, Path.Direction.CW);
                c.clipPath(clip);
                ic.setBounds((int) rf.left, (int) rf.top, (int) rf.right, (int) rf.bottom);
                ic.setAlpha(alpha);
                ic.draw(c);
                c.restoreToCount(sv);
            } else {
                c.drawBitmap(core, null, rf, p);
                p.setColor(Glass.withA(accent(), (int) (alpha * 0.55f)));
                c.drawCircle(cx, cy, r, p);
                if (ic != null) {
                    int in = (int) (r * 0.48f);
                    ic.setBounds((int) rf.left + in, (int) rf.top + in, (int) rf.right - in, (int) rf.bottom - in);
                    ic.setTint(0xFFFFFFFF);
                    ic.setAlpha(alpha);
                    ic.draw(c);
                } else Icons.draw(c, p, Icons.NOTE, cx, cy, r * 0.42f, Glass.withA(0xFFFFFFFF, alpha), dp);
            }
        } else {
            int sv = c.save();
            c.rotate(rot, cx, cy);
            c.drawBitmap(core, null, rf, p);
            c.restoreToCount(sv);
            if (mode == 3) {
                p.setColor(Glass.withA(tint, (int) (alpha * 0.62f)));
                c.drawCircle(cx, cy, r, p);
                Icons.draw(c, p, glyph, cx, cy, r * 0.44f, Glass.withA(0xFFFFFFFF, alpha), dp);
            }
        }
        p.setAlpha(alpha);
        c.drawBitmap(shell, null, rf, p);
        p.setAlpha(255);
    }

    private void drawBadge(Canvas c, float x, float y, int n, int a) {
        String s = n > 9 ? "9+" : String.valueOf(n);
        tp.setTypeface(tfMed);
        tp.setTextSize(9.5f * dp);
        float w = Math.max(14 * dp, tp.measureText(s) + 8 * dp), h = 14 * dp;
        rf.set(x - w / 2, y - h / 2, x + w / 2, y + h / 2);
        p.setColor(Glass.withA(pal[2] == 0xFFFFFFFF ? pal[3] : Glass.lerp(pal[2], 0xFFFF4F8B, 0.55f), a));
        c.drawRoundRect(rf, h / 2, h / 2, p);
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1 * dp); p.setColor(Glass.withA(0xFFFFFFFF, (int) (a * 0.8f)));
        c.drawRoundRect(rf, h / 2, h / 2, p);
        p.setStyle(Paint.Style.FILL);
        tp.setColor(Glass.withA(0xFFFFFFFF, a));
        c.drawText(s, x - tp.measureText(s) / 2, baseline(y), tp);
    }

    /** Liquid fill for charging: a gently waving water level that rises to the battery percentage. */
    private void drawLiquidFill(Canvas c, float L, float T, float R, float B, float level, long t, boolean still, int a) {
        float w = R - L, edge = L + w * Math.max(0.08f, level);
        float amp = still ? 0 : 2.2f * dp;
        double ph0 = still ? 0 : t / 1000.0 * 4.2;
        path.reset();
        path.moveTo(L, T);
        float h = B - T;
        int steps = 12;
        for (int i = 0; i <= steps; i++) {
            float y = T + h * i / steps;
            float x = edge + (float) Math.sin(ph0 + i * 0.9) * amp;
            path.lineTo(x, y);
        }
        path.lineTo(L, B);
        path.close();
        int sv = c.save();
        clip.reset();
        rf.set(L, T, R, B);
        clip.addRoundRect(rf, h / 2, h / 2, Path.Direction.CW);
        c.clipPath(clip);
        Glass.fit(fillG, mx, L, T, w, h);
        p.setShader(fillG);
        p.setAlpha(a);
        c.drawPath(path, p);
        p.setShader(null);
        // rising micro-bubbles inside the liquid
        if (!still) for (int i = 0; i < 3; i++) {
            float f = ((t / 1600f) + i * 0.33f) % 1f;
            float bx = L + (edge - L) * (0.25f + 0.25f * i);
            p.setColor(Glass.withA(0xFFFFFFFF, (int) (a * 0.55f * (1 - f))));
            c.drawCircle(bx, B - h * f, 1.6f * dp, p);
        }
        p.setAlpha(255);
        c.restoreToCount(sv);
    }

    private void drawTrack(Canvas c, float x0, float x1, float cy, float th, float f, int a) {
        rf.set(x0, cy - th / 2, x1, cy + th / 2);
        p.setColor(light() ? Glass.withA(0xFF8090B0, (int) (a * 0.22f)) : Glass.withA(0xFFFFFFFF, (int) (a * 0.14f)));
        c.drawRoundRect(rf, th / 2, th / 2, p);
        if (f > 0.005f) {
            rf.right = x0 + (x1 - x0) * clamp01(f);
            Glass.fit(eqG, mx, x0, cy - th / 2, x1 - x0, th);
            p.setShader(eqG);
            p.setAlpha(a);
            c.drawRoundRect(rf, th / 2, th / 2, p);
            p.setShader(null);
            p.setColor(Glass.withA(0xFFFFFFFF, (int) (a * 0.55f)));
            c.drawRect(rf.left + th / 2, rf.top + th * 0.18f, Math.max(rf.left + th / 2, rf.right - th / 2), rf.top + th * 0.34f, p);
        }
        p.setAlpha(255);
    }

    // ---- equaliser

    private void stepLevels(long t) {
        float dt = 1 / 30f;
        double s = t / 1000.0;
        boolean live = !preview && AudioViz.hasSignal();
        boolean play = playing();
        for (int i = 0; i < lv.length; i++) {
            float target;
            if (kind == K_MIC) target = (float) Math.max(0, Math.sin(s * 7.1 + i * 0.9) * 0.5 + Math.sin(s * 3.3 + i * 1.6) * 0.35 + 0.2);
            else if (!play) target = 0.12f;
            else if (live) target = AudioViz.levels[i];
            else target = (float) (0.25 + 0.75 * Math.abs(Math.sin(s * (3.1 + i * 0.83) + i * 1.7) * 0.6 + Math.sin(s * (5.3 + i * 0.37) + i) * 0.4));
            target = clamp01(target);
            float k = 1f - (float) Math.exp(-dt * (target > lv[i] ? 26 : 9));
            lv[i] += (target - lv[i]) * k;
        }
    }

    private void drawEq(Canvas c, float x, float cy, float w, float maxH, int a) {
        if (eqStyle == 1) { drawWave(c, x, cy, w, maxH, a, 0); return; }
        int n = lv.length;
        float bw = w / (n * 1.65f), gap = (w - bw * n) / (n - 1);
        Glass.fit(eqG, mx, x, cy - maxH / 2, w, maxH);
        for (int i = 0; i < n; i++) {
            float hh = Math.max(bw, maxH * (0.22f + 0.78f * lv[i]));
            float bx = x + i * (bw + gap);
            rf.set(bx, cy - hh / 2, bx + bw, cy + hh / 2);
            p.setShader(eqG);
            p.setAlpha(a);
            c.drawRoundRect(rf, bw / 2, bw / 2, p);
            p.setShader(null);
            p.setColor(Glass.withA(0xFFFFFFFF, (int) (a * 0.6f)));
            c.drawRoundRect(bx + bw * 0.22f, rf.top + bw * 0.4f, bx + bw * 0.46f, rf.bottom - bw * 0.4f, bw * 0.12f, bw * 0.12f, p);
        }
        p.setAlpha(255);
    }

    /** Liquid wave visualiser: three translucent ribbons, like flowing glass. */
    private void drawWave(Canvas c, float x, float cy, float w, float maxH, int a, int tint) {
        double s = SystemClock.uptimeMillis() / 1000.0;
        boolean still = saver() || reduced();
        float energy = 0;
        for (float v : lv) energy += v;
        energy = energy / lv.length;
        for (int layer = 0; layer < 3; layer++) {
            path.reset();
            int steps = 18;
            float amp = maxH * 0.5f * (0.35f + 0.65f * energy) * (1f - layer * 0.22f);
            double phase = (still ? 0 : s * (1.6 + layer * 0.5)) + layer * 1.3;
            for (int i = 0; i <= steps; i++) {
                float fx = i / (float) steps;
                float env = (float) Math.sin(Math.PI * fx);
                float band = lv[Math.min(lv.length - 1, (int) (fx * lv.length))];
                float y = (float) Math.sin(fx * Math.PI * 2.2 + phase) * amp * env * (0.6f + 0.4f * band);
                if (i == 0) path.moveTo(x, cy + y); else path.lineTo(x + w * fx, cy + y);
            }
            for (int i = steps; i >= 0; i--) {
                float fx = i / (float) steps;
                float env = (float) Math.sin(Math.PI * fx);
                float y = (float) Math.sin(fx * Math.PI * 2.2 + phase + 0.9) * amp * 0.35f * env;
                path.lineTo(x + w * fx, cy - y);
            }
            path.close();
            if (tint != 0) { p.setShader(null); p.setColor(Glass.withA(tint, (int) (a * (0.55f - layer * 0.12f)))); }
            else { Glass.fit(eqG, mx, x, cy - maxH / 2, w, maxH); p.setShader(eqG); p.setAlpha((int) (a * (0.75f - layer * 0.18f))); }
            c.drawPath(path, p);
        }
        p.setShader(null);
        p.setAlpha(255);
    }

    // ---- expanded cards

    private void drawMediaCard(Canvas c, float a, long t, boolean still) {
        int ai = (int) (255 * a);
        float L = card.left, T = card.top, R = card.right;
        float pad = 16 * dp, artD = 58 * dp;
        float acx = L + pad + artD / 2, acy = T + pad + artD / 2;
        drawOrb(c, acx, acy, artD, playing() && !still ? (t % 14000) / 14000f * 360f : 0, art() != null ? 1 : 0, 0, -1, ai, true);
        float tx = L + pad + artD + 14 * dp;
        float eqW = 28 * dp;
        drawEq(c, R - pad - eqW, acy - 10 * dp, eqW, 20 * dp, ai);
        float tw = R - pad - eqW - 10 * dp - tx;
        String title = preview ? "Glass Horizon" : IslandState.title;
        String artist = preview ? "Aether Drift" : IslandState.artist;
        tp.setTypeface(tfMed); tp.setTextSize(16 * dp); tp.setColor(Glass.withA(textC, ai));
        c.drawText(ell(2, title, tw), tx, T + pad + 18 * dp, tp);
        tp.setTypeface(tfReg); tp.setTextSize(13.5f * dp); tp.setColor(Glass.withA(subC, ai));
        c.drawText(ell(3, artist == null ? "" : artist, R - pad - tx), tx, T + pad + 38 * dp, tp);
        if (deviceOn) {
            String dev = preview ? "Buds Pro" : IslandState.outputName;
            if (dev != null) {
                boolean head = preview || IslandState.headset;
                Icons.draw(c, p, head ? Icons.HEADPHONES : Icons.SPEAKER, tx + 5 * dp, T + pad + 53 * dp, 5 * dp, Glass.withA(accent(), ai), dp);
                tp.setTextSize(11.5f * dp); tp.setColor(Glass.withA(Glass.lerp(accent(), textC, light() ? 0.35f : 0.1f), ai));
                c.drawText(dev, tx + 14 * dp, T + pad + 57 * dp, tp);
            }
        }
        // progress
        long dur = preview ? 214_000 : IslandState.duration;
        long pos = preview ? 83_000 : IslandState.position();
        float by = T + pad + artD + 18 * dp;
        hitBar.set(L + pad - 6 * dp, by - 14 * dp, R - pad + 6 * dp, by + 14 * dp);
        drawTrack(c, L + pad, R - pad, by, 4.5f * dp, dur > 0 ? pos / (float) dur : 0, ai);
        tp.setTypeface(tfReg); tp.setTextSize(11 * dp); tp.setColor(Glass.withA(subC, ai));
        c.drawText(mmss(pos), L + pad, by + 17 * dp, tp);
        String total = dur <= 0 ? "--:--" : showRemaining ? "-" + mmss(dur - pos) : mmss(dur);
        c.drawText(total, R - pad - tp.measureText(total), by + 17 * dp, tp);
        if (!controls) { hitPrev.setEmpty(); hitPlay.setEmpty(); hitNext.setEmpty(); return; }
        // controls: glass bubbles
        float cy = by + 46 * dp, cx = (L + R) / 2f;
        drawButton(c, cx - 70 * dp, cy, 20 * dp, Icons.PREV, ai, hitPrev, false);
        drawButton(c, cx, cy, 25 * dp, playing() ? Icons.PAUSE : Icons.PLAY, ai, hitPlay, true);
        drawButton(c, cx + 70 * dp, cy, 20 * dp, Icons.NEXT, ai, hitNext, false);
    }

    private RectF pressed;

    private void drawButton(Canvas c, float cx, float cy, float r, int glyph, int a, RectF hit, boolean main) {
        hit.set(cx - r - 8 * dp, cy - r - 8 * dp, cx + r + 8 * dp, cy + r + 8 * dp);
        float s = pressed == hit ? 0.9f : 1f;
        r *= s;
        rf.set(cx - r, cy - r, cx + r, cy + r);
        if (main) {
            Glass.fit(eqG, mx, rf.left, rf.top, rf.width(), rf.height());
            p.setShader(eqG);
            p.setAlpha((int) (a * 0.9f));
            c.drawOval(rf, p);
            p.setShader(null);
        } else {
            p.setColor(light() ? Glass.withA(0xFFFFFFFF, (int) (a * 0.5f)) : Glass.withA(0xFFFFFFFF, (int) (a * 0.1f)));
            c.drawOval(rf, p);
        }
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1 * dp);
        p.setColor(Glass.withA(0xFFFFFFFF, (int) (a * (light() ? 0.9f : 0.35f))));
        c.drawOval(rf, p);
        p.setStyle(Paint.Style.FILL);
        // specular
        p.setColor(Glass.withA(0xFFFFFFFF, (int) (a * (main ? 0.45f : 0.3f))));
        rf.set(cx - r * 0.55f, cy - r * 0.82f, cx + r * 0.2f, cy - r * 0.42f);
        c.drawOval(rf, p);
        Icons.draw(c, p, glyph, cx, cy, r * (main ? 0.42f : 0.4f), Glass.withA(main ? 0xFFFFFFFF : textC, a), dp);
    }

    private StaticLayout bodyLayout;
    private String bodyFor;
    private float bodyW;

    private StaticLayout body(float w) {
        String text = preview ? "Rooftop at 8? Bring the speaker, I'll bring snacks." : IslandState.peekText;
        if (text == null) text = "";
        if (bodyLayout == null || !text.equals(bodyFor) || bodyW != w) {
            TextPaint bp = new TextPaint(Paint.ANTI_ALIAS_FLAG);
            bp.setTextSize(14 * dp);
            bp.setTypeface(tfReg);
            bodyFor = text; bodyW = w;
            bodyLayout = StaticLayout.Builder.obtain(text, 0, text.length(), bp, (int) Math.max(1, w))
                    .setMaxLines(4).setEllipsize(TextUtils.TruncateAt.END).setAlignment(Layout.Alignment.ALIGN_NORMAL).build();
        }
        return bodyLayout;
    }

    private float peekCardH() {
        float textW = cardW() - 32 * dp - 44 * dp - 12 * dp;
        return (16 + 40 + 12 + 36 + 16) * dp + body(textW).getHeight();
    }

    private void drawPeekCard(Canvas c, float a) {
        int ai = (int) (255 * a);
        float L = card.left, T = card.top, R = card.right, B = card.bottom;
        float pad = 16 * dp, icD = 44 * dp;
        drawOrb(c, L + pad + icD / 2, T + pad + icD / 2, icD, 0, 2, 0, -1, ai, true);
        float tx = L + pad + icD + 12 * dp;
        String app = preview ? "Messages" : IslandState.peekApp;
        String title = preview ? "Sam" : IslandState.peekTitle;
        tp.setTypeface(tfReg); tp.setTextSize(11.5f * dp); tp.setColor(Glass.withA(subC, ai));
        c.drawText(ell(2, (app != null ? app : "") + "  ·  now", R - pad - tx), tx, T + pad + 12 * dp, tp);
        tp.setTypeface(tfMed); tp.setTextSize(15.5f * dp); tp.setColor(Glass.withA(textC, ai));
        c.drawText(ell(3, title != null ? title : "", R - pad - tx), tx, T + pad + 32 * dp, tp);
        StaticLayout bl = body(R - pad - tx);
        bl.getPaint().setColor(Glass.withA(Glass.lerp(textC, subC, 0.4f), ai));
        int sv = c.save();
        c.translate(tx, T + pad + 40 * dp);
        bl.draw(c);
        c.restoreToCount(sv);
        // buttons
        float bh = 36 * dp, by = B - pad - bh, bw = (R - L - 2 * pad - 10 * dp) / 2f;
        drawPill(c, L + pad, by, bw, bh, "Open", true, ai, hitOpen);
        drawPill(c, L + pad + bw + 10 * dp, by, bw, bh, "Dismiss", false, ai, hitDismiss);
    }

    private void drawPill(Canvas c, float x, float y, float w, float h, String label, boolean main, int a, RectF hit) {
        hit.set(x, y, x + w, y + h);
        rf.set(hit);
        if (pressed == hit) rf.inset(w * 0.03f, h * 0.06f);
        if (main) { Glass.fit(eqG, mx, rf.left, rf.top, rf.width(), rf.height()); p.setShader(eqG); p.setAlpha((int) (a * 0.92f)); }
        else p.setColor(light() ? Glass.withA(0xFFFFFFFF, (int) (a * 0.55f)) : Glass.withA(0xFFFFFFFF, (int) (a * 0.1f)));
        c.drawRoundRect(rf, h / 2, h / 2, p);
        p.setShader(null);
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1 * dp);
        p.setColor(Glass.withA(0xFFFFFFFF, (int) (a * (light() ? 0.9f : 0.3f))));
        c.drawRoundRect(rf, h / 2, h / 2, p);
        p.setStyle(Paint.Style.FILL);
        tp.setTypeface(tfMed); tp.setTextSize(14 * dp); tp.setColor(Glass.withA(main ? 0xFFFFFFFF : textC, a));
        c.drawText(label, rf.centerX() - tp.measureText(label) / 2, baseline(rf.centerY()), tp);
    }

    // =========================================================== touch

    private boolean inIsland(float x, float y) {
        float cx = getWidth() / 2f, T = top();
        return x >= cx - sW.v / 2 - 6 * dp && x <= cx + sW.v / 2 + 6 * dp && y >= T - 8 * dp && y <= T + sH.v + 8 * dp;
    }

    @Override public boolean onTouchEvent(MotionEvent ev) {
        if (preview) return false;
        float x = ev.getX(), y = ev.getY();
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_OUTSIDE:
                if (expanded) collapse();
                return false;
            case MotionEvent.ACTION_DOWN:
                if (kind == K_NONE || !inIsland(x, y)) { if (expanded) collapse(); return false; }
                tracking = true; longFired = false; seeking = false;
                downX = x; downY = y; downT = ev.getEventTime();
                if (!expanded) { rippleX = x; rippleY = y; rippleAt = SystemClock.uptimeMillis(); kick(); }
                if (expanded) {
                    pressed = hitPlay.contains(x, y) ? hitPlay : hitPrev.contains(x, y) ? hitPrev : hitNext.contains(x, y) ? hitNext
                            : hitOpen.contains(x, y) ? hitOpen : hitDismiss.contains(x, y) ? hitDismiss : null;
                    if (expandedKind == K_MEDIA && hitBar.contains(x, y) && !preview) seeking = true;
                    removeCallbacks(collapseR);
                    invalidate();
                }
                postDelayed(longPress, 520);
                return true;
            case MotionEvent.ACTION_MOVE:
                if (!tracking) return false;
                if (Math.abs(x - downX) > slop || Math.abs(y - downY) > slop) removeCallbacks(longPress);
                if (seeking) invalidate();
                return true;
            case MotionEvent.ACTION_UP: {
                removeCallbacks(longPress);
                if (!tracking || longFired) { tracking = false; pressed = null; return true; }
                tracking = false;
                float dx = x - downX, dy = y - downY;
                RectF was = pressed;
                pressed = null;
                if (seeking) {
                    seeking = false;
                    float f = clamp01((x - card.left - 16 * dp) / (card.width() - 32 * dp));
                    MediaController mc = IslandState.controller;
                    if (mc != null && IslandState.duration > 0 && (Math.abs(dx) > slop || hitBar.contains(x, y)))
                        mc.getTransportControls().seekTo((long) (f * IslandState.duration));
                    scheduleCollapse();
                    invalidate();
                    return true;
                }
                if (dy < -24 * dp && Math.abs(dy) > Math.abs(dx)) { onSwipeUp(); return true; }
                if (dy > 24 * dp && Math.abs(dy) > Math.abs(dx)) { if (!expanded) expandFor(kind); return true; }
                if (Math.abs(dx) > 36 * dp && Math.abs(dx) > Math.abs(dy)) {
                    if (kind == K_MEDIA || kind == K_SONG) skipTrack(dx < 0); else dismissTemp();
                    return true;
                }
                if (Math.abs(dx) > slop || Math.abs(dy) > slop) return true;
                if (expanded) { onExpandedTap(x, y, was); return true; }
                boolean dtEnabled = doubleTap != 0 && (kind == K_MEDIA || kind == K_SONG);
                if (dtEnabled && ev.getEventTime() - lastTapT < ViewConfiguration.getDoubleTapTimeout()) {
                    removeCallbacks(singleTap);
                    lastTapT = 0;
                    onDoubleTap();
                } else if (dtEnabled) {
                    lastTapT = ev.getEventTime();
                    postDelayed(singleTap, ViewConfiguration.getDoubleTapTimeout());
                } else onSingleTap();
                return true;
            }
            case MotionEvent.ACTION_CANCEL:
                removeCallbacks(longPress);
                tracking = false; seeking = false; pressed = null;
                invalidate();
                return true;
            default: return false;
        }
    }

    private void feedback(int hapticType) {
        if (haptics && !preview) performHapticFeedback(hapticType);
        if (sounds && !preview) {
            AudioManager am = getContext().getSystemService(AudioManager.class);
            if (am != null) am.playSoundEffect(AudioManager.FX_KEY_CLICK, 0.4f);
        }
    }

    private void onSingleTap() {
        feedback(HapticFeedbackConstants.KEYBOARD_TAP);
        switch (kind) {
            case K_MEDIA: case K_SONG: expandFor(K_MEDIA); break;
            case K_PEEK: {
                PendingIntent pi = IslandState.peekIntent;
                IslandState.clearPeek();
                if (pi != null && host != null) host.launch(pi);
                break;
            }
            case K_CALL: openCall(); break;
            case K_CLOCK: if (IslandState.clockIntent != null && host != null) host.launch(IslandState.clockIntent); break;
            case K_CHARGE: case K_INFO: IslandState.clearAlert(); break;
            case K_TORCH: setTorch(false); break;
            case K_TINY: if (mediaOn && IslandState.hasMedia()) expandFor(K_MEDIA); break;
            default: break;
        }
    }

    /** Swipe left on the music island for the next track, right for the previous one. */
    private void skipTrack(boolean next) {
        MediaController mc = IslandState.controller;
        if (mc == null) return;
        feedback(HapticFeedbackConstants.CONTEXT_CLICK);
        if (next) mc.getTransportControls().skipToNext(); else mc.getTransportControls().skipToPrevious();
        fxAt = SystemClock.uptimeMillis();
        sPulse.snap(1); sPulse.to(0);
        kick();
    }

    private void setTorch(boolean on) {
        try {
            android.hardware.camera2.CameraManager cm = getContext().getSystemService(android.hardware.camera2.CameraManager.class);
            if (cm != null && IslandState.torchId != null) cm.setTorchMode(IslandState.torchId, on);
        } catch (Exception ignored) { }
    }

    private void onDoubleTap() {
        feedback(HapticFeedbackConstants.CONFIRM);
        MediaController mc = IslandState.controller;
        if (mc == null) return;
        if (doubleTap == 2) mc.getTransportControls().skipToNext();
        else if (IslandState.playing) mc.getTransportControls().pause();
        else mc.getTransportControls().play();
    }

    private void onLongPress() {
        longFired = true;
        feedback(HapticFeedbackConstants.LONG_PRESS);
        collapse();
        if (host != null) host.startActivitySafe(new Intent(getContext(), MainActivity.class));
    }

    private void onSwipeUp() {
        if (expanded) { collapse(); return; }
        dismissTemp();
    }

    private void dismissTemp() {
        feedback(HapticFeedbackConstants.KEYBOARD_TAP);
        switch (kind) {
            case K_PEEK:
                if (IslandState.peekClearable) MediaListener.dismissKey(IslandState.peekKey);
                IslandState.clearPeek();
                break;
            case K_CHARGE: case K_INFO: IslandState.clearAlert(); break;
            case K_TORCH: setTorch(false); break;
            case K_VOLUME: IslandState.volUntil = 0; IslandState.changed(); break;
            case K_SONG: songUntil = 0; update(true); break;
            default: break;
        }
    }

    private void expandFor(int k) {
        int ek = k == K_PEEK ? K_PEEK : (k == K_MEDIA || k == K_SONG || k == K_TINY) && hasMedia() ? K_MEDIA : K_NONE;
        if (ek == K_NONE) return;
        if (ek == K_PEEK) IslandState.peekUntil = IslandState.now() + 60_000; // hold while reading
        expanded = true;
        expandedKind = ek;
        sExp.to(1);
        feedback(HapticFeedbackConstants.CONTEXT_CLICK);
        scheduleCollapse();
        update(true);
    }

    void collapse() {
        removeCallbacks(collapseR);
        if (!expanded) return;
        boolean wasPeek = expandedKind == K_PEEK;
        expanded = false;
        sExp.to(0);
        if (wasPeek) IslandState.peekUntil = IslandState.now() + 600;
        expandedKind = K_NONE;
        update(true);
    }

    private void scheduleCollapse() {
        removeCallbacks(collapseR);
        postDelayed(collapseR, 8000);
    }

    private void onExpandedTap(float x, float y, RectF was) {
        scheduleCollapse();
        if (expandedKind == K_MEDIA) {
            MediaController mc = IslandState.controller;
            if (hitPlay.contains(x, y)) {
                feedback(HapticFeedbackConstants.KEYBOARD_TAP);
                if (mc != null) { if (IslandState.playing) mc.getTransportControls().pause(); else mc.getTransportControls().play(); }
            } else if (hitPrev.contains(x, y)) { feedback(HapticFeedbackConstants.KEYBOARD_TAP); if (mc != null) mc.getTransportControls().skipToPrevious(); }
            else if (hitNext.contains(x, y)) { feedback(HapticFeedbackConstants.KEYBOARD_TAP); if (mc != null) mc.getTransportControls().skipToNext(); }
            else if (y > hitBar.bottom - 2 * dp && y < hitBar.bottom + 14 * dp && x > card.centerX()) { showRemaining = !showRemaining; }
            else if (x < card.left + 16 * dp + 58 * dp + 4 * dp && y < card.top + 80 * dp) {
                if (mc != null && mc.getSessionActivity() != null && host != null) { host.launch(mc.getSessionActivity()); collapse(); }
            }
            invalidate();
        } else if (expandedKind == K_PEEK) {
            if (hitDismiss.contains(x, y)) {
                if (IslandState.peekClearable) MediaListener.dismissKey(IslandState.peekKey);
                collapse();
                IslandState.clearPeek();
            } else {
                PendingIntent pi = IslandState.peekIntent;
                collapse();
                IslandState.clearPeek();
                if (pi != null && host != null) host.launch(pi);
            }
        }
    }

    private void openCall() {
        try {
            android.telecom.TelecomManager tm = getContext().getSystemService(android.telecom.TelecomManager.class);
            if (tm != null && IslandState.callState != 0) { tm.showInCallScreen(false); return; }
        } catch (Exception ignored) { }
        if (IslandState.callIntent != null && host != null) host.launch(IslandState.callIntent);
    }

    private static float clamp01(float f) { return f < 0 ? 0 : f > 1 ? 1 : f; }
}
