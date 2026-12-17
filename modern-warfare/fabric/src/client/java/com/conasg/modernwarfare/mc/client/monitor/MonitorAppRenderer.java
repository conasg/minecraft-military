package com.conasg.modernwarfare.mc.client.monitor;

import com.conasg.modernengineering.api.DimensionInterference;
import com.conasg.modernengineering.mc.client.display.CrtCanvas;
import com.conasg.modernengineering.mc.client.display.WallDisplayCache;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.modernwarfare.mc.PanelBlockEntity;
import net.minecraft.client.Minecraft;

import java.util.List;

import static com.conasg.modernengineering.mc.client.display.CrtCanvas.*;

/**
 * Shared frame chrome and app dispatcher for dedicated tactical wall monitors
 * (Air Defence, Strike Fire Control, and UAV Operations), backed by Modern Engineering's
 * {@link WallDisplayCache} and {@link CrtCanvas}.
 */
public final class MonitorAppRenderer {

    public static final WallDisplayCache<PanelBlockEntity, MonitorViewState> CACHE =
            new WallDisplayCache<>(
                    ModernWarfare.MOD_ID,
                    "monitor",
                    100L,
                    10_000L,
                    240,
                    256,
                    960,
                    640,
                    MonitorViewState::new,
                    s -> s.localFocused,
                    MonitorAppRenderer::render
            );

    private MonitorAppRenderer() {
    }

    public static void render(CrtCanvas c, PanelBlockEntity panel, MonitorViewState state, double gameTime) {
        int w = c.width();
        int h = c.height();
        if (panel.isEmpDisabled()) {
            c.drawEmpBlackout("NO SIGNAL");
            return;
        }
        if (!panel.isScreenPowered()) {
            c.drawPowerBlackout();
            return;
        }
        if (DimensionInterference.isScrambled(panel.getLevel())) {
            c.drawScrambledStatic(DimensionInterference.SHORT_TAG,
                    DimensionInterference.detailWarning(panel.getLevel()));
            return;
        }
        c.beginFrame(BG_DARK);

        // Clean outer CRT frame with full-bleed tactical workspace
        c.drawRect(0, 0, w, h, BORDER_DIM);

        int bodyX = 4;
        int bodyY = 4;
        int bodyW = w - 8;
        int bodyH = h - 8;
        switch (panel.mode()) {
            case RADAR -> RadarMonitorApp.render(c, panel, state, bodyX, bodyY, bodyW, bodyH, gameTime);
            case STRIKE -> StrikeMonitorApp.render(c, panel, state, bodyX, bodyY, bodyW, bodyH, gameTime);
            case UAV -> UavMonitorApp.render(c, panel, state, bodyX, bodyY, bodyW, bodyH, gameTime);
        }

        // Retro CRT scanlines
        c.applyScanlines();

        // Live remote operator cursors visible both to room spectators and to co-operators in Focus Mode
        List<MonitorPresenceTracker.Presence> presences = MonitorPresenceTracker.activeAt(panel.getBlockPos());
        if (!presences.isEmpty()) {
            Minecraft mc = Minecraft.getInstance();
            String localName = (state.localFocused && mc.player != null) ? mc.player.getName().getString() : null;
            for (MonitorPresenceTracker.Presence presence : presences) {
                if (localName != null && localName.equals(presence.operatorName())) {
                    continue; // Don't double-draw our own cursor while locally focused
                }
                c.drawOperatorCursor(presence.nx(), presence.ny(), presence.operatorName());
            }
        }
    }

    public static boolean handleClick(PanelBlockEntity panel, MonitorViewState state,
                                      int canvasX, int canvasY, CrtCanvas canvas,
                                      Runnable closeFocusScreen) {
        if (panel.isEmpDisabled() || !panel.isScreenPowered()
                || DimensionInterference.isScrambled(panel.getLevel())) {
            return false;
        }
        String hitId = canvas.hitTest(canvasX, canvasY);
        if (hitId == null) {
            state.focusedCoord = -1;
            return false;
        }
        return switch (panel.mode()) {
            case RADAR -> RadarMonitorApp.handleClick(panel, state, hitId);
            case STRIKE -> StrikeMonitorApp.handleClick(panel, state, hitId);
            case UAV -> UavMonitorApp.handleClick(panel, state, hitId, closeFocusScreen);
        };
    }
}
