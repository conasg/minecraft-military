package com.conasg.modernwarfare.mc.client.monitor;

import com.conasg.modernwarfare.mc.PanelBlockEntity;
import com.conasg.modernwarfare.mc.radar.CoastedBlip;
import com.conasg.modernwarfare.mc.radar.ScopeBlip;
import com.conasg.modernwarfare.mc.radar.SiteAsset;
import net.minecraft.core.BlockPos;
import org.jetbrains.annotations.Nullable;

import com.conasg.modernwarfare.mc.client.map.StrikeRouteDraft;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Client-side transient UI state associated with a single wall monitor master. */
public final class MonitorViewState {

    private static final int MAX_TRAIL = 18;
    private static final double MIN_HALF_SPAN = 6.0;
    private static final double MAX_HALF_SPAN = 4000.0;

    private final Map<Long, Deque<TrailPoint>> trails = new HashMap<>();

    // Interactive hover (only active while local player has Focus Mode open on this monitor)
    public boolean localFocused;
    public int hoverX = -1;
    public int hoverY = -1;
    @Nullable
    public String hoveredId;

    // Air Defence tactical grid viewport & selections
    public long selectedTrackId = Long.MIN_VALUE;
    @Nullable
    public BlockPos selectedAssetPos;
    public boolean inspectingAsset;
    public boolean renamingAsset;
    public String renameBuffer = "";

    public double mapCenterX;
    public double mapCenterZ;
    public double mapHalfSpan; // <= 0 triggers auto-init from displayRange
    public int mapRotQuarter = -1; // -1 = uninitialized, 0=N up, 1=E up, 2=S up, 3=W up
    public boolean showCoverage = true;
    public boolean showChunkGrid = true;
    public boolean showRelays = false;
    @Nullable
    public java.util.UUID selectedPoiId;
    public int mapX;
    public int mapY;
    public int mapW;
    public int mapH;
    public double mapPixelsPerBlock = 1.0;

    // Hostile track chime deduplication
    public final Set<Long> seenHostileIds = new HashSet<>();
    public boolean hostilesInitialized;
    public long lastAlertMs;

    // Strike app coordinate editor state
    public String xText = "";
    public String yText = "";
    public String zText = "";
    public int focusedCoord = -1; // -1 none, 0=X, 1=Y, 2=Z
    private boolean coordsDirty;
    @Nullable
    private BlockPos lastSyncedTarget;

    /** The way to the target. */
    public final StrikeRouteDraft route = new StrikeRouteDraft();

    // UAV app selection
    public int selectedDroneId = -1;

    public void updateTrails(List<ScopeBlip> blips, List<CoastedBlip> coasted) {
        Set<Long> present = new HashSet<>();
        for (ScopeBlip b : blips) {
            if (b.interceptor()) {
                continue;
            }
            present.add(b.id());
            Deque<TrailPoint> history = trails.computeIfAbsent(b.id(), ignored -> new ArrayDeque<>());
            TrailPoint last = history.peekLast();
            if (last == null || Math.hypot(b.dx() - last.x, b.dz() - last.z) > 0.6) {
                history.addLast(new TrailPoint(b.dx(), b.dz()));
                while (history.size() > MAX_TRAIL) {
                    history.removeFirst();
                }
            }
        }
        // Keep historical breadcrumb trails alive while contacts are coasting across radar gaps
        for (CoastedBlip cb : coasted) {
            present.add(cb.id());
        }
        trails.keySet().retainAll(present);
    }

    public Map<Long, Deque<TrailPoint>> trails() {
        return trails;
    }

    public void ensureMapInitialized(double displayRange, net.minecraft.core.Direction screenFacing) {
        if (mapRotQuarter < 0) {
            // Default map UP to the direction the operator is looking through the wall monitor
            mapRotQuarter = switch (screenFacing.getOpposite()) {
                case EAST -> 1;
                case SOUTH -> 2;
                case WEST -> 3;
                default -> 0;
            };
        }
        if (mapHalfSpan <= 0.0) {
            resetMap(displayRange);
        }
    }

    public int mapRotQuarter() {
        return Math.max(0, mapRotQuarter & 3);
    }

    public void rotateMapCW() {
        mapRotQuarter = (mapRotQuarter() + 1) & 3;
    }

    public String mapUpCompassLabel() {
        return switch (mapRotQuarter()) {
            case 1 -> "E";
            case 2 -> "S";
            case 3 -> "W";
            default -> "N";
        };
    }

    /** Project a world-space relative vector (dx, dz) into rotated screen-space X (right) in blocks. */
    public double worldToScreenBlocksX(double dx, double dz) {
        return switch (mapRotQuarter()) {
            case 1 -> dz;
            case 2 -> -dx;
            case 3 -> -dz;
            default -> dx;
        };
    }

    /** Project a world-space relative vector (dx, dz) into rotated screen-space Y (down) in blocks. */
    public double worldToScreenBlocksY(double dx, double dz) {
        return switch (mapRotQuarter()) {
            case 1 -> -dx;
            case 2 -> -dz;
            case 3 -> dx;
            default -> dz;
        };
    }

    /** Inverse projection: screen-space offset (ox, oy) in blocks -> world relative dX. */
    public double screenToWorldBlocksX(double ox, double oy) {
        return switch (mapRotQuarter()) {
            case 1 -> -oy;
            case 2 -> -ox;
            case 3 -> oy;
            default -> ox;
        };
    }

    /** Inverse projection: screen-space offset (ox, oy) in blocks -> world relative dZ. */
    public double screenToWorldBlocksZ(double ox, double oy) {
        return switch (mapRotQuarter()) {
            case 1 -> ox;
            case 2 -> -oy;
            case 3 -> -ox;
            default -> oy;
        };
    }

    public double worldToScreenX(double relX, double relZ) {
        return (mapX + mapW * 0.5)
                + worldToScreenBlocksX(relX - mapCenterX, relZ - mapCenterZ) * mapPixelsPerBlock;
    }

    public double worldToScreenY(double relX, double relZ) {
        return (mapY + mapH * 0.5)
                + worldToScreenBlocksY(relX - mapCenterX, relZ - mapCenterZ) * mapPixelsPerBlock;
    }

    public double screenToRelX(int canvasX, int canvasY) {
        double scale = Math.max(0.001, mapPixelsPerBlock);
        double ox = (canvasX - (mapX + mapW * 0.5)) / scale;
        double oy = (canvasY - (mapY + mapH * 0.5)) / scale;
        return mapCenterX + screenToWorldBlocksX(ox, oy);
    }

    public double screenToRelZ(int canvasX, int canvasY) {
        double scale = Math.max(0.001, mapPixelsPerBlock);
        double ox = (canvasX - (mapX + mapW * 0.5)) / scale;
        double oy = (canvasY - (mapY + mapH * 0.5)) / scale;
        return mapCenterZ + screenToWorldBlocksZ(ox, oy);
    }

    public void panByScreenPixels(double dCanvasX, double dCanvasY) {
        double scale = Math.max(0.001, mapPixelsPerBlock);
        double ox = -dCanvasX / scale;
        double oy = -dCanvasY / scale;
        panMap(screenToWorldBlocksX(ox, oy), screenToWorldBlocksZ(ox, oy));
    }

    public void resetMap(double displayRange) {
        mapCenterX = 0.0;
        mapCenterZ = 0.0;
        mapHalfSpan = clampSpan(Math.max(120.0, displayRange * 1.10));
    }

    public void zoomMap(double factor, double anchorRelX, double anchorRelZ) {
        if (mapHalfSpan <= 0.0) {
            return;
        }
        double next = clampSpan(mapHalfSpan * factor);
        double ratio = next / mapHalfSpan;
        mapCenterX = anchorRelX - (anchorRelX - mapCenterX) * ratio;
        mapCenterZ = anchorRelZ - (anchorRelZ - mapCenterZ) * ratio;
        mapHalfSpan = next;
    }

    public void panMap(double deltaWorldX, double deltaWorldZ) {
        mapCenterX = Math.max(-16000.0, Math.min(16000.0, mapCenterX + deltaWorldX));
        mapCenterZ = Math.max(-16000.0, Math.min(16000.0, mapCenterZ + deltaWorldZ));
    }

    public void fitMap(List<SiteAsset> assets, List<ScopeBlip> blips, List<CoastedBlip> coasted, double fallbackRange) {
        double minX = 0.0, maxX = 0.0, minZ = 0.0, maxZ = 0.0;
        boolean any = false;
        for (SiteAsset a : assets) {
            minX = Math.min(minX, a.dx());
            maxX = Math.max(maxX, a.dx());
            minZ = Math.min(minZ, a.dz());
            maxZ = Math.max(maxZ, a.dz());
            any = true;
        }
        for (ScopeBlip b : blips) {
            minX = Math.min(minX, b.dx());
            maxX = Math.max(maxX, b.dx());
            minZ = Math.min(minZ, b.dz());
            maxZ = Math.max(maxZ, b.dz());
            any = true;
        }
        for (CoastedBlip cb : coasted) {
            minX = Math.min(minX, Math.min(cb.lastDx(), cb.predictedDx(0f)));
            maxX = Math.max(maxX, Math.max(cb.lastDx(), cb.predictedDx(0f)));
            minZ = Math.min(minZ, Math.min(cb.lastDz(), cb.predictedDz(0f)));
            maxZ = Math.max(maxZ, Math.max(cb.lastDz(), cb.predictedDz(0f)));
            any = true;
        }
        if (!any) {
            resetMap(fallbackRange);
            return;
        }
        mapCenterX = (minX + maxX) * 0.5;
        mapCenterZ = (minZ + maxZ) * 0.5;
        double spanX = (maxX - minX) * 0.5;
        double spanZ = (maxZ - minZ) * 0.5;
        double desired = Math.max(Math.max(spanX, spanZ) * 1.35, Math.min(fallbackRange * 0.75, 140.0));
        mapHalfSpan = clampSpan(desired);
    }

    public boolean isInMap(int canvasX, int canvasY) {
        return mapW > 0 && mapH > 0
                && canvasX >= mapX && canvasX < mapX + mapW
                && canvasY >= mapY && canvasY < mapY + mapH;
    }

    private static double clampSpan(double span) {
        return Math.max(MIN_HALF_SPAN, Math.min(MAX_HALF_SPAN, span));
    }

    /** Keep Strike coordinate text boxes in sync with server target unless user is actively editing. */
    public void syncStrikeCoords(PanelBlockEntity panel) {
        BlockPos srv = panel.strikeState().target();
        if (srv == null) {
            if (!coordsDirty && xText.isEmpty() && yText.isEmpty() && zText.isEmpty()) {
                BlockPos pos = panel.getBlockPos();
                xText = Integer.toString(pos.getX());
                yText = Integer.toString(pos.getY());
                zText = Integer.toString(pos.getZ());
            }
            return;
        }
        if (!coordsDirty && !srv.equals(lastSyncedTarget)) {
            xText = Integer.toString(srv.getX());
            yText = Integer.toString(srv.getY());
            zText = Integer.toString(srv.getZ());
            lastSyncedTarget = srv;
        }
    }

    public void setStrikeCoords(int x, int y, int z) {
        xText = Integer.toString(x);
        yText = Integer.toString(y);
        zText = Integer.toString(z);
        coordsDirty = true;
    }

    public void markCoordsClean(@Nullable BlockPos target) {
        coordsDirty = false;
        lastSyncedTarget = target;
    }

    public void markCoordsDirty() {
        coordsDirty = true;
    }

    public int parseX(PanelBlockEntity panel) {
        return parseCoord(xText, panel.getBlockPos().getX());
    }

    public int parseY(PanelBlockEntity panel) {
        return parseCoord(yText, panel.getBlockPos().getY());
    }

    public int parseZ(PanelBlockEntity panel) {
        return parseCoord(zText, panel.getBlockPos().getZ());
    }

    public String coordText(int index) {
        return switch (index) {
            case 0 -> xText;
            case 1 -> yText;
            case 2 -> zText;
            default -> "";
        };
    }

    public void setCoordText(int index, String value) {
        switch (index) {
            case 0 -> xText = value;
            case 1 -> yText = value;
            case 2 -> zText = value;
            default -> {
            }
        }
        coordsDirty = true;
    }

    private static int parseCoord(String text, int fallback) {
        try {
            return Integer.parseInt(text.trim());
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }

    public boolean isHovered(String id) {
        return localFocused && id.equals(hoveredId);
    }

    public record TrailPoint(float x, float z) {
    }
}
