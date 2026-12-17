package com.conasg.modernengineering.core.ui;

/**
 * Scalable procedural pixel-art hardware chrome &amp; tactical UI widgets rendered onto a pure-Java
 * {@link PixelSurface}. Provides rugged olive-drab tablet/minimap/radio bezels, chamfered gunmetal
 * corner bumpers with screws, side rubber grip ribs, raised 3D bevelled physical buttons, and
 * classic mobile signal strength bars / red offline icon.
 */
public final class TacticalChrome {

    /** Canonical hardware bezel families shared across all Modern Engineering and Modern Warfare UIs. */
    public enum BezelKind {
        RADIO,
        TABLET,
        TABLET_COMPACT,
        MONITOR
    }

    public record Rect(int x, int y, int w, int h) {
        public boolean contains(int px, int py) {
            return px >= x && px < x + w && py >= y && py < y + h;
        }
    }

    private TacticalChrome() {
    }

    // -------------------------------------------------------------------------
    // 1. Full Ruggedized EUD Tablet Chassis
    // -------------------------------------------------------------------------

    /**
     * Draws a full ruggedized military EUD tablet housing (olive-drab machined frame, heavy
     * chamfered gunmetal corner bumpers with recessed screws, ribbed side rubber grips, recessed
     * phosphor screen well, and optional top-right hardware window buttons).
     *
     * @return the inner screen viewport {@link Rect} inside the bezel.
     */
    public static Rect drawTabletChassis(
            PixelSurface s,
            int x, int y, int w, int h,
            boolean focused,
            String minBtnId, String minBtnLabel, String minTooltip,
            String closeBtnId, String closeTooltip,
            String hoveredId, String pressedId
    ) {
        int railX = 14;
        int topRail = 19;
        int botRail = 13;

        // 1. Subtle outer drop shadow + olive-drab chamfered outer shell
        s.fillChamferRect(x + 1, y + 1, w, h, 6, 0x48000000);
        s.fillChamferRect(x, y, w, h, 6, TacticalTheme.OUTLINE);
        s.fillChamferRect(x + 1, y + 1, w - 2, h - 2, 5,
                focused ? TacticalTheme.OLIVE_BASE : TacticalTheme.OLIVE_MID);

        // Top & left machined highlight bevel + subtle top center bevel notch
        s.drawHLine(x + 6, y + 1, w - 12, TacticalTheme.OLIVE_HIGHLIGHT);
        s.drawHLine(x + 5, y + 2, w - 10, TacticalTheme.OLIVE_LIGHT);
        s.drawVLine(x + 1, y + 6, h - 12, TacticalTheme.OLIVE_LIGHT);
        s.drawVLine(x + 2, y + 5, h - 10, TacticalTheme.OLIVE_LIGHT);

        // Bottom & right machined shadow bevel
        s.drawHLine(x + 6, y + h - 2, w - 12, TacticalTheme.OLIVE_DARK);
        s.drawHLine(x + 5, y + h - 3, w - 10, TacticalTheme.OLIVE_SHADOW);
        s.drawVLine(x + w - 2, y + 6, h - 12, TacticalTheme.OLIVE_DARK);
        s.drawVLine(x + w - 3, y + 5, h - 10, TacticalTheme.OLIVE_SHADOW);

        // Subtle machined top-rail contour ridge
        int ridgeX0 = x + 36;
        int ridgeX1 = x + w - 80;
        if (ridgeX1 > ridgeX0 + 20) {
            s.drawHLine(ridgeX0, y + 4, ridgeX1 - ridgeX0, TacticalTheme.OLIVE_HIGHLIGHT);
            s.drawHLine(ridgeX0 + 1, y + 5, ridgeX1 - ridgeX0 - 2, TacticalTheme.OLIVE_SHADOW);
        }

        // 2. Side rubber grip notches along left & right rails
        int gripH = Math.max(28, Math.min(82, h / 3));
        int gripY = y + (h - gripH) / 2;
        drawSideGripPad(s, x, gripY, 5, gripH, true);
        drawSideGripPad(s, x + w - 5, gripY, 5, gripH, false);

        // 3. Heavy armored dark-gunmetal corner bumpers with recessed screws
        drawCornerBumper(s, x, y, 27, 24, true, true);
        drawCornerBumper(s, x + w - 27, y, 27, 24, false, true);
        drawCornerBumper(s, x, y + h - 24, 27, 24, true, false);
        drawCornerBumper(s, x + w - 27, y + h - 24, 27, 24, false, false);

        // 4. Hardware top-right bezel buttons ([<<]/[>>] and [X]) seated cleanly inside the olive bezel
        int btnY = y + 3;
        int btnH = 12;
        int rx = x + w - 30;
        if (closeBtnId != null) {
            int cw = 16;
            rx -= cw;
            drawHardwareKey(s, closeBtnId, rx, btnY, cw, btnH, "X", null,
                    TacticalTheme.KeyStyle.CRIMSON, 0,
                    closeBtnId.equals(hoveredId), closeBtnId.equals(pressedId), closeTooltip);
            rx -= 3;
        }
        if (minBtnId != null && minBtnLabel != null) {
            int mw = Math.max(18, PixelFont.measure(minBtnLabel, 1) + 6);
            rx -= mw;
            drawHardwareKey(s, minBtnId, rx, btnY, mw, btnH, minBtnLabel, null,
                    TacticalTheme.KeyStyle.SLATE_BLUE, 0,
                    minBtnId.equals(hoveredId), minBtnId.equals(pressedId), minTooltip);
        }

        // 5. Recessed phosphor screen well
        int sx = x + railX;
        int sy = y + topRail;
        int sw = w - railX * 2;
        int sh = h - topRail - botRail;
        drawScreenWell(s, sx - 2, sy - 2, sw + 4, sh + 4);
        return new Rect(sx, sy, sw, sh);
    }

    // -------------------------------------------------------------------------
    // 2. Compact Thin-Bezel Tablet Chassis (HUD Minimap & Compact Modals)
    // -------------------------------------------------------------------------

    /**
     * Draws a compact thin-bezel version of the rugged military tablet frame: slim olive-drab
     * rails, mini chamfered gunmetal corner bumpers, crisp pixel bevels, and a recessed screen
     * well — ideal for the always-on HUD minimap and small popups.
     *
     * @param bezelPx thickness of the compact bezel in surface pixels (typically 4 or 5)
     * @return the inner screen {@link Rect} inside the bezel.
     */
    public static Rect drawMiniTabletChassis(PixelSurface s, int x, int y, int w, int h, int bezelPx) {
        int b = Math.max(4, Math.min(7, bezelPx));

        // Outer dark outline + olive frame with 2px chamfered corners
        s.fillChamferRect(x, y, w, h, 2, TacticalTheme.OUTLINE);
        s.fillChamferRect(x + 1, y + 1, w - 2, h - 2, 1, TacticalTheme.OLIVE_BASE);

        // Top/left bevel highlight, bottom/right bevel shadow
        s.drawHLine(x + 2, y + 1, w - 4, TacticalTheme.OLIVE_HIGHLIGHT);
        s.drawVLine(x + 1, y + 2, h - 4, TacticalTheme.OLIVE_LIGHT);
        s.drawHLine(x + 2, y + h - 2, w - 4, TacticalTheme.OLIVE_DARK);
        s.drawVLine(x + w - 2, y + 2, h - 4, TacticalTheme.OLIVE_SHADOW);

        // Mini chamfered dark-gunmetal corner bumpers (all 4 corners)
        int cs = Math.max(7, b + 4);
        drawMiniCornerBumper(s, x, y, cs, b, true, true);
        drawMiniCornerBumper(s, x + w - cs, y, cs, b, false, true);
        drawMiniCornerBumper(s, x, y + h - cs, cs, b, true, false);
        drawMiniCornerBumper(s, x + w - cs, y + h - cs, cs, b, false, false);

        // Subtle side grip tick marks centered on left/right rails
        int midY = y + h / 2;
        for (int dy = -6; dy <= 6; dy += 3) {
            s.drawHLine(x, midY + dy, 2, TacticalTheme.RUBBER_GROOVE);
            s.drawHLine(x + w - 2, midY + dy, 2, TacticalTheme.RUBBER_GROOVE);
        }

        // Recessed screen well
        int sx = x + b;
        int sy = y + b;
        int sw = w - b * 2;
        int sh = h - b * 2;
        drawScreenWell(s, sx - 1, sy - 1, sw + 2, sh + 2);
        return new Rect(sx, sy, sw, sh);
    }

    // -------------------------------------------------------------------------
    // 2b. Rack / Wall-Mounted Military CRT Monitor & Industrial Console Chassis
    // -------------------------------------------------------------------------

    /**
     * Draws a heavy rack-/wall-mounted military CRT monitor housing (machined gunmetal-olive steel
     * bezel, riveted corner mounting brackets with Phillips bolts, horizontal ventilation louvers,
     * power indicator LED, optional top-right hardware close button, and deep recessed phosphor
     * screen well). Shared by wall-monitor Focus Mode and fixed block terminals.
     *
     * @param railX left/right bezel thickness in pixels (typically 10..12)
     * @param topRail top bezel thickness in pixels (typically 12..16)
     * @param botRail bottom bezel thickness in pixels (typically 10..12)
     * @return the inner phosphor screen {@link Rect} inside the bezel.
     */
    public static Rect drawMonitorChassis(
            PixelSurface s,
            int x, int y, int w, int h,
            int railX, int topRail, int botRail,
            boolean poweredOn,
            String closeBtnId, String closeTooltip,
            String hoveredId, String pressedId
    ) {
        // 1. Drop shadow + chamfered heavy steel outer shell
        s.fillChamferRect(x + 1, y + 1, w, h, 3, 0x48000000);
        s.fillChamferRect(x, y, w, h, 3, TacticalTheme.OUTLINE);
        s.fillChamferRect(x + 1, y + 1, w - 2, h - 2, 2, TacticalTheme.MONITOR_BASE);

        // Machined metallic top/left specular bevel + bottom/right depth shadow
        s.drawHLine(x + 3, y + 1, w - 6, TacticalTheme.MONITOR_HIGHLIGHT);
        s.drawHLine(x + 2, y + 2, w - 4, TacticalTheme.MONITOR_LIGHT);
        s.drawVLine(x + 1, y + 3, h - 6, TacticalTheme.MONITOR_LIGHT);
        s.drawHLine(x + 3, y + h - 2, w - 6, TacticalTheme.MONITOR_DARK);
        s.drawHLine(x + 2, y + h - 3, w - 4, TacticalTheme.MONITOR_SHADOW);
        s.drawVLine(x + w - 2, y + 3, h - 6, TacticalTheme.MONITOR_DARK);
        s.drawVLine(x + w - 3, y + 2, h - 4, TacticalTheme.MONITOR_SHADOW);

        // Subtle inner chassis seam line
        if (w > 40 && h > 40) {
            s.drawRect(x + 4, y + 4, w - 8, h - 8, TacticalTheme.MONITOR_SHADOW);
        }

        // 2. Corner steel mounting brackets + Phillips bolts
        int br = Math.min(14, Math.max(9, Math.min(railX, botRail) + 3));
        drawMonitorCornerPlate(s, x, y, br, true, true);
        drawMonitorCornerPlate(s, x + w - br, y, br, false, true);
        drawMonitorCornerPlate(s, x, y + h - br, br, true, false);
        drawMonitorCornerPlate(s, x + w - br, y + h - br, br, false, false);

        // 3. Top & bottom horizontal cooling louver slits (centered on wide monitors)
        if (w >= 140 && topRail >= 10) {
            int ventW = Math.min(54, Math.max(24, w / 5));
            int vx = x + (w - ventW) / 2;
            int topVy = y + Math.max(3, (topRail - 5) / 2);
            s.fillRect(vx, topVy, ventW, 2, TacticalTheme.MONITOR_VENT);
            s.drawHLine(vx, topVy + 2, ventW, TacticalTheme.MONITOR_LIGHT);
            if (botRail >= 9) {
                int botVy = y + h - botRail + Math.max(3, (botRail - 4) / 2);
                s.fillRect(vx, botVy, ventW, 2, TacticalTheme.MONITOR_VENT);
                s.drawHLine(vx, botVy + 2, ventW, TacticalTheme.MONITOR_LIGHT);
            }
        }

        // 4. Bottom-right recessed power LED indicator
        if (botRail >= 8 && w >= 60) {
            int ledX = x + w - br - 10;
            int ledY = y + h - Math.max(6, botRail / 2 + 2);
            s.fillRect(ledX, ledY, 6, 4, TacticalTheme.OUTLINE);
            s.fillRect(ledX + 1, ledY + 1, 4, 2, poweredOn ? TacticalTheme.GREEN : 0xFF5A1D1D);
        }

        // 5. Optional top-right hardware close button embedded in the monitor bezel
        if (closeBtnId != null && topRail >= 13) {
            int cw = 15;
            int ch = 10;
            int cx = x + w - br - cw - 2;
            int cy = y + Math.max(2, (topRail - ch) / 2);
            drawHardwareKey(s, closeBtnId, cx, cy, cw, ch, "X", null,
                    TacticalTheme.KeyStyle.CRIMSON, 0,
                    closeBtnId.equals(hoveredId), closeBtnId.equals(pressedId), closeTooltip);
        }

        // 6. Recessed CRT screen well
        int sx = x + railX;
        int sy = y + topRail;
        int sw = Math.max(16, w - railX * 2);
        int sh = Math.max(16, h - topRail - botRail);
        drawScreenWell(s, sx - 2, sy - 2, sw + 4, sh + 4);
        return new Rect(sx, sy, sw, sh);
    }

    /**
     * Draws an industrial container/machine console housing (same monitor steel chassis, corner
     * bolts, olive-phosphor title bar, recessed upper instrument CRT bay, and dark industrial lower
     * inventory tray) — used by generators, industrial machines, battery banks, launchers, and the
     * assembly bench.
     */
    public static void drawContainerChassis(PixelSurface s, int x, int y, int w, int h, int bayBottomOffset) {
        s.fillChamferRect(x, y, w, h, 3, TacticalTheme.OUTLINE);
        s.fillChamferRect(x + 1, y + 1, w - 2, h - 2, 2, TacticalTheme.MONITOR_BASE);

        // Outer metallic bevels
        s.drawHLine(x + 3, y + 1, w - 6, TacticalTheme.MONITOR_HIGHLIGHT);
        s.drawVLine(x + 1, y + 3, h - 6, TacticalTheme.MONITOR_LIGHT);
        s.drawHLine(x + 3, y + h - 2, w - 6, TacticalTheme.MONITOR_DARK);
        s.drawVLine(x + w - 2, y + 3, h - 6, TacticalTheme.MONITOR_DARK);

        // Recessed phosphor title strip inside top header
        s.fillRect(x + 4, y + 2, w - 8, 15, TacticalTheme.SCREEN_HEADER);
        s.drawHLine(x + 4, y + 17, w - 8, TacticalTheme.SCREEN_BORDER_DIM);

        // Recessed upper CRT instrument bay
        int bayY = y + 20;
        int bayH = Math.max(20, bayBottomOffset - 20);
        drawScreenWell(s, x + 5, bayY - 1, w - 10, bayH + 2);
        s.fillRect(x + 6, bayY, w - 12, bayH, TacticalTheme.SCREEN_BG);
        s.drawRect(x + 6, bayY, w - 12, bayH, TacticalTheme.SCREEN_BORDER_DIM);

        // Subtle recessed lower steel deck for player inventory slots
        int invY = y + bayBottomOffset + 3;
        int invH = Math.max(12, h - bayBottomOffset - 8);
        s.fillRect(x + 5, invY, w - 10, invH, TacticalTheme.MONITOR_MID);
        s.drawRect(x + 5, invY, w - 10, invH, TacticalTheme.MONITOR_SHADOW);

        // 4 subtle corner screws (bottom corners + tiny top corner rivets)
        drawScrew(s, x + 2, y + h - 7);
        drawScrew(s, x + w - 7, y + h - 7);
    }

    private static void drawMonitorCornerPlate(PixelSurface s, int x, int y, int sz, boolean left, boolean top) {
        for (int dy = 0; dy < sz; dy++) {
            for (int dx = 0; dx < sz; dx++) {
                int lx = left ? dx : (sz - 1 - dx);
                int ly = top ? dy : (sz - 1 - dy);
                if (lx + ly < 3) {
                    continue;
                }
                if (lx >= sz - 2 && ly >= sz - 2) {
                    continue;
                }
                boolean edge = (lx == 0) || (ly == 0) || (lx + ly == 3)
                        || (lx == sz - 1) || (ly == sz - 1);
                int col;
                if (edge) {
                    col = TacticalTheme.OUTLINE;
                } else if ((top && ly == 1) || (left && lx == 1)) {
                    col = TacticalTheme.BUMPER_HIGHLIGHT;
                } else if (lx == sz - 2 || ly == sz - 2) {
                    col = TacticalTheme.BUMPER_SHADOW;
                } else {
                    col = TacticalTheme.BUMPER_BASE;
                }
                s.setPixel(x + dx, y + dy, col);
            }
        }
        int scX = left ? x + 3 : x + sz - 8;
        int scY = top ? y + 3 : y + sz - 8;
        drawScrew(s, scX, scY);
    }

    // -------------------------------------------------------------------------
    // 3. Handheld Rugged VHF Radio Chassis
    // -------------------------------------------------------------------------

    /**
     * Draws the ruggedized handheld olive-drab VHF radio chassis (rounded chamfered body,
     * 6 recessed screws, ribbed side grips, left-edge PTT paddle, recessed LCD well, speaker
     * grille, and embedded top-right hardware window buttons).
     */
    public static void drawRadioBody(
            PixelSurface s,
            int bx, int by, int bw, int bh,
            boolean focused,
            boolean pttHeld, boolean pttHovered,
            String minBtnId, String minBtnLabel, String minTooltip,
            String closeBtnId, String closeTooltip,
            String hoveredId, String pressedId
    ) {
        // 1. Left-edge tactile ribbed PTT paddle (overhanging left of bx)
        int pttX = Math.max(0, bx - 5);
        int pttY = by + 28;
        int pttW = bx - pttX + 1;
        int pttH = 38;
        if (pttW >= 3) {
            int pttFill = pttHeld ? 0xFFD23838 : pttHovered ? 0xFF6B3630 : 0xFF3E2926;
            int pttHi = pttHeld ? 0xFFFF6E6E : pttHovered ? 0xFF944C44 : 0xFF5C3E39;
            s.fillChamferRect(pttX, pttY, pttW + 1, pttH, 1, TacticalTheme.OUTLINE);
            s.fillRect(pttX + 1, pttY + 1, pttW - 1, pttH - 2, pttFill);
            s.drawVLine(pttX + 1, pttY + 1, pttH - 2, pttHi);
            for (int ry = pttY + 5; ry < pttY + pttH - 4; ry += 5) {
                s.drawHLine(pttX + 1, ry, Math.max(1, pttW - 1), 0x77000000);
            }
            s.registerHit("radio:ptt", pttX, pttY, pttW, pttH,
                    "Push-To-Talk Paddle\nHold to transmit voice (or hold PTT key)");
        }

        // 2. Main olive-drab rugged polymer/metal handset shell
        s.fillChamferRect(bx + 1, by + 1, bw, bh, 4, 0x44000000);
        s.fillChamferRect(bx, by, bw, bh, 4, TacticalTheme.OUTLINE);
        s.fillChamferRect(bx + 1, by + 1, bw - 2, bh - 2, 3,
                focused ? TacticalTheme.OLIVE_BASE : TacticalTheme.OLIVE_MID);

        // Outer metallic bevels
        s.drawHLine(bx + 4, by + 1, bw - 8, TacticalTheme.OLIVE_HIGHLIGHT);
        s.drawHLine(bx + 3, by + 2, bw - 6, TacticalTheme.OLIVE_LIGHT);
        s.drawVLine(bx + 1, by + 4, bh - 8, TacticalTheme.OLIVE_LIGHT);
        s.drawHLine(bx + 4, by + bh - 2, bw - 8, TacticalTheme.OLIVE_DARK);
        s.drawHLine(bx + 3, by + bh - 3, bw - 6, TacticalTheme.OLIVE_SHADOW);
        s.drawVLine(bx + bw - 2, by + 4, bh - 8, TacticalTheme.OLIVE_DARK);
        s.drawVLine(bx + bw - 3, by + 4, bh - 8, TacticalTheme.OLIVE_SHADOW);

        // Recessed inner grip waist & ribbed rubber side pads on lower keypad half
        int gripTop = by + 104;
        int gripH = Math.max(32, bh - 122);
        drawSideGripPad(s, bx, gripTop, 4, gripH, true);
        drawSideGripPad(s, bx + bw - 4, gripTop, 4, gripH, false);

        // 6 recessed Phillips screws (top-left, mid-left, mid-right, bottom-left, bottom-right)
        drawScrew(s, bx + 6, by + 6);
        drawScrew(s, bx + 6, by + 95);
        drawScrew(s, bx + bw - 11, by + 95);
        drawScrew(s, bx + 6, by + bh - 11);
        drawScrew(s, bx + bw - 11, by + bh - 11);

        // Top-right hardware window buttons ([-] / [<<] slate blue, [X] crimson red)
        int ctrlY = by + 3;
        int ctrlH = 11;
        int rx = bx + bw - 6;
        if (closeBtnId != null) {
            int cw = 15;
            rx -= cw;
            drawHardwareKey(s, closeBtnId, rx, ctrlY, cw, ctrlH, "X", null,
                    TacticalTheme.KeyStyle.CRIMSON, 0,
                    closeBtnId.equals(hoveredId), closeBtnId.equals(pressedId), closeTooltip);
            rx -= 3;
        }
        if (minBtnId != null && minBtnLabel != null) {
            int mw = Math.max(17, PixelFont.measure(minBtnLabel, 1) + 6);
            rx -= mw;
            drawHardwareKey(s, minBtnId, rx, ctrlY, mw, ctrlH, minBtnLabel, null,
                    TacticalTheme.KeyStyle.SLATE_BLUE, 0,
                    minBtnId.equals(hoveredId), minBtnId.equals(pressedId), minTooltip);
        }
    }

    /** Draws a recessed 3-slit horizontal acoustic speaker grille. */
    public static void drawSpeakerGrille(PixelSurface s, int x, int y, int w, int rows) {
        for (int i = 0; i < rows; i++) {
            int gy = y + i * 4;
            s.fillRect(x, gy, w, 2, TacticalTheme.OUTLINE);
            s.drawHLine(x + 1, gy + 2, w - 2, TacticalTheme.OLIVE_LIGHT);
        }
    }

    // -------------------------------------------------------------------------
    // 4. Tactile 3D Pixel-Art Physical Hardware Buttons
    // -------------------------------------------------------------------------

    /**
     * Draws a raised tactile 3D pixel-art hardware button (drop shadow, 1px dark outline,
     * top/left specular highlight bevel, bottom/right shadow bevel, hover brighten, 1px press
     * depression, and optional LED backlit outer glow halo).
     */
    public static void drawHardwareKey(
            PixelSurface s,
            String id,
            int x, int y, int w, int h,
            String label,
            String subLabel,
            TacticalTheme.KeyStyle style,
            int fgOverride,
            boolean hovered,
            boolean pressed,
            String tooltip
    ) {
        if (w < 6 || h < 6) {
            return;
        }
        // Optional subtle backlit glow halo around illuminated keys (e.g. active PWR / active channel)
        if (style.glowArgb != 0) {
            s.fillRect(x - 1, y - 1, w + 2, h + 2, style.glowArgb);
        }

        // Bottom contact drop shadow
        if (!pressed) {
            s.drawHLine(x + 1, y + h, w - 2, TacticalTheme.DROP_SHADOW);
        }

        int delta = hovered ? 18 : 0;
        int face = TacticalTheme.adjustBrightness(style.face, pressed ? -12 : delta);
        int hi = TacticalTheme.adjustBrightness(style.highlight, pressed ? -16 : delta);
        int sh = TacticalTheme.adjustBrightness(style.shadow, pressed ? -8 : delta);
        int fg = fgOverride != 0 ? fgOverride : style.defaultFg;
        if (hovered && fgOverride == 0) {
            fg = TacticalTheme.WHITE;
        }

        // Chamfered 1px dark keycap outline
        s.fillChamferRect(x, y, w, h, 1, style.outline);
        // Keycap body
        s.fillRect(x + 1, y + 1, w - 2, h - 2, face);

        if (pressed) {
            // Inverted bevel when physically depressed
            s.drawHLine(x + 1, y + 1, w - 2, sh);
            s.drawVLine(x + 1, y + 1, h - 2, sh);
            s.drawHLine(x + 1, y + h - 2, w - 2, hi);
            s.drawVLine(x + w - 2, y + 1, h - 2, hi);
        } else {
            // Crisp top/left specular bevel + bottom/right depth shadow
            s.drawHLine(x + 1, y + 1, w - 2, hi);
            s.drawVLine(x + 1, y + 1, h - 3, TacticalTheme.adjustBrightness(hi, -14));
            s.drawHLine(x + 1, y + h - 2, w - 2, sh);
            s.drawVLine(x + w - 2, y + 2, h - 3, sh);
        }

        int pressShift = pressed ? 1 : 0;
        if (label != null && !label.isEmpty()) {
            if (subLabel != null && !subLabel.isEmpty() && h >= 18) {
                int totalTextH = PixelFont.GLYPH_H + 1 + PixelFont.MICRO_H;
                int ty = y + (h - totalTextH) / 2 + pressShift;
                s.drawCenteredText(x + w / 2, ty, label, fg, 1);
                int subCol = (style == TacticalTheme.KeyStyle.GREEN_LIT)
                        ? 0xFF8BE8A4
                        : (style == TacticalTheme.KeyStyle.SLATE_BLUE) ? 0xFF7CC0DA : TacticalTheme.MUTED;
                s.drawCenteredMicroText(x + w / 2, ty + PixelFont.GLYPH_H + 1, subLabel, subCol);
            } else {
                int ty = y + (h - PixelFont.GLYPH_H) / 2 + pressShift;
                String fit = PixelFont.truncate(label, w - 4, 1);
                s.drawCenteredText(x + w / 2, ty, fit, fg, 1);
            }
        }

        if (id != null) {
            s.registerHit(id, x, y, w, h, tooltip);
        }
    }

    // -------------------------------------------------------------------------
    // 5. Classic Mobile Signal Strength Bars & Red Mobile Offline Icon
    // -------------------------------------------------------------------------

    /**
     * Width in pixels of {@link #drawSignalIcon} for a given {@code barCount} (5 -> 19px, 4 -> 15px).
     */
    public static int signalIconWidth(int barCount) {
        return Math.max(4, barCount) * 4 - 1;
    }

    /**
     * Draws a classic stepped mobile signal strength icon (4 or 5 vertical ascending bars):
     * <ul>
     *   <li><b>Online &amp; strong</b> ({@code >= 50%}): green lit bars</li>
     *   <li><b>Online &amp; weak</b> ({@code 8..49%}): amber lit bars</li>
     *   <li><b>Offline or jammed</b> ({@code < 8%} or {@code jammed == true}): classic mobile
     *       offline icon in red — dim signal bars crossed by a crisp diagonal red slash and
     *       small red cross badge, instantly readable without any {@code %} or {@code BUF} text.</li>
     * </ul>
     *
     * @param rightX right-aligned X anchor (icon ends at {@code rightX - 1})
     * @param baseY  bottom baseline Y (tallest bar rises upward by {@code heightPx})
     * @param heightPx total icon height in pixels (typically 8 for compact minimap, 10 for radio/tablet)
     * @param barCount 4 or 5 bars
     */
    public static void drawSignalIcon(
            PixelSurface s,
            int rightX,
            int baseY,
            int heightPx,
            int barCount,
            int signalPercent,
            boolean jammed
    ) {
        int bars = Math.max(4, Math.min(5, barCount));
        int totalW = signalIconWidth(bars);
        int startX = rightX - totalW;
        int maxH = Math.max(6, heightPx);
        boolean offline = jammed || signalPercent < 8;

        int litBars = 0;
        if (!offline) {
            if (bars == 5) {
                litBars = signalPercent >= 82 ? 5
                        : signalPercent >= 62 ? 4
                        : signalPercent >= 40 ? 3
                        : signalPercent >= 20 ? 2 : 1;
            } else {
                litBars = signalPercent >= 75 ? 4
                        : signalPercent >= 48 ? 3
                        : signalPercent >= 22 ? 2 : 1;
            }
        }

        int litCol = signalPercent >= 50 ? TacticalTheme.GREEN : TacticalTheme.AMBER;
        int dimCol = offline ? 0xFF3A1A1A : 0xFF1A3328;

        for (int i = 0; i < bars; i++) {
            int bh = Math.max(2, (int) Math.round(((i + 1) / (double) bars) * maxH));
            int bx = startX + i * 4;
            int by = baseY - bh;
            int col = (!offline && i < litBars) ? litCol : dimCol;
            s.fillRect(bx, by, 3, bh, col);
            if (!offline && i < litBars && bh >= 3) {
                // Crisp 1px top cap highlight on lit bars
                s.drawHLine(bx, by, 3, TacticalTheme.adjustBrightness(col, 32));
            }
        }

        if (offline) {
            // Classic red mobile offline icon: bold perpendicular top-left -> bottom-right red slash
            // with dark halo crossing the dim bars, plus a crisp small red 'x' badge at upper-left
            int topY = baseY - maxH;
            int sx0 = startX + 2;
            int sx1 = rightX - 2;
            // Subtle dark halo behind slash for instant legibility
            s.drawLine(sx0, topY + 1, sx1 - 1, baseY, 0xCC0A0F0D);
            s.drawLine(sx0 + 2, topY, sx1, baseY - 2, 0xCC0A0F0D);
            // Crisp 2px bold red diagonal slash (top-left to bottom-right)
            s.drawLine(sx0, topY, sx1 - 1, baseY - 1, TacticalTheme.RED);
            s.drawLine(sx0 + 1, topY, sx1, baseY - 1, TacticalTheme.RED);
        }
    }

    // -------------------------------------------------------------------------
    // 6. Recessed Screen Well, Bumpers, Screws, Grips & Edge Tabs
    // -------------------------------------------------------------------------

    /** Draws a deeply recessed dark bezel well for CRT/LCD screens. */
    public static void drawScreenWell(PixelSurface s, int x, int y, int w, int h) {
        s.drawRect(x, y, w, h, TacticalTheme.WELL_OUTER);
        s.drawHLine(x + 1, y + h - 1, w - 1, TacticalTheme.WELL_CATCHLIGHT);
        s.drawVLine(x + w - 1, y + 1, h - 1, TacticalTheme.WELL_CATCHLIGHT);
        if (w > 4 && h > 4) {
            s.drawRect(x + 1, y + 1, w - 2, h - 2, TacticalTheme.WELL_INNER);
        }
    }

    /** Draws a 5x5 recessed Phillips screw head. */
    public static void drawScrew(PixelSurface s, int x, int y) {
        // Outer recessed ring (chamfered circle)
        s.fillRect(x + 1, y, 3, 5, TacticalTheme.SCREW_RING);
        s.fillRect(x, y + 1, 5, 3, TacticalTheme.SCREW_RING);
        // Metallic cap
        s.fillRect(x + 1, y + 1, 3, 3, TacticalTheme.SCREW_HEAD);
        s.setPixel(x + 1, y + 1, TacticalTheme.SCREW_SHINE);
        // Dark Phillips cross slot
        s.setPixel(x + 2, y + 1, TacticalTheme.SCREW_SLOT);
        s.setPixel(x + 1, y + 2, TacticalTheme.SCREW_SLOT);
        s.setPixel(x + 2, y + 2, TacticalTheme.SCREW_SLOT);
        s.setPixel(x + 3, y + 2, TacticalTheme.SCREW_SLOT);
        s.setPixel(x + 2, y + 3, TacticalTheme.SCREW_SLOT);
    }

    /** Draws a ribbed rubber grip pad embedded into the left or right chassis rail. */
    public static void drawSideGripPad(PixelSurface s, int x, int y, int w, int h, boolean leftSide) {
        s.fillRect(x, y, w, h, TacticalTheme.OUTLINE);
        int innerX = leftSide ? x + 1 : x;
        int innerW = Math.max(1, w - 1);
        s.fillRect(innerX, y + 1, innerW, h - 2, TacticalTheme.RUBBER_BASE);
        for (int gy = y + 3; gy < y + h - 3; gy += 5) {
            s.fillRect(innerX, gy, innerW, 2, TacticalTheme.RUBBER_GROOVE);
            s.drawHLine(innerX, gy + 2, innerW, TacticalTheme.RUBBER_HIGHLIGHT);
        }
    }

    /** Draws a chamfered dark-gunmetal L-shaped corner bumper with a recessed corner screw. */
    private static void drawCornerBumper(PixelSurface s, int x, int y, int bw, int bh,
                                         boolean left, boolean top) {
        int armW = 11;
        int armH = 10;
        for (int dy = 0; dy < bh; dy++) {
            for (int dx = 0; dx < bw; dx++) {
                int lx = left ? dx : (bw - 1 - dx);
                int ly = top ? dy : (bh - 1 - dy);
                // Outside 45-degree outer corner chamfer (radius 6)
                if (lx + ly < 6) {
                    continue;
                }
                // Beefy L-shaped armored bracket with 45-degree inner gusset
                boolean inArm = (lx < armW) || (ly < armH) || (lx + ly < armW + armH - 3);
                if (!inArm) {
                    continue;
                }
                // Detect outer/inner perimeter for 1px crisp dark outline
                boolean outerEdge = (lx == 0) || (ly == 0) || (lx + ly == 6)
                        || (lx == bw - 1 && ly < armH) || (ly == bh - 1 && lx < armW);
                boolean innerEdge = (lx == armW - 1 && ly >= armH - 3)
                        || (ly == armH - 1 && lx >= armW - 3)
                        || (lx + ly == armW + armH - 4 && lx >= armW - 3 && ly >= armH - 3);

                int col;
                if (outerEdge || innerEdge) {
                    col = TacticalTheme.OUTLINE;
                } else if (ly == 1 || lx == 1 || lx + ly == 7) {
                    col = (top || left) ? TacticalTheme.BUMPER_HIGHLIGHT : TacticalTheme.BUMPER_SHADOW;
                } else if (lx == armW - 2 || ly == armH - 2) {
                    col = TacticalTheme.BUMPER_SHADOW;
                } else {
                    col = TacticalTheme.BUMPER_BASE;
                }
                s.setPixel(x + dx, y + dy, col);
            }
        }
        // Seat recessed screw neatly in the armored corner pad
        int scX = left ? x + 5 : x + bw - 10;
        int scY = top ? y + 5 : y + bh - 10;
        drawScrew(s, scX, scY);
    }

    /** Draws a slim compact corner bumper for the thin-bezel minimap tablet. */
    private static void drawMiniCornerBumper(PixelSurface s, int x, int y, int size, int arm,
                                             boolean left, boolean top) {
        int armT = Math.max(3, arm);
        for (int dy = 0; dy < size; dy++) {
            for (int dx = 0; dx < size; dx++) {
                int lx = left ? dx : (size - 1 - dx);
                int ly = top ? dy : (size - 1 - dy);
                if (lx + ly < 2) {
                    continue;
                }
                boolean inArm = (lx < armT) || (ly < armT) || (lx + ly < armT + armT - 1);
                if (!inArm) {
                    continue;
                }
                boolean edge = (lx == 0) || (ly == 0) || (lx + ly == 2)
                        || (lx == size - 1 && ly < armT) || (ly == size - 1 && lx < armT)
                        || (lx == armT - 1 && ly >= armT - 1) || (ly == armT - 1 && lx >= armT - 1);
                int col;
                if (edge) {
                    col = TacticalTheme.OUTLINE;
                } else if ((top && ly == 1) || (left && lx == 1)) {
                    col = TacticalTheme.BUMPER_HIGHLIGHT;
                } else if (lx == armT - 2 || ly == armT - 2) {
                    col = TacticalTheme.BUMPER_SHADOW;
                } else {
                    col = TacticalTheme.BUMPER_BASE;
                }
                s.setPixel(x + dx, y + dy, col);
            }
        }
    }

    /** Draws a crisp auto-clamped military tooltip directly onto a {@link PixelSurface}. */
    public static void drawTooltip(PixelSurface s, int mouseX, int mouseY, String tooltip) {
        if (tooltip == null || tooltip.isBlank()) {
            return;
        }
        String[] lines = tooltip.split("\n");
        int maxW = 0;
        for (String line : lines) {
            maxW = Math.max(maxW, PixelFont.measure(line, 1));
        }
        int padX = 5;
        int padY = 4;
        int lineH = 9;
        int boxW = maxW + padX * 2;
        int boxH = lines.length * lineH + padY * 2 - 2;

        int tx = mouseX + 8;
        int ty = mouseY - boxH - 6;
        if (tx + boxW > s.width() - 3) {
            tx = Math.max(3, mouseX - boxW - 6);
        }
        if (ty < 3) {
            ty = Math.min(s.height() - boxH - 3, mouseY + 12);
        }
        tx = Math.max(3, Math.min(s.width() - boxW - 3, tx));
        ty = Math.max(3, Math.min(s.height() - boxH - 3, ty));

        s.fillRect(tx - 1, ty - 1, boxW + 2, boxH + 2, 0xCC060A08);
        s.fillRect(tx, ty, boxW, boxH, 0xF20C1814);
        s.drawRect(tx, ty, boxW, boxH, TacticalTheme.SCREEN_BORDER);
        for (int i = 0; i < lines.length; i++) {
            s.drawText(tx + padX, ty + padY + i * lineH, lines[i],
                    i == 0 ? TacticalTheme.WHITE : TacticalTheme.MUTED, 1);
        }
    }
}
