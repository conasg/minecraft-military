package com.conasg.modernwarfare.mc.client.map;

import com.conasg.modernengineering.api.DimensionInterference;
import com.conasg.modernengineering.core.ui.PixelFont;
import com.conasg.modernengineering.core.ui.TacticalChrome;
import com.conasg.modernengineering.mc.client.display.CrtCanvas;
import com.conasg.modernwarfare.core.ui.TacticalUiConfig;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.modernwarfare.mc.client.ClientTeamState;
import com.conasg.modernwarfare.mc.client.FpvController;
import com.conasg.modernwarfare.mc.client.ModernWarfareClient;
import com.conasg.modernwarfare.mc.client.ui.RadioChannelBridge;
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
 * Compact thin-bezel ruggedized military tablet HUD minimap rendered whenever the player has a
 * {@link TacticalTabletItem} equipped in their dedicated Tablet slot.
 *
 * <p>Uses {@link TacticalChrome#drawMiniTabletChassis} (slim olive-drab bezel + mini gunmetal
 * corner bumpers + recessed screen well), framebuffer-proportional scaling via
 * {@link TacticalUiConfig#computeMinimapMetrics}, classic stepped mobile signal bars / red offline
 * icon on the top screen bar, 2D coordinates on the bottom screen bar, and exact integer pixel
 * snapping to eliminate gridline shimmer.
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
            if (textureId != null) {
                Minecraft.getInstance().getTextureManager().release(textureId);
            }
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
        if (!TacticalTabletItem.hasEquippedTablet(player)) {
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
        int margin = 5;
        int x;
        int y;
        switch (cfg.minimapCorner()) {
            case TOP_LEFT -> { x = margin; y = margin; }
            case BOTTOM_RIGHT -> { x = sw - drawW - margin; y = sh - drawH - margin; }
            case BOTTOM_LEFT -> { x = margin; y = sh - drawH - margin; }
            default -> { x = sw - drawW - margin; y = margin; }
        }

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
        c.beginFrame(0x00000000);

        // 1. Compact thin-bezel rugged olive tablet chassis with mini corner bumpers
        TacticalChrome.Rect scr = TacticalChrome.drawMiniTabletChassis(
                c, 0, 0, w, h, TacticalUiConfig.MINIMAP_BEZEL_PX);
        int sx = scr.x();
        int sy = scr.y();
        int sw = scr.w();
        int sh = scr.h();

        c.fillRect(sx, sy, sw, sh, BG_DARK);

        if (DimensionInterference.isScrambled(mc.level)) {
            c.drawScrambledStatic(sx, sy, sw, sh,
                    DimensionInterference.SHORT_TAG,
                    DimensionInterference.detailWarning(mc.level),
                    System.currentTimeMillis());
            return;
        }

        String teamId = ClientTeamState.teamId();
        String dimId = mc.level.dimension().identifier().toString();
        long gameTick = mc.level.getGameTime();
        MapOverlayPayload ov = ClientMapStore.overlay(teamId, dimId);

        // 2. Top Screen Bar: Channel (left) + Classic Mobile Signal Bars / Red Offline Icon (right)
        int topH = TacticalUiConfig.MINIMAP_TOP_BAR_H;
        c.fillRect(sx, sy, sw, topH, BG_HEADER);
        c.drawHLine(sx, sy + topH, sw, BORDER_DIM);

        int sig = ov != null ? ov.selfSignalPercent() : 0;
        boolean jam = ov != null && ov.selfJamDominated();
        int bars = sw >= 100 ? 5 : 4;
        int sigW = TacticalChrome.signalIconWidth(bars);
        TacticalChrome.drawSignalIcon(c, sx + sw - 3, sy + topH - 2, 8, bars, sig, jam);

        String chLabel = RadioChannelBridge.activeChannelLabel();
        int maxChW = sw - sigW - 10;
        c.drawText(sx + 3, sy + 2, PixelFont.truncate(chLabel, maxChW, 1), CYAN, 1);

        // 3. Square Live Recon Map (pixel-snapped camera center & exact integer chunk stride -> zero shimmer!)
        int mx = sx;
        int my = sy + topH + 1;
        int mapSz = m.canvasMapSize();
        double rawChunkPx = (mapSz * 16.0) / Math.max(32.0, cfg.minimapZoomBlocks());
        int snappedChunkPx = Math.max(6, (int) Math.round(rawChunkPx));
        double pxPerBlock = snappedChunkPx / 16.0;
        double snappedCenterX = Math.round(player.getX() * pxPerBlock) / pxPerBlock;
        double snappedCenterZ = Math.round(player.getZ() * pxPerBlock) / pxPerBlock;

        c.setClip(mx, my, mapSz, mapSz);
        var view = new TacticalMapRenderer.ViewParams(
                mx, my, mapSz, mapSz,
                snappedCenterX, snappedCenterZ,
                pxPerBlock, 0,
                teamId, dimId, gameTick,
                cfg.minimapShowGrid(), false, true, true,
                null, false);
        TacticalMapRenderer.renderBaseAndOverlays(c, view, (double) gameTick);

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

        // 4. Bottom Screen Bar: 2D Coordinates (left) + [TAB] hint (right)
        if (cfg.minimapShowCoords()) {
            int fy = my + mapSz;
            c.drawHLine(sx, fy, sw, BORDER_DIM);
            c.fillRect(sx, fy + 1, sw, Math.max(0, sy + sh - (fy + 1)), BG_HEADER);
            String coords = (int) Math.floor(player.getX()) + ", " + (int) Math.floor(player.getZ());
            String keyTag = "[" + ModernWarfareClient.TACTICAL_WORKSPACE_KEY
                    .getTranslatedKeyMessage().getString().toUpperCase(java.util.Locale.ROOT) + "]";
            int tabW = PixelFont.measure(keyTag, 1) + 6;
            c.drawText(sx + 3, fy + 3, PixelFont.truncate(coords, sw - tabW - 4, 1), GREEN_MID, 1);
            if (sw >= 90) {
                c.drawRightText(sx + sw - 3, fy + 3, keyTag, MUTED, 1);
            }
        }

        c.applyScanlines(sx, sy, sw, sh);
    }
}
