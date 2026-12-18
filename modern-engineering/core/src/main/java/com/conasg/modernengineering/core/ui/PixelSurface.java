package com.conasg.modernengineering.core.ui;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Pure-Java ARGB software framebuffer and widget surface shared across Minecraft displays
 * (via {@code CrtCanvas} in {@code :fabric}) and standalone desktop UX previewers.
 *
 * <p>Supports full alpha-composited drawing (including transparent backgrounds for chamfered
 * hardware bezels and side paddles), clipping, hit-region &amp; tooltip registration, vector
 * shapes, scanlines, and phosphor CRT widgets with zero {@code net.minecraft.*} dependencies.
 */
public class PixelSurface {

    public static final int BG_DARK = TacticalTheme.SCREEN_BG;
    public static final int BG_ALERT = 0xFF140707;
    public static final int BG_PANEL = TacticalTheme.SCREEN_PANEL;
    public static final int BG_HEADER = TacticalTheme.SCREEN_HEADER;
    public static final int BORDER_DIM = TacticalTheme.SCREEN_BORDER_DIM;
    public static final int BORDER_BRIGHT = TacticalTheme.SCREEN_BORDER;
    public static final int BORDER_RED = 0xFFCC3232;
    public static final int GREEN = TacticalTheme.GREEN;
    public static final int GREEN_MID = TacticalTheme.GREEN_MID;
    public static final int GREEN_DIM = TacticalTheme.GREEN_DIM;
    public static final int AMBER = TacticalTheme.AMBER;
    public static final int AMBER_DIM = TacticalTheme.AMBER_DIM;
    public static final int CYAN = TacticalTheme.CYAN;
    public static final int RED = TacticalTheme.RED;
    public static final int RED_DIM = TacticalTheme.RED_DIM;
    public static final int WHITE = TacticalTheme.WHITE;
    public static final int MUTED = TacticalTheme.MUTED;

    public record CoverageVolume(double cx, double cy, double radiusPx, boolean directional,
                                 float boresightDeg, float halfArcDeg) {
    }

    protected record HitRegion(String id, int x, int y, int w, int h, String tooltip) {
    }

    protected final int width;
    protected final int height;
    protected final int[] pixels;
    protected final List<HitRegion> hitRegions = new ArrayList<>();
    protected int clipX0;
    protected int clipY0;
    protected int clipX1;
    protected int clipY1;

    public PixelSurface(int width, int height) {
        this.width = Math.max(1, width);
        this.height = Math.max(1, height);
        this.pixels = new int[this.width * this.height];
        this.clipX1 = this.width;
        this.clipY1 = this.height;
    }

    public int width() {
        return width;
    }

    public int height() {
        return height;
    }

    /** Direct backing ARGB array (row-major, length {@code width * height}). */
    public int[] pixels() {
        return pixels;
    }

    public void beginFrame(int bgArgb) {
        hitRegions.clear();
        clearClip();
        Arrays.fill(pixels, bgArgb);
    }

    public void clear(int bgArgb) {
        beginFrame(bgArgb);
    }

    public void setClip(int x, int y, int w, int h) {
        clipX0 = Math.max(0, x);
        clipY0 = Math.max(0, y);
        clipX1 = Math.min(width, x + Math.max(0, w));
        clipY1 = Math.min(height, y + Math.max(0, h));
    }

    public void clearClip() {
        clipX0 = 0;
        clipY0 = 0;
        clipX1 = width;
        clipY1 = height;
    }

    public int clipX0() { return clipX0; }
    public int clipY0() { return clipY0; }
    public int clipX1() { return clipX1; }
    public int clipY1() { return clipY1; }

    public void registerHit(String id, int x, int y, int w, int h) {
        registerHit(id, x, y, w, h, null);
    }

    public void registerHit(String id, int x, int y, int w, int h, String tooltip) {
        if (id != null && w > 0 && h > 0) {
            hitRegions.add(new HitRegion(id, x, y, w, h, tooltip));
        }
    }

    public int hitRegionCount() {
        return hitRegions.size();
    }

    public String hitTest(int x, int y) {
        for (int i = hitRegions.size() - 1; i >= 0; i--) {
            HitRegion r = hitRegions.get(i);
            if (x >= r.x && x < r.x + r.w && y >= r.y && y < r.y + r.h) {
                return r.id;
            }
        }
        return null;
    }

    public String tooltipAt(int x, int y) {
        for (int i = hitRegions.size() - 1; i >= 0; i--) {
            HitRegion r = hitRegions.get(i);
            if (x >= r.x && x < r.x + r.w && y >= r.y && y < r.y + r.h) {
                return r.tooltip;
            }
        }
        return null;
    }

    /** Fast path for opaque clipped pixel blits (used by high-FPS terrain map rendering). */
    public void setOpaquePixelUnchecked(int x, int y, int argb) {
        pixels[y * width + x] = argb;
    }

    /** Clears a pixel directly to full transparency (useful for chamfering corners). */
    public void clearPixel(int x, int y) {
        if (x >= clipX0 && x < clipX1 && y >= clipY0 && y < clipY1) {
            pixels[y * width + x] = 0x00000000;
        }
    }

    public void setPixel(int x, int y, int argb) {
        if (x < clipX0 || x >= clipX1 || y < clipY0 || y >= clipY1) {
            return;
        }
        int a = (argb >>> 24) & 0xFF;
        if (a == 0) {
            return;
        }
        int idx = y * width + x;
        if (a == 255) {
            pixels[idx] = argb;
            return;
        }
        int dst = pixels[idx];
        int da = (dst >>> 24) & 0xFF;
        if (da == 0) {
            pixels[idx] = argb;
            return;
        }
        int inv = 255 - a;
        int outA = Math.min(255, a + ((da * inv) >> 8));
        int r = (((argb >> 16) & 0xFF) * a + ((dst >> 16) & 0xFF) * inv) >> 8;
        int g = (((argb >> 8) & 0xFF) * a + ((dst >> 8) & 0xFF) * inv) >> 8;
        int b = ((argb & 0xFF) * a + (dst & 0xFF) * inv) >> 8;
        pixels[idx] = (outA << 24) | (r << 16) | (g << 8) | b;
    }

    public void fillRect(int x, int y, int w, int h, int argb) {
        int x0 = Math.max(clipX0, x);
        int y0 = Math.max(clipY0, y);
        int x1 = Math.min(clipX1, x + w);
        int y1 = Math.min(clipY1, y + h);
        if (x0 >= x1 || y0 >= y1) {
            return;
        }
        int a = (argb >>> 24) & 0xFF;
        if (a == 0) {
            return;
        }
        if (a == 255) {
            for (int py = y0; py < y1; py++) {
                Arrays.fill(pixels, py * width + x0, py * width + x1, argb);
            }
            return;
        }
        int sr = (argb >> 16) & 0xFF;
        int sg = (argb >> 8) & 0xFF;
        int sb = argb & 0xFF;
        int inv = 255 - a;
        for (int py = y0; py < y1; py++) {
            int row = py * width;
            for (int px = x0; px < x1; px++) {
                int dst = pixels[row + px];
                int da = (dst >>> 24) & 0xFF;
                if (da == 0) {
                    pixels[row + px] = argb;
                } else {
                    int outA = Math.min(255, a + ((da * inv) >> 8));
                    int r = (sr * a + ((dst >> 16) & 0xFF) * inv) >> 8;
                    int g = (sg * a + ((dst >> 8) & 0xFF) * inv) >> 8;
                    int b = (sb * a + (dst & 0xFF) * inv) >> 8;
                    pixels[row + px] = (outA << 24) | (r << 16) | (g << 8) | b;
                }
            }
        }
    }

    /** Fills a rectangle with 1px chamfered corners (classic crisp pixel-art rounded look). */
    public void fillChamferRect(int x, int y, int w, int h, int chamfer, int argb) {
        if (w <= 0 || h <= 0) {
            return;
        }
        int c = Math.max(0, Math.min(chamfer, Math.min(w / 2, h / 2)));
        for (int dy = 0; dy < h; dy++) {
            int inset = 0;
            if (dy < c) {
                inset = c - dy;
            } else if (dy >= h - c) {
                inset = dy - (h - c) + 1;
            }
            fillRect(x + inset, y + dy, w - inset * 2, 1, argb);
        }
    }

    public void drawRect(int x, int y, int w, int h, int argb) {
        if (w <= 0 || h <= 0) {
            return;
        }
        fillRect(x, y, w, 1, argb);
        fillRect(x, y + h - 1, w, 1, argb);
        fillRect(x, y, 1, h, argb);
        fillRect(x + w - 1, y, 1, h, argb);
    }

    public void drawHLine(int x, int y, int len, int argb) {
        fillRect(x, y, len, 1, argb);
    }

    public void drawVLine(int x, int y, int len, int argb) {
        fillRect(x, y, 1, len, argb);
    }

    public void drawLine(int x0, int y0, int x1, int y1, int argb) {
        int dx = Math.abs(x1 - x0);
        int dy = Math.abs(y1 - y0);
        int sx = x0 < x1 ? 1 : -1;
        int sy = y0 < y1 ? 1 : -1;
        int err = dx - dy;
        while (true) {
            setPixel(x0, y0, argb);
            if (x0 == x1 && y0 == y1) {
                break;
            }
            int e2 = err << 1;
            if (e2 > -dy) {
                err -= dy;
                x0 += sx;
            }
            if (e2 < dx) {
                err += dx;
                y0 += sy;
            }
        }
    }

    public void drawThickLine(int x0, int y0, int x1, int y1, int argb) {
        drawLine(x0, y0, x1, y1, argb);
        drawLine(x0, y0 + 1, x1, y1 + 1, argb);
        drawLine(x0 + 1, y0, x1 + 1, y1, argb);
    }

    public void drawDashedLine(int x0, int y0, int x1, int y1, int argb) {
        drawDashedLine(x0, y0, x1, y1, 3, argb);
    }

    public void drawDashedLine(int x0, int y0, int x1, int y1, int dashLen, int argb) {
        int dx = Math.abs(x1 - x0);
        int dy = Math.abs(y1 - y0);
        int sx = x0 < x1 ? 1 : -1;
        int sy = y0 < y1 ? 1 : -1;
        int err = dx - dy;
        int step = 0;
        int period = Math.max(1, dashLen) * 2;
        while (true) {
            if ((step % period) < dashLen) {
                setPixel(x0, y0, argb);
            }
            if (x0 == x1 && y0 == y1) {
                break;
            }
            int e2 = err << 1;
            if (e2 > -dy) {
                err -= dy;
                x0 += sx;
            }
            if (e2 < dx) {
                err += dx;
                y0 += sy;
            }
            step++;
        }
    }

    public void drawCross(int cx, int cy, int r, int argb) {
        drawLine(cx - r, cy - r, cx + r, cy + r, argb);
        drawLine(cx - r, cy + r, cx + r, cy - r, argb);
    }

    public void drawCircle(int cx, int cy, int r, int argb) {
        if (r <= 0) {
            setPixel(cx, cy, argb);
            return;
        }
        int x = r;
        int y = 0;
        int err = 1 - x;
        while (x >= y) {
            setPixel(cx + x, cy + y, argb);
            setPixel(cx + y, cy + x, argb);
            setPixel(cx - y, cy + x, argb);
            setPixel(cx - x, cy + y, argb);
            setPixel(cx - x, cy - y, argb);
            setPixel(cx - y, cy - x, argb);
            setPixel(cx + y, cy - x, argb);
            setPixel(cx + x, cy - y, argb);
            y++;
            if (err < 0) {
                err += 2 * y + 1;
            } else {
                x--;
                err += 2 * (y - x + 1);
            }
        }
    }

    public void fillCircle(int cx, int cy, int r, int argb) {
        if (r <= 0) {
            setPixel(cx, cy, argb);
            return;
        }
        int r2 = r * r;
        for (int dy = -r; dy <= r; dy++) {
            int dxMax = (int) Math.sqrt(r2 - dy * dy);
            fillRect(cx - dxMax, cy + dy, dxMax * 2 + 1, 1, argb);
        }
    }

    public void drawDashedCircle(int cx, int cy, int r, int argb) {
        if (r <= 1) {
            setPixel(cx, cy, argb);
            return;
        }
        if (cx + r < clipX0 || cx - r >= clipX1 || cy + r < clipY0 || cy - r >= clipY1) {
            return;
        }
        int steps = Math.max(36, Math.min(720, (int) Math.round(2.0 * Math.PI * r / 2.0)));
        for (int i = 0; i < steps; i++) {
            if ((i % 6) >= 3) {
                continue;
            }
            double a = (2.0 * Math.PI * i) / steps;
            int px = cx + (int) Math.round(Math.sin(a) * r);
            int py = cy - (int) Math.round(Math.cos(a) * r);
            setPixel(px, py, argb);
        }
    }

    public void drawSectorWedge(int cx, int cy, int r, float boresightDeg, float halfArcDeg,
                                int fillArgb, int borderArgb) {
        if (r <= 2 || cx + r < clipX0 || cx - r >= clipX1 || cy + r < clipY0 || cy - r >= clipY1) {
            return;
        }
        int minX = Math.max(clipX0, cx - r);
        int maxX = Math.min(clipX1 - 1, cx + r);
        int minY = Math.max(clipY0, cy - r);
        int maxY = Math.min(clipY1 - 1, cy + r);
        long r2 = (long) r * r;

        if (((fillArgb >>> 24) & 0xFF) > 0) {
            double boreRad = Math.toRadians(boresightDeg);
            double bx = Math.sin(boreRad);
            double by = -Math.cos(boreRad);
            double cosHalf = Math.cos(Math.toRadians(halfArcDeg));
            for (int py = minY; py <= maxY; py++) {
                long dy = (long) py - cy;
                long dy2 = dy * dy;
                for (int px = minX; px <= maxX; px++) {
                    long dx = (long) px - cx;
                    long d2 = dx * dx + dy2;
                    if (d2 == 0 || d2 > r2) {
                        continue;
                    }
                    double dot = dx * bx + dy * by;
                    if ((dot >= 0 && dot * dot >= cosHalf * cosHalf * d2 * (cosHalf < 0 ? -1 : 1))
                            || (cosHalf < 0 && (dot >= 0 || dot * dot <= cosHalf * cosHalf * d2))) {
                        setPixel(px, py, fillArgb);
                    }
                }
            }
        }

        double leftRad = Math.toRadians(boresightDeg - halfArcDeg);
        double rightRad = Math.toRadians(boresightDeg + halfArcDeg);
        drawLine(cx, cy, cx + (int) Math.round(Math.sin(leftRad) * r),
                cy - (int) Math.round(Math.cos(leftRad) * r), borderArgb);
        drawLine(cx, cy, cx + (int) Math.round(Math.sin(rightRad) * r),
                cy - (int) Math.round(Math.cos(rightRad) * r), borderArgb);

        int arcSteps = Math.max(16, Math.min(240, (int) Math.round(Math.toRadians(halfArcDeg * 2.0) * r / 2.0)));
        int prevX = cx + (int) Math.round(Math.sin(leftRad) * r);
        int prevY = cy - (int) Math.round(Math.cos(leftRad) * r);
        for (int i = 1; i <= arcSteps; i++) {
            double a = leftRad + (rightRad - leftRad) * i / arcSteps;
            int nx = cx + (int) Math.round(Math.sin(a) * r);
            int ny = cy - (int) Math.round(Math.cos(a) * r);
            drawLine(prevX, prevY, nx, ny, borderArgb);
            prevX = nx;
            prevY = ny;
        }
    }

    public void drawDiamond(int cx, int cy, int r, int argb) {
        drawLine(cx, cy - r, cx + r, cy, argb);
        drawLine(cx + r, cy, cx, cy + r, argb);
        drawLine(cx, cy + r, cx - r, cy, argb);
        drawLine(cx - r, cy, cx, cy - r, argb);
    }

    public void fillDiamond(int cx, int cy, int r, int argb) {
        for (int dy = -r; dy <= r; dy++) {
            int span = r - Math.abs(dy);
            fillRect(cx - span, cy + dy, span * 2 + 1, 1, argb);
        }
    }

    public void drawTriangle(int cx, int cy, int r, int argb) {
        drawLine(cx, cy - r, cx + r, cy + r, argb);
        drawLine(cx + r, cy + r, cx - r, cy + r, argb);
        drawLine(cx - r, cy + r, cx, cy - r, argb);
    }

    public void drawMergedCoverage(List<CoverageVolume> volumes, int fillArgb, int borderArgb) {
        if (volumes == null || volumes.isEmpty()) {
            return;
        }
        int mw = clipX1 - clipX0;
        int mh = clipY1 - clipY0;
        if (mw <= 0 || mh <= 0) {
            return;
        }
        int n = volumes.size();
        double[] vx = new double[n];
        double[] vy = new double[n];
        double[] r2 = new double[n];
        double[] bx = new double[n];
        double[] by = new double[n];
        double[] cosH = new double[n];
        double[] cosH2 = new double[n];
        boolean[] dir = new boolean[n];
        for (int i = 0; i < n; i++) {
            CoverageVolume v = volumes.get(i);
            vx[i] = v.cx();
            vy[i] = v.cy();
            r2[i] = v.radiusPx() * v.radiusPx();
            dir[i] = v.directional();
            if (dir[i]) {
                double boreRad = Math.toRadians(v.boresightDeg());
                bx[i] = Math.sin(boreRad);
                by[i] = -Math.cos(boreRad);
                double ch = Math.cos(Math.toRadians(v.halfArcDeg()));
                cosH[i] = ch;
                cosH2[i] = ch * ch;
            }
        }

        byte[] mask = new byte[mw * mh];
        for (int y = 0; y < mh; y++) {
            int py = clipY0 + y;
            int row = y * mw;
            for (int x = 0; x < mw; x++) {
                int px = clipX0 + x;
                for (int i = 0; i < n; i++) {
                    double dx = px - vx[i];
                    double dy = py - vy[i];
                    double d2 = dx * dx + dy * dy;
                    if (d2 > r2[i]) {
                        continue;
                    }
                    if (!dir[i] || d2 < 1.0E-4) {
                        mask[row + x] = 1;
                        break;
                    }
                    double dot = dx * bx[i] + dy * by[i];
                    boolean inArc = cosH[i] >= 0.0
                            ? (dot >= 0.0 && dot * dot >= cosH2[i] * d2)
                            : (dot >= 0.0 || dot * dot <= cosH2[i] * d2);
                    if (inArc) {
                        mask[row + x] = 1;
                        break;
                    }
                }
            }
        }

        for (int y = 0; y < mh; y++) {
            int py = clipY0 + y;
            int row = y * mw;
            for (int x = 0; x < mw; x++) {
                if (mask[row + x] == 0) {
                    continue;
                }
                boolean edge = (x > 0 && mask[row + x - 1] == 0)
                        || (x + 1 < mw && mask[row + x + 1] == 0)
                        || (y > 0 && mask[row - mw + x] == 0)
                        || (y + 1 < mh && mask[row + mw + x] == 0);
                setPixel(clipX0 + x, py, edge ? borderArgb : fillArgb);
            }
        }
    }

    public void drawRadarSweep(int cx, int cy, int radius, float sweepDeg, int rgb) {
        if (radius <= 2) {
            return;
        }
        float trailSpan = 42f;
        int r2 = radius * radius;
        int minX = Math.max(0, cx - radius);
        int maxX = Math.min(width - 1, cx + radius);
        int minY = Math.max(0, cy - radius);
        int maxY = Math.min(height - 1, cy + radius);

        for (int py = minY; py <= maxY; py++) {
            int dy = py - cy;
            int dy2 = dy * dy;
            for (int px = minX; px <= maxX; px++) {
                int dx = px - cx;
                if (dx * dx + dy2 > r2) {
                    continue;
                }
                float deg = (float) Math.toDegrees(Math.atan2(dx, -dy));
                if (deg < 0) deg += 360f;
                float delta = sweepDeg - deg;
                if (delta < 0) delta += 360f;
                if (delta <= trailSpan) {
                    float intensity = 1f - (delta / trailSpan);
                    int alpha = (int) (intensity * intensity * 95f);
                    if (alpha > 3) {
                        setPixel(px, py, (alpha << 24) | (rgb & 0xFFFFFF));
                    }
                }
            }
        }
        double rad = Math.toRadians(sweepDeg);
        int ex = cx + (int) Math.round(Math.sin(rad) * radius);
        int ey = cy - (int) Math.round(Math.cos(rad) * radius);
        drawLine(cx, cy, ex, ey, 0xCC000000 | (rgb & 0xFFFFFF));
    }

    // --- Text & widgets ---

    public void drawText(int x, int y, String text, int argb, int scale) {
        if (text == null || text.isEmpty()) {
            return;
        }
        int cx = x;
        for (int i = 0; i < text.length(); i++) {
            byte[] glyph = PixelFont.glyph(text.charAt(i));
            for (int row = 0; row < PixelFont.GLYPH_H; row++) {
                int bits = glyph[row];
                if (bits == 0) {
                    continue;
                }
                for (int col = 0; col < PixelFont.GLYPH_W; col++) {
                    if ((bits & (1 << (4 - col))) != 0) {
                        if (scale == 1) {
                            setPixel(cx + col, y + row, argb);
                        } else {
                            fillRect(cx + col * scale, y + row * scale, scale, scale, argb);
                        }
                    }
                }
            }
            cx += PixelFont.ADVANCE * scale;
        }
    }

    public void drawText(String text, int x, int y, int argb) {
        drawText(x, y, text, argb, 1);
    }

    public void drawCenteredText(int cx, int y, String text, int argb, int scale) {
        int w = PixelFont.measure(text, scale);
        drawText(cx - w / 2, y, text, argb, scale);
    }

    public void drawTextCentered(String text, int cx, int y, int argb) {
        drawCenteredText(cx, y, text, argb, 1);
    }

    public void drawRightText(int rightX, int y, String text, int argb, int scale) {
        int w = PixelFont.measure(text, scale);
        drawText(rightX - w, y, text, argb, scale);
    }

    /** Renders compact 3x5 pixel text (used for mobile T9 letters &amp; small hardware key legends). */
    public void drawMicroText(int x, int y, String text, int argb) {
        if (text == null || text.isEmpty()) {
            return;
        }
        int cx = x;
        for (int i = 0; i < text.length(); i++) {
            byte[] glyph = PixelFont.microGlyph(text.charAt(i));
            for (int row = 0; row < PixelFont.MICRO_H; row++) {
                int bits = glyph[row];
                if (bits == 0) {
                    continue;
                }
                for (int col = 0; col < PixelFont.MICRO_W; col++) {
                    if ((bits & (1 << (2 - col))) != 0) {
                        setPixel(cx + col, y + row, argb);
                    }
                }
            }
            cx += PixelFont.MICRO_ADVANCE;
        }
    }

    public void drawCenteredMicroText(int cx, int y, String text, int argb) {
        int w = PixelFont.measureMicro(text);
        drawMicroText(cx - w / 2, y, text, argb);
    }

    public void drawBar(int x, int y, int w, int h, float fraction, int fillArgb, int bgArgb, int borderArgb) {
        fillRect(x, y, w, h, bgArgb);
        float clamped = Math.max(0f, Math.min(1f, fraction));
        int fillW = Math.round((w - 2) * clamped);
        if (fillW > 0) {
            fillRect(x + 1, y + 1, fillW, Math.max(1, h - 2), fillArgb);
        }
        drawRect(x, y, w, h, borderArgb);
    }

    public void button(String id, int x, int y, int w, int h, String label,
                       int accentArgb, boolean active, boolean hovered, int scale) {
        button(id, x, y, w, h, label, accentArgb, active, hovered, scale, null);
    }

    public void button(String id, int x, int y, int w, int h, String label,
                       int accentArgb, boolean active, boolean hovered, int scale,
                       String tooltip) {
        int rgb = accentArgb & 0xFFFFFF;
        int bg = hovered
                ? (0x48000000 | rgb)
                : active ? (0x2A000000 | rgb) : 0xFF0C1713;
        int border = hovered
                ? (0xFF000000 | rgb)
                : active ? (0xCC000000 | rgb) : BORDER_DIM;
        int textColor = hovered ? WHITE : active ? (0xFF000000 | rgb) : MUTED;

        fillRect(x, y, w, h, bg);
        drawRect(x, y, w, h, border);
        if (active) {
            // Subtle inner top highlight for active phosphor button
            drawHLine(x + 1, y + 1, Math.max(0, w - 2), 0x33000000 | rgb);
        }

        if (active && w >= 28) {
            int pipY = y + (h - 4) / 2;
            fillRect(x + 4, pipY, 3, 4, 0xFF000000 | rgb);
        }

        int textY = y + (h - PixelFont.GLYPH_H * scale) / 2;
        String fit = PixelFont.truncate(label, w - (active ? 12 : 6), scale);
        drawCenteredText(x + w / 2 + (active && w >= 28 ? 3 : 0), textY, fit, textColor, scale);
        registerHit(id, x, y, w, h, tooltip);
    }

    public void drawButton(String id, int x, int y, int w, int h, String label,
                           int bg, int border, int textCol, boolean hovered) {
        drawButton(id, x, y, w, h, label, bg, border, textCol, hovered, null);
    }

    public void drawButton(String id, int x, int y, int w, int h, String label,
                           int bg, int border, int textCol, boolean hovered, String tooltip) {
        fillRect(x, y, w, h, hovered ? blendBright(bg) : bg);
        drawRect(x, y, w, h, hovered ? WHITE : border);
        int textY = y + (h - PixelFont.GLYPH_H) / 2;
        drawCenteredText(x + w / 2, textY, label, textCol, 1);
        registerHit(id, x, y, w, h, tooltip);
    }

    public void drawButton(String id, int x, int y, int w, int h, String label,
                           int bg, int border, int textCol, String hoveredId) {
        drawButton(id, x, y, w, h, label, bg, border, textCol, id.equals(hoveredId));
    }

    public void drawDial(int cx, int cy, int radius, double frac, int accentRgb,
                         String title, String valueText, String subText) {
        double clamped = Math.max(0.0, Math.min(1.0, frac));
        int arcSteps = Math.max(24, radius * 2);
        for (int i = 0; i <= arcSteps; i++) {
            double t = i / (double) arcSteps;
            double ang = Math.PI * (1.0 - t);
            int px = (int) Math.round(cx + Math.cos(ang) * radius);
            int py = (int) Math.round(cy - Math.sin(ang) * radius);
            int col = t <= clamped ? accentRgb : BORDER_DIM;
            fillRect(px - 1, py - 1, 3, 3, col);
        }
        for (int k = 0; k <= 4; k++) {
            double ang = Math.PI * (1.0 - k * 0.25);
            int x0 = (int) Math.round(cx + Math.cos(ang) * (radius - 8));
            int y0 = (int) Math.round(cy - Math.sin(ang) * (radius - 8));
            int x1 = (int) Math.round(cx + Math.cos(ang) * (radius + 2));
            int y1 = (int) Math.round(cy - Math.sin(ang) * (radius + 2));
            drawLine(x0, y0, x1, y1, MUTED);
        }
        double needleAng = Math.PI * (1.0 - clamped);
        int nx = (int) Math.round(cx + Math.cos(needleAng) * (radius - 6));
        int ny = (int) Math.round(cy - Math.sin(needleAng) * (radius - 6));
        drawThickLine(cx, cy, nx, ny, WHITE);
        fillRect(cx - 2, cy - 2, 5, 5, accentRgb);

        drawCenteredText(cx, cy - radius - 11, title, MUTED, 1);
        drawCenteredText(cx, cy + 6, valueText, accentRgb, 1);
        if (subText != null && !subText.isEmpty()) {
            drawCenteredText(cx, cy + 16, subText, MUTED, 1);
        }
    }

    public void drawEmpBlackout(String message) {
        beginFrame(0xFF030404);
        long phase = System.currentTimeMillis() / 90L;
        for (int y = 6; y < height - 6; y += 5) {
            long hash = (y * 1103515245L + phase * 12345L) >>> 16;
            if ((hash & 15L) == 0L) {
                int sx = (int) ((hash >> 4) % Math.max(1, width / 3));
                int sw = Math.min(width - sx - 4, 24 + (int) ((hash >> 8) % Math.max(1, width / 2)));
                fillRect(sx, y, sw, 1, (hash & 32L) == 0 ? 0xFF3A1616 : 0xFF1F2B24);
            }
        }
        if ((phase & 3L) == 0L) {
            drawCenteredText(width / 2, height / 2 - 4, message, RED_DIM, 1);
        }
        applyScanlines();
        drawRect(0, 0, width, height, 0xFF281212);
    }

    /**
     * Fills the entire surface with animated scrambled CRT static snow, horizontal sync tear bars,
     * and a flickering red interference warning banner (for Nether / End dimensional scrambling).
     */
    public void drawScrambledStatic(String headline, String subline) {
        beginFrame(0xFF060807);
        drawScrambledStatic(0, 0, width, height, headline, subline, System.currentTimeMillis());
    }

    /**
     * Renders animated scrambled CRT/LCD static inside {@code (x, y, w, h)} without disturbing
     * surrounding hardware bezels or registered frame buttons.
     */
    public void drawScrambledStatic(int x, int y, int w, int h,
                                    String headline, String subline, long timeMs) {
        int x0 = Math.max(0, x);
        int y0 = Math.max(0, y);
        int x1 = Math.min(width, x + w);
        int y1 = Math.min(height, y + h);
        int rw = x1 - x0;
        int rh = y1 - y0;
        if (rw <= 2 || rh <= 2) {
            return;
        }

        long frame = timeMs / 65L;
        int grain = (rw >= 200 || rh >= 180) ? 2 : 1;

        // 1. Animated television snow + phosphor static grain
        for (int py = y0; py < y1; py += grain) {
            long rowSeed = (py * 0x9E3779B97F4A7C15L) ^ (frame * 0xBF58476D1CE4E5B9L);
            for (int px = x0; px < x1; px += grain) {
                long h1 = rowSeed ^ (px * 0x94D049BB133111EBL);
                h1 ^= (h1 >>> 30);
                h1 *= 0xBF58476D1CE4E5B9L;
                h1 ^= (h1 >>> 27);
                int v = (int) (h1 & 0xFF);
                int r;
                int g;
                int b;
                if (v < 155) {
                    int base = 8 + (v >> 3);
                    r = base;
                    g = base + 3;
                    b = base + 1;
                } else if (v < 235) {
                    int lit = 40 + ((v - 155) * 2);
                    r = (lit * 7) >> 3;
                    g = lit;
                    b = (lit * 7) >> 3;
                } else if ((h1 & 0x100L) != 0L) {
                    // Occasional red/amber interference spark pixel
                    r = 165 + ((v - 235) * 4);
                    g = 38;
                    b = 30;
                } else {
                    int bright = 175 + ((v - 235) * 4);
                    r = bright;
                    g = Math.min(255, bright + 12);
                    b = bright;
                }
                int argb = 0xFF000000 | (r << 16) | (g << 8) | b;
                for (int dy = 0; dy < grain && py + dy < y1; dy++) {
                    int rowOff = (py + dy) * width;
                    for (int dx = 0; dx < grain && px + dx < x1; dx++) {
                        pixels[rowOff + px + dx] = argb;
                    }
                }
            }
        }

        // 2. Horizontal sync-loss tear bands rolling across the tube
        int bandCount = Math.max(3, rh / 22);
        for (int i = 0; i < bandCount; i++) {
            long bh = (i * 0x517CC1B727220A95L + frame * 0x2545F4914F6CDD1DL) >>> 16;
            int by = y0 + (int) (Math.abs(bh) % Math.max(1, rh - 2));
            int bhPx = 1 + (int) ((bh >>> 8) % Math.max(1, Math.min(5, rh / 16 + 1)));
            int bxOff = (int) ((bh >>> 12) % Math.max(1, rw / 3));
            int bwPx = Math.min(rw - bxOff, rw / 3 + (int) ((bh >>> 18) % Math.max(1, rw / 2)));
            int col = (bh & 3L) == 0L ? 0xCC7A1C1C
                    : (bh & 3L) == 1L ? 0xBB1C4A32
                    : 0xCC9A8428;
            fillRect(x0 + bxOff, by, bwPx, Math.min(bhPx, y1 - by), col);
        }

        // 3. Flickering center interference warning box
        String head = (headline == null || headline.isBlank()) ? "SCRAMBLED" : headline;
        String sub = subline == null ? "" : subline;
        int maxTextW = Math.max(20, rw - 14);
        String fitHead = PixelFont.truncate(head, maxTextW, 1);
        boolean showSub = !sub.isEmpty() && rh >= 42 && rw >= 72;
        String fitSub = showSub ? PixelFont.truncate(sub, maxTextW, 1) : "";

        int textW = Math.max(PixelFont.measure(fitHead, 1), showSub ? PixelFont.measure(fitSub, 1) : 0);
        int boxW = Math.min(rw - 6, textW + 12);
        int boxH = showSub ? 26 : 15;
        int bx = x0 + (rw - boxW) / 2;
        int by = y0 + (rh - boxH) / 2;

        boolean flash = ((timeMs / 280L) & 1L) == 0L;
        fillRect(bx, by, boxW, boxH, 0xE60B0606);
        drawRect(bx, by, boxW, boxH, flash ? RED : RED_DIM);
        if (showSub) {
            drawCenteredText(x0 + rw / 2, by + 4, fitHead, flash ? RED : AMBER, 1);
            drawCenteredText(x0 + rw / 2, by + 15, fitSub, AMBER, 1);
        } else {
            drawCenteredText(x0 + rw / 2, by + (boxH - PixelFont.GLYPH_H) / 2, fitHead, flash ? RED : AMBER, 1);
        }

        applyScanlines(x0, y0, rw, rh);
        drawRect(x0, y0, rw, rh, flash ? RED_DIM : 0xFF3A1414);
    }

    public void applyScanlines() {
        applyScanlines(0, 0, width, height);
    }

    /** Applies subtle horizontal CRT scanlines only inside the specified screen region. */
    public void applyScanlines(int x, int y, int w, int h) {
        int x0 = Math.max(0, x);
        int y0 = Math.max(0, y);
        int x1 = Math.min(width, x + w);
        int y1 = Math.min(height, y + h);
        for (int py = y0 + ((y0 & 1) == 0 ? 1 : 0); py < y1; py += 2) {
            int row = py * width;
            for (int px = x0; px < x1; px++) {
                int c = pixels[row + px];
                int a = (c >>> 24) & 0xFF;
                if (a == 0) {
                    continue;
                }
                int r = (((c >> 16) & 0xFF) * 234) >> 8;
                int g = (((c >> 8) & 0xFF) * 234) >> 8;
                int b = ((c & 0xFF) * 234) >> 8;
                pixels[row + px] = (a << 24) | (r << 16) | (g << 8) | b;
            }
        }
    }

    public void finishCrt(int borderRgb) {
        applyScanlines();
        fillRect(0, 0, width, 2, borderRgb);
        fillRect(0, height - 2, width, 2, borderRgb);
        fillRect(0, 0, 2, height, borderRgb);
        fillRect(width - 2, 0, 2, height, borderRgb);
    }

    public void drawPowerBlackout() {
        beginFrame(0xFF030506);
        drawRect(0, 0, width, height, 0xFF141B1F);
        drawRect(1, 1, width - 2, height - 2, 0xFF0A0F12);
        int pipX = Math.max(6, width - 10);
        int pipY = Math.max(6, height - 10);
        fillRect(pipX, pipY, 4, 4, 0xFF5A1616);
        drawRightText(pipX - 4, pipY - 1, "NO PWR", 0xFF3E1818, 1);
    }

    public void drawOperatorCursor(float nx, float ny, String operatorName) {
        int cx = Math.max(2, Math.min(width - 3, Math.round(nx * (width - 1))));
        int cy = Math.max(2, Math.min(height - 3, Math.round(ny * (height - 1))));
        drawLine(cx - 5, cy, cx - 2, cy, GREEN);
        drawLine(cx + 2, cy, cx + 5, cy, GREEN);
        drawLine(cx, cy - 5, cx, cy - 2, GREEN);
        drawLine(cx, cy + 2, cx, cy + 5, GREEN);
        setPixel(cx, cy, WHITE);

        if (operatorName != null && !operatorName.isEmpty()) {
            String tag = PixelFont.truncate(operatorName, 64, 1);
            int tw = PixelFont.measure(tag, 1) + 4;
            int tx = (cx + 8 + tw < width) ? cx + 8 : cx - 8 - tw;
            int ty = Math.max(2, Math.min(height - 12, cy - 4));
            fillRect(tx, ty, tw, 9, 0xCC06100A);
            drawRect(tx, ty, tw, 9, GREEN_DIM);
            drawText(tx + 2, ty + 1, tag, GREEN, 1);
        }
    }

    protected static int blendBright(int argb) {
        int a = (argb >>> 24) & 0xFF;
        int r = Math.min(255, ((argb >> 16) & 255) + 32);
        int g = Math.min(255, ((argb >> 8) & 255) + 42);
        int b = Math.min(255, (argb & 255) + 32);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }
}
