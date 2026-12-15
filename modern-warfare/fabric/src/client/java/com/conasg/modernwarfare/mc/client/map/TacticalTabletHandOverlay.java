package com.conasg.modernwarfare.mc.client.map;

import com.conasg.modernengineering.mc.client.display.CrtCanvas;
import com.conasg.modernwarfare.core.ui.TacticalUiConfig;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.modernwarfare.mc.client.ClientTeamState;
import com.conasg.modernwarfare.mc.client.FpvController;
import com.conasg.modernwarfare.mc.client.ui.WorkspaceLayoutPrefs;
import com.conasg.modernwarfare.mc.map.MapOverlayPayload;
import com.conasg.modernwarfare.mc.map.TacticalTabletItem;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Player;

import static com.conasg.modernengineering.mc.client.display.CrtCanvas.*;

/**
 * Compact military CRT tactical minimap overlay rendered whenever the player has a
 * {@link TacticalTabletItem} equipped in their dedicated Tablet slot (or held in hand).
 *
 * <p>Uses framebuffer-proportional scaling ({@link TacticalUiConfig#computeMinimapMetrics}) so it
 * scales properly across 720p/1080p/1440p/Retina displays regardless of Minecraft's GUI scale,
 * resizes its internal {@link CrtCanvas} dynamically to lock 1 canvas pixel to an integer physical
 * pixel multiple (eliminating gridline shimmer), and uses the shared {@link TacticalMapRenderer}.
 */
public final class TacticalTabletHandOverlay {

    private static final long REDRAW_INTERVAL_MS = 60L; // ~16 Hz crisp follow

    private static DynamicTexture texture;
    private static Identifier textureId;
    private static CrtCanvas canvas;
    private static int texW;
    private static int texH;
    private static long lastDrawMs;
    private static int lastMapRev = -1;

    private TacticalTabletHandOverlay() {
    }

    public static void clear() {
        if (texture != null) {
            texture.close();
            texture = null;
            canvas = null;
        }
        texW = 0;
        texH = 0;
        lastDrawMs = 0L;
        lastMapRev = -1;
    }

    public static void renderIfHeld(GuiGraphicsExtractor g) {
        TacticalUiConfig cfg = WorkspaceLayoutPrefs.config();
        if (!cfg.minimapVisible()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        Player player = mc.player;
        if (player == null || mc.level == null || mc.gui.screen() != null || FpvController.active()) {
            return;
        }
        boolean slotted = TacticalTabletItem.hasEquippedTablet(player);
        boolean held = !slotted && (player.getMainHandItem().getItem() instanceof TacticalTabletItem
                || player.getOffhandItem().getItem() instanceof TacticalTabletItem);
        if (!slotted && !held) {
            return;
        }

        var win = mc.getWindow();
        int sw = win.getGuiScaledWidth();
        int sh = win.getGuiScaledHeight();
        TacticalUiConfig.MinimapMetrics m = cfg.computeMinimapMetrics(
                win.getWidth(), win.getHeight(), Math.max(1, win.getGuiScale()), sw, sh);

        boolean resized = ensureSurface(mc, m.canvasTotalW(), m.canvasTotalH());
        long now = System.currentTimeMillis();
        int curRev = ClientMapStore.revision();
        if (resized || curRev != lastMapRev || (now - lastDrawMs) >= REDRAW_INTERVAL_MS) {
            lastDrawMs = now;
            lastMapRev = curRev;
            redrawMiniMap(mc, player, cfg, m);
            canvas.flushToImage();
            texture.upload();
        }

        int drawW = m.guiW();
        int drawH = m.guiH();
        int pad = 2;
        int margin = 6;
        int x;
        int y;
        switch (cfg.minimapCorner()) {
            case TOP_LEFT -> { x = margin; y = margin; }
            case BOTTOM_RIGHT -> { x = sw - drawW - margin; y = sh - drawH - margin; }
            case BOTTOM_LEFT -> { x = margin; y = sh - drawH - margin; }
            default -> { x = sw - drawW - margin; y = margin; }
        }

        // Cohesive dark military EUD minimap bezel (matching our original CRT look, properly scaled)
        g.fill(x - pad, y - pad, x + drawW + pad, y + drawH + pad, 0xDD121A16);
        g.fill(x - pad, y - pad, x + drawW + pad, y - pad + 1, 0xFF3A5244);
        g.fill(x - pad, y + drawH + pad - 1, x + drawW + pad, y + drawH + pad, 0xFF0A0F0C);
        g.fill(x - pad, y - pad, x - pad + 1, y + drawH + pad, 0xFF3A5244);
        g.fill(x + drawW + pad - 1, y - pad, x + drawW + pad, y + drawH + pad, 0xFF0A0F0C);

        g.blit(RenderPipelines.GUI_TEXTURED, textureId,
                x, y, 0f, 0f, drawW, drawH, texW, texH, texW, texH);
    }

    private static boolean ensureSurface(Minecraft mc, int wantW, int wantH) {
        if (texture != null && texW == wantW && texH == wantH) {
            return false;
        }
        if (texture != null) {
            texture.close();
        }
        texW = wantW;
        texH = wantH;
        NativeImage img = new NativeImage(texW, texH, false);
        texture = new DynamicTexture(() -> "mw_tablet_minimap", img);
        textureId = ModernWarfare.id("dynamic/tablet_minimap");
        mc.getTextureManager().register(textureId, texture);
        canvas = new CrtCanvas(img);
        return true;
    }

    private static void redrawMiniMap(Minecraft mc, Player player, TacticalUiConfig cfg,
                                      TacticalUiConfig.MinimapMetrics m) {
        CrtCanvas c = canvas;
        int w = m.canvasTotalW();
        int h = m.canvasTotalH();
        c.beginFrame(BG_DARK);
        c.drawRect(0, 0, w, h, BORDER_DIM);

        String teamId = ClientTeamState.teamId();
        String dimId = mc.level.dimension().identifier().toString();
        long gameTick = mc.level.getGameTime();
        MapOverlayPayload ov = ClientMapStore.overlay(teamId, dimId);

        // Top slim CRT telemetry strip inside the bezel
        c.fillRect(1, 1, w - 2, 11, BG_HEADER);
        c.drawHLine(1, 12, w - 2, BORDER_DIM);
        int sig = ov != null ? ov.selfSignalPercent() : 0;
        boolean jam = ov != null && ov.selfJamDominated();
        int buf = ov != null ? ov.selfBufferedTiles() : 0;
        String sigText = jam ? "JAM"
                : sig >= 8 ? ("SIG " + sig + "%")
                : buf > 0 ? ("BUF " + buf) : "CACHE";
        int sigCol = jam ? RED : sig >= 45 ? GREEN : sig >= 8 ? AMBER : (buf > 0 ? AMBER : RED);
        c.drawText(3, 3, sigText, sigCol, 1);
        c.drawRightText(w - 3, 3, TacticalTabletScreen.RadioChannelBridge.activeChannelLabel(), CYAN, 1);

        // Square live recon map (pixel-snapped camera center & exact integer chunk stride -> zero shimmer!)
        int mx = 2;
        int my = 13;
        int mapSz = m.canvasMapSize();
        // Snap pxPerBlock cleanly so chunk width is an exact integer pixel count (eliminates gridline shimmer!)
        double rawChunkPx = (mapSz * 16.0) / Math.max(32.0, cfg.minimapZoomBlocks());
        int snappedChunkPx = Math.max(6, (int) Math.round(rawChunkPx));
        double pxPerBlock = snappedChunkPx / 16.0;
        double snappedCenterX = Math.round(player.getX() * pxPerBlock) / pxPerBlock;
        double snappedCenterZ = Math.round(player.getZ() * pxPerBlock) / pxPerBlock;

        c.setClip(mx + 1, my + 1, mapSz - 2, mapSz - 2);
        var view = new TacticalMapRenderer.ViewParams(
                mx, my, mapSz, mapSz,
                snappedCenterX, snappedCenterZ,
                pxPerBlock, 0,
                teamId, dimId, gameTick,
                cfg.minimapShowGrid(), false, true, true,
                null, false);
        TacticalMapRenderer.renderBaseAndOverlays(c, view, gameTick);

        // Subtle cardinal N/S/E/W ticks
        int midX = mx + mapSz / 2;
        int midY = my + mapSz / 2;
        c.fillRect(midX - 4, my + 1, 9, 8, 0xAA08110C);
        c.drawText(midX - 2, my + 2, "N", RED, 1);
        c.drawText(midX - 2, my + mapSz - 8, "S", MUTED, 1);
        c.drawText(mx + 2, midY - 3, "W", MUTED, 1);
        c.drawText(mx + mapSz - 7, midY - 3, "E", MUTED, 1);

        // Self heading marker at center
        c.drawCircle(midX, midY, 3, GREEN);
        double rad = Math.toRadians(player.getYRot());
        c.drawLine(midX, midY,
                midX + (int) Math.round(-Math.sin(rad) * 6.0),
                midY + (int) Math.round(Math.cos(rad) * 6.0), WHITE);
        c.clearClip();
        c.drawRect(mx, my, mapSz, mapSz, BORDER_DIM);

        // Bottom slim 2D coordinates strip inside the bezel (X, Z only — no Y altitude!)
        if (cfg.minimapShowCoords()) {
            int fy = my + mapSz + 1;
            c.fillRect(1, fy, w - 2, h - fy - 1, BG_HEADER);
            c.drawText(3, fy + 2,
                    (int) Math.floor(player.getX()) + ", " + (int) Math.floor(player.getZ()),
                    GREEN_MID, 1);
            c.drawRightText(w - 3, fy + 2, "[TAB]", MUTED, 1);
        }
    }
}
