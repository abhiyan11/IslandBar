package com.islandbar;

final class Themes {
    static final class T {
        final String name; final int bg, alpha, text, sub, accent, stroke; final boolean light;
        T(String name, int bg, int alpha, int text, int sub, int accent, int stroke, boolean light) {
            this.name = name; this.bg = bg; this.alpha = alpha; this.text = text; this.sub = sub;
            this.accent = accent; this.stroke = stroke; this.light = light;
        }
    }

    static final T[] ALL = {
        new T("Glass",    0xFF1C2230, 200, 0xFFFFFFFF, 0xFFA9B3C7, 0xFF8AB4FF, 0x40FFFFFF, false),
        new T("Obsidian", 0xFF000000, 255, 0xFFFFFFFF, 0xFF8E8E93, 0xFFFFFFFF, 0x1FFFFFFF, false),
        new T("Frost",    0xFFF3F6FB, 236, 0xFF10131A, 0xFF5B6475, 0xFF2563EB, 0x26000000, true),
        new T("Midnight", 0xFF0C1633, 242, 0xFFEAF0FF, 0xFF8C9BC9, 0xFF7C93FF, 0x407C93FF, false),
        new T("Moss",     0xFF102419, 242, 0xFFE9FFF1, 0xFF86B79A, 0xFF5EE0A0, 0x405EE0A0, false),
        new T("Amber",    0xFF24170A, 242, 0xFFFFF3E2, 0xFFC9A781, 0xFFFFB547, 0x40FFB547, false),
        new T("Neon",     0xFF07070F, 246, 0xFFFFFFFF, 0xFF9A9AC0, 0xFFFF3DCB, 0x80FF3DCB, false),
        new T("Sakura",   0xFF2A1220, 240, 0xFFFFEEF5, 0xFFD3A3B8, 0xFFFF9EC4, 0x40FF9EC4, false),
    };

    static final String[] EFFECTS = {"Glass", "Crystal", "Freeze", "Liquid", "Shimmer", "Aurora", "Ripple"};
    static final String[] MOTION = {"Bouncy", "Snappy", "Gentle"};

    static T get(int i) { return ALL[Math.max(0, Math.min(ALL.length - 1, i))]; }
}
