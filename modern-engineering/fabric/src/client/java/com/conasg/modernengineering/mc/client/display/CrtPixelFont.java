package com.conasg.modernengineering.mc.client.display;

import com.conasg.modernengineering.core.ui.PixelFont;

/**
 * Facade delegating to the pure-Java {@link PixelFont} in {@code :modern-engineering:core} so all
 * existing client displays keep binary/source compatibility while sharing one glyph table.
 */
public final class CrtPixelFont {

    public static final int GLYPH_W = PixelFont.GLYPH_W;
    public static final int GLYPH_H = PixelFont.GLYPH_H;
    public static final int ADVANCE = PixelFont.ADVANCE;
    public static final int LINE_H = PixelFont.LINE_H;

    private CrtPixelFont() {
    }

    public static byte[] glyph(char ch) {
        return PixelFont.glyph(ch);
    }

    public static int measure(String text, int scale) {
        return PixelFont.measure(text, scale);
    }

    public static String truncate(String text, int maxWidthPx, int scale) {
        return PixelFont.truncate(text, maxWidthPx, scale);
    }
}
