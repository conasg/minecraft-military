package com.conasg.modernwarfare.mc.client.monitor;

import com.conasg.modernengineering.mc.client.display.CrtCanvas;
import com.conasg.modernwarfare.core.MissileConfig;
import com.conasg.modernwarfare.core.flight.FlightRoute;
import com.conasg.modernwarfare.core.map.SmoothLine;
import com.conasg.modernwarfare.core.map.TacticalPoi;
import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.survey.Route;
import com.conasg.modernwarfare.core.vehicle.FlakAim;
import com.conasg.modernwarfare.mc.ModernWarfareRegistries;
import com.conasg.modernwarfare.mc.PanelBlockEntity;
import com.conasg.modernwarfare.mc.monitor.StrikeState;
import com.conasg.modernwarfare.mc.network.StrikeRoutePayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.core.BlockPos;

import java.util.ArrayList;
import java.util.List;

import static com.conasg.modernengineering.mc.client.display.CrtCanvas.CYAN;
import static com.conasg.modernengineering.mc.client.display.CrtCanvas.RED;
import static com.conasg.modernengineering.mc.client.display.CrtCanvas.WHITE;

/** The way to the target on a Strike Monitor's map, while somebody draws it and afterwards. */
public final class StrikeRouteDraft {

    /** How near the pointer has to be to a corner or a line to take hold of it, in pixels. */
    private static final int NEAR = 6;
    private static final int REMEMBERS = 30;
    /** If the server has not taken a change after so long, its own route counts again. */
    private static final long GIVES_UP = 2000;
    private static final int NOTHING = -1;
    private static final int TARGET = -2;
    private static final int REACH_RING = 0xFF8A2C2C;

    /** Whether clicks on the map draw. */
    boolean drawing;
    private List<BlockPos> corners = List.of();
    private final List<List<BlockPos>> before = new ArrayList<>();
    private int held = NOTHING;
    private boolean changed;
    private long sentAt;

    /** Takes over what the server has, unless somebody here is changing it. */
    void sync(PanelBlockEntity panel) {
        List<BlockPos> known = panel.strikeState().route();
        if (changed && held == NOTHING && (known.equals(corners) || System.currentTimeMillis() - sentAt > GIVES_UP)) {
            changed = false;
        }
        if (!changed) {
            corners = known;
        }
    }

    boolean isEmpty() {
        return corners.isEmpty();
    }

    boolean canUndo() {
        return !before.isEmpty();
    }

    void undo(PanelBlockEntity panel) {
        if (canUndo()) {
            corners = before.removeLast();
            send(panel);
        }
    }

    void clear(PanelBlockEntity panel) {
        if (!isEmpty()) {
            remember();
            corners = List.of();
            send(panel);
        }
    }

    private void remember() {
        before.add(corners);
        if (before.size() > REMEMBERS) {
            before.removeFirst();
        }
    }

    private void send(PanelBlockEntity panel) {
        changed = true;
        sentAt = System.currentTimeMillis();
        ClientPlayNetworking.send(new StrikeRoutePayload(panel.getBlockPos(), corners));
    }

    // --- The mouse ---

    /** Takes hold of the target, a corner, or the line between two; anywhere else puts down a new corner. */
    void press(PanelBlockEntity panel, MonitorViewState state, int cx, int cy) {
        held = cornerAt(panel, state, cx, cy);
        if (held != NOTHING) {
            remember();
            return;
        }
        BlockPos target = target(panel, state);
        if (isNear(panel, state, target, cx, cy)) {
            held = TARGET;
            return;
        }
        if (corners.size() >= FlightRoute.MOST_CORNERS) {
            return;
        }
        remember();
        List<BlockPos> now = new ArrayList<>(corners);
        held = sideAt(panel, state, cx, cy);
        now.add(held, under(panel, state, cx, cy));
        corners = List.copyOf(now);
        changed = true;
    }

    void drag(PanelBlockEntity panel, MonitorViewState state, int cx, int cy) {
        if (held == TARGET) {
            StrikeMonitorApp.aimAtCanvasPoint(panel, state, cx, cy);
        } else if (held >= 0 && held < corners.size() && state.isInMap(cx, cy)) {
            List<BlockPos> now = new ArrayList<>(corners);
            now.set(held, under(panel, state, cx, cy));
            corners = List.copyOf(now);
            changed = true;
        }
    }

    /** @return whether it was the target that was let go */
    boolean release(PanelBlockEntity panel) {
        boolean target = held == TARGET;
        if (held >= 0) {
            send(panel);
        }
        held = NOTHING;
        return target;
    }

    /** @return whether there was a corner here to take away */
    boolean remove(PanelBlockEntity panel, MonitorViewState state, int cx, int cy) {
        int at = cornerAt(panel, state, cx, cy);
        if (at == NOTHING) {
            return false;
        }
        remember();
        List<BlockPos> now = new ArrayList<>(corners);
        now.remove(at);
        corners = List.copyOf(now);
        send(panel);
        return true;
    }

    private static BlockPos under(PanelBlockEntity panel, MonitorViewState state, int cx, int cy) {
        BlockPos origin = panel.getBlockPos();
        return new BlockPos((int) Math.round(origin.getX() + state.screenToRelX(cx, cy)), 0, (int) Math.round(origin.getZ() + state.screenToRelZ(cx, cy)));
    }

    private static BlockPos target(PanelBlockEntity panel, MonitorViewState state) {
        return new BlockPos(state.parseX(panel), 0, state.parseZ(panel));
    }

    private static boolean isNear(PanelBlockEntity panel, MonitorViewState state, BlockPos place, int cx, int cy) {
        return Math.hypot(sx(panel, state, place.getX(), place.getZ()) - cx, sy(panel, state, place.getX(), place.getZ()) - cy) <= NEAR;
    }

    private int cornerAt(PanelBlockEntity panel, MonitorViewState state, int cx, int cy) {
        for (int i = corners.size() - 1; i >= 0; i--) {
            if (isNear(panel, state, corners.get(i), cx, cy)) {
                return i;
            }
        }
        return NOTHING;
    }

    /** Where in the order a new corner belongs: between two others if the pointer is on the line there, else last. */
    private int sideAt(PanelBlockEntity panel, MonitorViewState state, int cx, int cy) {
        List<Vec3> all = all(panel, state);
        Vec3 at = place(under(panel, state, cx, cy));
        for (int i = 0; i + 1 < all.size(); i++) {
            if (Route.fromSegment(at, all.get(i), all.get(i + 1)) * state.mapPixelsPerBlock < NEAR) {
                return i;
            }
        }
        return corners.size();
    }

    // --- What it means ---

    /** What it is for: the missiles, or the drones if there are only those. */
    private static MissileConfig flier(StrikeState strike) {
        return (strike.cruiseReady() == 0 && strike.owaReady() > 0
                ? ModernWarfareRegistries.OWA_DRONE_ITEM : ModernWarfareRegistries.MISSILE_ITEM).airframeConfig();
    }

    private static Vec3 place(BlockPos at) {
        return new Vec3(at.getX(), 0, at.getZ());
    }

    private List<Vec3> all(PanelBlockEntity panel, MonitorViewState state) {
        List<Vec3> all = new ArrayList<>();
        all.add(place(panel.getBlockPos()));
        corners.forEach(at -> all.add(place(at)));
        all.add(place(target(panel, state)));
        return all;
    }

    /** Air defences that are marked on the map and not known to be friendly. */
    private static List<Vec3> dangers(List<TacticalPoi> marks) {
        return marks.stream().filter(one -> one.category() == TacticalPoi.Category.SAM && one.priority() != TacticalPoi.Priority.FRIENDLY)
                .map(one -> new Vec3(one.x(), 0, one.z())).toList();
    }

    /**
     * What to tell the operator.
     *
     * @param length    in blocks
     * @param seconds   until it is there
     * @param reaches   whether the fuel lasts
     * @param inDanger  whether it passes within reach of an air defence that is on the map
     */
    record Summary(int length, int seconds, boolean reaches, boolean inDanger) {
    }

    Summary summary(PanelBlockEntity panel, MonitorViewState state, List<TacticalPoi> marks) {
        MissileConfig flier = flier(panel.strikeState());
        SmoothLine line = FlightRoute.line(all(panel, state), flier);
        List<Vec3> dangers = dangers(marks);
        return new Summary((int) Math.round(line.length()), (int) Math.round(FlightRoute.seconds(line.length(), flier)),
                FlightRoute.reaches(line.length(), flier), line.points().stream().anyMatch(at -> isIn(at, dangers)));
    }

    private static boolean isIn(Vec3 at, List<Vec3> dangers) {
        return dangers.stream().anyMatch(one -> one.horizontalDistance(at) < FlakAim.REACH);
    }

    // --- Drawing ---

    private static int sx(PanelBlockEntity panel, MonitorViewState state, double wx, double wz) {
        return (int) Math.round(state.worldToScreenX(wx - panel.getBlockPos().getX(), wz - panel.getBlockPos().getZ()));
    }

    private static int sy(PanelBlockEntity panel, MonitorViewState state, double wx, double wz) {
        return (int) Math.round(state.worldToScreenY(wx - panel.getBlockPos().getX(), wz - panel.getBlockPos().getZ()));
    }

    void draw(CrtCanvas c, PanelBlockEntity panel, MonitorViewState state, List<TacticalPoi> marks) {
        List<Vec3> dangers = dangers(marks);
        for (Vec3 one : dangers) {
            c.drawCircle(sx(panel, state, one.x(), one.z()), sy(panel, state, one.x(), one.z()), (int) Math.round(FlakAim.REACH * state.mapPixelsPerBlock), REACH_RING);
        }
        List<Vec3> line = FlightRoute.line(all(panel, state), flier(panel.strikeState())).points();
        for (int i = 1; i < line.size(); i++) {
            Vec3 a = line.get(i - 1);
            Vec3 b = line.get(i);
            c.drawThickLine(sx(panel, state, a.x(), a.z()), sy(panel, state, a.x(), a.z()), sx(panel, state, b.x(), b.z()), sy(panel, state, b.x(), b.z()),
                    isIn(b, dangers) ? RED : CYAN);
        }
        int hovered = drawing && state.localFocused ? cornerAt(panel, state, state.hoverX, state.hoverY) : NOTHING;
        for (int i = 0; i < corners.size(); i++) {
            int px = sx(panel, state, corners.get(i).getX(), corners.get(i).getZ());
            int py = sy(panel, state, corners.get(i).getX(), corners.get(i).getZ());
            c.fillRect(px - 2, py - 2, 5, 5, i == hovered || i == held ? WHITE : 0xFF0A2430);
            c.drawRect(px - 3, py - 3, 7, 7, CYAN);
        }
    }
}
