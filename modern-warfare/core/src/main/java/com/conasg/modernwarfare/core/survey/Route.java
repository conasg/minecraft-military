package com.conasg.modernwarfare.core.survey;

import com.conasg.modernwarfare.core.math.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * What an operator has drawn on the map. The heights of the points mean nothing.
 *
 * @param points where they clicked
 * @param shape  what to do with them
 * @param laps   how often to go round, for a loop, or to stay, in minutes, for a watch
 * @param height how far above the land to fly
 */
public record Route(List<Vec3> points, Shape shape, int laps, Height height) {

    public enum Height {
        /** Harder to find. */
        LOW(45, 48, 70),
        /** Sees more of the land. */
        HIGH(90, 72, 70),
        /** Out of reach of what happens below, for watching it. */
        TOP(200, 72, 120);

        private final double above;
        private final double sees;
        private final double circles;

        Height(double above, double sees, double circles) {
            this.above = above;
            this.sees = sees;
            this.circles = circles;
        }

        /** Blocks above the land. */
        public double above() {
            return above;
        }

        /** How far to each side it can see enough to draw the map. */
        public double sees() {
            return sees;
        }

        /** How far from a spot it watches it flies round it. */
        public double circles() {
            return circles;
        }
    }

    public enum Shape {
        /** Along the points and home. */
        PATH(1),
        /** Round and round them. */
        LOOP(3),
        /** Up and down inside them, until everything has been seen. */
        AREA(3),
        /** Round the last of them. */
        WATCH(1);

        private final int least;

        Shape(int least) {
            this.least = least;
        }

        /** How many points it takes. */
        public int least() {
            return least;
        }
    }

    public static final int MOST_POINTS = 64;
    public static final int MOST_LAPS = 30;

    public Route {
        points = List.copyOf(points.size() > MOST_POINTS ? points.subList(0, MOST_POINTS) : points);
        laps = Math.clamp(laps, 1, MOST_LAPS);
    }

    public boolean isFinished() {
        return points.size() >= shape.least();
    }

    /** Thins out a line drawn by hand to the points that give it its shape. */
    public static List<Vec3> simplify(List<Vec3> drawn, double tolerance) {
        if (drawn.size() < 3) {
            return List.copyOf(drawn);
        }
        Vec3 a = drawn.getFirst();
        Vec3 b = drawn.getLast();
        int furthest = 0;
        double most = 0;
        for (int i = 1; i < drawn.size() - 1; i++) {
            double off = fromSegment(drawn.get(i), a, b);
            if (off > most) {
                most = off;
                furthest = i;
            }
        }
        if (most <= tolerance) {
            return List.of(a, b);
        }
        List<Vec3> kept = new ArrayList<>(simplify(drawn.subList(0, furthest + 1), tolerance));
        kept.removeLast();
        kept.addAll(simplify(drawn.subList(furthest, drawn.size()), tolerance));
        return kept;
    }

    /** How far a place on the map is from a stretch of line. */
    public static double fromSegment(Vec3 p, Vec3 a, Vec3 b) {
        double dx = b.x() - a.x();
        double dz = b.z() - a.z();
        double length = dx * dx + dz * dz;
        double t = length < 1e-9 ? 0 : Math.clamp(((p.x() - a.x()) * dx + (p.z() - a.z()) * dz) / length, 0.0, 1.0);
        return Math.hypot(p.x() - a.x() - t * dx, p.z() - a.z() - t * dz);
    }

    /**
     * Lanes up and down a shape, close enough together to see all of it. They run along its longest side, as turning
     * costs more than flying straight.
     */
    static List<Vec3> lanes(List<Vec3> corners, double apart, Vec3 from) {
        Vec3 along = new Vec3(1, 0, 0);
        double longest = 0;
        for (int i = 0; i < corners.size(); i++) {
            Vec3 side = corners.get((i + 1) % corners.size()).sub(corners.get(i)).withY(0);
            if (side.length() > longest) {
                longest = side.length();
                along = side.normalize();
            }
        }
        Vec3 across = new Vec3(-along.z(), 0, along.x());
        double lo = Double.POSITIVE_INFINITY;
        double hi = Double.NEGATIVE_INFINITY;
        for (Vec3 c : corners) {
            lo = Math.min(lo, c.dot(across));
            hi = Math.max(hi, c.dot(across));
        }
        int count = Math.max(1, (int) Math.ceil((hi - lo) / apart));
        double step = (hi - lo) / count;
        List<Vec3> lanes = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            double at = lo + (i + 0.5) * step;
            double start = Double.POSITIVE_INFINITY;
            double end = Double.NEGATIVE_INFINITY;
            for (int k = 0; k < corners.size(); k++) {
                Vec3 a = corners.get(k);
                Vec3 b = corners.get((k + 1) % corners.size());
                double da = a.dot(across) - at;
                double db = b.dot(across) - at;
                if ((da <= 0) != (db <= 0)) {
                    double crosses = a.lerp(b, da / (da - db)).dot(along);
                    start = Math.min(start, crosses);
                    end = Math.max(end, crosses);
                }
            }
            if (start > end) {
                continue;
            }
            Vec3 one = across.scale(at).add(along.scale(start));
            Vec3 other = across.scale(at).add(along.scale(end));
            lanes.add(i % 2 == 0 ? one : other);
            lanes.add(i % 2 == 0 ? other : one);
        }
        // Begin at whichever end is nearer home
        if (!lanes.isEmpty() && lanes.getLast().horizontalDistance(from) < lanes.getFirst().horizontalDistance(from)) {
            return lanes.reversed();
        }
        return lanes;
    }
}
