package com.conasg.modernwarfare.core.flight;

import com.conasg.modernwarfare.core.MissileConfig;
import com.conasg.modernwarfare.core.map.SmoothLine;
import com.conasg.modernwarfare.core.math.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * The way a cruise missile or an attack drone goes round something on its way to the target: through the corners somebody
 * put on the map, on bends it can fly. The map draws the same line. It only says which way to head; how high to fly is up
 * to the guidance, as without a route.
 */
public final class FlightRoute {

    public static final int MOST_CORNERS = 24;
    /** Corners nearer to each other, or to the target, than this are one. */
    private static final double SAME = 4;
    /** Bends are this much wider than the tightest it can fly, and never take less than so many seconds of flying. */
    private static final double EASY = 1.6;
    private static final double UNHURRIED = 0.7;
    /** How far ahead on the line it heads for, in seconds and at least in blocks. */
    private static final double LOOKS_AHEAD = 0.45;
    private static final double LEAST_AHEAD = 12;
    /** How much further along the line than before it can be. It never jumps to a later stretch that passes the same spot. */
    private static final double REACH = 90;
    private static final double SEARCH = 2;
    /** Points on the line, and about how many of them there may be however long it is. */
    private static final double STEP = 6;
    private static final int MOST_POINTS = 3000;
    /** Seconds that starting and speeding up take, on top of what the way takes at full speed. */
    private static final double STARTING = 6;

    private final List<Vec3> corners;
    private final SmoothLine line;
    /** How far along the line each of its points is. */
    private final double[] measured;
    private final double ahead;
    private final double runIn;
    private double along;

    /** @param corners where it starts, everywhere it goes and the target. Their heights mean nothing. */
    public FlightRoute(List<Vec3> corners, MissileConfig missile) {
        this.corners = List.copyOf(corners);
        this.line = line(corners, missile);
        this.measured = new double[line.points().size()];
        for (int i = 1; i < measured.length; i++) {
            measured[i] = measured[i - 1] + line.points().get(i).distance(line.points().get(i - 1));
        }
        this.ahead = Math.max(LEAST_AHEAD, missile.terminalSpeed() * LOOKS_AHEAD);
        this.runIn = missile.terminalRange();
    }

    /** The line that it will fly. */
    public static SmoothLine line(List<Vec3> corners, MissileConfig missile) {
        List<Vec3> flat = new ArrayList<>();
        for (Vec3 one : corners) {
            Vec3 at = one.withY(0);
            if (flat.isEmpty() || at.distance(flat.getLast()) > SAME) {
                flat.add(at);
            }
        }
        if (flat.size() == 1) {
            flat.add(flat.getFirst());
        }
        double speed = missile.terminalSpeed();
        double pull = Math.min(missile.aeroTurnCoeff() * speed * speed, missile.maxStructuralLateralAccel());
        double length = 0;
        for (int i = 1; i < flat.size(); i++) {
            length += flat.get(i).distance(flat.get(i - 1));
        }
        return SmoothLine.through(flat, Math.max(speed * speed / pull * EASY, speed * UNHURRIED), Math.max(STEP, length / MOST_POINTS));
    }

    /** About how many seconds something flies for so many blocks. */
    public static double seconds(double length, MissileConfig missile) {
        return STARTING + length / missile.terminalSpeed();
    }

    /** Whether its fuel lasts for so many blocks. */
    public static boolean reaches(double length, MissileConfig missile) {
        return seconds(length, missile) < missile.maxFlightTime();
    }

    public List<Vec3> corners() {
        return corners;
    }

    /** How far along the line it has come. */
    public double along() {
        return along;
    }

    void resumeAt(double before) {
        along = before;
    }

    /** Whether only the run-in to the target is left. */
    public boolean isDone() {
        return along >= line.length() - runIn;
    }

    /** Where to head for from here. */
    Vec3 next(Vec3 where) {
        double nearest = Double.POSITIVE_INFINITY;
        double best = along;
        int steps = (int) (Math.min(REACH, line.length() - along) / SEARCH);
        for (int i = 0; i <= steps; i++) {
            double there = along + i * SEARCH;
            double off = at(there).horizontalDistance(where);
            if (off < nearest) {
                nearest = off;
                best = there;
            }
        }
        along = best;
        return at(along + ahead);
    }

    private Vec3 at(double far) {
        int i = java.util.Arrays.binarySearch(measured, far);
        if (i >= 0) {
            return line.points().get(i);
        }
        int after = -i - 1;
        if (after <= 0) {
            return line.points().getFirst();
        }
        if (after >= measured.length) {
            return line.points().getLast();
        }
        double piece = measured[after] - measured[after - 1];
        return line.points().get(after - 1).lerp(line.points().get(after), (far - measured[after - 1]) / piece);
    }
}
