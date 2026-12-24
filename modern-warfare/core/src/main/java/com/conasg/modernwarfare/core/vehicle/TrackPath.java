package com.conasg.modernwarfare.core.vehicle;

import java.util.ArrayList;
import java.util.List;

/**
 * The loop one track makes, seen from the side: over the top from front to back, round the rear roller, and forwards
 * along the ground under the road wheels wherever their springs have put them.
 */
public final class TrackPath {

    /** Where one link lies. {@code angle} is how far it is tipped, in radians: 0 along the ground, half a turn on top. */
    public record Link(double z, double y, double angle) {
    }

    private static final double BEND = Math.toRadians(12);

    private final double[] z;
    private final double[] y;
    private final double[] along;

    /** @param side 1 for the left track, -1 for the right */
    public TrackPath(VehicleSpec spec, TrackSpec tracks, int side, double[] pressed) {
        List<double[]> circles = new ArrayList<>();
        double half = tracks.shoe() / 2;
        for (TrackSpec.Roller r : tracks.rollers()) {
            circles.add(new double[] {r.z(), r.y(), r.radius() + half});
        }
        for (int i = spec.wheels().size() - 1; i >= 0; i--) {
            if (TrackSpec.side(i) == side) {
                WheelSpec w = spec.wheels().get(i);
                circles.add(new double[] {w.hub().z(), w.hub().y() + pressed[i], w.radius() - half});
            }
        }
        List<double[]> points = new ArrayList<>();
        int n = circles.size();
        for (int i = 0; i < n; i++) {
            double[] c = circles.get(i);
            double in = outward(circles.get((i + n - 1) % n), c);
            double turn = wrapped(outward(c, circles.get((i + 1) % n)) - in);
            // Where the next wheels stand lower than this one, the track barely touches it
            int steps = turn > Math.PI ? 0 : (int) Math.ceil(turn / BEND);
            for (int k = 0; k <= steps; k++) {
                double a = in + (steps == 0 ? 0 : turn * k / steps);
                points.add(new double[] {c[0] + Math.cos(a) * c[2], c[1] + Math.sin(a) * c[2]});
            }
        }
        points.add(points.getFirst());
        z = new double[points.size()];
        y = new double[z.length];
        along = new double[z.length];
        for (int i = 0; i < z.length; i++) {
            z[i] = points.get(i)[0];
            y[i] = points.get(i)[1];
            along[i] = i == 0 ? 0 : along[i - 1] + Math.hypot(z[i] - z[i - 1], y[i] - y[i - 1]);
        }
    }

    /** The way that points out of the loop from the straight stretch between two wheels. */
    private static double outward(double[] from, double[] to) {
        double dz = to[0] - from[0];
        double dy = to[1] - from[1];
        double off = Math.acos(Math.clamp((from[2] - to[2]) / Math.hypot(dz, dy), -1, 1));
        return Math.atan2(dy, dz) - off;
    }

    private static double wrapped(double angle) {
        double full = 2 * Math.PI;
        return ((angle % full) + full) % full;
    }

    public double length() {
        return along[along.length - 1];
    }

    /**
     * Every link in turn.
     *
     * @param rolled how far the vehicle has driven on this track. Links on the ground stay where they are meanwhile
     */
    public List<Link> links(int count, double rolled) {
        List<Link> out = new ArrayList<>(count);
        double pitch = length() / count;
        // The loop runs forwards along the ground, and the links run backwards
        double first = wrappedTo(-rolled, pitch);
        int at = 1;
        for (int i = 0; i < count; i++) {
            double s = first + i * pitch;
            while (at < along.length - 1 && along[at] < s) {
                at++;
            }
            double t = along[at] == along[at - 1] ? 0 : (s - along[at - 1]) / (along[at] - along[at - 1]);
            out.add(new Link(z[at - 1] + (z[at] - z[at - 1]) * t, y[at - 1] + (y[at] - y[at - 1]) * t,
                    Math.atan2(y[at] - y[at - 1], z[at] - z[at - 1])));
        }
        return out;
    }

    private static double wrappedTo(double value, double size) {
        return ((value % size) + size) % size;
    }
}
