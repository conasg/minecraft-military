package com.conasg.modernwarfare.mc.client.monitor;

import com.conasg.modernengineering.mc.client.display.CrtCanvas;
import com.conasg.modernengineering.mc.client.display.CrtPixelFont;
import com.conasg.modernwarfare.mc.DroneType;
import com.conasg.modernwarfare.mc.PanelBlockEntity;
import com.conasg.modernwarfare.mc.monitor.DroneTrack;
import com.conasg.modernwarfare.mc.network.MonitorActionPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.core.BlockPos;

import java.util.List;

import static com.conasg.modernengineering.mc.client.display.CrtCanvas.*;

/**
 * UAV Operations & Fleet Telemetry monitor app: displays nearby surveillance, bomber, and strike
 * drones on a tactical sector plot, shows live battery/signal/payload telemetry, lets command-post
 * operators jump straight into FPV flight, and stages the optical downlink bay for live camera feeds.
 */
public final class UavMonitorApp {

    private static final String BTN_DRONE_PREFIX = "uav:select:";
    private static final String BTN_LINK_FPV = "uav:link_fpv";
    private static final String BTN_SEND_STRIKE = "uav:send_strike";

    private UavMonitorApp() {
    }

    public static void render(CrtCanvas c, PanelBlockEntity panel, MonitorViewState state,
                              int x, int y, int w, int h, double gameTime) {
        List<DroneTrack> drones = panel.drones();
        DroneTrack selected = resolveSelected(drones, state);

        boolean wide = w >= 380;
        if (wide) {
            int leftW = Math.max(190, (int) (w * 0.50));
            renderTacticalMapAndFeed(c, panel, state, drones, selected, x, y, leftW, h, gameTime);
            renderFleetAndInspector(c, panel, state, drones, selected, x + leftW + 6, y, w - leftW - 6, h);
        } else {
            renderFleetAndInspector(c, panel, state, drones, selected, x, y, w, h);
        }
    }

    private static void renderTacticalMapAndFeed(CrtCanvas c, PanelBlockEntity panel, MonitorViewState state,
                                                 List<DroneTrack> drones, DroneTrack selected,
                                                 int x, int y, int w, int h, double gameTime) {
        // Full-height 256m drone sector tactical plot
        c.fillRect(x, y, w, h, BG_PANEL);
        c.drawRect(x, y, w, h, BORDER_DIM);
        c.drawText(x + 5, y + 5, "UAV SECTOR (256M)", GREEN_MID, 1);
        if (selected != null) {
            c.drawRightText(x + w - 5, y + 5, "CH-" + (selected.entityId() % 99), CYAN, 1);
        }

        int r = Math.max(24, Math.min(w - 24, h - 28) / 2);
        int mx = x + w / 2;
        int my = y + h / 2 + 5;
        c.drawCircle(mx, my, r, BORDER_DIM);
        c.drawCircle(mx, my, r / 2, 0xFF102A1A);
        c.drawHLine(mx - r, my, r * 2, 0xFF0E2617);
        c.drawVLine(mx, my - r, r * 2, 0xFF0E2617);
        c.fillRect(mx - 1, my - 1, 3, 3, WHITE); // bunker origin

        BlockPos origin = panel.getBlockPos();
        double scale = (r - 4.0) / 256.0;
        for (DroneTrack d : drones) {
            double dx = (d.x() - origin.getX()) * scale;
            double dz = (d.z() - origin.getZ()) * scale;
            if (Math.hypot(dx, dz) > r - 3) {
                continue;
            }
            int px = mx + (int) Math.round(dx);
            int py = my + (int) Math.round(dz);
            int col = colorFor(d.droneType());
            c.fillRect(px - 2, py - 2, 5, 5, col);
            if (selected != null && selected.entityId() == d.entityId()) {
                c.drawRect(px - 5, py - 5, 11, 11, WHITE);
            }
            c.drawText(px + 5, py - 3, shortType(d.droneType()) + (d.entityId() % 100), col, 1);
            c.registerHit(BTN_DRONE_PREFIX + d.entityId(), px - 6, py - 6, 13, 13);
        }
        if (drones.isEmpty()) {
            c.drawCenteredText(mx, my + r - 12, "NO SIGNAL", MUTED, 1);
        }
    }

    private static void renderFleetAndInspector(CrtCanvas c, PanelBlockEntity panel, MonitorViewState state,
                                                List<DroneTrack> drones, DroneTrack selected,
                                                int x, int y, int w, int h) {
        c.fillRect(x, y, w, h, BG_PANEL);
        c.drawRect(x, y, w, h, BORDER_DIM);

        int px = x + 6;
        int pw = w - 12;
        int py = y + 6;

        c.drawText(px, py, "ACTIVE UAV FLEET", CYAN, 1);
        c.drawRightText(px + pw, py, drones.size() + " IN RNG", MUTED, 1);
        py += 11;
        c.drawHLine(px, py, pw, BORDER_DIM);
        py += 5;

        int inspectorH = selected != null ? 92 : 24;
        int listBottom = y + h - inspectorH - 4;
        int rowH = 13;
        int maxRows = Math.max(1, (listBottom - py) / rowH);

        BlockPos origin = panel.getBlockPos();
        for (int i = 0; i < Math.min(drones.size(), maxRows); i++) {
            DroneTrack d = drones.get(i);
            String rowId = BTN_DRONE_PREFIX + d.entityId();
            boolean sel = selected != null && selected.entityId() == d.entityId();
            boolean hov = state.isHovered(rowId);
            if (sel || hov) {
                c.fillRect(px, py, pw, rowH - 1, sel ? 0x3833DDFF : 0x2033FF66);
            }
            int dist = (int) Math.round(Math.hypot(d.x() - origin.getX(), d.z() - origin.getZ()));
            int bat = (int) Math.round(d.battery() * 100);
            String label = shortType(d.droneType()) + " #" + (d.entityId() % 100) + " " + dist + "M " + bat + "%";
            c.drawText(px + 3, py + 2, CrtPixelFont.truncate(label, pw - 44, 1), colorFor(d.droneType()), 1);
            c.drawRightText(px + pw - 2, py + 2, d.inUse() ? "BUSY" : "IDLE", d.inUse() ? AMBER : GREEN, 1);
            c.registerHit(rowId, px, py, pw, rowH - 1);
            py += rowH;
        }
        if (drones.isEmpty()) {
            c.drawText(px + 2, py + 2, "NO DRONES IN 256M", MUTED, 1);
        }

        // Bottom inspector card
        int iy = listBottom + 2;
        c.drawHLine(px, iy, pw, BORDER_DIM);
        iy += 5;
        if (selected == null) {
            c.drawText(px, iy + 2, "NO SELECTION", MUTED, 1);
            return;
        }

        c.drawText(px, iy, selected.droneType().name() + " #" + selected.entityId(),
                colorFor(selected.droneType()), 1);
        c.drawRightText(px + pw, iy, selected.inUse() ? ("OP:" + selected.pilotName()) : "STANDBY",
                selected.inUse() ? AMBER : GREEN, 1);
        iy += 11;

        c.drawText(px, iy, "POS " + selected.x() + "," + selected.y() + "," + selected.z(), WHITE, 1);
        iy += 10;

        // Battery & Signal bars side-by-side
        int half = (pw - 6) / 2;
        int batPct = (int) Math.round(selected.battery() * 100);
        int sigPct = (int) Math.round(selected.signal() * 100);
        int batCol = batPct > 40 ? GREEN : (batPct > 15 ? AMBER : RED);
        int sigCol = sigPct > 40 ? CYAN : (sigPct > 15 ? AMBER : RED);
        c.drawText(px, iy, "BAT " + batPct + "%", batCol, 1);
        c.drawText(px + half + 6, iy, "SIG " + sigPct + "%", sigCol, 1);
        iy += 9;
        c.drawBar(px, iy, half, 6, selected.battery(), batCol, BG_DARK, BORDER_DIM);
        c.drawBar(px + half + 6, iy, half, 6, selected.signal(), sigCol, BG_DARK, BORDER_DIM);
        iy += 10;

        String pay = switch (selected.droneType()) {
            case BOMBER -> selected.hasPayload() ? "PAYLOAD: READY" : "PAYLOAD: DROPPED";
            case STRIKE -> "WARHEAD: LIVE";
            case SURVEILLANCE -> "OPTICS: RECON";
        };
        c.drawText(px, iy, pay, selected.droneType() == DroneType.STRIKE ? RED : WHITE, 1);
        iy += 12;

        // Action buttons: [CONNECT FPV] and [MARK TGT]
        int fpvW = (pw - 4) * 3 / 5;
        int markW = pw - 4 - fpvW;
        boolean canLink = !selected.inUse();
        c.button(BTN_LINK_FPV, px, iy, fpvW, 17,
                canLink ? "CONNECT FPV" : "IN USE",
                canLink ? CYAN : MUTED, canLink, state.isHovered(BTN_LINK_FPV), 1);
        c.button(BTN_SEND_STRIKE, px + fpvW + 4, iy, markW, 17,
                "MARK TGT", AMBER, true, state.isHovered(BTN_SEND_STRIKE), 1);
    }

    public static boolean handleClick(PanelBlockEntity panel, MonitorViewState state, String hitId,
                                      Runnable closeFocusScreen) {
        if (hitId.startsWith(BTN_DRONE_PREFIX)) {
            state.selectedDroneId = Integer.parseInt(hitId.substring(BTN_DRONE_PREFIX.length()));
            return true;
        }
        DroneTrack selected = resolveSelected(panel.drones(), state);
        if (selected == null) {
            return false;
        }
        if (BTN_LINK_FPV.equals(hitId) && !selected.inUse()) {
            ClientPlayNetworking.send(MonitorActionPayload.connectFpv(panel.getBlockPos(), selected.entityId()));
            closeFocusScreen.run();
            return true;
        }
        if (BTN_SEND_STRIKE.equals(hitId)) {
            ClientPlayNetworking.send(MonitorActionPayload.relayTarget(
                    panel.getBlockPos(), selected.x(), selected.y(), selected.z()));
            return true;
        }
        return false;
    }

    private static DroneTrack resolveSelected(List<DroneTrack> drones, MonitorViewState state) {
        if (drones.isEmpty()) {
            state.selectedDroneId = -1;
            return null;
        }
        for (DroneTrack d : drones) {
            if (d.entityId() == state.selectedDroneId) {
                return d;
            }
        }
        state.selectedDroneId = drones.getFirst().entityId();
        return drones.getFirst();
    }

    private static int colorFor(DroneType type) {
        return switch (type) {
            case SURVEILLANCE -> CYAN;
            case BOMBER -> AMBER;
            case STRIKE -> RED;
        };
    }

    private static String shortType(DroneType type) {
        return switch (type) {
            case SURVEILLANCE -> "REC";
            case BOMBER -> "BMB";
            case STRIKE -> "STK";
        };
    }
}
