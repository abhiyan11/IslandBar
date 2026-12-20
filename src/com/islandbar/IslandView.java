package com.islandbar;

import android.accessibilityservice.AccessibilityService;
import android.app.PendingIntent;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.media.session.MediaController;
import android.os.Build;
import android.os.SystemClock;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.Choreographer;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowInsets;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * The island. Everything is drawn on one Canvas and animated with springs that only run while
 * something is moving; looping effects run at a throttled frame rate and stop in eco mode.
 */
public class IslandView extends View implements IslandState.Listener,
        SharedPreferences.OnSharedPreferenceChangeListener, Choreographer.FrameCallback {

    public interface Host {
        void onWindowSize(int w, int h);
        void globalAction(int action);
        void openSettings();
        void launch(PendingIntent pi);
    }

    static final int HIDDEN = 0, IDLE = 1, MEDIA = 2, PRIVACY = 3, PEEK = 4, ALERT = 5, TIMER = 6, EXPANDED = 7;

    private final float dp;
    private final boolean preview;
    private final Host host;
    private final SharedPreferences prefs;

    // Prefs
    private Themes.T th;
    private int effect, motion;
    private boolean autoHide, peeksOn, privacyOn, adaptive, haptics, h24, ecoPref, autoEco, swipeShade, chargeAnim, hideFull, hideLand;
    private float scale, pillH, idleW;

    // Springs
    private final Spring sw = new Spring(0.4f), sh = new Spring(0.4f), sr = new Spring(0.4f),
            sa = new Spring(0.004f), sc = new Spring(0.004f), sp = new Spring(0.002f), sfill = new Spring(0.004f);
    private final Spring[] springs = {sw, sh, sr, sa, sc, sp, sfill};

    private int mode = -1;
    private boolean expanded, screenOn = true, fullscreen, seenBarVisible, landscape;
    private final float pad;

    // Effects
    private long sheenStart, rippleStart;
    private float rippleX, rippleY;
    private Bitmap frost;

    // Touch
    private float downX, downY;
    private boolean tracking, longFired, seeking;
    private float seekFrac;
    private final Runnable longPress = this::onLongPress;

    // Hit areas (expanded)
    private final RectF hitPrev = new RectF(), hitPlay = new RectF(), hitNext = new RectF(), hitArt = new RectF(), hitBar = new RectF();
    private final RectF[] hitQuick = {new RectF(), new RectF(), new RectF(), new RectF(), new RectF()};

    // Paint
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), stroke = new Paint(Paint.ANTI_ALIAS_FLAG),
            fx = new Paint(Paint.ANTI_ALIAS_FLAG), shadow = new Paint(Paint.ANTI_ALIAS_FLAG), bmp = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final TextPaint tp = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF(), tmp = new RectF();
    private final Path clip = new Path(), path = new Path();
    private final Typeface medium = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    private final Typeface light = Typeface.create("sans-serif-light", Typeface.NORMAL);

    private boolean frameQueued;
    private long lastNanos;

    public IslandView(Context c, boolean preview, Host host) {
        super(c);
        this.preview = preview;
        this.host = host;
        dp = c.getResources().getDisplayMetrics().density;
        pad = 14 * dp;
        prefs = Prefs.get(c);
        stroke.setStyle(Paint.Style.STROKE);
        shadow.setColor(0);
        landscape = c.getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
        loadPrefs();
    }

    // ---------------------------------------------------------------- lifecycle

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        IslandState.add(this);
        prefs.registerOnSharedPreferenceChangeListener(this);
        update(false);
    }

    @Override protected void onDetachedFromWindow() {
        IslandState.remove(this);
        prefs.unregisterOnSharedPreferenceChangeListener(this);
        Choreographer.getInstance().removeFrameCallback(this);
        frameQueued = false;
        super.onDetachedFromWindow();
    }

    @Override public void onSharedPreferenceChanged(SharedPreferences s, String key) {
        loadPrefs();
        sheenStart = SystemClock.uptimeMillis();
        update(true);
    }

    @Override public void onIslandChanged() { update(true); }

    @Override protected void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        landscape = c.orientation == Configuration.ORIENTATION_LANDSCAPE;
        update(true);
    }

    @Override public WindowInsets onApplyWindowInsets(WindowInsets insets) {
        if (!preview && Build.VERSION.SDK_INT >= 30) {
            boolean vis = insets.isVisible(WindowInsets.Type.statusBars());
            if (vis) seenBarVisible = true;
            boolean fs = seenBarVisible && !vis;
            if (fs != fullscreen) { fullscreen = fs; update(true); }
        }
        return super.onApplyWindowInsets(insets);
    }

    void setScreenOn(boolean on) {
        screenOn = on;
        if (!on) expanded = false;
        update(on);
    }

    private void loadPrefs() {
        th = Themes.get(prefs.getInt(Prefs.THEME, 0));
        effect = prefs.getInt(Prefs.EFFECT, 1);
        motion = prefs.getInt(Prefs.MOTION, 0);
        autoHide = prefs.getBoolean(Prefs.AUTO_HIDE, false);
        peeksOn = prefs.getBoolean(Prefs.PEEKS, true);
        privacyOn = prefs.getBoolean(Prefs.PRIVACY, true);
        adaptive = prefs.getBoolean(Prefs.ADAPTIVE, true);
        haptics = prefs.getBoolean(Prefs.HAPTICS, true);
        h24 = prefs.getBoolean(Prefs.H24, false);
        ecoPref = prefs.getBoolean(Prefs.ECO, false);
        autoEco = prefs.getBoolean(Prefs.AUTO_ECO, true);
        swipeShade = prefs.getBoolean(Prefs.SWIPE_SHADE, true);
        chargeAnim = prefs.getBoolean(Prefs.CHARGING, true);
        hideFull = prefs.getBoolean(Prefs.HIDE_FULL, true);
        hideLand = prefs.getBoolean(Prefs.HIDE_LAND, true);
        scale = prefs.getInt(Prefs.SIZE, 100) / 100f;
        pillH = prefs.getInt(Prefs.PILL_H, 34) * dp * scale;
        idleW = prefs.getInt(Prefs.IDLE_W, 96) * dp * scale;
        float stiff, ratio;
        if (motion == 1) { stiff = 900; ratio = 0.86f; }
        else if (motion == 2) { stiff = 170; ratio = 0.92f; }
        else { stiff = 420; ratio = 0.58f; }
        sw.config(stiff, ratio); sh.config(stiff, ratio * 1.08f); sr.config(stiff, Math.min(1f, ratio * 1.2f));
        sa.config(stiff * 0.8f, 1f); sc.config(stiff * 0.7f, 1f); sp.config(700, 0.5f); sfill.config(60, 1f);
    }

    private boolean eco() {
        return ecoPref || (autoEco && !IslandState.charging && IslandState.battery >= 0 && IslandState.battery <= 20);
    }

    private int accent() {
        if (adaptive && IslandState.hasMedia() && IslandState.artColor != 0) return IslandState.artColor;
        return th.accent;
    }

    // ---------------------------------------------------------------- state machine

    private int computeMode() {
        long now = IslandState.now();
        if (!preview && ((hideFull && fullscreen) || (hideLand && landscape) || !screenOn)) return HIDDEN;
        if (expanded) return EXPANDED;
        if (IslandState.alertType != 0 && now < IslandState.alertUntil) return ALERT;
        if (peeksOn && IslandState.peekUntil > now) return PEEK;
        if (IslandState.timerRunning()) return TIMER;
        if (IslandState.mediaActive()) return MEDIA;
        if (privacyOn && (IslandState.camera || IslandState.mic)) return PRIVACY;
        return autoHide ? HIDDEN : IDLE;
    }

    private float maxW() {
        float w = preview && getWidth() > 0 ? getWidth() : getResources().getDisplayMetrics().widthPixels;
        return w - 2 * pad - 8 * dp;
    }

    private void targetFor(int m, float[] o) {
        float h = pillH, w, r = pillH / 2f, a = 1f;
        switch (m) {
            case HIDDEN: w = pillH; a = 0f; break;
            case MEDIA: w = 212 * dp * scale; break;
            case TIMER: w = 170 * dp * scale; break;
            case PRIVACY: w = 168 * dp * scale; break;
            case ALERT: w = 228 * dp * scale; break;
            case PEEK: h = Math.max(pillH, 58 * dp * scale); w = Math.min(maxW(), 340 * dp * scale); r = h / 2f; break;
            case EXPANDED:
                w = Math.min(maxW(), 400 * dp);
                h = (IslandState.hasMedia() ? 236 : 172) * dp;
                r = 36 * dp;
                break;
            default: w = idleW;
        }
        o[0] = Math.min(w, maxW()); o[1] = h; o[2] = r; o[3] = a;
    }

    private final float[] tgt = new float[4];

    void update(boolean animate) {
        int m = computeMode();
        targetFor(m, tgt);
        if (m != mode) {
            int old = mode;
            mode = m;
            if (old != -1 && animate) { sc.snap(0); sc.to(1); } else sc.snap(1);
            sheenStart = SystemClock.uptimeMillis();
            if (effect == 6 && old != -1) { rippleStart = sheenStart; rippleX = -1; }
            if (m == ALERT && IslandState.alertType == 1) { sfill.snap(0); sfill.to(Math.max(0, IslandState.battery) / 100f); }
            if (haptics && old != -1 && !preview && (m == PEEK || m == ALERT)) performHapticFeedback(HapticFeedbackConstants.CONFIRM);
        }
        sw.to(tgt[0]); sh.to(tgt[1]); sr.to(tgt[2]); sa.to(tgt[3]);
        if (!animate || mode == -1) for (Spring s : springs) s.snap(s.target);
        if (sp.target == 0) sp.snap(1);
        requestWindow();
        kick();
    }

    private void requestWindow() {
        if (host == null) return;
        int w = (int) Math.ceil(Math.max(sw.v, sw.target) + 2 * pad);
        int h = (int) Math.ceil(Math.max(sh.v, sh.target) * 1.06f + 2 * pad);
        host.onWindowSize(w, h);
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
        for (Spring s : springs) moving |= s.step(dt);
        invalidate();
        if (moving) {
            frameQueued = true;
            Choreographer.getInstance().postFrameCallback(this);
        } else if (host != null) {
            if (mode == HIDDEN) host.onWindowSize(1, 1);
            else requestWindowExact();
        }
    }

    private void requestWindowExact() {
        host.onWindowSize((int) Math.ceil(sw.target + 2 * pad), (int) Math.ceil(sh.target * 1.06f + 2 * pad));
    }

    /** Returns ms until the next frame a looping effect needs, or -1 if nothing loops. */
    private long loopDelay() {
        if (!screenOn || mode == HIDDEN) return -1;
        boolean eco = eco();
        long now = SystemClock.uptimeMillis();
        if (!eco && now - sheenStart < 1300 && (effect == 4 || effect == 1)) return 16;
        if (now - rippleStart < 700) return 16;
        if ((mode == MEDIA || mode == EXPANDED) && IslandState.hasMedia() && IslandState.playing) return eco ? 1000 : 42;
        if (!eco && mode == EXPANDED && (effect == 3 || effect == 5)) return 33;
        if (!eco && mode == PRIVACY) return 50;
        if (mode == TIMER || (mode == EXPANDED && IslandState.timerRunning())) return 1000 - (IslandState.now() % 1000) + 5;
        if (mode == EXPANDED) return 30_000;
        return -1;
    }

    // ---------------------------------------------------------------- drawing

    @Override protected void onDraw(Canvas c) {
        float a = Math.max(0, Math.min(1, sa.v));
        if (a <= 0.01f) return;
        float w = Math.max(sh.v, sw.v), h = Math.max(1, sh.v), r = Math.max(0, Math.min(sr.v, h / 2f));
        float cx = getWidth() / 2f, top = pad;
        float expandFrac = clamp01((h - pillH) / (120 * dp));
        int saved = c.save();
        float press = sp.v;
        c.scale(press, press, cx, top + h / 2f);
        rect.set(cx - w / 2f, top, cx + w / 2f, top + h);

        // Soft shadow only when the island is large and the battery allows it.
        if (expandFrac > 0.05f && !eco()) {
            shadow.setShadowLayer(18 * dp, 0, 8 * dp, Color.argb((int) (110 * expandFrac * a), 0, 0, 0));
            shadow.setColor(Color.argb((int) (255 * a * expandFrac), 0, 0, 0));
            c.drawRoundRect(rect.left + 6 * dp, rect.top + 4 * dp, rect.right - 6 * dp, rect.bottom, r, r, shadow);
        }

        int acc = accent();
        fill.setShader(null);
        fill.setColor(th.bg);
        fill.setAlpha((int) (th.alpha * a));
        c.drawRoundRect(rect, r, r, fill);

        clip.reset();
        clip.addRoundRect(rect, r, r, Path.Direction.CW);
        c.save();
        c.clipPath(clip);
        drawEffect(c, rect, r, a, acc);

        float ca = clamp01(sc.v) * a;
        if (ca > 0.01f) {
            int layer = ca < 0.99f ? c.saveLayerAlpha(rect, (int) (255 * ca)) : -1;
            float off = (1 - clamp01(sc.v)) * 6 * dp;
            c.translate(0, off);
            switch (mode) {
                case MEDIA: drawMedia(c, acc); break;
                case PRIVACY: drawPrivacy(c); break;
                case PEEK: drawPeek(c, acc); break;
                case ALERT: drawAlert(c, acc); break;
                case TIMER: drawTimerPill(c, acc); break;
                case EXPANDED: drawExpanded(c, acc); break;
                default: drawIdle(c);
            }
            c.translate(0, -off);
            if (layer >= 0) c.restoreToCount(layer);
        }

        // Ripple
        long rt = SystemClock.uptimeMillis() - rippleStart;
        if (rt < 700) {
            float f = rt / 700f;
            float rx = rippleX < 0 ? rect.centerX() : rippleX, ry = rippleX < 0 ? rect.centerY() : rippleY;
            fx.setShader(null);
            fx.setStyle(Paint.Style.FILL);
            fx.setColor(th.light ? 0xFF000000 : 0xFFFFFFFF);
            fx.setAlpha((int) ((effect == 6 ? 70 : 34) * (1 - f) * a));
            c.drawCircle(rx, ry, (float) (Math.sqrt(f)) * Math.max(rect.width(), 120 * dp), fx);
        }
        c.restore();

        // Rim
        stroke.setShader(null);
        stroke.setStrokeWidth(Math.max(1f, dp * 0.9f));
        if (effect == 5) {
            float ang = eco() ? 0 : (SystemClock.uptimeMillis() % 6000) / 6000f * 360f;
            SweepGradient sg = new SweepGradient(rect.centerX(), rect.centerY(),
                    new int[]{acc, 0xFF5CE1E6, 0xFFB388FF, 0xFFFF7EB6, acc}, null);
            Matrix m = new Matrix();
            m.setRotate(ang, rect.centerX(), rect.centerY());
            sg.setLocalMatrix(m);
            stroke.setShader(sg);
            stroke.setAlpha((int) (200 * a));
            stroke.setStrokeWidth(1.6f * dp);
        } else if (th.name.equals("Neon")) {
            stroke.setColor(acc);
            stroke.setAlpha((int) (170 * a));
        } else {
            stroke.setShader(new LinearGradient(0, rect.top, 0, rect.bottom,
                    th.stroke, th.stroke & 0x22FFFFFF, Shader.TileMode.CLAMP));
            stroke.setAlpha((int) (255 * a));
        }
        tmp.set(rect);
        tmp.inset(stroke.getStrokeWidth() / 2, stroke.getStrokeWidth() / 2);
        c.drawRoundRect(tmp, r, r, stroke);
        c.restoreToCount(saved);

        long delay = loopDelay();
        if (delay >= 0) {
            if (delay <= 16) postInvalidateOnAnimation();
            else postInvalidateDelayed(delay);
        }
    }

    private void drawEffect(Canvas c, RectF r, float rad, float a, int acc) {
        boolean lightT = th.light;
        int hi = lightT ? 0xFFFFFFFF : 0xFFFFFFFF;
        fx.setStyle(Paint.Style.FILL);
        // Base glass gradient (all effects)
        if (th.alpha < 250 || effect != 0) {
            fx.setShader(new LinearGradient(0, r.top, 0, r.top + Math.max(r.height() * 0.7f, 1), Color.argb((int) (lightT ? 90 : 26 * a), 255, 255, 255), 0, Shader.TileMode.CLAMP));
            c.drawRect(r, fx);
        }
        long now = SystemClock.uptimeMillis();
        boolean eco = eco();
        switch (effect) {
            case 1: { // Crystal: diagonal specular band + one-shot sweep
                fx.setShader(new LinearGradient(r.left, r.top, r.left + r.width() * 0.6f, r.bottom,
                        new int[]{0, Color.argb((int) (34 * a), 255, 255, 255), 0}, new float[]{0.25f, 0.45f, 0.65f}, Shader.TileMode.CLAMP));
                c.drawRect(r, fx);
                sweep(c, r, a, now, 28);
                break;
            }
            case 2: { // Freeze: frosted grain
                if (frost == null) frost = makeFrost();
                BitmapShader bs = new BitmapShader(frost, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT);
                fx.setShader(bs);
                fx.setAlpha((int) ((lightT ? 120 : 70) * a));
                c.drawRect(r, fx);
                fx.setAlpha(255);
                break;
            }
            case 3: { // Liquid: drifting light blobs
                float t = eco ? 0 : (now % 12000) / 12000f * (float) (Math.PI * 2);
                float bx = r.left + r.width() * (0.3f + 0.2f * (float) Math.sin(t));
                float by = r.top + r.height() * (0.3f + 0.15f * (float) Math.cos(t * 1.3));
                float rr = Math.max(r.height(), 60 * dp);
                fx.setShader(new RadialGradient(bx, by, rr, Color.argb((int) (60 * a), Color.red(acc), Color.green(acc), Color.blue(acc)), 0, Shader.TileMode.CLAMP));
                c.drawRect(r, fx);
                float bx2 = r.right - r.width() * (0.25f + 0.15f * (float) Math.cos(t));
                fx.setShader(new RadialGradient(bx2, r.bottom, rr * 0.8f, Color.argb((int) (30 * a), 255, 255, 255), 0, Shader.TileMode.CLAMP));
                c.drawRect(r, fx);
                break;
            }
            case 4: sweep(c, r, a, now, 60); break; // Shimmer
            case 5: { // Aurora glow
                fx.setShader(new LinearGradient(r.left, r.bottom, r.right, r.top,
                        new int[]{Color.argb((int) (40 * a), 92, 225, 230), Color.argb((int) (30 * a), 179, 136, 255), Color.argb((int) (36 * a), 255, 126, 182)},
                        null, Shader.TileMode.CLAMP));
                c.drawRect(r, fx);
                break;
            }
            default: break;
        }
        fx.setShader(null);
    }

    private void sweep(Canvas c, RectF r, float a, long now, int strength) {
        long t = now - sheenStart;
        if (t > 1300 || eco()) return;
        float f = t / 1300f;
        float x = r.left - r.width() * 0.4f + (r.width() * 1.8f) * easeInOut(f);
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

    // ----- compact modes

    private void drawIdle(Canvas c) {
        if (privacyOn && (IslandState.camera || IslandState.mic)) privacyDots(c, rect.right - rect.height() / 2f, rect.centerY(), false);
    }

    private void privacyDots(Canvas c, float x, float cy, boolean pulse) {
        float r = 3.2f * dp;
        float k = pulse ? 0.6f + 0.4f * (float) Math.abs(Math.sin(SystemClock.uptimeMillis() / 420.0)) : 1f;
        if (IslandState.mic) {
            dot(c, x, cy, r, 0xFFFF9F0A, k); x -= r * 3.2f;
        }
        if (IslandState.camera) dot(c, x, cy, r, 0xFF30D158, k);
    }

    private void dot(Canvas c, float x, float y, float r, int col, float k) {
        fill.setShader(new RadialGradient(x, y, r * 3.2f, Color.argb((int) (110 * k), Color.red(col), Color.green(col), Color.blue(col)), 0, Shader.TileMode.CLAMP));
        c.drawCircle(x, y, r * 3.2f, fill);
        fill.setShader(null);
        fill.setColor(col);
        c.drawCircle(x, y, r, fill);
    }

    private void drawMedia(Canvas c, int acc) {
        float h = rect.height(), ic = h - 10 * dp;
        float x = rect.left + 5 * dp, cy = rect.centerY();
        float rot = (IslandState.playing && !eco()) ? (SystemClock.uptimeMillis() % 12000) / 12000f * 360f : 0;
        drawArt(c, x, cy - ic / 2, ic, ic / 2, rot, acc);
        float eqW = 24 * dp * scale;
        drawEq(c, rect.right - h / 2f - eqW + 6 * dp, cy, eqW, h * 0.42f, acc, 5);
        float tx = x + ic + 8 * dp;
        float avail = rect.right - h / 2f - eqW - 2 * dp - tx;
        text(c, IslandState.title, tx, cy + 4.3f * dp * scale, 12.5f * scale, th.text, medium, avail);
        // progress hairline
        if (IslandState.duration > 0) {
            float f = clamp01(IslandState.position() / (float) IslandState.duration);
            fill.setShader(null);
            fill.setColor(acc);
            fill.setAlpha(150);
            c.drawRect(rect.left, rect.bottom - 1.6f * dp, rect.left + rect.width() * f, rect.bottom, fill);
            fill.setAlpha(255);
        }
    }

    private void drawPrivacy(Canvas c) {
        float cy = rect.centerY();
        privacyDots(c, rect.left + rect.height() / 2f + (IslandState.camera && IslandState.mic ? 10 * dp : 0), cy, !eco());
        String s = IslandState.camera && IslandState.mic ? "Camera & mic" : IslandState.camera ? "Camera in use" : "Mic in use";
        float tx = rect.left + rect.height() + 14 * dp;
        text(c, s, tx, cy + 4.3f * dp * scale, 12.5f * scale, th.text, medium, rect.right - tx - 12 * dp);
    }

    private void drawPeek(Canvas c, int acc) {
        float h = rect.height(), ic = h - 14 * dp, x = rect.left + 7 * dp, cy = rect.centerY();
        Drawable d = IslandState.peekIcon;
        if (IslandState.peekIconIsPhoto && d != null) {
            Bitmap b = drawableBitmap(d, (int) ic);
            drawBitmapRounded(c, b, x, cy - ic / 2, ic, ic / 2);
        } else {
            fill.setShader(null);
            fill.setColor(acc);
            c.drawCircle(x + ic / 2, cy, ic / 2, fill);
            if (d != null) {
                int s = (int) (ic * 0.56f);
                Drawable dd = d.mutate();
                dd.setTint(th.light ? 0xFFFFFFFF : 0xFF000000);
                dd.setBounds((int) (x + ic / 2 - s / 2f), (int) (cy - s / 2f), (int) (x + ic / 2 + s / 2f), (int) (cy + s / 2f));
                dd.draw(c);
            }
        }
        float tx = x + ic + 10 * dp, avail = rect.right - tx - h / 2f;
        text(c, IslandState.peekApp, tx, cy - 3 * dp, 11f * scale, th.sub, medium, avail);
        text(c, IslandState.peekText, tx, cy + 13 * dp * scale, 13f * scale, th.text, medium, avail);
    }

    private void drawAlert(Canvas c, int acc) {
        float h = rect.height(), cy = rect.centerY(), x = rect.left + h / 2f;
        int type = IslandState.alertType;
        int col = type == 1 ? 0xFF30D158 : type == 2 ? 0xFFFF453A : acc;
        if (type == 1 || type == 2) {
            float bw = 22 * dp * scale, bh = 11 * dp * scale;
            batteryIcon(c, x + bw / 2 - 4 * dp, cy, bw, bh, type == 1 ? clamp01(sfill.v) : IslandState.battery / 100f, col);
            if (type == 1) {
                fill.setColor(th.bg); fill.setShader(null);
                bolt(c, x + bw / 2 - 5 * dp, cy, bh * 0.95f, th.light ? 0xFFFFFFFF : 0xFF000000);
            }
        } else {
            iconTimer(c, x + 4 * dp, cy, 8.5f * dp * scale, col);
        }
        float tx = x + 26 * dp * scale;
        text(c, IslandState.alertText, tx, cy + 4.3f * dp * scale, 12.5f * scale, th.text, medium, rect.right - tx - 60 * dp);
        String right = type == 1 || type == 2 ? IslandState.battery + "%" : IslandState.alertSub;
        if (right != null) {
            tp.setTypeface(medium);
            tp.setTextSize(12.5f * dp * scale);
            float rw = tp.measureText(right);
            text(c, right, rect.right - h / 2f - rw, cy + 4.3f * dp * scale, 12.5f * scale, col, medium, rw + 2);
        }
    }

    private void drawTimerPill(Canvas c, int acc) {
        float h = rect.height(), cy = rect.centerY(), rr = h * 0.27f, x = rect.left + h / 2f + 2 * dp;
        long left = Math.max(0, IslandState.timerEnd - IslandState.now());
        float f = IslandState.timerTotal > 0 ? left / (float) IslandState.timerTotal : 0;
        ring(c, x, cy, rr, 2.4f * dp, f, acc);
        String s = fmt(left);
        tp.setTypeface(medium);
        tp.setTextSize(14 * dp * scale);
        float tw = tp.measureText(s);
        text(c, s, rect.right - h / 2f - tw, cy + 5 * dp * scale, 14 * scale, acc, medium, tw + 2);
        text(c, "Timer", x + rr + 10 * dp, cy + 4.3f * dp * scale, 12.5f * scale, th.sub, medium, rect.right - tw - x - 40 * dp);
    }

    // ----- expanded

    private void drawExpanded(Canvas c, int acc) {
        float p = 18 * dp, L = rect.left + p, R = rect.right - p, T = rect.top + p;
        boolean media = IslandState.hasMedia();
        if (media) {
            float art = 58 * dp;
            drawArt(c, L, T, art, 14 * dp, 0, acc);
            hitArt.set(L, T, L + art, T + art);
            float tx = L + art + 14 * dp;
            float eqW = 28 * dp;
            drawEq(c, R - eqW, T + 16 * dp, eqW, 18 * dp, acc, 6);
            text(c, IslandState.title, tx, T + 24 * dp, 16, th.text, medium, R - eqW - 8 * dp - tx);
            text(c, IslandState.artist != null ? IslandState.artist : "", tx, T + 45 * dp, 13, th.sub, medium, R - tx);
            // progress
            float by = T + art + 22 * dp;
            long dur = IslandState.duration, pos = IslandState.position();
            float f = seeking ? seekFrac : dur > 0 ? clamp01(pos / (float) dur) : 0;
            hitBar.set(L, by - 14 * dp, R, by + 14 * dp);
            fill.setShader(null);
            fill.setColor(th.light ? 0x22000000 : 0x2EFFFFFF);
            float bh = seeking ? 6 * dp : 4 * dp;
            c.drawRoundRect(L, by - bh / 2, R, by + bh / 2, bh, bh, fill);
            fill.setColor(acc);
            c.drawRoundRect(L, by - bh / 2, L + (R - L) * f, by + bh / 2, bh, bh, fill);
            if (dur > 0) {
                text(c, fmt(seeking ? (long) (dur * seekFrac) : pos), L, by + 18 * dp, 11, th.sub, medium, 80 * dp);
                String ds = "-" + fmt(Math.max(0, dur - (seeking ? (long) (dur * seekFrac) : pos)));
                tp.setTextSize(11 * dp);
                text(c, ds, R - tp.measureText(ds), by + 18 * dp, 11, th.sub, medium, 80 * dp);
            }
            // controls
            float cy = by + 44 * dp, cx = rect.centerX(), gap = 64 * dp, s = 11 * dp;
            fill.setColor(th.text);
            iconSkip(c, cx - gap, cy, s, false, th.text);
            iconSkip(c, cx + gap, cy, s, true, th.text);
            fill.setColor(th.text);
            c.drawCircle(cx, cy, 22 * dp, fill);
            int inner = th.light ? 0xFFFFFFFF : th.bg | 0xFF000000;
            if (IslandState.playing) iconPause(c, cx, cy, 8 * dp, inner); else iconPlay(c, cx + 1.5f * dp, cy, 9 * dp, inner);
            hitPrev.set(cx - gap - 24 * dp, cy - 24 * dp, cx - gap + 24 * dp, cy + 24 * dp);
            hitPlay.set(cx - 26 * dp, cy - 26 * dp, cx + 26 * dp, cy + 26 * dp);
            hitNext.set(cx + gap - 24 * dp, cy - 24 * dp, cx + gap + 24 * dp, cy + 24 * dp);
        } else {
            hitArt.setEmpty(); hitPrev.setEmpty(); hitPlay.setEmpty(); hitNext.setEmpty(); hitBar.setEmpty();
            Date now = new Date();
            String clock = new SimpleDateFormat(h24 ? "HH:mm" : "h:mm", Locale.getDefault()).format(now);
            text(c, clock, L, T + 38 * dp, 40, th.text, light, R - L);
            String sub;
            if (IslandState.timerRunning()) sub = "Timer · " + fmt(IslandState.timerEnd - IslandState.now()) + " left";
            else sub = new SimpleDateFormat("EEEE, d MMMM", Locale.getDefault()).format(now);
            text(c, sub, L, T + 60 * dp, 13, IslandState.timerRunning() ? acc : th.sub, medium, R - L - 60 * dp);
            if (IslandState.battery >= 0) {
                float bx = R - 24 * dp, byy = T + 26 * dp;
                int col = IslandState.charging ? 0xFF30D158 : IslandState.battery <= 15 ? 0xFFFF453A : acc;
                ring(c, bx, byy, 22 * dp, 3.2f * dp, IslandState.battery / 100f, col);
                String bs = String.valueOf(IslandState.battery);
                tp.setTextSize(13 * dp);
                tp.setTypeface(medium);
                text(c, bs, bx - tp.measureText(bs) / 2, byy + 4.6f * dp, 13, th.text, medium, 40 * dp);
            }
        }
        // quick row
        float qy = rect.bottom - p - 20 * dp;
        float span = (R - L) / 5f;
        for (int i = 0; i < 5; i++) {
            float qx = L + span * (i + 0.5f), qr = 20 * dp;
            boolean on = (i == 0 && IslandState.torch) || (i == 1 && IslandState.timerRunning());
            fill.setShader(null);
            fill.setColor(on ? acc : th.light ? 0x14000000 : 0x1FFFFFFF);
            c.drawCircle(qx, qy, qr, fill);
            int ic = on ? (th.light ? 0xFFFFFFFF : 0xFF000000) : th.text;
            float s = 8.5f * dp;
            switch (i) {
                case 0: iconTorch(c, qx, qy, s, ic); break;
                case 1: iconTimer(c, qx, qy, s, ic); break;
                case 2: iconShot(c, qx, qy, s, ic); break;
                case 3: iconLock(c, qx, qy, s, ic); break;
                default: iconGear(c, qx, qy, s, ic);
            }
            hitQuick[i].set(qx - qr - 4 * dp, qy - qr - 4 * dp, qx + qr + 4 * dp, qy + qr + 4 * dp);
        }
    }

    // ----- primitives

    private void text(Canvas c, CharSequence s, float x, float y, float sizeSp, int color, Typeface tf, float avail) {
        if (s == null || avail <= 4) return;
        tp.setTypeface(tf);
        tp.setTextSize(sizeSp * dp);
        tp.setColor(color);
        CharSequence e = TextUtils.ellipsize(s, tp, avail, TextUtils.TruncateAt.END);
        c.drawText(e, 0, e.length(), x, y, tp);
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
        if (rot != 0) {
            c.save();
            c.rotate(rot, x + s / 2, y + s / 2);
        }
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

    private Bitmap peekCache; private Drawable peekCacheSrc;
    private Bitmap drawableBitmap(Drawable d, int size) {
        if (d == peekCacheSrc && peekCache != null) return peekCache;
        Bitmap b = Bitmap.createBitmap(Math.max(1, size), Math.max(1, size), Bitmap.Config.ARGB_8888);
        Canvas cc = new Canvas(b);
        d.setBounds(0, 0, size, size);
        d.draw(cc);
        peekCache = b; peekCacheSrc = d;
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
            if (anim) {
                amp = (float) (0.25 + 0.75 * Math.abs(Math.sin(t * (3.1 + i * 0.83) + i * 1.7) * 0.6 + Math.sin(t * (5.3 + i * 0.37) + i) * 0.4));
            } else amp = IslandState.playing ? 0.45f + 0.25f * (i % 3) / 2f : 0.18f;
            float bh = Math.max(bw, maxH * Math.min(1f, amp));
            float bx = x + i * bw * 1.8f;
            c.drawRoundRect(bx, cy - bh / 2, bx + bw, cy + bh / 2, bw / 2, bw / 2, fill);
        }
    }

    private void ring(Canvas c, float x, float y, float r, float sw, float f, int col) {
        stroke.setShader(null);
        stroke.setStrokeWidth(sw);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        stroke.setColor(th.light ? 0x1A000000 : 0x26FFFFFF);
        c.drawCircle(x, y, r, stroke);
        stroke.setColor(col);
        tmp.set(x - r, y - r, x + r, y + r);
        c.drawArc(tmp, -90, 360 * clamp01(f), false, stroke);
        stroke.setStrokeCap(Paint.Cap.BUTT);
    }

    private void batteryIcon(Canvas c, float cx, float cy, float w, float h, float f, int col) {
        stroke.setShader(null);
        stroke.setStrokeWidth(1.3f * dp);
        stroke.setColor(th.sub);
        tmp.set(cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2);
        c.drawRoundRect(tmp, h * 0.3f, h * 0.3f, stroke);
        fill.setShader(null);
        fill.setColor(th.sub);
        c.drawRoundRect(cx + w / 2 + 1.2f * dp, cy - h * 0.2f, cx + w / 2 + 2.6f * dp, cy + h * 0.2f, dp, dp, fill);
        fill.setColor(col);
        float in = 2.1f * dp;
        c.drawRoundRect(tmp.left + in, tmp.top + in, tmp.left + in + (tmp.width() - 2 * in) * clamp01(f), tmp.bottom - in, h * 0.18f, h * 0.18f, fill);
    }

    private void bolt(Canvas c, float x, float y, float s, int col) {
        path.reset();
        path.moveTo(x + 0.1f * s, y - 0.5f * s);
        path.lineTo(x - 0.3f * s, y + 0.08f * s);
        path.lineTo(x - 0.02f * s, y + 0.08f * s);
        path.lineTo(x - 0.1f * s, y + 0.5f * s);
        path.lineTo(x + 0.3f * s, y - 0.08f * s);
        path.lineTo(x + 0.02f * s, y - 0.08f * s);
        path.close();
        fill.setShader(null);
        fill.setColor(col);
        c.drawPath(path, fill);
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

    private void iconTimer(Canvas c, float x, float y, float s, int col) {
        stroke.setShader(null); stroke.setColor(col); stroke.setStrokeWidth(1.6f * dp);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        c.drawCircle(x, y + s * 0.12f, s * 0.82f, stroke);
        c.drawLine(x, y + s * 0.12f, x, y - s * 0.36f, stroke);
        c.drawLine(x - s * 0.3f, y - s, x + s * 0.3f, y - s, stroke);
        stroke.setStrokeCap(Paint.Cap.BUTT);
    }

    private void iconShot(Canvas c, float x, float y, float s, int col) {
        stroke.setShader(null); stroke.setColor(col); stroke.setStrokeWidth(1.6f * dp);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        float k = s * 0.45f;
        float[][] corners = {{-1, -1}, {1, -1}, {-1, 1}, {1, 1}};
        for (float[] q : corners) {
            float cx = x + q[0] * s, cy = y + q[1] * s;
            c.drawLine(cx, cy, cx - q[0] * k, cy, stroke);
            c.drawLine(cx, cy, cx, cy - q[1] * k, stroke);
        }
        fill.setShader(null); fill.setColor(col);
        c.drawCircle(x, y, s * 0.28f, fill);
        stroke.setStrokeCap(Paint.Cap.BUTT);
    }

    private void iconLock(Canvas c, float x, float y, float s, int col) {
        fill.setShader(null); fill.setColor(col);
        c.drawRoundRect(x - s * 0.7f, y - s * 0.1f, x + s * 0.7f, y + s, s * 0.2f, s * 0.2f, fill);
        stroke.setShader(null); stroke.setColor(col); stroke.setStrokeWidth(1.6f * dp);
        tmp.set(x - s * 0.45f, y - s, x + s * 0.45f, y + s * 0.1f);
        c.drawArc(tmp, 180, 180, false, stroke);
        c.drawLine(x - s * 0.45f, y - s * 0.45f, x - s * 0.45f, y - s * 0.1f, stroke);
        c.drawLine(x + s * 0.45f, y - s * 0.45f, x + s * 0.45f, y - s * 0.1f, stroke);
    }

    private void iconGear(Canvas c, float x, float y, float s, int col) {
        stroke.setShader(null); stroke.setColor(col); stroke.setStrokeWidth(2.2f * dp);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        for (int i = 0; i < 6; i++) {
            double an = i * Math.PI / 3;
            c.drawLine(x + (float) Math.cos(an) * s * 0.62f, y + (float) Math.sin(an) * s * 0.62f,
                    x + (float) Math.cos(an) * s * 0.95f, y + (float) Math.sin(an) * s * 0.95f, stroke);
        }
        stroke.setStrokeWidth(1.6f * dp);
        c.drawCircle(x, y, s * 0.55f, stroke);
        stroke.setStrokeCap(Paint.Cap.BUTT);
    }

    // ---------------------------------------------------------------- touch

    private boolean inPill(float x, float y) {
        float w = sw.v, h = sh.v, cx = getWidth() / 2f;
        return x >= cx - w / 2 - 6 * dp && x <= cx + w / 2 + 6 * dp && y >= pad - 8 * dp && y <= pad + h + 8 * dp;
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_OUTSIDE:
                if (expanded) collapse();
                return true;
            case MotionEvent.ACTION_DOWN:
                if (mode == HIDDEN || !inPill(e.getX(), e.getY())) return false;
                tracking = true; longFired = false; seeking = false;
                downX = e.getX(); downY = e.getY();
                sp.to(0.965f); kick();
                if (mode == EXPANDED && hitBar.contains(downX, downY) && IslandState.duration > 0) {
                    seeking = true;
                    seekFrac = clamp01((downX - hitBar.left) / hitBar.width());
                } else postDelayed(longPress, 480);
                return true;
            case MotionEvent.ACTION_MOVE:
                if (!tracking) return false;
                if (seeking) { seekFrac = clamp01((e.getX() - hitBar.left) / hitBar.width()); invalidate(); return true; }
                if (Math.abs(e.getY() - downY) > 12 * dp || Math.abs(e.getX() - downX) > 12 * dp) removeCallbacks(longPress);
                return true;
            case MotionEvent.ACTION_CANCEL:
                tracking = false; seeking = false; removeCallbacks(longPress); sp.to(1); kick();
                return true;
            case MotionEvent.ACTION_UP: {
                if (!tracking) return false;
                tracking = false;
                removeCallbacks(longPress);
                sp.to(1); kick();
                if (longFired) return true;
                if (seeking) {
                    seeking = false;
                    MediaController mc = IslandState.controller;
                    if (mc != null) mc.getTransportControls().seekTo((long) (IslandState.duration * seekFrac));
                    else if (IslandState.demo) { IslandState.demoPos = (long) (IslandState.duration * seekFrac); IslandState.demoPosAt = IslandState.now(); }
                    tick();
                    return true;
                }
                float dy = e.getY() - downY;
                if (dy > 34 * dp) {
                    if (!expanded) expand();
                    else if (swipeShade && host != null) { collapse(); host.globalAction(AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS); }
                    else collapse();
                } else if (dy < -26 * dp) {
                    if (expanded) collapse(); else dismissCurrent();
                } else {
                    rippleStart = SystemClock.uptimeMillis(); rippleX = e.getX(); rippleY = e.getY();
                    tick();
                    if (expanded) tapExpanded(e.getX(), e.getY()); else tapCompact();
                    invalidate();
                }
                return true;
            }
        }
        return false;
    }

    private void tick() { if (haptics) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); }

    private void onLongPress() {
        longFired = true;
        sp.to(1); kick();
        if (haptics) performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        if (mode == EXPANDED && hitQuick[1].contains(downX, downY)) { IslandState.cancelTimer(); return; }
        if (mode == TIMER) { IslandState.cancelTimer(); return; }
        MediaController mc = IslandState.controller;
        if ((mode == MEDIA || mode == EXPANDED) && mc != null && mc.getSessionActivity() != null && host != null) {
            collapse();
            host.launch(mc.getSessionActivity());
        } else if (host != null) {
            collapse();
            host.openSettings();
        }
    }

    private void tapCompact() {
        if (mode == PEEK) {
            PendingIntent pi = IslandState.peekIntent;
            IslandState.clearPeek();
            if (pi != null && host != null) host.launch(pi);
            return;
        }
        if (mode == ALERT) { IslandState.clearAlert(); return; }
        expand();
    }

    private void dismissCurrent() {
        if (mode == PEEK) IslandState.clearPeek();
        else if (mode == ALERT) IslandState.clearAlert();
        else if (mode == MEDIA) { IslandState.mediaDismissed = true; IslandState.changed(); }
    }

    private void tapExpanded(float x, float y) {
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
        for (int i = 0; i < 5; i++) {
            if (!hitQuick[i].contains(x, y)) continue;
            switch (i) {
                case 0: toggleTorch(); break;
                case 1: IslandState.addTimer(getContext(), 60_000); break;
                case 2:
                    collapse();
                    if (host != null) postDelayed(() -> host.globalAction(AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT), 450);
                    break;
                case 3:
                    collapse();
                    if (host != null) postDelayed(() -> host.globalAction(AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN), 250);
                    break;
                default:
                    collapse();
                    if (host != null) host.openSettings();
            }
            invalidate();
            return;
        }
        collapse();
    }

    private void toggleTorch() {
        try {
            CameraManager cm = getContext().getSystemService(CameraManager.class);
            for (String id : cm.getCameraIdList()) {
                CameraCharacteristics ch = cm.getCameraCharacteristics(id);
                Boolean fl = ch.get(CameraCharacteristics.FLASH_INFO_AVAILABLE);
                Integer face = ch.get(CameraCharacteristics.LENS_FACING);
                if (Boolean.TRUE.equals(fl) && face != null && face == CameraCharacteristics.LENS_FACING_BACK) {
                    IslandState.torch = !IslandState.torch;
                    cm.setTorchMode(id, IslandState.torch);
                    break;
                }
            }
        } catch (Exception ignored) { }
        invalidate();
    }

    void expand() {
        if (expanded) return;
        expanded = true;
        update(true);
    }

    void collapse() {
        if (!expanded) return;
        expanded = false;
        update(true);
    }

    // ---------------------------------------------------------------- utils

    private static float clamp01(float f) { return f < 0 ? 0 : f > 1 ? 1 : f; }

    private static float easeInOut(float t) { return t < .5f ? 2 * t * t : 1 - (float) Math.pow(-2 * t + 2, 2) / 2; }

    private static String fmt(long ms) {
        long s = Math.max(0, (ms + 999) / 1000);
        long h = s / 3600, m = (s % 3600) / 60, sec = s % 60;
        return h > 0 ? String.format(Locale.US, "%d:%02d:%02d", h, m, sec) : String.format(Locale.US, "%d:%02d", m, sec);
    }
}
