package com.conasg.modernengineering.mc.client.display;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

/**
 * Shared retro military phosphor-CRT &amp; ruggedized steel hardware GUI primitives so every
 * modal terminal and container screen across Modern Engineering and Modern Warfare shares one
 * unmistakable visual language (dark olive-charcoal chassis, recessed phosphor CRT bays, crisp
 * 1px borders, zero vanilla grey chrome).
 */
public final class CrtGuiPrimitives {

    // Ruggedized military steel chassis & recessed CRT bay palette
    public static final int CHASSIS_BG = 0xFF151C18;
    public static final int CHASSIS_BORDER = 0xFF33473C;
    public static final int BG = 0xF2070D0A;
    public static final int BAY_BG = 0xFF08100C;
    public static final int PANEL_BG = 0xFF0B1410;
    public static final int HEADER = 0xFF0E1D15;
    public static final int SLOT_BG = 0xFF0F1914;
    public static final int SLOT_LOCKED_BG = 0xFF090F0C;
    public static final int SLOT_BORDER = 0xFF284235;
    public static final int BORDER = 0xFF33AA58;
    public static final int BORDER_DIM = 0xFF1E4C32;

    // Phosphor CRT ink palette
    public static final int GREEN = 0xFF33FF66;
    public static final int GREEN_DIM = 0xFF164A2A;
    public static final int DIM = 0xFF68947A;
    public static final int MUTED = 0xFF456654;
    public static final int CYAN = 0xFF3CE0FF;
    public static final int CYAN_DIM = 0xFF14424E;
    public static final int AMBER = 0xFFFFB830;
    public static final int AMBER_DIM = 0xFF4F3410;
    public static final int RED = 0xFFFF4848;
    public static final int RED_DIM = 0xFF4A1818;
    public static final int WHITE = 0xFFE6F4EA;

    private CrtGuiPrimitives() {
    }

    /** Standalone modal CRT terminal frame with outer steel bezel. */
    public static void drawFrame(GuiGraphicsExtractor g, int l, int t, int w, int h) {
        g.fill(l - 6, t - 6, l + w + 6, t + h + 6, CHASSIS_BG);
        drawBorder(g, l - 6, t - 6, w + 12, h + 12, CHASSIS_BORDER);
        g.fill(l, t, l + w, t + h, BG);
        drawBorder(g, l, t, w, h, BORDER);
    }

    /** Container screen housing with top header strip and recessed CRT instrument bay. */
    public static void drawContainerChassis(GuiGraphicsExtractor g, int x, int y, int w, int h, int bayBottomY) {
        g.fill(x, y, x + w, y + h, CHASSIS_BORDER);
        g.fill(x + 1, y + 1, x + w - 1, y + h - 1, CHASSIS_BG);
        g.fill(x + 1, y + 1, x + w - 1, y + 17, HEADER);
        g.fill(x + 1, y + 17, x + w - 1, y + 18, BORDER_DIM);
        g.fill(x + 6, y + 20, x + w - 6, bayBottomY, BAY_BG);
        drawBorder(g, x + 6, y + 20, w - 12, bayBottomY - (y + 20), BORDER_DIM);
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
        g.fill(l + 1, t + 23, l + w - 1, t + 24, BORDER);
        g.text(font, Component.literal(title), l + 10, t + 8, GREEN, false);
        drawButton(g, font, l + w - 46, t + 4, 40, 15, "EXIT", mouseX, mouseY, 0xFF182820, BORDER_DIM, DIM);
    }

    public static void drawSlotFrame(GuiGraphicsExtractor g, int sx, int sy, int border) {
        drawSlotFrame(g, sx, sy, true, border);
    }

    public static void drawSlotFrame(GuiGraphicsExtractor g, int sx, int sy, boolean active, int border) {
        g.fill(sx - 1, sy - 1, sx + 17, sy + 17, border);
        g.fill(sx, sy, sx + 16, sy + 16, active ? SLOT_BG : SLOT_LOCKED_BG);
    }

    public static void drawStatusLamp(GuiGraphicsExtractor g, Font font, int x, int y, int w, int h,
                                      String text, int fg, int bg) {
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
        g.fill(x, y, x + w, y + h, focused ? 0xFF0E1F16 : 0xFF0A140F);
        drawBorder(g, x, y, w, h, focused ? GREEN : BORDER_DIM);
        String display = masked ? "*".repeat(value.length()) : value;
        if (focused && blink) {
            display += "_";
        }
        g.text(font, Component.literal(display), x + 5, y + 4, focused ? WHITE : GREEN, false);
    }

    public static void drawButton(GuiGraphicsExtractor g, Font font, int x, int y, int w, int h, String text,
                                  int mouseX, int mouseY, int bg, int border, int textCol) {
        boolean hov = inRect(mouseX, mouseY, x, y, w, h);
        g.fill(x, y, x + w, y + h, hov ? brighten(bg) : bg);
        drawBorder(g, x, y, w, h, hov ? WHITE : border);
        int tw = font.width(text);
        g.text(font, Component.literal(text), x + (w - tw) / 2, y + (h - 8) / 2, textCol, false);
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
        int a = (argb >>> 24) & 255;
        int r = Math.min(255, ((argb >> 16) & 255) + 20);
        int gr = Math.min(255, ((argb >> 8) & 255) + 26);
        int b = Math.min(255, (argb & 255) + 20);
        return (a << 24) | (r << 16) | (gr << 8) | b;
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
        g.fill(tx, ty, tx + boxW, ty + boxH, 0xF208120D);
        drawBorder(g, tx, ty, boxW, boxH, BORDER);
        for (int i = 0; i < lines.length; i++) {
            int col = i == 0 ? WHITE : DIM;
            g.text(font, Component.literal(lines[i]), tx + padX, ty + padY + i * lineH, col, false);
        }
    }
}
