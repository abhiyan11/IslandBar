package com.islandbar;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.SweepGradient;

/**
 * AQUA's liquid-glass material. Expensive pieces (the liquid orb, its glass shell, bubbles) are
 * rendered once into small bitmaps; per-frame drawing only blits them and reuses unit-space
 * gradients through local matrices, so animation allocates nothing.
 */
final class Glass {
    /** {ice blue, lavender, soft pink, deep tone} */
    static final int[][] PALETTES = {
            {0xFF8FD8FF, 0xFFB7A6FF, 0xFFFFB5DA, 0xFF4F7CFF}, // Aqua
            {0xFF62CFFF, 0xFF6F8DFF, 0xFF8DFFE6, 0xFF2459F0}, // Ocean
            {0xFFFFC79A, 0xFFFF92BE, 0xFFC0A2FF, 0xFFFF6E7A}, // Sunset
            {0xFF8BF4D4, 0xFF9DE6FF, 0xFFD9FFA6, 0xFF17B98C}, // Mint
            {0xFFE9EDF5, 0xFFC8CFDC, 0xFFFFFFFF, 0xFF7F8AA0}, // Pearl
            {0xFF00E5FF, 0xFFB14DFF, 0xFFFF3DCB, 0xFF00B3FF}, // Neon
            {0xFF5CFFB0, 0xFF4DD8FF, 0xFFB18CFF, 0xFF14C48A}, // Aurora
            {0xFFFFB067, 0xFFFF6A5C, 0xFFFF4D8D, 0xFFFF7A2F}, // Ember
            {0xFFFFE29A, 0xFFFFC56B, 0xFFFFF1CF, 0xFFE0A030}, // Gold
            {0xFFFF5C7A, 0xFFB0213F, 0xFFFF9AAE, 0xFFE0234E}, // Crimson
            {0xFFFFF04D, 0xFF00F0FF, 0xFFFF2E97, 0xFFFF2E97}, // Cyber
            {0xFFB8C0CC, 0xFF8A94A6, 0xFFE4E8EF, 0xFF5E6A80}, // Graphite
    };
    static final String[] PALETTE_NAMES = {"Aqua", "Ocean", "Sunset", "Mint", "Pearl", "Neon", "Aurora", "Ember", "Gold", "Crimson", "Cyber", "Graphite"};

    private static final Paint P = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);

    /** Iridescent swirl inside the orb (rotates while music plays). */
    static Bitmap orbCore(int d, int[] pal) {
        Bitmap b = Bitmap.createBitmap(d, d, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        float r = d / 2f;
        P.reset(); P.setAntiAlias(true);
        P.setShader(new SweepGradient(r, r, new int[]{pal[0], pal[3], pal[1], pal[2], 0xFF9BF0FF, pal[0]}, null));
        c.drawCircle(r, r, r, P);
        P.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP));
        P.setShader(new RadialGradient(r * 0.62f, r * 1.45f, r * 0.75f, new int[]{withA(pal[2], 230), withA(pal[2], 0)}, null, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, d, d, P);
        P.setShader(new RadialGradient(r * 1.45f, r * 0.55f, r * 0.7f, new int[]{withA(0xFF7FF3FF, 200), 0}, null, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, d, d, P);
        P.setShader(new RadialGradient(r * 0.8f, r * 0.75f, r * 1.05f, new int[]{0x8CFFFFFF, 0x33FFFFFF, 0}, new float[]{0, 0.45f, 1}, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, d, d, P);
        P.setShader(new RadialGradient(r, r, r, new int[]{0, 0, withA(pal[3], 120)}, new float[]{0, 0.72f, 1}, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, d, d, P);
        P.setXfermode(null);
        P.setShader(null);
        return b;
    }

    /** Glass shell over the orb or album art: rim light, refraction edge and specular highlight. */
    static Bitmap orbShell(int d) {
        Bitmap b = Bitmap.createBitmap(d, d, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        float r = d / 2f;
        P.reset(); P.setAntiAlias(true);
        P.setShader(new RadialGradient(r, r, r, new int[]{0, 0, 0x40FFFFFF, 0xB3FFFFFF, 0x4DFFFFFF},
                new float[]{0, 0.74f, 0.88f, 0.97f, 1f}, Shader.TileMode.CLAMP));
        c.drawCircle(r, r, r, P);
        // specular highlight (soft oval, upper left)
        c.save();
        c.rotate(-28, r, r);
        P.setShader(new LinearGradient(0, r * 0.16f, 0, r * 0.78f, 0xE6FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
        c.drawOval(new RectF(r * 0.42f, r * 0.16f, r * 1.32f, r * 0.78f), P);
        c.restore();
        // small lower-right reflection
        P.setShader(null);
        P.setStyle(Paint.Style.STROKE);
        P.setStrokeCap(Paint.Cap.ROUND);
        P.setStrokeWidth(d * 0.045f);
        P.setColor(0x80FFFFFF);
        c.drawArc(new RectF(d * 0.14f, d * 0.14f, d * 0.86f, d * 0.86f), 20, 50, false, P);
        P.setStyle(Paint.Style.FILL);
        return b;
    }

    /** A transparent 3D bubble: clear centre, iridescent rim, specular dot. */
    static Bitmap bubble(int d, int[] pal) {
        Bitmap b = Bitmap.createBitmap(d, d, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        float r = d / 2f;
        P.reset(); P.setAntiAlias(true);
        P.setShader(new RadialGradient(r, r, r, new int[]{0x0DFFFFFF, 0x14FFFFFF, 0x4DFFFFFF, 0x8CFFFFFF, 0x1AFFFFFF},
                new float[]{0, 0.6f, 0.85f, 0.96f, 1f}, Shader.TileMode.CLAMP));
        c.drawCircle(r, r, r, P);
        P.setShader(new SweepGradient(r, r, new int[]{withA(pal[0], 150), withA(pal[2], 150), withA(pal[1], 150), withA(0xFF9BF0FF, 150), withA(pal[0], 150)}, null));
        P.setStyle(Paint.Style.STROKE);
        P.setStrokeWidth(d * 0.06f);
        c.drawCircle(r, r, r * 0.9f, P);
        P.setStyle(Paint.Style.FILL);
        P.setShader(new RadialGradient(r * 0.62f, r * 0.58f, r * 0.32f, new int[]{0xF2FFFFFF, 0x00FFFFFF}, null, Shader.TileMode.CLAMP));
        c.drawCircle(r * 0.62f, r * 0.58f, r * 0.32f, P);
        P.setShader(null);
        P.setColor(0x66FFFFFF);
        c.drawCircle(r * 1.4f, r * 1.42f, r * 0.1f, P);
        return b;
    }

    static int withA(int c, int a) { return (c & 0x00FFFFFF) | (Math.max(0, Math.min(255, a)) << 24); }

    static int lerp(int a, int b, float t) {
        t = Math.max(0, Math.min(1, t));
        return Color.argb(
                (int) (Color.alpha(a) + (Color.alpha(b) - Color.alpha(a)) * t),
                (int) (Color.red(a) + (Color.red(b) - Color.red(a)) * t),
                (int) (Color.green(a) + (Color.green(b) - Color.green(a)) * t),
                (int) (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t));
    }

    /** Places a unit-square shader over a rectangle without allocating a new shader. */
    static void fit(Shader s, Matrix m, float l, float t, float w, float h) {
        m.setScale(Math.max(1, w), Math.max(1, h));
        m.postTranslate(l, t);
        s.setLocalMatrix(m);
    }
}
