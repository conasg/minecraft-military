package com.conasg.modernwarfare.mc.client.monitor;

import com.conasg.modernengineering.mc.client.display.CrtCanvas;
import com.conasg.modernengineering.mc.client.display.CrtPixelFont;
import com.conasg.modernwarfare.core.map.ChunkTile;
import com.conasg.modernwarfare.core.map.TacticalPoi;
import com.conasg.modernwarfare.mc.PanelBlockEntity;
import com.conasg.modernwarfare.mc.ShotStatus;
import com.conasg.modernwarfare.mc.client.ClientTeamState;
import com.conasg.modernwarfare.mc.client.map.ClientMapStore;
import com.conasg.modernwarfare.mc.client.map.StrikeRouteDraft;
import com.conasg.modernwarfare.mc.client.map.TacticalMapRenderer;
import com.conasg.modernwarfare.mc.firecontrol.ConsoleShot;
import com.conasg.modernwarfare.mc.map.PoiActionPayload;
import com.conasg.modernwarfare.mc.monitor.StrikeState;
import com.conasg.modernwarfare.mc.network.MonitorActionPayload;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

import java.util.List;
import java.util.UUID;

import static com.conasg.modernengineering.mc.client.display.CrtCanvas.*;

/**
 * 2D Map-Driven Offensive Missile &amp; OWA Drone Fire-Control monitor app:
 * zoomable/pannable per-team recon map background, draggable targeting crosshair, one-click
 * NATO POI target lock, optional manual {@code X / Z} entry, blind targeting into fog-of-war,
 * wired launcher breakdown, and live outbound salvo board.
 */
public final class StrikeMonitorApp {

    private static final String FIELD_X = "strike:field:0";
    private static final String FIELD_Z = "strike:field:2";
    private static final String BTN_SET_TARGET = "strike:set_target";
    private static final String BTN_LAUNCH = "strike:launch";
    private static final String BTN_ZOOM_IN = "strike:zoom_in";
    private static final String BTN_ZOOM_OUT = "strike:zoom_out";
    private static final String BTN_CENTER = "strike:center";
    private static final String BTN_ADD_POI = "strike:add_poi";
    private static final String BTN_LOCK_POI = "strike:lock_poi";
    private static final String BTN_DEL_POI = "strike:del_poi";
    private static final String BTN_ROUTE = "strike:route";
    private static final String BTN_UNDO = "strike:route_undo";
    private static final String BTN_CLEAR = "strike:route_clear";
    private static final String BTN_TOGGLE_GRID = "strike:grid";
    private static final String BTN_TOGGLE_RLY = "strike:relays";

    private StrikeMonitorApp() {
    }

    public static void render(CrtCanvas c, PanelBlockEntity panel, MonitorViewState state,
                              int x, int y, int w, int h, double gameTime) {
        state.syncStrikeCoords(panel);
        state.route.sync(new StrikeChart(panel, state));
        Direction facing = panel.getBlockState()
                .getValue(net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING);
        state.ensureMapInitialized(Math.max(256.0, panel.displayRange()), facing);

        StrikeState strike = panel.strikeState();
        boolean wide = w >= 360;
        if (wide) {
            int sideW = Math.max(152, Math.min(206, (int) (w * 0.36)));
            int mapW = w - sideW - 5;
            renderTargetingMap(c, panel, state, x, y, mapW, h, gameTime);
            renderControlSidebar(c, panel, state, strike, x + mapW + 5, y, sideW, h, gameTime);
        } else {
            int deckH = Math.min(118, Math.max(92, h / 2));
            int mapH = Math.max(64, h - deckH - 4);
            renderTargetingMap(c, panel, state, x, y, w, mapH, gameTime);
            renderControlSidebar(c, panel, state, strike, x, y + mapH + 4, w, deckH, gameTime);
        }
    }

    private static void renderTargetingMap(CrtCanvas c, PanelBlockEntity panel, MonitorViewState state,
                                           int mx, int my, int mw, int mh, double gameTime) {
        state.mapX = mx;
        state.mapY = my;
        state.mapW = mw;
        state.mapH = mh;
        double pxPerBlock = (Math.min(mw, mh) * 0.5) / Math.max(8.0, state.mapHalfSpan);
        state.mapPixelsPerBlock = pxPerBlock;

        c.fillRect(mx, my, mw, mh, 0xFF040A07);
        c.setClip(mx + 1, my + 1, mw - 2, mh - 2);

        BlockPos origin = panel.getBlockPos();
        String mapTeam = resolveTeamId(panel);
        String dimId = currentDimId();
        long worldTick = currentWorldTick();

        var view = new TacticalMapRenderer.ViewParams(
                mx, my, mw, mh,
                origin.getX() + state.mapCenterX,
                origin.getZ() + state.mapCenterZ,
                pxPerBlock,
                state.mapRotQuarter(),
                mapTeam,
                dimId,
                worldTick,
                state.showChunkGrid,
                state.showRelays,
                true,
                true,
                state.selectedPoiId,
                true,
                false);
        TacticalMapRenderer.renderBaseAndOverlays(c, view, gameTime);

        // Launcher / command post origin marker
        int ox = (int) Math.round(view.worldToScreenX(origin.getX(), origin.getZ()));
        int oy = (int) Math.round(view.worldToScreenY(origin.getX(), origin.getZ()));
        c.drawRect(ox - 3, oy - 3, 7, 7, GREEN);
        c.setPixel(ox, oy, WHITE);

        // 2D Targeting Crosshair + dashed firing vector
        int tx = state.parseX(panel);
        int tz = state.parseZ(panel);
        int cx = (int) Math.round(view.worldToScreenX(tx, tz));
        int cy = (int) Math.round(view.worldToScreenY(tx, tz));

        List<TacticalPoi> marks = ClientMapStore.pois(mapTeam, dimId);
        StrikeChart chart = new StrikeChart(panel, state);
        if (state.route.shows(chart, marks)) {
            state.route.draw(c, chart, marks, state.localFocused ? state.hoverX : -1, state.hoverY);
        } else {
            c.drawLine(ox, oy, cx, cy, 0xFF4A2A18);
        }

        boolean pulse = ((int) (gameTime / 6.0) & 1) == 0;
        int retCol = pulse ? RED : AMBER;
        c.drawCircle(cx, cy, 7, retCol);
        c.drawHLine(cx - 11, cy, 7, retCol);
        c.drawHLine(cx + 5, cy, 7, retCol);
        c.drawVLine(cx, cy - 11, 7, retCol);
        c.drawVLine(cx, cy + 5, 7, retCol);
        c.setPixel(cx, cy, WHITE);

        // Survey status badge at top-left
        boolean surveyed = ClientMapStore.tile(mapTeam, dimId, Math.floorDiv(tx, 16), Math.floorDiv(tz, 16)) != null;
        int dist = (int) Math.round(Math.hypot(tx - origin.getX(), tz - origin.getZ()));
        int brg = (int) Math.round((Math.toDegrees(Math.atan2(tx - origin.getX(), -(tz - origin.getZ()))) + 360.0) % 360.0);
        c.fillRect(mx + 3, my + 3, Math.min(mw - 6, 152), 11, 0xCC060C09);
        c.drawText(mx + 5, my + 5,
                "RNG " + dist + "m BRG " + brg + " " + (surveyed ? "SURV" : "BLIND"),
                surveyed ? GREEN : AMBER, 1);

        // Top-right compact map toolbar
        int bx = mx + mw - 15;
        int by = my + 3;
        c.button(BTN_ZOOM_IN, bx, by, 12, 11, "+", GREEN, false, state.isHovered(BTN_ZOOM_IN), 1);
        bx -= 14;
        c.button(BTN_ZOOM_OUT, bx, by, 12, 11, "-", GREEN, false, state.isHovered(BTN_ZOOM_OUT), 1);
        bx -= 22;
        c.button(BTN_CENTER, bx, by, 20, 11, "CTR", CYAN, false, state.isHovered(BTN_CENTER), 1);
        bx -= 24;
        c.button(BTN_TOGGLE_GRID, bx, by, 22, 11, "GRD", GREEN, state.showChunkGrid, state.isHovered(BTN_TOGGLE_GRID), 1);
        bx -= 24;
        c.button(BTN_TOGGLE_RLY, bx, by, 22, 11, "RLY", CYAN, state.showRelays, state.isHovered(BTN_TOGGLE_RLY), 1);

        // Bottom cursor / drag hint bar
        c.fillRect(mx + 1, my + mh - 11, mw - 2, 10, 0xCC060C09);
        if (state.route.drawing) {
            c.drawText(mx + 4, my + mh - 9, "LMB:ADD OR DRAG POINT  RMB:REMOVE", CYAN, 1);
        } else if (state.localFocused && state.isInMap(state.hoverX, state.hoverY)) {
            int hwx = (int) Math.round(view.screenToWorldX(state.hoverX, state.hoverY));
            int hwz = (int) Math.round(view.screenToWorldZ(state.hoverX, state.hoverY));
            var ht = ClientMapStore.tile(mapTeam, dimId, Math.floorDiv(hwx, 16), Math.floorDiv(hwz, 16));
            String ageStr = ht != null
                    ? ("AGE " + ChunkTile.formatMinutesCompact(
                    Math.max(0L, Math.max(worldTick, ClientMapStore.latestServerTick()) - ht.surveyedAtTick())
                            / ChunkTile.TICKS_PER_MINUTE))
                    : "UNSURVEYED";
            c.drawText(mx + 4, my + mh - 9, "CUR " + hwx + "," + hwz + " · " + ageStr,
                    ht != null ? GREEN_MID : MUTED, 1);
        } else {
            c.drawText(mx + 4, my + mh - 9, "LMB:AIM  RMB:PAN  SCRL:ZOOM", MUTED, 1);
        }

        c.clearClip();
        c.drawRect(mx, my, mw, mh, BORDER_DIM);
    }

    private static void renderControlSidebar(CrtCanvas c, PanelBlockEntity panel, MonitorViewState state,
                                             StrikeState strike, int x, int y, int w, int h, double gameTime) {
        c.fillRect(x, y, w, h, BG_PANEL);
        c.drawRect(x, y, w, h, BORDER_DIM);

        int px = x + 5;
        int pw = w - 10;
        int py = y + 5;
        boolean blink = ((int) (gameTime / 8.0) % 2) == 0;

        c.drawText(px, py, "2D STRIKE FC", AMBER, 1);
        int statusCol = strike.status().startsWith("FIRED") ? AMBER
                : strike.status().equals("READY") ? GREEN
                : strike.status().startsWith("NO ") ? RED : MUTED;
        c.drawRightText(px + pw, py, CrtPixelFont.truncate(strike.status(), pw - 74, 1), statusCol, 1);
        py += 11;

        // 2D coordinate boxes (X / Z only — Y auto-resolved silently from map/terrain)
        int gap = 4;
        int boxW = (pw - gap) / 2;
        String[] labels = {"X", "Z"};
        String[] ids = {FIELD_X, FIELD_Z};
        int[] fieldIdx = {0, 2};
        for (int i = 0; i < 2; i++) {
            int bx = px + i * (boxW + gap);
            boolean focused = state.localFocused && state.focusedCoord == fieldIdx[i];
            boolean hov = state.isHovered(ids[i]);
            c.drawText(bx, py, labels[i], focused ? AMBER : GREEN_MID, 1);
            int fy = py + 8;
            c.fillRect(bx, fy, boxW, 13, focused ? 0xFF13241A : BG_DARK);
            c.drawRect(bx, fy, boxW, 13, focused ? AMBER : hov ? BORDER_BRIGHT : BORDER_DIM);
            String val = state.coordText(fieldIdx[i]);
            if (focused && blink) {
                val = val + "_";
            }
            c.drawText(bx + 3, fy + 3, CrtPixelFont.truncate(val, boxW - 6, 1), WHITE, 1);
            c.registerHit(ids[i], bx, fy, boxW, 13);
        }
        py += 24;

        // SET TGT + +POI + LAUNCH buttons
        int halfW = (pw - gap) / 2;
        c.button(BTN_SET_TARGET, px, py, halfW, 13, "SET TGT", GREEN, false, state.isHovered(BTN_SET_TARGET), 1);
        c.button(BTN_ADD_POI, px + halfW + gap, py, pw - halfW - gap, 13, "+POI", CYAN, false, state.isHovered(BTN_ADD_POI), 1);
        py += 16;

        boolean canFire = strike.tubesReady() > 0;
        c.button(BTN_LAUNCH, px, py, pw, 15,
                canFire ? ("LAUNCH (" + strike.tubesReady() + "/" + strike.tubesWired() + ")") : "NO ARMED TUBES",
                canFire ? RED : MUTED, canFire, state.isHovered(BTN_LAUNCH), 1);
        py += 18;

        py = renderRoute(c, panel, state, strike, px, py, pw);

        // Selected NATO POI Intel Card (only shown when a POI is clicked!)
        TacticalPoi selPoi = findSelectedPoi(panel, state);
        if (selPoi != null && py + 44 <= y + h - 4) {
            c.fillRect(px, py, pw, 42, BG_DARK);
            c.drawRect(px, py, pw, 42, selPoi.priority().argb());
            c.drawText(px + 3, py + 3, CrtPixelFont.truncate(selPoi.title(), pw - 6, 1), selPoi.priority().argb(), 1);
            c.drawText(px + 3, py + 12,
                    selPoi.category().shortCode() + " " + selPoi.x() + "," + selPoi.z(), WHITE, 1);
            long ageM = Math.max(0L, Math.max(currentWorldTick(), ClientMapStore.latestServerTick())
                    - selPoi.createdAtTick()) / ChunkTile.TICKS_PER_MINUTE;
            c.drawText(px + 3, py + 20,
                    CrtPixelFont.truncate("BY " + selPoi.ownerName() + " " + ChunkTile.formatMinutesCompact(ageM), pw - 6, 1),
                    MUTED, 1);
            int bw = (pw - 10) / 2;
            c.button(BTN_LOCK_POI, px + 3, py + 29, bw, 11, "LOCK TGT", AMBER, true, state.isHovered(BTN_LOCK_POI), 1);
            c.button(BTN_DEL_POI, px + 6 + bw, py + 29, pw - 9 - bw, 11, "DEL", RED, false, state.isHovered(BTN_DEL_POI), 1);
            py += 46;
        }

        // Compact launcher readiness & outbound salvo board
        if (py + 20 <= y + h - 4) {
            c.drawText(px, py, "SALVOS (" + strike.tubesReady() + "/" + strike.tubesWired() + ")", GREEN_MID, 1);
            py += 10;
            List<ConsoleShot> shots = strike.shots();
            int maxRows = Math.max(0, (y + h - py - 4) / 10);
            int start = Math.max(0, shots.size() - maxRows);
            for (int i = shots.size() - 1; i >= start; i--) {
                ConsoleShot shot = shots.get(i);
                BlockPos t = shot.target();
                String st = switch (shot.status()) {
                    case IN_FLIGHT -> "AIR";
                    case HIT -> "HIT";
                    case LOST -> "LOST";
                };
                int col = switch (shot.status()) {
                    case IN_FLIGHT -> AMBER;
                    case HIT -> GREEN;
                    case LOST -> RED;
                };
                c.drawText(px, py, CrtPixelFont.truncate(t.getX() + "," + t.getZ(), pw - 28, 1), WHITE, 1);
                c.drawRightText(px + pw, py, st, col, 1);
                py += 10;
            }
            if (shots.isEmpty() && maxRows > 0) {
                c.drawText(px, py, "NO ACTIVE SALVOS", MUTED, 1);
            }
        }
    }

    /** The way there: buttons to draw it with, and what it comes to. Returns where the next thing goes. */
    private static int renderRoute(CrtCanvas c, PanelBlockEntity panel, MonitorViewState state, StrikeState strike, int px, int top, int pw) {
        int py = top;
        boolean drawing = state.route.drawing;
        int third = (pw - 8) / 3;
        c.button(BTN_ROUTE, px, py, drawing ? third : pw, 13, drawing ? "DONE" : state.route.isEmpty() ? "DRAW ROUTE" : "EDIT ROUTE",
                CYAN, drawing, state.isHovered(BTN_ROUTE), 1);
        if (drawing) {
            c.button(BTN_UNDO, px + third + 4, py, third, 13, "UNDO", state.route.canUndo() ? GREEN : MUTED, false, state.isHovered(BTN_UNDO), 1);
            c.button(BTN_CLEAR, px + 2 * third + 8, py, pw - 2 * third - 8, 13, "CLEAR", state.route.isEmpty() ? MUTED : RED, false, state.isHovered(BTN_CLEAR), 1);
        }
        py += 16;
        StrikeRouteDraft.Summary sum = state.route.summary(new StrikeChart(panel, state), ClientMapStore.pois(resolveTeamId(panel), currentDimId()));
        if (!drawing && state.route.isEmpty() && sum.reaches() && !sum.inDanger()) {
            return py;
        }
        c.drawText(px, py, "WAY " + sum.length() + "m", sum.reaches() ? GREEN : RED, 1);
        c.drawRightText(px + pw, py, sum.reaches() ? sum.seconds() + "s" : "TOO FAR", sum.reaches() ? GREEN : RED, 1);
        py += 10;
        if (sum.inDanger()) {
            c.drawText(px, py, CrtPixelFont.truncate("IN AIR DEFENCE REACH", pw, 1), RED, 1);
            py += 10;
        }
        if (strike.ballisticReady() + strike.mlrsReady() > 0) {
            c.drawText(px, py, CrtPixelFont.truncate("ROCKETS GO DIRECT", pw, 1), MUTED, 1);
            py += 10;
        }
        return py + 3;
    }

    /** Whether a click here draws on the map. Marks on it do not get in the way, but the buttons over it do. */
    static boolean draws(MonitorViewState state, String hitId) {
        return state.route.drawing && (hitId == null || hitId.startsWith(TacticalMapRenderer.POI_HIT_PREFIX));
    }

    /** Moves the 2D targeting crosshair directly to canvas pixel {@code (canvasX, canvasY)} on the map. */
    public static boolean aimAtCanvasPoint(PanelBlockEntity panel, MonitorViewState state, int canvasX, int canvasY) {
        if (!state.isInMap(canvasX, canvasY)) {
            return false;
        }
        BlockPos origin = panel.getBlockPos();
        int tx = (int) Math.round(origin.getX() + state.screenToRelX(canvasX, canvasY));
        int tz = (int) Math.round(origin.getZ() + state.screenToRelZ(canvasX, canvasY));
        state.setStrikeCoords(tx, Integer.MIN_VALUE, tz);
        state.focusedCoord = -1;
        state.selectedPoiId = null;
        return true;
    }

    public static boolean handleClick(PanelBlockEntity panel, MonitorViewState state, String hitId) {
        if (hitId.startsWith(TacticalMapRenderer.POI_HIT_PREFIX)) {
            try {
                state.selectedPoiId = UUID.fromString(hitId.substring(TacticalMapRenderer.POI_HIT_PREFIX.length()));
                return true;
            } catch (IllegalArgumentException ignored) {
                // Ignore malformed POI hit ID
            }
        }
        if (FIELD_X.equals(hitId)) {
            state.focusedCoord = 0;
            return true;
        }
        if (FIELD_Z.equals(hitId)) {
            state.focusedCoord = 2;
            return true;
        }
        if (BTN_ROUTE.equals(hitId)) {
            state.route.drawing = !state.route.drawing;
            return true;
        }
        if (BTN_UNDO.equals(hitId)) {
            state.route.undo(new StrikeChart(panel, state));
            return true;
        }
        if (BTN_CLEAR.equals(hitId)) {
            state.route.clear(new StrikeChart(panel, state));
            return true;
        }
        if (BTN_ZOOM_IN.equals(hitId)) {
            state.zoomMap(0.65, state.mapCenterX, state.mapCenterZ);
            return true;
        }
        if (BTN_ZOOM_OUT.equals(hitId)) {
            state.zoomMap(1.54, state.mapCenterX, state.mapCenterZ);
            return true;
        }
        if (BTN_CENTER.equals(hitId)) {
            state.resetMap(Math.max(256.0, panel.displayRange()));
            return true;
        }
        if (BTN_TOGGLE_GRID.equals(hitId)) {
            state.showChunkGrid = !state.showChunkGrid;
            return true;
        }
        if (BTN_TOGGLE_RLY.equals(hitId)) {
            state.showRelays = !state.showRelays;
            return true;
        }
        if (BTN_ADD_POI.equals(hitId)) {
            int tx = state.parseX(panel);
            int tz = state.parseZ(panel);
            UUID id = UUID.randomUUID();
            ClientPlayNetworking.send(new PoiActionPayload(
                    PoiActionPayload.ACTION_UPSERT,
                    resolveTeamId(panel),
                    id,
                    "TGT-" + Math.abs((tx * 31 + tz) % 90 + 10),
                    tx, tz,
                    TacticalPoi.Priority.HIGH_HOSTILE.id(),
                    TacticalPoi.Category.TARGET.id(),
                    "Marked on Strike FC"));
            state.selectedPoiId = id;
            return true;
        }
        if (BTN_LOCK_POI.equals(hitId)) {
            TacticalPoi poi = findSelectedPoi(panel, state);
            if (poi != null) {
                state.setStrikeCoords(poi.x(), Integer.MIN_VALUE, poi.z());
                ClientPlayNetworking.send(MonitorActionPayload.setStrikeTarget(
                        panel.getBlockPos(), poi.x(), Integer.MIN_VALUE, poi.z()));
                return true;
            }
        }
        if (BTN_DEL_POI.equals(hitId)) {
            if (state.selectedPoiId != null) {
                ClientPlayNetworking.send(new PoiActionPayload(
                        PoiActionPayload.ACTION_DELETE, resolveTeamId(panel), state.selectedPoiId,
                        "", 0, 0, "", "", ""));
                state.selectedPoiId = null;
                return true;
            }
        }
        if (BTN_SET_TARGET.equals(hitId)) {
            int tx = state.parseX(panel);
            int tz = state.parseZ(panel);
            state.markCoordsClean(new BlockPos(tx, panel.getBlockPos().getY(), tz));
            ClientPlayNetworking.send(MonitorActionPayload.setStrikeTarget(
                    panel.getBlockPos(), tx, Integer.MIN_VALUE, tz));
            return true;
        }
        if (BTN_LAUNCH.equals(hitId)) {
            int tx = state.parseX(panel);
            int tz = state.parseZ(panel);
            state.markCoordsClean(new BlockPos(tx, panel.getBlockPos().getY(), tz));
            ClientPlayNetworking.send(MonitorActionPayload.launchStrike(
                    panel.getBlockPos(), tx, Integer.MIN_VALUE, tz));
            return true;
        }
        return false;
    }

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
            state.focusedCoord = (state.focusedCoord == 0) ? 2 : 0;
            return true;
        }
        if (keyCode == InputConstants.KEY_RETURN || keyCode == InputConstants.KEY_NUMPADENTER) {
            int tx = state.parseX(panel);
            int tz = state.parseZ(panel);
            // Snap map center onto manually entered target coordinates
            BlockPos origin = panel.getBlockPos();
            state.mapCenterX = tx - origin.getX();
            state.mapCenterZ = tz - origin.getZ();
            state.markCoordsClean(new BlockPos(tx, origin.getY(), tz));
            ClientPlayNetworking.send(MonitorActionPayload.setStrikeTarget(
                    panel.getBlockPos(), tx, Integer.MIN_VALUE, tz));
            state.focusedCoord = -1;
            return true;
        }
        return false;
    }

    private static TacticalPoi findSelectedPoi(PanelBlockEntity panel, MonitorViewState state) {
        if (state.selectedPoiId == null) {
            return null;
        }
        for (TacticalPoi p : ClientMapStore.pois(resolveTeamId(panel), currentDimId())) {
            if (p.id().equals(state.selectedPoiId)) {
                return p;
            }
        }
        return null;
    }

    private static String resolveTeamId(PanelBlockEntity panel) {
        return !panel.teamId().isEmpty() ? panel.teamId() : ClientTeamState.teamId();
    }

    private static String currentDimId() {
        Minecraft mc = Minecraft.getInstance();
        return mc.level != null ? mc.level.dimension().identifier().toString() : "minecraft:overworld";
    }

    private static long currentWorldTick() {
        Minecraft mc = Minecraft.getInstance();
        return mc.level != null ? mc.level.getGameTime() : 0L;
    }
}
