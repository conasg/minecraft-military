package com.conasg.modernwarfare.mc.client.ui.tablet;

import com.conasg.modernengineering.mc.client.display.CrtCanvas;
import com.conasg.modernwarfare.core.ui.TacticalUiConfig;
import com.conasg.modernwarfare.mc.client.ui.WorkspaceLayoutPrefs;
import net.minecraft.client.Minecraft;

import static com.conasg.modernengineering.mc.client.display.CrtCanvas.*;

/**
 * Embedded EUD Configuration app ({@code CFG}): controls HUD minimap scale (GUI-scale-independent,
 * matching Xaero's physical-pixel proportions), zoom span, screen corner, chunk grid, coordinates,
 * and visibility — persisted immediately to {@code config/modern_warfare_ui.properties}.
 */
public final class TabletConfigApp implements TabletApp {

    private static final String BTN_MM_VIS = "cfg:mm_vis";
    private static final String BTN_SCALE_DOWN = "cfg:sc_dn";
    private static final String BTN_SCALE_UP = "cfg:sc_up";
    private static final String BTN_ZOOM_DOWN = "cfg:zm_dn";
    private static final String BTN_ZOOM_UP = "cfg:zm_up";
    private static final String BTN_CORNER = "cfg:corner";
    private static final String BTN_TURNS = "cfg:turns";
    private static final String BTN_GRID = "cfg:grid";
    private static final String BTN_COORDS = "cfg:coords";
    private static final String BTN_RESET = "cfg:reset";
    private static final int ROW = 23;

    @Override
    public String id() {
        return "cfg";
    }

    @Override
    public String label() {
        return "CFG";
    }

    @Override
    public int accentColor() {
        return GREEN_MID;
    }

    @Override
    public String tabTooltip() {
        return "EUD & Minimap Configuration\nAdjust minimap scale, zoom, corner & overlays";
    }

    @Override
    public void render(CrtCanvas c, int x, int y, int w, int h, Context ctx) {
        TacticalUiConfig cfg = WorkspaceLayoutPrefs.config();
        Minecraft mc = Minecraft.getInstance();
        int fbW = mc.getWindow() != null ? mc.getWindow().getWidth() : 1920;
        int fbH = mc.getWindow() != null ? mc.getWindow().getHeight() : 1080;
        int guiScale = mc.getWindow() != null ? Math.max(1, mc.getWindow().getGuiScale()) : 2;
        int sw = mc.getWindow() != null ? mc.getWindow().getGuiScaledWidth() : 640;
        int sh = mc.getWindow() != null ? mc.getWindow().getGuiScaledHeight() : 360;
        TacticalUiConfig.MinimapMetrics metrics = cfg.computeMinimapMetrics(fbW, fbH, guiScale, sw, sh);

        int px = x + 10;
        int py = y + 8;
        int pw = w - 20;

        c.fillRect(px, py, pw, h - 16, BG_PANEL);
        c.drawRect(px, py, pw, h - 16, BORDER_DIM);

        int rx = px + 10;
        int rw = pw - 20;
        int ry = py + 8;

        c.drawText(rx, ry, "TACTICAL MINIMAP SETTINGS", GREEN, 1);
        c.drawRightText(rx + rw, ry,
                "LIVE: " + metrics.guiW() + "x" + metrics.guiH() + " GUI (" + metrics.physicalMapPx() + "PX)",
                MUTED, 1);
        ry += 14;
        c.drawHLine(rx, ry, rw, BORDER_DIM);
        ry += 10;

        // 1. Minimap HUD Visibility
        drawRowLabel(c, rx, ry, rw - 86, "MINIMAP HUD OVERLAY", "Show tactical minimap when Tablet is equipped");
        c.button(BTN_MM_VIS, rx + rw - 78, ry, 78, 15,
                cfg.minimapVisible() ? "ENABLED" : "HIDDEN",
                cfg.minimapVisible() ? GREEN : RED, cfg.minimapVisible(), ctx.isHovered(BTN_MM_VIS), 1,
                "Toggle the always-on HUD minimap overlay");
        ry += ROW;

        // 2. Minimap Scale (GUI-scale independent)
        drawRowLabel(c, rx, ry, rw - 118, "MINIMAP SCALE", "Physical size independent of Minecraft GUI scale");
        int ctrlX = rx + rw - 110;
        c.button(BTN_SCALE_DOWN, ctrlX, ry, 22, 15, "-", CYAN, false, ctx.isHovered(BTN_SCALE_DOWN), 1,
                "Decrease minimap scale (-10%)");
        String scLbl = (int) Math.round(cfg.minimapScale() * 100.0) + "%";
        c.fillRect(ctrlX + 25, ry, 60, 15, BG_DARK);
        c.drawRect(ctrlX + 25, ry, 60, 15, BORDER_DIM);
        c.drawCenteredText(ctrlX + 55, ry + 4, scLbl, WHITE, 1);
        c.button(BTN_SCALE_UP, ctrlX + 88, ry, 22, 15, "+", CYAN, false, ctx.isHovered(BTN_SCALE_UP), 1,
                "Increase minimap scale (+10%)");
        ry += ROW;

        // 3. Minimap Zoom (blocks across)
        drawRowLabel(c, rx, ry, rw - 118, "MINIMAP ZOOM SPAN", "Terrain width visible across the minimap");
        c.button(BTN_ZOOM_DOWN, ctrlX, ry, 22, 15, "-", GREEN, false, ctx.isHovered(BTN_ZOOM_DOWN), 1,
                "Zoom minimap in (fewer blocks across)");
        String zmLbl = cfg.minimapZoomBlocks() + "m";
        c.fillRect(ctrlX + 25, ry, 60, 15, BG_DARK);
        c.drawRect(ctrlX + 25, ry, 60, 15, BORDER_DIM);
        c.drawCenteredText(ctrlX + 55, ry + 4, zmLbl, WHITE, 1);
        c.button(BTN_ZOOM_UP, ctrlX + 88, ry, 22, 15, "+", GREEN, false, ctx.isHovered(BTN_ZOOM_UP), 1,
                "Zoom minimap out (more blocks across)");
        ry += ROW;

        // 4. Screen Corner
        drawRowLabel(c, rx, ry, rw - 100, "MINIMAP CORNER", "Screen anchor position for HUD minimap");
        c.button(BTN_CORNER, rx + rw - 92, ry, 92, 15,
                cfg.minimapCorner().label(), CYAN, false, ctx.isHovered(BTN_CORNER), 1,
                "Cycle screen corner (Top-Right / Top-Left / Bot-Right / Bot-Left)");
        ry += ROW;

        // 5. Which way is up
        drawRowLabel(c, rx, ry, rw - 100, "MINIMAP DIRECTION", "What is at the top: the way ahead of you, or north");
        c.button(BTN_TURNS, rx + rw - 92, ry, 92, 15,
                cfg.minimapTurns() ? "AHEAD UP" : "NORTH UP", CYAN, false, ctx.isHovered(BTN_TURNS), 1,
                "Turn the minimap with you, or keep north at the top");
        ry += ROW;

        // 6. Chunk Grid toggle
        drawRowLabel(c, rx, ry, rw - 86, "MINIMAP CHUNK GRID", "Draw 16x16 chunk boundaries on the HUD minimap");
        c.button(BTN_GRID, rx + rw - 78, ry, 78, 15,
                cfg.minimapShowGrid() ? "ON" : "OFF",
                cfg.minimapShowGrid() ? GREEN : MUTED, cfg.minimapShowGrid(), ctx.isHovered(BTN_GRID), 1,
                "Toggle 16x16 chunk gridlines on the minimap");
        ry += ROW;

        // 7. Coordinates readout toggle
        drawRowLabel(c, rx, ry, rw - 86, "MINIMAP COORDINATES", "Show 2D X, Z coordinates bar inside the minimap");
        c.button(BTN_COORDS, rx + rw - 78, ry, 78, 15,
                cfg.minimapShowCoords() ? "ON" : "OFF",
                cfg.minimapShowCoords() ? GREEN : MUTED, cfg.minimapShowCoords(), ctx.isHovered(BTN_COORDS), 1,
                "Toggle 2D X, Z coordinate strip on the minimap");

        // Bottom Reset Defaults button
        int by = py + h - 38;
        c.drawHLine(rx, by - 6, rw, BORDER_DIM);
        c.drawText(rx, by + 3, "CHANGES APPLY IMMEDIATELY AND SAVE AUTOMATICALLY", MUTED, 1);
        c.button(BTN_RESET, rx + rw - 98, by, 98, 15, "RESET DEFAULTS",
                AMBER, false, ctx.isHovered(BTN_RESET), 1,
                "Restore all minimap settings to defaults");
    }

    private static void drawRowLabel(CrtCanvas c, int x, int y, int maxW, String title, String desc) {
        c.drawText(x, y + 1, com.conasg.modernengineering.core.ui.PixelFont.truncate(title, maxW, 1), WHITE, 1);
        c.drawText(x, y + 10, com.conasg.modernengineering.core.ui.PixelFont.truncate(desc, maxW, 1), MUTED, 1);
    }

    @Override
    public boolean handleHit(String hitId, double exactCanvasX, double exactCanvasY, Context ctx) {
        TacticalUiConfig cfg = WorkspaceLayoutPrefs.config();
        boolean changed = switch (hitId) {
            case BTN_MM_VIS -> { cfg.toggleMinimapVisible(); yield true; }
            case BTN_SCALE_DOWN -> { cfg.adjustMinimapScale(-TacticalUiConfig.SCALE_STEP); yield true; }
            case BTN_SCALE_UP -> { cfg.adjustMinimapScale(TacticalUiConfig.SCALE_STEP); yield true; }
            case BTN_ZOOM_DOWN -> { cfg.stepMinimapZoom(-1); yield true; }
            case BTN_ZOOM_UP -> { cfg.stepMinimapZoom(1); yield true; }
            case BTN_CORNER -> { cfg.cycleMinimapCorner(); yield true; }
            case BTN_TURNS -> { cfg.toggleMinimapTurns(); yield true; }
            case BTN_GRID -> { cfg.toggleMinimapShowGrid(); yield true; }
            case BTN_COORDS -> { cfg.toggleMinimapShowCoords(); yield true; }
            case BTN_RESET -> { cfg.resetDefaults(); yield true; }
            default -> false;
        };
        if (changed) {
            WorkspaceLayoutPrefs.save();
        }
        return changed;
    }
}
