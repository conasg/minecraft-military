package com.conasg.modernwarfare.mc.client.map;

import com.conasg.modernengineering.mc.client.display.CrtCanvas;
import com.conasg.modernwarfare.core.map.ChunkTile;
import com.conasg.modernwarfare.core.map.MapColorGrade;
import com.conasg.modernwarfare.core.map.MapTurn;
import com.conasg.modernwarfare.core.map.TacticalPoi;
import com.conasg.modernwarfare.core.survey.Sighting;
import com.conasg.modernwarfare.mc.client.vehicle.SensorHud;
import com.conasg.modernwarfare.mc.vehicle.AirSensors;
import com.conasg.modernwarfare.mc.map.MapOverlayPayload;
import net.minecraft.client.Minecraft;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.UUID;

import static com.conasg.modernengineering.mc.client.display.CrtCanvas.*;

/**
 * Unified military CRT tactical map renderer shared across {@code RadarMonitorApp},
 * {@code StrikeMonitorApp}, {@code TabletMapApp}, and {@code TacticalTabletHandOverlay}.
 *
 * <p>Renders:
 * <ol>
 *   <li>Desaturated, slope-shaded surface terrain tiles with automatic mip selection</li>
 *   <li>Greyed-out hatched fog-of-war on unsurveyed chunks</li>
 *   <li>Visible 16&times;16 chunk grid + compact top-left staleness badge ({@code 0}, {@code 4m}, {@code 2h})</li>
 *   <li>Optional relay coverage bubbles</li>
 *   <li>Live &amp; last-known transponder player markers (with radio TX pulse)</li>
 *   <li>NATO APP-6 POIs (priority-colored geometric frame + category glyph only until clicked)</li>
 * </ol>
 */
public final class TacticalMapRenderer {

    private static final int GREEN_BLIP = 0xFF33FF66;
    /** A direction is drawn this many blocks long, which is off most maps. */
    private static final double HEARD_LINE = 1200;

    public static final String POI_HIT_PREFIX = "map:poi:";

    private static final int GRID_CHUNK = 0xFF1A2A22;
    private static final int GRID_SECTOR = 0xFF284235;
    private static final int AGE_FRESH = 0xFF52D87A;
    private static final int AGE_MID = 0xFF7CA088;
    private static final int AGE_STALE = 0xFFD09838;
    private static final int AGE_LOCAL = 0xFFFFB830;

    private TacticalMapRenderer() {
    }

    public record ViewParams(
            int mx, int my, int mw, int mh,
            double centerWorldX, double centerWorldZ,
            double pxPerBlock,
            MapTurn turn,
            String teamId,
            String dimId,
            long gameTick,
            boolean showChunkGrid,
            boolean showRelays,
            boolean showPlayers,
            boolean showPois,
            @Nullable UUID selectedPoiId,
            boolean registerPoiHits,
            boolean allowPoiDrag
    ) {
        public ViewParams(int mx, int my, int mw, int mh,
                          double centerWorldX, double centerWorldZ,
                          double pxPerBlock, int rotQuarter,
                          String teamId, String dimId, long gameTick,
                          boolean showChunkGrid, boolean showRelays,
                          boolean showPlayers, boolean showPois,
                          @Nullable UUID selectedPoiId, boolean registerPoiHits) {
            this(mx, my, mw, mh, centerWorldX, centerWorldZ, pxPerBlock, rotQuarter,
                    teamId, dimId, gameTick, showChunkGrid, showRelays, showPlayers,
                    showPois, selectedPoiId, registerPoiHits, registerPoiHits);
        }

        public ViewParams(int mx, int my, int mw, int mh,
                          double centerWorldX, double centerWorldZ,
                          double pxPerBlock, int rotQuarter,
                          String teamId, String dimId, long gameTick,
                          boolean showChunkGrid, boolean showRelays,
                          boolean showPlayers, boolean showPois,
                          @Nullable UUID selectedPoiId, boolean registerPoiHits, boolean allowPoiDrag) {
            this(mx, my, mw, mh, centerWorldX, centerWorldZ, pxPerBlock, MapTurn.up((rotQuarter & 3) * 90.0),
                    teamId, dimId, gameTick, showChunkGrid, showRelays, showPlayers,
                    showPois, selectedPoiId, registerPoiHits, allowPoiDrag);
        }

        public double worldToScreenX(double wx, double wz) {
            return mx + mw * 0.5 + turn.right(wx - centerWorldX, wz - centerWorldZ) * pxPerBlock;
        }

        public double worldToScreenY(double wx, double wz) {
            return my + mh * 0.5 + turn.down(wx - centerWorldX, wz - centerWorldZ) * pxPerBlock;
        }

        public double screenToWorldX(double sx, double sy) {
            double scale = Math.max(1e-6, pxPerBlock);
            return centerWorldX + turn.east((sx - (mx + mw * 0.5)) / scale, (sy - (my + mh * 0.5)) / scale);
        }

        public double screenToWorldZ(double sx, double sy) {
            double scale = Math.max(1e-6, pxPerBlock);
            return centerWorldZ + turn.south((sx - (mx + mw * 0.5)) / scale, (sy - (my + mh * 0.5)) / scale);
        }
    }

    /** Renders terrain, fog of war, chunk grid + age timers, relays, transponder players, and NATO POIs. */
    public static void renderBaseAndOverlays(CrtCanvas c, ViewParams v, double animTime) {
        renderTerrainAndGrid(c, v);
        renderOverlays(c, v, animTime);
    }

    /** Renders surface terrain tiles, fog-of-war, chunk grid, and compact top-left age timers. */
    public static void renderTerrainAndGrid(CrtCanvas c, ViewParams v) {
        int x0 = v.mx + 1;
        int y0 = v.my + 1;
        int x1 = v.mx + v.mw - 1;
        int y1 = v.my + v.mh - 1;
        if (x1 <= x0 || y1 <= y0) {
            return;
        }

        // Compute visible world chunk bounds & request any missing/newer tiles from server.
        double wxA = v.screenToWorldX(x0, y0);
        double wxB = v.screenToWorldX(x1, y1);
        double wxC = v.screenToWorldX(x1, y0);
        double wxD = v.screenToWorldX(x0, y1);
        double wzA = v.screenToWorldZ(x0, y0);
        double wzB = v.screenToWorldZ(x1, y1);
        double wzC = v.screenToWorldZ(x1, y0);
        double wzD = v.screenToWorldZ(x0, y1);

        int minWx = (int) Math.floor(Math.min(Math.min(wxA, wxB), Math.min(wxC, wxD)));
        int maxWx = (int) Math.ceil(Math.max(Math.max(wxA, wxB), Math.max(wxC, wxD)));
        int minWz = (int) Math.floor(Math.min(Math.min(wzA, wzB), Math.min(wzC, wzD)));
        int maxWz = (int) Math.ceil(Math.max(Math.max(wzA, wzB), Math.max(wzC, wzD)));

        int minCx = Math.floorDiv(minWx, 16);
        int maxCx = Math.floorDiv(maxWx, 16);
        int minCz = Math.floorDiv(minWz, 16);
        int maxCz = Math.floorDiv(maxWz, 16);

        ClientMapStore.requestViewport(v.teamId, v.dimId, minCx - 1, maxCx + 1, minCz - 1, maxCz + 1);

        double chunkPx = 16.0 * v.pxPerBlock;
        double invPpb = 1.0 / Math.max(1e-6, v.pxPerBlock);
        double halfW = v.mx + v.mw * 0.5;
        double halfH = v.my + v.mh * 0.5;

        // Clamp raster loop to active canvas clip rect so inner loop needs zero bounds checks
        int rx0 = Math.max(x0, c.clipX0());
        int ry0 = Math.max(y0, c.clipY0());
        int rx1 = Math.min(x1, c.clipX1());
        int ry1 = Math.min(y1, c.clipY1());
        if (rx1 <= rx0 || ry1 <= ry0) {
            return;
        }

        // Pre-resolve all visible chunk tiles once into a flat grid (eliminates HashMap lookups in pixel loop!)
        int gridMinCx = minCx - 1;
        int gridMinCz = minCz - 1;
        int gridW = (maxCx - minCx) + 3;
        int gridH = (maxCz - minCz) + 3;
        boolean useFlatGrid = gridW > 0 && gridH > 0 && (long) gridW * gridH <= 16_384L;
        MapColorGrade.TileMips[] tileGrid = null;
        if (useFlatGrid) {
            tileGrid = new MapColorGrade.TileMips[gridW * gridH];
            for (int gcz = 0; gcz < gridH; gcz++) {
                int rowOff = gcz * gridW;
                int cz = gridMinCz + gcz;
                for (int gcx = 0; gcx < gridW; gcx++) {
                    tileGrid[rowOff + gcx] = ClientMapStore.tile(v.teamId, v.dimId, gridMinCx + gcx, cz);
                }
            }
        }

        // Compute per-pixel DDA world deltas for fast incremental scanning across every row
        double dWxDx = v.turn.east(invPpb, 0);
        double dWzDx = v.turn.south(invPpb, 0);
        double dWxDy = v.turn.east(0, invPpb);
        double dWzDy = v.turn.south(0, invPpb);

        double startOx = (rx0 + 0.5 - halfW) * invPpb;
        double startOy = (ry0 + 0.5 - halfH) * invPpb;
        double rowWx = v.centerWorldX + v.turn.east(startOx, startOy);
        double rowWz = v.centerWorldZ + v.turn.south(startOx, startOy);

        for (int py = ry0; py < ry1; py++) {
            double wx = rowWx;
            double wz = rowWz;
            for (int px = rx0; px < rx1; px++) {
                int bwx = (int) Math.floor(wx);
                int bwz = (int) Math.floor(wz);
                int cx = bwx >> 4;
                int cz = bwz >> 4;
                MapColorGrade.TileMips mips;
                if (useFlatGrid) {
                    int gx = cx - gridMinCx;
                    int gz = cz - gridMinCz;
                    mips = (gx >= 0 && gx < gridW && gz >= 0 && gz < gridH)
                            ? tileGrid[gz * gridW + gx] : null;
                } else {
                    mips = ClientMapStore.tile(v.teamId, v.dimId, cx, cz);
                }
                int color = (mips != null)
                        ? mips.sample(bwx & 15, bwz & 15, chunkPx)
                        : ((((px + py) & 7) == 0) ? MapColorGrade.FOG_HATCH : MapColorGrade.FOG_BASE);
                c.setOpaquePixelUnchecked(px, py, color);
                wx += dWxDx;
                wz += dWzDx;
            }
            rowWx += dWxDy;
            rowWz += dWzDy;
        }

        // Visible 16x16 chunk gridlines (coarsens to 4x4 sector lines when zoomed far out)
        if (v.showChunkGrid && chunkPx >= 3.0 && !v.turn.isSquare()) {
            slantedGrid(c, v, chunkPx >= 7.0 ? 1 : 4, minCx, maxCx, minCz, maxCz);
        } else if (v.showChunkGrid && chunkPx >= 3.0) {
            int stepChunks = chunkPx >= 7.0 ? 1 : 4;
            boolean swapped = v.turn.cos() == 0;
            int firstCx = Math.floorDiv(minCx, stepChunks) * stepChunks;
            for (int cx = firstCx; cx <= maxCx + stepChunks; cx += stepChunks) {
                boolean sector = (cx & 3) == 0;
                int col = sector ? GRID_SECTOR : GRID_CHUNK;
                double wx = cx * 16.0;
                if (!swapped) {
                    int sx = (int) Math.round(v.worldToScreenX(wx, v.centerWorldZ));
                    if (sx >= x0 && sx < x1) {
                        c.drawVLine(sx, y0, y1 - y0, col);
                    }
                } else {
                    int sy = (int) Math.round(v.worldToScreenY(wx, v.centerWorldZ));
                    if (sy >= y0 && sy < y1) {
                        c.drawHLine(x0, sy, x1 - x0, col);
                    }
                }
            }
            int firstCz = Math.floorDiv(minCz, stepChunks) * stepChunks;
            for (int cz = firstCz; cz <= maxCz + stepChunks; cz += stepChunks) {
                boolean sector = (cz & 3) == 0;
                int col = sector ? GRID_SECTOR : GRID_CHUNK;
                double wz = cz * 16.0;
                if (!swapped) {
                    int sy = (int) Math.round(v.worldToScreenY(v.centerWorldX, wz));
                    if (sy >= y0 && sy < y1) {
                        c.drawHLine(x0, sy, x1 - x0, col);
                    }
                } else {
                    int sx = (int) Math.round(v.worldToScreenX(v.centerWorldX, wz));
                    if (sx >= x0 && sx < x1) {
                        c.drawVLine(sx, y0, y1 - y0, col);
                    }
                }
            }
        }

        // Compact top-left minutes-since-surveyed counter inside every surveyed chunk when zoom is legible
        if (v.showChunkGrid && chunkPx >= 20.0) {
            long refTick = Math.max(v.gameTick, ClientMapStore.latestServerTick());
            for (int cz = minCz; cz <= maxCz; cz++) {
                for (int cx = minCx; cx <= maxCx; cx++) {
                    MapColorGrade.TileMips mips = ClientMapStore.tile(v.teamId, v.dimId, cx, cz);
                    if (mips == null) {
                        continue;
                    }
                    // Find top-left screen pixel of this chunk (respecting map rotation)
                    double sx0 = v.worldToScreenX(cx * 16.0, cz * 16.0);
                    double sx1 = v.worldToScreenX((cx + 1) * 16.0, (cz + 1) * 16.0);
                    double sy0 = v.worldToScreenY(cx * 16.0, cz * 16.0);
                    double sy1 = v.worldToScreenY((cx + 1) * 16.0, (cz + 1) * 16.0);
                    // Lying at a slant it has no such corner, so there the badge goes in its middle
                    boolean square = v.turn.isSquare();
                    int tx = (int) Math.round(square ? Math.min(sx0, sx1) + 2 : (sx0 + sx1) / 2 - 3);
                    int ty = (int) Math.round(square ? Math.min(sy0, sy1) + 2 : (sy0 + sy1) / 2 - 2);
                    if (tx < x0 || ty < y0 || tx > x1 - 10 || ty > y1 - 7) {
                        continue;
                    }
                    long mins = Math.max(0L, refTick - mips.surveyedAtTick()) / ChunkTile.TICKS_PER_MINUTE;
                    String badge = ChunkTile.formatMinutesCompact(mins);
                    int col = mips.localUnsynced() ? AGE_LOCAL
                            : mins < 5L ? AGE_FRESH
                            : mins < 30L ? AGE_MID : AGE_STALE;
                    drawMicroText(c, tx, ty, badge, col);
                }
            }
        }
    }

    /** The chunk grid of a map that is turned by some odd angle. */
    private static void slantedGrid(CrtCanvas c, ViewParams v, int step, int minCx, int maxCx, int minCz, int maxCz) {
        int z0 = minCz * 16;
        int z1 = (maxCz + 1) * 16;
        for (int cx = Math.floorDiv(minCx, step) * step; cx <= maxCx + 1; cx += step) {
            gridLine(c, v, cx * 16, z0, cx * 16, z1, (cx & 3) == 0);
        }
        int x0 = minCx * 16;
        int x1 = (maxCx + 1) * 16;
        for (int cz = Math.floorDiv(minCz, step) * step; cz <= maxCz + 1; cz += step) {
            gridLine(c, v, x0, cz * 16, x1, cz * 16, (cz & 3) == 0);
        }
    }

    private static void gridLine(CrtCanvas c, ViewParams v, int x0, int z0, int x1, int z1, boolean sector) {
        c.drawLine((int) Math.round(v.worldToScreenX(x0, z0)), (int) Math.round(v.worldToScreenY(x0, z0)),
                (int) Math.round(v.worldToScreenX(x1, z1)), (int) Math.round(v.worldToScreenY(x1, z1)), sector ? GRID_SECTOR : GRID_CHUNK);
    }

    /** Renders relay bubbles, transponder player dots, and NATO APP-6 POIs. */
    public static void renderOverlays(CrtCanvas c, ViewParams v, double animTime) {
        long refTick = Math.max(v.gameTick, ClientMapStore.latestServerTick());

        // 1. Relay coverage bubbles (dashed cyan rings)
        if (v.showRelays) {
            for (MapOverlayPayload.RelayMarker relay : ClientMapStore.relays(v.teamId, v.dimId)) {
                int rx = (int) Math.round(v.worldToScreenX(relay.x(), relay.z()));
                int ry = (int) Math.round(v.worldToScreenY(relay.x(), relay.z()));
                int radPx = (int) Math.round(relay.rangeBlocks() * v.pxPerBlock);
                if (radPx >= 4 && radPx <= 1400) {
                    c.drawDashedCircle(rx, ry, radPx, relay.operational() ? 0xFF164A58 : 0xFF3A1D1D);
                }
                c.fillRect(rx - 1, ry - 1, 3, 3, relay.operational() ? CYAN : RED_DIM);
                if (relay.base()) { // a mast on a house
                    c.drawRect(rx - 3, ry - 3, 7, 7, relay.operational() ? CYAN : RED_DIM);
                    c.drawVLine(rx, ry - 8, 5, relay.operational() ? CYAN : RED_DIM);
                }
            }
        }

        // 2. Live & last-known transponder player markers
        if (v.showPlayers) {
            List<MapOverlayPayload.PlayerMarker> players = ClientMapStore.players(v.teamId, v.dimId);
            boolean pulse = ((int) (animTime / 5.0) & 1) == 0;
            for (MapOverlayPayload.PlayerMarker p : players) {
                int px = (int) Math.round(v.worldToScreenX(p.x(), p.z()));
                int py = (int) Math.round(v.worldToScreenY(p.x(), p.z()));
                if (px < v.mx + 2 || px > v.mx + v.mw - 3 || py < v.my + 2 || py > v.my + v.mh - 3) {
                    continue;
                }
                if (p.live()) {
                    if (p.transmittingRadio() && pulse) {
                        c.drawCircle(px, py, 6, AMBER);
                    }
                    c.fillRect(px - 2, py - 2, 5, 5, 0xFF0A2430);
                    c.drawRect(px - 2, py - 2, 5, 5, CYAN);
                    c.setPixel(px, py, WHITE);
                    // Short facing tick
                    double rad = Math.toRadians(p.yawDeg() - v.turn.degrees());
                    int fx = px + (int) Math.round(-Math.sin(rad) * 5.0);
                    int fy = py + (int) Math.round(Math.cos(rad) * 5.0);
                    c.drawLine(px, py, fx, fy, CYAN);
                    if (v.mw >= 180) {
                        String shortName = p.name().length() > 8 ? p.name().substring(0, 8) : p.name();
                        c.drawText(px + 5, py - 3, shortName, CYAN, 1);
                    }
                } else {
                    c.drawRect(px - 2, py - 2, 5, 5, AMBER_DIM);
                    if (v.mw >= 180) {
                        long mins = Math.max(0L, refTick - p.lastSeenTick()) / ChunkTile.TICKS_PER_MINUTE;
                        c.drawText(px + 5, py - 3, "?" + ChunkTile.formatMinutesCompact(mins), AMBER_DIM, 1);
                    }
                }
            }
        }

        // 2b. For somebody in a plane with the tablet open: the radars that plane hears, and what its own sees
        AirSensors.Picture air = SensorHud.aboard();
        if (air != null) {
            drawAirPicture(c, v, air);
        }

        // 3. POIs (icon + priority color ONLY until hovered/clicked)
        if (v.showPois) {
            for (TacticalPoi poi : ClientMapStore.pois(v.teamId, v.dimId)) {
                int px = (int) Math.round(v.worldToScreenX(poi.x(), poi.z()));
                int py = (int) Math.round(v.worldToScreenY(poi.x(), poi.z()));
                if (px < v.mx + 4 || px > v.mx + v.mw - 5 || py < v.my + 4 || py > v.my + v.mh - 5) {
                    continue;
                }
                boolean selected = poi.id().equals(v.selectedPoiId);
                boolean stale = Sighting.isStale(poi, refTick);
                drawNatoPoiSymbol(c, px, py, poi.priority(), poi.category(), selected);
                if (stale) {
                    dim(c, px, py);
                }
                if (v.registerPoiHits) {
                    String actionHint = v.allowPoiDrag ? "Click to inspect · Drag to move" : "Click to inspect";
                    long minutes = Math.max(0, refTick - poi.createdAtTick()) / ChunkTile.TICKS_PER_MINUTE;
                    String seen = !Sighting.isOpen(poi) ? "" : "Seen by a drone " + (minutes < 1 ? "just now" : ChunkTile.formatMinutesCompact(minutes) + " ago")
                            + ", within " + Sighting.ROUGH + " blocks" + (stale ? ". Probably gone" : "") + "\n";
                    String tip = poi.title() + "\n" + seen + poi.priority().label() + " · " + poi.category().shortCode()
                            + " · (" + poi.x() + ", " + poi.z() + ")\n" + actionHint;
                    c.registerHit(POI_HIT_PREFIX + poi.id(), px - 6, py - 6, 13, 13, tip);
                }
            }
        }
    }

    /** Every other dot dark, so that a mark looks faded. */
    private static void dim(CrtCanvas c, int cx, int cy) {
        for (int y = -5; y <= 5; y++) {
            for (int x = -5; x <= 5; x++) {
                if ((x + y & 1) == 0) {
                    c.setPixel(cx + x, cy + y, 0xFF060B08);
                }
            }
        }
    }

    private static void drawAirPicture(CrtCanvas c, ViewParams v, AirSensors.Picture air) {
        var me = Minecraft.getInstance().player;
        if (me == null) {
            return;
        }
        int ox = (int) Math.round(v.worldToScreenX(me.getX(), me.getZ()));
        int oy = (int) Math.round(v.worldToScreenY(me.getX(), me.getZ()));
        for (AirSensors.Heard one : air.heard()) {
            int colour = one.friendly() ? CYAN : one.quiet() ? AMBER_DIM : AMBER;
            if (one.place().isEmpty()) {
                c.drawDashedLine(ox, oy, (int) Math.round(v.worldToScreenX(me.getX() + one.way().x * HEARD_LINE, me.getZ() + one.way().z * HEARD_LINE)),
                        (int) Math.round(v.worldToScreenY(me.getX() + one.way().x * HEARD_LINE, me.getZ() + one.way().z * HEARD_LINE)), colour);
                continue;
            }
            int px = (int) Math.round(v.worldToScreenX(one.place().get().x, one.place().get().z));
            int py = (int) Math.round(v.worldToScreenY(one.place().get().x, one.place().get().z));
            c.drawDiamond(px, py, 4, colour);
            c.drawDiamond(px, py, 6, colour);
            c.drawText(px + 9, py - 3, one.flies() ? "JET" : "RADAR", colour, 1);
        }
        for (AirSensors.Contact one : air.contacts()) {
            int px = (int) Math.round(v.worldToScreenX(one.at().x, one.at().z));
            int py = (int) Math.round(v.worldToScreenY(one.at().x, one.at().z));
            if (one.coasting()) {
                int dimCol = one.friendly() ? 0x9033DDFF : 0x9055AA66;
                c.drawDiamond(px, py, 3, dimCol);
                c.drawText(px + 6, py - 3, "CST", dimCol, 1);
            } else {
                c.fillDiamond(px, py, 3, one.friendly() ? CYAN : GREEN_BLIP);
            }
        }
    }

    /** Draws a compact NATO APP-6 frame + category glyph (no floating text clutter). */
    public static void drawNatoPoiSymbol(CrtCanvas c, int cx, int cy,
                                         TacticalPoi.Priority prio, TacticalPoi.Category cat, boolean selected) {
        int col = prio.argb();
        // Dark halo backing for contrast over any terrain
        c.fillRect(cx - 4, cy - 4, 9, 9, 0xFF060B08);

        // Affiliation / priority frame shape
        switch (prio) {
            case HIGH_HOSTILE -> {
                // NATO Hostile Red Diamond
                c.drawLine(cx, cy - 5, cx + 5, cy, col);
                c.drawLine(cx + 5, cy, cx, cy + 5, col);
                c.drawLine(cx, cy + 5, cx - 5, cy, col);
                c.drawLine(cx - 5, cy, cx, cy - 5, col);
            }
            case MEDIUM_SUSPECT -> {
                // NATO Suspect Amber Corner Brackets
                c.drawHLine(cx - 4, cy - 4, 3, col);
                c.drawVLine(cx - 4, cy - 4, 3, col);
                c.drawHLine(cx + 2, cy - 4, 3, col);
                c.drawVLine(cx + 4, cy - 4, 3, col);
                c.drawHLine(cx - 4, cy + 4, 3, col);
                c.drawVLine(cx - 4, cy + 2, 3, col);
                c.drawHLine(cx + 2, cy + 4, 3, col);
                c.drawVLine(cx + 4, cy + 2, 3, col);
            }
            case FRIENDLY -> {
                // NATO Friendly Cyan Rectangle
                c.drawRect(cx - 5, cy - 3, 11, 7, col);
            }
            case LOW_INFO -> {
                // NATO Neutral/Info Green Square
                c.drawRect(cx - 4, cy - 4, 9, 9, col);
            }
        }

        // Compact 3x3 / 5x5 NATO category glyph inside frame
        switch (cat) {
            case TARGET -> {
                c.drawHLine(cx - 2, cy, 5, WHITE);
                c.drawVLine(cx, cy - 2, 5, WHITE);
            }
            case INFANTRY -> {
                c.drawLine(cx - 2, cy - 2, cx + 2, cy + 2, WHITE);
                c.drawLine(cx + 2, cy - 2, cx - 2, cy + 2, WHITE);
            }
            case SAM -> {
                c.drawVLine(cx, cy - 2, 5, WHITE);
                c.setPixel(cx - 1, cy - 1, WHITE);
                c.setPixel(cx + 1, cy - 1, WHITE);
            }
            case RADAR -> {
                c.setPixel(cx - 1, cy - 1, WHITE);
                c.setPixel(cx, cy, WHITE);
                c.setPixel(cx + 1, cy - 1, WHITE);
                c.drawHLine(cx - 1, cy + 1, 3, WHITE);
            }
            case BASE -> {
                c.fillRect(cx - 1, cy - 1, 3, 3, WHITE);
            }
            case SUPPLY -> {
                c.drawHLine(cx - 2, cy - 1, 5, WHITE);
                c.drawHLine(cx - 2, cy + 1, 5, WHITE);
            }
            case RALLY -> {
                c.drawVLine(cx - 1, cy - 2, 5, WHITE);
                c.drawHLine(cx - 1, cy - 2, 3, WHITE);
                c.drawHLine(cx - 1, cy, 3, WHITE);
            }
            case INTEL -> {
                c.setPixel(cx, cy - 1, WHITE);
                c.setPixel(cx - 1, cy + 1, WHITE);
                c.setPixel(cx + 1, cy + 1, WHITE);
            }
        }

        if (selected) {
            c.drawRect(cx - 7, cy - 7, 15, 15, WHITE);
        }
    }

    /** Crisp 3x5 micro bitmap font for chunk staleness badges ("0", "14m", "2h", "1d"). */
    private static void drawMicroText(CrtCanvas c, int x, int y, String text, int color) {
        int curX = x;
        for (int i = 0; i < text.length(); i++) {
            int glyph = microGlyph(text.charAt(i));
            for (int row = 0; row < 5; row++) {
                for (int col = 0; col < 3; col++) {
                    if (((glyph >> (14 - (row * 3 + col))) & 1) != 0) {
                        c.setPixel(curX + col, y + row, color);
                    }
                }
            }
            curX += 4;
        }
    }

    private static int microGlyph(char ch) {
        return switch (ch) {
            case '0' -> 0b111_101_101_101_111;
            case '1' -> 0b010_110_010_010_111;
            case '2' -> 0b111_001_111_100_111;
            case '3' -> 0b111_001_111_001_111;
            case '4' -> 0b101_101_111_001_001;
            case '5' -> 0b111_100_111_001_111;
            case '6' -> 0b111_100_111_101_111;
            case '7' -> 0b111_001_010_010_010;
            case '8' -> 0b111_101_111_101_111;
            case '9' -> 0b111_101_111_001_111;
            case 'm', 'M' -> 0b000_101_111_101_101;
            case 'h', 'H' -> 0b100_100_111_101_101;
            case 'd', 'D' -> 0b001_001_111_101_111;
            default -> 0b000_000_010_000_000;
        };
    }
}
