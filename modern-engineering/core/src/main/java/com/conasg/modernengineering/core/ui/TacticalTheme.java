package com.conasg.modernengineering.core.ui;

/**
 * Shared military tactical UX palette: olive-drab machined bezels, dark gunmetal corner bumpers,
 * rubberized side grips, tactile bevelled physical keys, and green-phosphor recessed screens.
 */
public final class TacticalTheme {

    private TacticalTheme() {
    }

    // --- Chassis & Bezel Metals (Olive-Drab Ruggedized Field Gear) ---
    public static final int OUTLINE = 0xFF121614;
    public static final int DROP_SHADOW = 0x66000000;

    public static final int OLIVE_HIGHLIGHT = 0xFF7B8868;
    public static final int OLIVE_LIGHT = 0xFF667355;
    public static final int OLIVE_BASE = 0xFF515C45;
    public static final int OLIVE_MID = 0xFF434C39;
    public static final int OLIVE_SHADOW = 0xFF2F3628;
    public static final int OLIVE_DARK = 0xFF20251C;

    // --- Gunmetal Corner Bumpers & Side Rubber Grips ---
    public static final int BUMPER_HIGHLIGHT = 0xFF566066;
    public static final int BUMPER_BASE = 0xFF394146;
    public static final int BUMPER_SHADOW = 0xFF23292D;
    public static final int BUMPER_DEEP = 0xFF171B1E;

    // --- Rack/Wall Monitor & Industrial Console Housing (Machined Gunmetal-Olive Steel) ---
    public static final int MONITOR_HIGHLIGHT = 0xFF66706A;
    public static final int MONITOR_LIGHT = 0xFF4F5954;
    public static final int MONITOR_BASE = 0xFF3A433F;
    public static final int MONITOR_MID = 0xFF303835;
    public static final int MONITOR_SHADOW = 0xFF222826;
    public static final int MONITOR_DARK = 0xFF161B19;
    public static final int MONITOR_VENT = 0xFF131716;

    public static final int RUBBER_BASE = 0xFF2A302E;
    public static final int RUBBER_HIGHLIGHT = 0xFF3F4643;
    public static final int RUBBER_GROOVE = 0xFF151918;

    // --- Screws & Recessed Hardware ---
    public static final int SCREW_RING = 0xFF1B201D;
    public static final int SCREW_HEAD = 0xFF58625D;
    public static final int SCREW_SHINE = 0xFF7B8780;
    public static final int SCREW_SLOT = 0xFF1E2421;

    // --- Screen Well & Phosphor Display ---
    public static final int WELL_OUTER = 0xFF171C19;
    public static final int WELL_INNER = 0xFF0C120F;
    public static final int WELL_CATCHLIGHT = 0xFF384232;

    public static final int SCREEN_BG = 0xFF0A1411;
    public static final int SCREEN_PANEL = 0xFF0E1B16;
    public static final int SCREEN_HEADER = 0xFF132620;
    public static final int SCREEN_BORDER = 0xFF329E5A;
    public static final int SCREEN_BORDER_DIM = 0xFF22503D;

    // --- Phosphor Ink Palette ---
    public static final int GREEN = 0xFF3CF26E;
    public static final int GREEN_MID = 0xFF29BE55;
    public static final int GREEN_DIM = 0xFF1B5B34;
    public static final int AMBER = 0xFFF5B52E;
    public static final int AMBER_DIM = 0xFF6B4812;
    public static final int CYAN = 0xFF42DCFF;
    public static final int CYAN_DIM = 0xFF184B59;
    public static final int RED = 0xFFF04A4A;
    public static final int RED_DIM = 0xFF681E1E;
    public static final int WHITE = 0xFFE8F5EC;
    public static final int MUTED = 0xFF748D80;

    // --- Tactile Hardware Key Palettes ---
    public enum KeyStyle {
        DARK(0xFF2D3330, 0xFF4A534F, 0xFF1A1E1C, 0xFF111513, 0xFFE3ECE6, 0x00000000),
        SLATE_BLUE(0xFF254B5E, 0xFF487D96, 0xFF17303D, 0xFF0E1E26, 0xFFA2E2FA, 0x00000000),
        CRIMSON(0xFF7B2424, 0xFFB04343, 0xFF4A1313, 0xFF240909, 0xFFF7B8B8, 0x00000000),
        GREEN_LIT(0xFF1F5830, 0xFF4AF57E, 0xFF13361E, 0xFF0A1E11, 0xFF6CFF94, 0x4436F06A),
        AMBER_LIT(0xFF5A3F14, 0xFFF2B63D, 0xFF36240A, 0xFF1C1205, 0xFFFFD878, 0x40F0B028),
        CYAN_LIT(0xFF184A5E, 0xFF4CDCF7, 0xFF0E2E3B, 0xFF081A22, 0xFF9AF0FF, 0x3A3CD8F5);

        public final int face;
        public final int highlight;
        public final int shadow;
        public final int outline;
        public final int defaultFg;
        public final int glowArgb;

        KeyStyle(int face, int highlight, int shadow, int outline, int defaultFg, int glowArgb) {
            this.face = face;
            this.highlight = highlight;
            this.shadow = shadow;
            this.outline = outline;
            this.defaultFg = defaultFg;
            this.glowArgb = glowArgb;
        }
    }

    public static int adjustBrightness(int argb, int delta) {
        int a = (argb >>> 24) & 0xFF;
        int r = clampByte(((argb >> 16) & 0xFF) + delta);
        int g = clampByte(((argb >> 8) & 0xFF) + delta);
        int b = clampByte((argb & 0xFF) + delta);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    private static int clampByte(int v) {
        return Math.max(0, Math.min(255, v));
    }
}
