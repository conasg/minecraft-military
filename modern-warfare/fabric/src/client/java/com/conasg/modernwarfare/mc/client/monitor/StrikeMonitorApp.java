package com.conasg.modernwarfare.mc.client.monitor;

import com.conasg.modernengineering.mc.client.display.CrtCanvas;
import com.conasg.modernengineering.mc.client.display.CrtPixelFont;
import com.conasg.modernwarfare.mc.PanelBlockEntity;
import com.conasg.modernwarfare.mc.ShotStatus;
import com.conasg.modernwarfare.mc.firecontrol.ConsoleShot;
import com.conasg.modernwarfare.mc.monitor.StrikeState;
import com.conasg.modernwarfare.mc.network.MonitorActionPayload;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.core.BlockPos;

import java.util.List;

import static com.conasg.modernengineering.mc.client.display.CrtCanvas.*;

/**
 * Offensive Missile & OWA Drone Fire-Control monitor app: coordinate entry, nudge controls,
 * firing solution, wired launcher breakdown (Cruise / Ballistic / MLRS / OWA), salvo launch,
 * and live outbound shot status board.
 */
public final class StrikeMonitorApp {

    private static final String FIELD_X = "strike:field:0";
    private static final String FIELD_Y = "strike:field:1";
    private static final String FIELD_Z = "strike:field:2";
    private static final String BTN_NUDGE_PREFIX = "strike:nudge:";
    private static final String BTN_SET_TARGET = "strike:set_target";
    private static final String BTN_LAUNCH = "strike:launch";

    private StrikeMonitorApp() {
    }

    public static void render(CrtCanvas c, PanelBlockEntity panel, MonitorViewState state,
                              int x, int y, int w, int h, double gameTime) {
        state.syncStrikeCoords(panel);
        StrikeState strike = panel.strikeState();

        boolean wide = w >= 380;
        if (wide) {
            int leftW = Math.max(210, (int) (w * 0.52));
            renderControlDeck(c, panel, state, strike, x, y, leftW, h, gameTime);
            renderSalvoBoard(c, strike, x + leftW + 6, y, w - leftW - 6, h);
        } else {
            int deckH = Math.min(h - 60, 152);
            renderControlDeck(c, panel, state, strike, x, y, w, deckH, gameTime);
            renderSalvoBoard(c, strike, x, y + deckH + 4, w, h - deckH - 4);
        }
    }

    private static void renderControlDeck(CrtCanvas c, PanelBlockEntity panel, MonitorViewState state,
                                          StrikeState strike, int x, int y, int w, int h, double gameTime) {
        c.fillRect(x, y, w, h, BG_PANEL);
        c.drawRect(x, y, w, h, BORDER_DIM);

        int px = x + 6;
        int pw = w - 12;
        int py = y + 6;

        // Title + status badge
        c.drawText(px, py, "TARGETING & LAUNCH", AMBER, 1);
        int statusCol = strike.status().startsWith("FIRED") ? AMBER
                : strike.status().equals("READY") ? GREEN
                : strike.status().startsWith("NO ") ? RED : MUTED;
        c.drawRightText(px + pw, py, strike.status(), statusCol, 1);
        py += 12;

        // Coordinate boxes (X / Y / Z)
        int gap = 4;
        int boxW = (pw - gap * 2) / 3;
        boolean blink = ((int) (gameTime / 8.0) % 2) == 0;
        String[] labels = {"X", "Y", "Z"};
        String[] ids = {FIELD_X, FIELD_Y, FIELD_Z};
        for (int i = 0; i < 3; i++) {
            int bx = px + i * (boxW + gap);
            boolean focused = state.localFocused && state.focusedCoord == i;
            boolean hov = state.isHovered(ids[i]);
            c.drawText(bx, py, labels[i], focused ? AMBER : GREEN_MID, 1);
            int fieldY = py + 9;
            c.fillRect(bx, fieldY, boxW, 14, focused ? 0xFF13241A : BG_DARK);
            c.drawRect(bx, fieldY, boxW, 14, focused ? AMBER : hov ? BORDER_BRIGHT : BORDER_DIM);
            String val = state.coordText(i);
            if (focused && blink) {
                val = val + "_";
            }
            c.drawText(bx + 3, fieldY + 3, CrtPixelFont.truncate(val, boxW - 6, 1), WHITE, 1);
            c.registerHit(ids[i], bx, fieldY, boxW, 14);
        }
        py += 27;

        // Quick coordinate nudge buttons for active field (or X if none selected)
        int nudgeTarget = state.focusedCoord >= 0 ? state.focusedCoord : 0;
        int[] deltas = {-100, -10, 10, 100};
        int nBtnW = (pw - 3 * 3) / 4;
        for (int i = 0; i < deltas.length; i++) {
            int d = deltas[i];
            String id = BTN_NUDGE_PREFIX + nudgeTarget + ":" + d;
            String lbl = (d > 0 ? "+" : "") + d;
            c.button(id, px + i * (nBtnW + 3), py, nBtnW, 13, lbl, GREEN_MID, false, state.isHovered(id), 1);
        }
        py += 17;

        // Firing solution readout (distance & bearing from monitor to programmed coords)
        int tx = state.parseX(panel);
        int ty = state.parseY(panel);
        int tz = state.parseZ(panel);
        BlockPos origin = panel.getBlockPos();
        double dx = tx - origin.getX();
        double dz = tz - origin.getZ();
        int rng = (int) Math.round(Math.hypot(dx, dz));
        int brg = (((int) Math.round(Math.toDegrees(Math.atan2(dx, -dz)))) + 360) % 360;
        int dy = ty - origin.getY();
        c.fillRect(px, py, pw, 14, BG_DARK);
        c.drawRect(px, py, pw, 14, BORDER_DIM);
        c.drawText(px + 4, py + 3,
                String.format("RNG %dM  BRG %03d  DY %+d", rng, brg, dy), CYAN, 1);
        py += 18;

        // Action buttons: [SET TARGET] and [LAUNCH SALVO]
        int setW = (pw - 4) * 2 / 5;
        int launchW = pw - 4 - setW;
        c.button(BTN_SET_TARGET, px, py, setW, 18, "SET TGT", GREEN, true, state.isHovered(BTN_SET_TARGET), 1);
        boolean canFire = strike.tubesReady() > 0;
        c.button(BTN_LAUNCH, px + setW + 4, py, launchW, 18,
                canFire ? ("LAUNCH (" + strike.tubesReady() + ")") : "NO ROUNDS",
                canFire ? AMBER : RED, canFire, state.isHovered(BTN_LAUNCH), 1);
        py += 23;

        // Wired launcher ordnance breakdown (when vertical space allows)
        if (y + h - py >= 22) {
            c.drawHLine(px, py, pw, BORDER_DIM);
            py += 5;
            c.drawText(px, py, "WIRED TUBES: " + strike.tubesReady() + "/" + strike.tubesWired() + " READY",
                    strike.tubesWired() == 0 ? RED : GREEN, 1);
            py += 10;
            if (y + h - py >= 10) {
                String mix = String.format("CRS:%d  BAL:%d  MLRS:%d  OWA:%d",
                        strike.cruiseReady(), strike.ballisticReady(), strike.mlrsReady(), strike.owaReady());
                c.drawText(px, py, CrtPixelFont.truncate(mix, pw, 1), WHITE, 1);
            }
        }
    }

    private static void renderSalvoBoard(CrtCanvas c, StrikeState strike, int x, int y, int w, int h) {
        c.fillRect(x, y, w, h, BG_PANEL);
        c.drawRect(x, y, w, h, BORDER_DIM);

        int px = x + 6;
        int pw = w - 12;
        int py = y + 6;

        c.drawText(px, py, "SALVO BOARD", GREEN, 1);
        int flying = strike.inFlight();
        c.drawRightText(px + pw, py, flying > 0 ? (flying + " IN FLIGHT") : "IDLE",
                flying > 0 ? AMBER : MUTED, 1);
        py += 10;
        c.drawHLine(px, py, pw, BORDER_DIM);
        py += 5;

        List<ConsoleShot> shots = strike.shots();
        int rowH = 12;
        int maxRows = Math.max(1, (y + h - py - 6) / rowH);
        int start = Math.max(0, shots.size() - maxRows);
        for (int i = shots.size() - 1; i >= start; i--) {
            ConsoleShot shot = shots.get(i);
            BlockPos t = shot.target();
            String coords = t.getX() + "," + t.getY() + "," + t.getZ();
            String st = switch (shot.status()) {
                case IN_FLIGHT -> "AIRBORNE";
                case HIT -> "IMPACT";
                case LOST -> "SIG LOST";
            };
            int col = switch (shot.status()) {
                case IN_FLIGHT -> AMBER;
                case HIT -> GREEN;
                case LOST -> RED;
            };
            c.drawText(px, py + 1, CrtPixelFont.truncate(coords, pw - 58, 1), WHITE, 1);
            c.drawRightText(px + pw, py + 1, st, col, 1);
            py += rowH;
        }
        if (shots.isEmpty()) {
            c.drawText(px, py + 2, "NO ACTIVE SALVOS", MUTED, 1);
        }
    }

    public static boolean handleClick(PanelBlockEntity panel, MonitorViewState state, String hitId) {
        if (FIELD_X.equals(hitId)) {
            state.focusedCoord = 0;
            return true;
        }
        if (FIELD_Y.equals(hitId)) {
            state.focusedCoord = 1;
            return true;
        }
        if (FIELD_Z.equals(hitId)) {
            state.focusedCoord = 2;
            return true;
        }
        if (hitId.startsWith(BTN_NUDGE_PREFIX)) {
            String[] parts = hitId.substring(BTN_NUDGE_PREFIX.length()).split(":");
            if (parts.length == 2) {
                int field = Integer.parseInt(parts[0]);
                int delta = Integer.parseInt(parts[1]);
                int cur = switch (field) {
                    case 0 -> state.parseX(panel);
                    case 1 -> state.parseY(panel);
                    default -> state.parseZ(panel);
                };
                state.focusedCoord = field;
                state.setCoordText(field, Integer.toString(cur + delta));
                return true;
            }
        }
        if (BTN_SET_TARGET.equals(hitId)) {
            int tx = state.parseX(panel);
            int ty = state.parseY(panel);
            int tz = state.parseZ(panel);
            state.markCoordsClean(new BlockPos(tx, ty, tz));
            ClientPlayNetworking.send(MonitorActionPayload.setStrikeTarget(panel.getBlockPos(), tx, ty, tz));
            return true;
        }
        if (BTN_LAUNCH.equals(hitId)) {
            int tx = state.parseX(panel);
            int ty = state.parseY(panel);
            int tz = state.parseZ(panel);
            state.markCoordsClean(new BlockPos(tx, ty, tz));
            ClientPlayNetworking.send(MonitorActionPayload.launchStrike(panel.getBlockPos(), tx, ty, tz));
            return true;
        }
        return false;
    }

    /** Handle numeric typing / Backspace / Tab / Enter while a coordinate box is focused. */
    public static boolean handleChar(MonitorViewState state, char ch) {
        if (state.focusedCoord < 0) {
            return false;
        }
        String cur = state.coordText(state.focusedCoord);
        if (ch == '-' && cur.isEmpty()) {
            state.setCoordText(state.focusedCoord, "-");
            return true;
        }
        if (ch >= '0' && ch <= '9' && cur.length() < 8) {
            state.setCoordText(state.focusedCoord, cur + ch);
            return true;
        }
        return false;
    }

    public static boolean handleKey(PanelBlockEntity panel, MonitorViewState state, int keyCode) {
        if (state.focusedCoord < 0) {
            return false;
        }
        if (keyCode == InputConstants.KEY_BACKSPACE) {
            String cur = state.coordText(state.focusedCoord);
            if (!cur.isEmpty()) {
                state.setCoordText(state.focusedCoord, cur.substring(0, cur.length() - 1));
            }
            return true;
        }
        if (keyCode == InputConstants.KEY_TAB) {
            state.focusedCoord = (state.focusedCoord + 1) % 3;
            return true;
        }
        if (keyCode == InputConstants.KEY_RETURN || keyCode == InputConstants.KEY_NUMPADENTER) {
            int tx = state.parseX(panel);
            int ty = state.parseY(panel);
            int tz = state.parseZ(panel);
            state.markCoordsClean(new BlockPos(tx, ty, tz));
            ClientPlayNetworking.send(MonitorActionPayload.setStrikeTarget(panel.getBlockPos(), tx, ty, tz));
            state.focusedCoord = -1;
            return true;
        }
        return false;
    }
}
