package com.conasg.modernengineering.mc.client.display;

import com.conasg.modernengineering.core.ui.TacticalTheme;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

/**
 * Shared Minecraft GUI bridge backed by the pure-Java {@link TacticalTheme} and
 * {@link TacticalChromeCache} in {@code :modern-engineering:core}.
 *
 * <p>Every modal terminal, handheld configurator, container machine panel, and focus screen across
 * Modern Engineering and Modern Warfare renders its bezels and tactile 3D bevelled hardware buttons
 * through this single unified API so styling changes propagate everywhere automatically.
 */
public final class CrtGuiPrimitives {

    // Unified palette tokens sourced directly from TacticalTheme
    public static final int CHASSIS_BG = TacticalTheme.MONITOR_BASE;
    public static final int CHASSIS_BORDER = TacticalTheme.MONITOR_HIGHLIGHT;
    public static final int BG = 0xF50A1411;
    public static final int BAY_BG = TacticalTheme.SCREEN_BG;
    public static final int PANEL_BG = TacticalTheme.SCREEN_PANEL;
    public static final int HEADER = TacticalTheme.SCREEN_HEADER;
    public static final int SLOT_BG = 0xFF101C17;
    public static final int SLOT_LOCKED_BG = 0xFF0A110E;
    public static final int SLOT_BORDER = 0xFF284D3D;
    public static final int BORDER = TacticalTheme.SCREEN_BORDER;
    public static final int BORDER_DIM = TacticalTheme.SCREEN_BORDER_DIM;

    // Phosphor CRT ink palette
    public static final int GREEN = TacticalTheme.GREEN;
    public static final int GREEN_DIM = TacticalTheme.GREEN_DIM;
    public static final int DIM = 0xFF729888;
    public static final int MUTED = TacticalTheme.MUTED;
    public static final int CYAN = TacticalTheme.CYAN;
    public static final int CYAN_DIM = TacticalTheme.CYAN_DIM;
    public static final int AMBER = TacticalTheme.AMBER;
    public static final int AMBER_DIM = TacticalTheme.AMBER_DIM;
    public static final int RED = TacticalTheme.RED;
    public static final int RED_DIM = TacticalTheme.RED_DIM;
    public static final int WHITE = TacticalTheme.WHITE;

    private CrtGuiPrimitives() {
    }

    /** Standalone modal CRT terminal using the canonical riveted Monitor bezel. */
    public static void drawFrame(GuiGraphicsExtractor g, int l, int t, int w, int h) {
        TacticalChromeCache.blitMonitorBezel(g, l, t, w, h, 10, 12, 10, true);
        g.fill(l, t, l + w, t + h, BG);
        drawBorder(g, l, t, w, h, BORDER_DIM);
    }

    /** Handheld field tool / portable modal using the canonical armored olive-drab Tablet bezel. */
    public static void drawTabletFrame(GuiGraphicsExtractor g, int l, int t, int w, int h) {
        TacticalChromeCache.blitTabletBezel(g, l, t, w, h, true);
        g.fill(l, t, l + w, t + h, BG);
        drawBorder(g, l, t, w, h, BORDER_DIM);
    }

    /** Container screen housing backed by the canonical industrial Monitor/Console bezel. */
    public static void drawContainerChassis(GuiGraphicsExtractor g, int x, int y, int w, int h, int bayBottomY) {
        TacticalChromeCache.blitContainerChassis(g, x, y, w, h, bayBottomY - y);
    }

    /** Renders phosphor-green title &amp; muted inventory label inside an AbstractContainerScreen. */
    public static void drawContainerLabels(GuiGraphicsExtractor g, Font font,
                                           Component title, int titleX, int titleY,
                                           Component invTitle, int invX, int invY) {
        g.text(font, title, titleX, titleY, GREEN, false);
        g.text(font, invTitle, invX, invY, DIM, false);
    }

    public static void drawHeader(GuiGraphicsExtractor g, Font font, int l, int t, int w,
                                  String title, int mouseX, int mouseY) {
        g.fill(l + 1, t + 1, l + w - 1, t + 23, HEADER);
        g.fill(l + 1, t + 23, l + w - 1, t + 24, BORDER_DIM);
        g.text(font, Component.literal(title), l + 10, t + 8, GREEN, false);
        drawHardwareButton(g, font, l + w - 46, t + 4, 40, 15, "EXIT",
                mouseX, mouseY, TacticalTheme.KeyStyle.CRIMSON, 0);
    }

    public static void drawSlotFrame(GuiGraphicsExtractor g, int sx, int sy, int border) {
        drawSlotFrame(g, sx, sy, true, border);
    }

    public static void drawSlotFrame(GuiGraphicsExtractor g, int sx, int sy, boolean active, int border) {
        // Recessed industrial slot well with crisp inner bevel
        g.fill(sx - 1, sy - 1, sx + 17, sy + 17, TacticalTheme.OUTLINE);
        g.fill(sx, sy, sx + 16, sy + 16, active ? SLOT_BG : SLOT_LOCKED_BG);
        g.fill(sx, sy, sx + 16, sy + 1, border);
        g.fill(sx, sy, sx + 1, sy + 16, border);
        g.fill(sx, sy + 15, sx + 16, sy + 16, TacticalTheme.WELL_CATCHLIGHT);
        g.fill(sx + 15, sy, sx + 16, sy + 16, TacticalTheme.WELL_CATCHLIGHT);
    }

    public static void drawStatusLamp(GuiGraphicsExtractor g, Font font, int x, int y, int w, int h,
                                      String text, int fg, int bg) {
        g.fill(x - 1, y - 1, x + w + 1, y + h + 1, TacticalTheme.OUTLINE);
        g.fill(x, y, x + w, y + h, bg);
        drawBorder(g, x, y, w, h, fg);
        g.text(font, text, x + (w - font.width(text)) / 2, y + (h - 7) / 2, fg, false);
    }

    public static void drawVerticalGauge(GuiGraphicsExtractor g, Font font, int x, int y, int w, int h,
                                         int value, int max, int fillColor, int emptyColor, String caption) {
        g.text(font, caption, x + (w - font.width(caption)) / 2, y - 9, fillColor, false);
        g.fill(x - 1, y - 1, x + w + 1, y + h + 1, BORDER_DIM);
        g.fill(x, y, x + w, y + h, emptyColor);
        int filled = max > 0 ? Math.min(h, (int) Math.round(((double) value / max) * h)) : 0;
        if (filled > 0) {
            g.fill(x, y + h - filled, x + w, y + h, fillColor);
        }
        for (int q = 1; q <= 3; q++) {
            int ty = y + (h * q) / 4;
            g.fill(x, ty, x + 3, ty + 1, 0x66000000);
        }
    }

    public static void drawHorizontalBar(GuiGraphicsExtractor g, int x, int y, int w, int h,
                                         int pct, int fillColor) {
        g.fill(x - 1, y - 1, x + w + 1, y + h + 1, BORDER_DIM);
        g.fill(x, y, x + w, y + h, PANEL_BG);
        int filled = (w * Math.max(0, Math.min(100, pct))) / 100;
        if (filled > 0) {
            g.fill(x, y, x + filled, y + h, fillColor);
        }
    }

    public static void drawField(GuiGraphicsExtractor g, Font font, int x, int y, int w, int h,
                                 String value, boolean focused, boolean blink, boolean masked) {
        g.fill(x - 1, y - 1, x + w + 1, y + h + 1, TacticalTheme.OUTLINE);
        g.fill(x, y, x + w, y + h, focused ? 0xFF0E2119 : 0xFF0A1410);
        drawBorder(g, x, y, w, h, focused ? GREEN : BORDER_DIM);
        String display = masked ? "*".repeat(value.length()) : value;
        if (focused && blink) {
            display += "_";
        }
        g.text(font, Component.literal(display), x + 5, y + 4, focused ? WHITE : GREEN, false);
    }

    /**
     * Canonical raised tactile 3D hardware key shared by every button across Modern Engineering
     * and Modern Warfare (matching {@link com.conasg.modernengineering.core.ui.TacticalChrome#drawHardwareKey}).
     */
    public static void drawHardwareButton(GuiGraphicsExtractor g, Font font,
                                          int x, int y, int w, int h, String text,
                                          int mouseX, int mouseY,
                                          TacticalTheme.KeyStyle style, int fgOverride) {
        boolean hov = inRect(mouseX, mouseY, x, y, w, h);
        if (style.glowArgb != 0) {
            g.fill(x - 1, y - 1, x + w + 1, y + h + 1, style.glowArgb);
        }
        // Bottom contact drop shadow
        g.fill(x + 1, y + h, x + w - 1, y + h + 1, TacticalTheme.DROP_SHADOW);

        int delta = hov ? 18 : 0;
        int face = TacticalTheme.adjustBrightness(style.face, delta);
        int hi = TacticalTheme.adjustBrightness(style.highlight, delta);
        int sh = TacticalTheme.adjustBrightness(style.shadow, delta);
        int fg = fgOverride != 0 ? fgOverride : (hov ? WHITE : style.defaultFg);

        // 1px dark outer keycap frame
        g.fill(x, y, x + w, y + h, style.outline);
        // Keycap body
        g.fill(x + 1, y + 1, x + w - 1, y + h - 1, face);
        // Specular top/left bevel & depth bottom/right bevel
        g.fill(x + 1, y + 1, x + w - 1, y + 2, hi);
        g.fill(x + 1, y + 1, x + 2, y + h - 2, TacticalTheme.adjustBrightness(hi, -14));
        g.fill(x + 1, y + h - 2, x + w - 1, y + h - 1, sh);
        g.fill(x + w - 2, y + 2, x + w - 1, y + h - 1, sh);

        int tw = font.width(text);
        g.text(font, Component.literal(text), x + (w - tw) / 2, y + (h - 8) / 2, fg, false);
    }

    /**
     * Unified tactile 3D button wrapper: automatically maps legacy accent colors onto the
     * canonical {@link TacticalTheme.KeyStyle} hardware button so EVERY existing modal screen
     * inherits the exact same bevelled physical button look.
     */
    public static void drawButton(GuiGraphicsExtractor g, Font font, int x, int y, int w, int h, String text,
                                  int mouseX, int mouseY, int bg, int border, int textCol) {
        TacticalTheme.KeyStyle style = classifyKeyStyle(bg, border, textCol);
        int fgOverride = (style == TacticalTheme.KeyStyle.DARK) ? textCol : 0;
        drawHardwareButton(g, font, x, y, w, h, text, mouseX, mouseY, style, fgOverride);
    }

    private static TacticalTheme.KeyStyle classifyKeyStyle(int bg, int border, int textCol) {
        int br = (bg >> 16) & 0xFF, bgc = (bg >> 8) & 0xFF, bb = bg & 0xFF;
        int cr = (border >> 16) & 0xFF, cg = (border >> 8) & 0xFF, cb = border & 0xFF;
        // Detect crimson/red destructive or exit keys
        if ((br > bgc + 18 && br > bb + 18) || (cr > 160 && cg < 90 && cb < 90)) {
            return TacticalTheme.KeyStyle.CRIMSON;
        }
        // Detect glowing green active/confirm keys
        if ((bgc > br + 22 && bgc > bb + 12) || (cg > 200 && cr < 100 && cb < 130 && bgc > 35)) {
            return TacticalTheme.KeyStyle.GREEN_LIT;
        }
        // Detect amber highlight keys
        if (br > 55 && bgc > 35 && bb < 26) {
            return TacticalTheme.KeyStyle.AMBER_LIT;
        }
        // Detect slate-blue / cyan highlight keys
        if ((bb > br + 18 && bgc > br + 12) || (cb > 190 && cg > 170 && cr < 90 && bb > 40)) {
            return TacticalTheme.KeyStyle.SLATE_BLUE;
        }
        return TacticalTheme.KeyStyle.DARK;
    }

    public static void drawBorder(GuiGraphicsExtractor g, int x, int y, int w, int h, int color) {
        g.fill(x, y, x + w, y + 1, color);
        g.fill(x, y + h - 1, x + w, y + h, color);
        g.fill(x, y, x + 1, y + h, color);
        g.fill(x + w - 1, y, x + w, y + h, color);
    }

    public static boolean inRect(int mx, int my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    public static int brighten(int argb) {
        return TacticalTheme.adjustBrightness(argb, 22);
    }

    /**
     * Synchronizes MC 26.3 SDL3 text-input capture for custom CRT input fields so {@code charTyped}
     * events are delivered whenever {@code active} is true and released immediately when unfocused.
     */
    public static void syncTextInput(Object owner, boolean active) {
        net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
        if (mc != null && mc.textInputManager() != null) {
            mc.textInputManager().onTextInputFocusChange(owner, active);
        }
    }

    /**
     * Draws a crisp, auto-clamped military CRT tooltip (supports newline-separated multi-line text)
     * directly over the screen so buttons and controls across all tactical UIs share one tooltip look.
     */
    public static void drawTooltip(GuiGraphicsExtractor g, Font font,
                                   int mouseX, int mouseY, int screenW, int screenH,
                                   String tooltip) {
        if (tooltip == null || tooltip.isBlank()) {
            return;
        }
        String[] lines = tooltip.split("\n");
        int maxW = 0;
        for (String line : lines) {
            maxW = Math.max(maxW, font.width(line));
        }
        int padX = 5;
        int padY = 4;
        int lineH = 10;
        int boxW = maxW + padX * 2;
        int boxH = lines.length * lineH + padY * 2 - 1;

        int tx = mouseX + 10;
        int ty = mouseY - boxH - 6;
        if (tx + boxW > screenW - 4) {
            tx = Math.max(4, mouseX - boxW - 8);
        }
        if (ty < 4) {
            ty = Math.min(screenH - boxH - 4, mouseY + 14);
        }
        tx = Math.max(4, Math.min(screenW - boxW - 4, tx));
        ty = Math.max(4, Math.min(screenH - boxH - 4, ty));

        g.fill(tx - 1, ty - 1, tx + boxW + 1, ty + boxH + 1, 0xCC030705);
        g.fill(tx, ty, tx + boxW, ty + boxH, 0xF20C1814);
        drawBorder(g, tx, ty, boxW, boxH, BORDER);
        for (int i = 0; i < lines.length; i++) {
            int col = i == 0 ? WHITE : DIM;
            g.text(font, Component.literal(lines[i]), tx + padX, ty + padY + i * lineH, col, false);
        }
    }

    /**
     * Renders an animated scrambled-CRT static snow &amp; sync-tear interference screen inside
     * {@code (x, y, w, h)} for modal screens operating in scrambled dimensions (Nether / The End).
     */
    public static void drawScrambledOverlay(GuiGraphicsExtractor g, Font font,
                                            int x, int y, int w, int h,
                                            String headline, String detail) {
        if (w <= 4 || h <= 4) {
            return;
        }
        g.fill(x, y, x + w, y + h, 0xFF070A09);

        long now = System.currentTimeMillis();
        long frame = now / 65L;
        int cell = (w >= 160 && h >= 100) ? 4 : 3;

        // Animated television snow blocks
        for (int py = y; py < y + h; py += cell) {
            int cellH = Math.min(cell, y + h - py);
            long rowSeed = (py * 0x9E3779B97F4A7C15L) ^ (frame * 0xBF58476D1CE4E5B9L);
            for (int px = x; px < x + w; px += cell) {
                long hash = rowSeed ^ (px * 0x94D049BB133111EBL);
                hash ^= (hash >>> 29);
                int v = (int) (hash & 0xFF);
                if (v < 115) {
                    continue;
                }
                int cellW = Math.min(cell, x + w - px);
                int argb;
                if (v < 200) {
                    int lit = 24 + ((v - 115) * 3) / 2;
                    argb = 0xFF000000 | ((lit - 4) << 16) | (lit << 8) | (lit - 2);
                } else if ((hash & 0x100L) != 0L) {
                    argb = 0xFF9C2622;
                } else {
                    int lit = 135 + ((v - 200) * 2);
                    argb = 0xFF000000 | (lit << 16) | (Math.min(255, lit + 10) << 8) | lit;
                }
                g.fill(px, py, px + cellW, py + cellH, argb);
            }
        }

        // Horizontal sync-tear bars
        int bars = Math.max(4, h / 20);
        for (int i = 0; i < bars; i++) {
            long bh = (i * 0x517CC1B727220A95L + frame * 0x2545F4914F6CDD1DL) >>> 16;
            int by = y + (int) (Math.abs(bh) % Math.max(1, h - 2));
            int bhPx = 1 + (int) ((bh >>> 8) % 3);
            int bxOff = (int) ((bh >>> 12) % Math.max(1, w / 3));
            int bwPx = Math.min(w - bxOff, w / 3 + (int) ((bh >>> 18) % Math.max(1, w / 2)));
            int col = (bh & 3L) == 0L ? 0xCC7C1C1C
                    : (bh & 3L) == 1L ? 0xBB1E4D36
                    : 0xCC987C24;
            g.fill(x + bxOff, by, x + bxOff + bwPx, Math.min(y + h, by + bhPx), col);
        }

        // Subtle dark CRT scanlines
        for (int sy = y + 1; sy < y + h; sy += 2) {
            g.fill(x, sy, x + w, sy + 1, 0x38000000);
        }

        // Flickering warning plaque
        boolean flash = ((now / 280L) & 1L) == 0L;
        String head = (headline == null || headline.isBlank()) ? "SIGNAL SCRAMBLED" : headline;
        String sub = (detail == null || detail.isBlank()) ? "DIMENSIONAL INTERFERENCE" : detail;
        boolean showSub = h >= 56 && w >= 120;
        int maxTextW = Math.max(24, w - 24);
        String headFit = font.plainSubstrByWidth(head, maxTextW);
        String subFit = font.plainSubstrByWidth(sub, maxTextW);
        int tw = Math.max(font.width(headFit), showSub ? font.width(subFit) : 0);
        int boxW = Math.min(w - 10, tw + 18);
        int boxH = showSub ? 32 : 18;
        int bx = x + (w - boxW) / 2;
        int by = y + (h - boxH) / 2;

        g.fill(bx, by, bx + boxW, by + boxH, 0xEC0A0505);
        drawBorder(g, bx, by, boxW, boxH, flash ? RED : RED_DIM);
        if (showSub) {
            g.centeredText(font, Component.literal(headFit), x + w / 2, by + 6, flash ? RED : AMBER);
            g.centeredText(font, Component.literal(subFit), x + w / 2, by + 18, AMBER);
        } else {
            g.centeredText(font, Component.literal(headFit), x + w / 2, by + (boxH - 8) / 2, flash ? RED : AMBER);
        }
        drawBorder(g, x, y, w, h, flash ? RED_DIM : 0xFF3A1414);
    }
}
