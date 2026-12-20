package com.islandbar;

final class Themes {
    static final class T {
        final String name;
        final int bar, text, sub, island, iText, iSub, accent, stroke;
        final boolean light;
        T(String name, int bar, int text, int sub, int island, int iText, int iSub, int accent, int stroke, boolean light) {
            this.name = name; this.bar = bar; this.text = text; this.sub = sub; this.island = island;
            this.iText = iText; this.iSub = iSub; this.accent = accent; this.stroke = stroke; this.light = light;
        }
    }

    static final T[] ALL = {
        new T("Obsidian", 0xFF000000, 0xFFFFFFFF, 0x99FFFFFF, 0xFF16181D, 0xFFFFFFFF, 0xFF8E8E93, 0xFFFFFFFF, 0x26FFFFFF, false),
        new T("Glass",    0xFF0E1117, 0xFFF2F5FA, 0x99F2F5FA, 0xFF1C2230, 0xFFFFFFFF, 0xFFA9B3C7, 0xFF8AB4FF, 0x40FFFFFF, false),
        new T("Frost",    0xFFF5F6F8, 0xFF111111, 0x99111111, 0xFFFFFFFF, 0xFF111111, 0xFF6B7280, 0xFF2563EB, 0x1A000000, true),
        new T("Midnight", 0xFF0A0F1F, 0xFFEAF0FF, 0x99EAF0FF, 0xFF141C36, 0xFFEAF0FF, 0xFF8C9BC9, 0xFF7C93FF, 0x407C93FF, false),
        new T("Moss",     0xFF07130C, 0xFFE9FFF1, 0x99E9FFF1, 0xFF10241A, 0xFFE9FFF1, 0xFF86B79A, 0xFF5EE0A0, 0x405EE0A0, false),
        new T("Amber",    0xFF120B04, 0xFFFFF3E2, 0x99FFF3E2, 0xFF24170A, 0xFFFFF3E2, 0xFFC9A781, 0xFFFFB547, 0x40FFB547, false),
        new T("Neon",     0xFF000000, 0xFFFFFFFF, 0x99FFFFFF, 0xFF0B0B14, 0xFFFFFFFF, 0xFF9A9AC0, 0xFFFF3DCB, 0x80FF3DCB, false),
        new T("Sakura",   0xFF14080F, 0xFFFFEEF5, 0x99FFEEF5, 0xFF2A1220, 0xFFFFEEF5, 0xFFD3A3B8, 0xFFFF9EC4, 0x40FF9EC4, false),
    };

    /** Index 0 means "use the theme's accent". */
    static final int[] ACCENTS = {0, 0xFF8AB4FF, 0xFF5EE0A0, 0xFFFFB547, 0xFFFF6B6B, 0xFFB388FF, 0xFFFF9EC4, 0xFF5CE1E6, 0xFFFFFFFF};

    static final String[] EFFECTS = {"Glass", "Crystal", "Freeze", "Liquid", "Shimmer", "Aurora", "Ripple"};
    static final String[] MOTION = {"Bouncy", "Snappy", "Gentle"};
    static final String[] BAR_STYLE = {"Solid", "Soft", "Accent line"};
    static final String[] BATT_STYLE = {"Icon + %", "Icon", "% only", "% inside"};
    static final String[] ISLAND_POS = {"Center", "Beside clock"};

    static T get(int i) { return ALL[Math.max(0, Math.min(ALL.length - 1, i))]; }

    /** Colours currently on screen; blended between two themes while switching. */
    static final class Pal {
        int bar, text, sub, island, iText, iSub, accent, stroke;
        boolean light;

        void set(T a, T b, float t, int accentOverride) {
            bar = lerp(a.bar, b.bar, t); text = lerp(a.text, b.text, t); sub = lerp(a.sub, b.sub, t);
            island = lerp(a.island, b.island, t); iText = lerp(a.iText, b.iText, t); iSub = lerp(a.iSub, b.iSub, t);
            int accA = accentOverride != 0 ? accentOverride : a.accent, accB = accentOverride != 0 ? accentOverride : b.accent;
            accent = lerp(accA, accB, t); stroke = lerp(a.stroke, b.stroke, t);
            light = t < 0.5f ? a.light : b.light;
        }
    }

    static int lerp(int a, int b, float t) {
        if (t <= 0) return a;
        if (t >= 1) return b;
        int aa = a >>> 24, ar = (a >> 16) & 255, ag = (a >> 8) & 255, ab = a & 255;
        int ba = b >>> 24, br = (b >> 16) & 255, bg = (b >> 8) & 255, bb = b & 255;
        return ((int) (aa + (ba - aa) * t) << 24) | ((int) (ar + (br - ar) * t) << 16)
                | ((int) (ag + (bg - ag) * t) << 8) | (int) (ab + (bb - ab) * t);
    }
}
