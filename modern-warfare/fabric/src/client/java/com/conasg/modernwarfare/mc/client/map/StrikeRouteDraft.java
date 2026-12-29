package com.conasg.modernwarfare.mc.client.map;

import com.conasg.modernengineering.mc.client.display.CrtCanvas;
import com.conasg.modernwarfare.core.MissileConfig;
import com.conasg.modernwarfare.core.flight.FlightRoute;
import com.conasg.modernwarfare.core.map.SmoothLine;
import com.conasg.modernwarfare.core.map.TacticalPoi;
import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.survey.Route;
import com.conasg.modernwarfare.core.vehicle.FlakAim;
import net.minecraft.core.BlockPos;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

import static com.conasg.modernengineering.mc.client.display.CrtCanvas.CYAN;
import static com.conasg.modernengineering.mc.client.display.CrtCanvas.RED;
import static com.conasg.modernengineering.mc.client.display.CrtCanvas.WHITE;

/**
 * The way that cruise missiles take to the target, while somebody draws it on a map and afterwards. A Strike Monitor and the
 * tablet both have one.
 */
public final class StrikeRouteDraft {

    /** How near the pointer has to be to a corner or a line to take hold of it, in pixels. */
    private static final int NEAR = 6;
    private static final int REMEMBERS = 30;
    /** If the server has not taken a change after so long, its own route counts again. */
    private static final long GIVES_UP = 2000;
    private static final int NOTHING = -1;
    private static final int TARGET = -2;
    private static final int REACH_RING = 0xFF8A2C2C;

    /** The map that it is drawn on, and what it is for. */
    public interface Chart {
        int x(double wx, double wz);

        int y(double wx, double wz);

        /** The place under the pointer. */
        BlockPos under(int cx, int cy);

        /** Pixels for each block. */
        double scale();

        boolean has(int cx, int cy);

        /** Where the missile starts from. */
        Vec3 start();

        /** What it goes for, or null if nobody has said. */
        @Nullable
        BlockPos target();

        /** Moves the target to where the pointer is. */
        void aim(int cx, int cy);

        MissileConfig flier();

        /** The corners as the server knows them. */
        List<BlockPos> known();

        void send(List<BlockPos> corners);

        /** Something on the move has done the first corner when it is this near to it. */
        default double passes() {
            return 0;
        }
    }

    /** Whether clicks on the map draw. */
    public boolean drawing;
    private List<BlockPos> corners = List.of();
    private final List<List<BlockPos>> before = new ArrayList<>();
    private int held = NOTHING;
    private boolean changed;
    private long sentAt;

    /** Takes over what the server has, unless somebody here is changing it. */
    public void sync(Chart chart) {
        List<BlockPos> known = chart.known();
        if (changed && held == NOTHING && (known.equals(corners) || System.currentTimeMillis() - sentAt > GIVES_UP)) {
            changed = false;
        }
        if (!changed) {
            corners = known;
            return;
        }
        // The server drops corners behind a plane, so do not hand it one back after a long drag
        while (held != 0 && !corners.isEmpty() && place(corners.getFirst()).horizontalDistance(chart.start()) < chart.passes()) {
            corners = corners.subList(1, corners.size());
            held = held > 0 ? held - 1 : held;
        }
    }

    public boolean isEmpty() {
        return corners.isEmpty();
    }

    public boolean canUndo() {
        return !before.isEmpty();
    }

    public void undo(Chart chart) {
        if (canUndo()) {
            corners = before.removeLast();
            send(chart);
        }
    }

    public void clear(Chart chart) {
        if (!isEmpty()) {
            remember();
            corners = List.of();
            send(chart);
        }
    }

    private void remember() {
        before.add(corners);
        if (before.size() > REMEMBERS) {
            before.removeFirst();
        }
    }

    private void send(Chart chart) {
        changed = true;
        sentAt = System.currentTimeMillis();
        chart.send(corners);
    }

    // --- The mouse ---

    /** Takes hold of the target, a corner, or the line between two; anywhere else puts down a new corner. */
    public void press(Chart chart, int cx, int cy) {
        held = cornerAt(chart, cx, cy);
        if (held != NOTHING) {
            remember();
            return;
        }
        BlockPos target = chart.target();
        if (target != null && isNear(chart, target, cx, cy)) {
            held = TARGET;
            return;
        }
        if (corners.size() >= FlightRoute.MOST_CORNERS) {
            return;
        }
        remember();
        List<BlockPos> now = new ArrayList<>(corners);
        held = sideAt(chart, cx, cy);
        now.add(held, chart.under(cx, cy));
        corners = List.copyOf(now);
        changed = true;
    }

    public void drag(Chart chart, int cx, int cy) {
        if (held == TARGET) {
            chart.aim(cx, cy);
        } else if (held >= 0 && held < corners.size() && chart.has(cx, cy)) {
            List<BlockPos> now = new ArrayList<>(corners);
            now.set(held, chart.under(cx, cy));
            corners = List.copyOf(now);
            changed = true;
        }
    }

    /** @return whether it was the target that was let go */
    public boolean release(Chart chart) {
        boolean target = held == TARGET;
        if (held >= 0) {
            send(chart);
        }
        held = NOTHING;
        return target;
    }

    /** @return whether there was a corner here to take away */
    public boolean remove(Chart chart, int cx, int cy) {
        int at = cornerAt(chart, cx, cy);
        if (at == NOTHING) {
            return false;
        }
        remember();
        List<BlockPos> now = new ArrayList<>(corners);
        now.remove(at);
        corners = List.copyOf(now);
        send(chart);
        return true;
    }

    private static boolean isNear(Chart chart, BlockPos place, int cx, int cy) {
        return Math.hypot(chart.x(place.getX(), place.getZ()) - cx, chart.y(place.getX(), place.getZ()) - cy) <= NEAR;
    }

    private int cornerAt(Chart chart, int cx, int cy) {
        for (int i = corners.size() - 1; i >= 0; i--) {
            if (isNear(chart, corners.get(i), cx, cy)) {
                return i;
            }
        }
        return NOTHING;
    }

    /** Where in the order a new corner belongs: between two others if the pointer is on the line there, else last. */
    private int sideAt(Chart chart, int cx, int cy) {
        List<Vec3> all = all(chart);
        Vec3 at = place(chart.under(cx, cy));
        for (int i = 0; i + 1 < all.size(); i++) {
            if (Route.fromSegment(at, all.get(i), all.get(i + 1)) * chart.scale() < NEAR) {
                return i;
            }
        }
        return corners.size();
    }

    // --- What it means ---

    private static Vec3 place(BlockPos at) {
        return new Vec3(at.getX(), 0, at.getZ());
    }

    private List<Vec3> all(Chart chart) {
        List<Vec3> all = new ArrayList<>();
        all.add(chart.start());
        corners.forEach(at -> all.add(place(at)));
        BlockPos target = chart.target();
        if (target != null) {
            all.add(place(target));
        }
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
    public record Summary(int length, int seconds, boolean reaches, boolean inDanger) {
    }

    public Summary summary(Chart chart, List<TacticalPoi> marks) {
        MissileConfig flier = chart.flier();
        SmoothLine line = FlightRoute.line(all(chart), flier);
        List<Vec3> dangers = dangers(marks);
        return new Summary((int) Math.round(line.length()), (int) Math.round(FlightRoute.seconds(line.length(), flier)),
                FlightRoute.reaches(line.length(), flier), line.points().stream().anyMatch(at -> isIn(at, dangers)));
    }

    private static boolean isIn(Vec3 at, List<Vec3> dangers) {
        return dangers.stream().anyMatch(one -> one.horizontalDistance(at) < FlakAim.REACH);
    }

    // --- Drawing ---

    /** Whether there is anything to show: a route, somebody drawing one, or a reason to draw one. */
    public boolean shows(Chart chart, List<TacticalPoi> marks) {
        return drawing || !isEmpty() || (chart.target() != null && summary(chart, marks).inDanger());
    }

    /** @param cx where the pointer is, or -1 */
    public void draw(CrtCanvas c, Chart chart, List<TacticalPoi> marks, int cx, int cy) {
        List<Vec3> dangers = dangers(marks);
        for (Vec3 one : dangers) {
            c.drawCircle(chart.x(one.x(), one.z()), chart.y(one.x(), one.z()), (int) Math.round(FlakAim.REACH * chart.scale()), REACH_RING);
        }
        List<Vec3> line = FlightRoute.line(all(chart), chart.flier()).points();
        for (int i = 1; i < line.size(); i++) {
            Vec3 a = line.get(i - 1);
            Vec3 b = line.get(i);
            c.drawThickLine(chart.x(a.x(), a.z()), chart.y(a.x(), a.z()), chart.x(b.x(), b.z()), chart.y(b.x(), b.z()),
                    isIn(b, dangers) ? RED : CYAN);
        }
        int hovered = drawing && cx >= 0 ? cornerAt(chart, cx, cy) : NOTHING;
        for (int i = 0; i < corners.size(); i++) {
            int px = chart.x(corners.get(i).getX(), corners.get(i).getZ());
            int py = chart.y(corners.get(i).getX(), corners.get(i).getZ());
            c.fillRect(px - 2, py - 2, 5, 5, i == hovered || i == held ? WHITE : 0xFF0A2430);
            c.drawRect(px - 3, py - 3, 7, 7, CYAN);
        }
    }
}
