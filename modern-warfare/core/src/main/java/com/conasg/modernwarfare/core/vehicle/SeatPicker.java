package com.conasg.modernwarfare.core.vehicle;

import com.conasg.modernwarfare.core.math.Vec3;

import java.util.function.IntPredicate;

/** Works out which seat someone wants. */
public final class SeatPicker {

    private static final double HALF = 0.32;
    /** How much a block of distance counts against a seat, next to a block to one side of it. */
    private static final double FARTHER = 0.12;

    private SeatPicker() {
    }

    /**
     * The seat somebody looks at of those that will do, seen through whatever is in the way, or -1. Where several are in
     * line it is the one they look at most squarely, and otherwise the nearest.
     */
    public static int lookedAt(VehicleSpec spec, Vec3 eyes, Vec3 toward, IntPredicate willDo) {
        int best = -1;
        double least = Double.POSITIVE_INFINITY;
        for (int i = 0; i < spec.seats().size(); i++) {
            double away = distance(spec.seats().get(i), eyes, toward);
            if (away == Double.POSITIVE_INFINITY || !willDo.test(i)) {
                continue;
            }
            Vec3 middle = spec.seats().get(i).hips().add(0, 0.3, 0).sub(eyes);
            double aside = middle.sub(toward.scale(middle.dot(toward))).length();
            double at = aside + away * FARTHER;
            if (at < least) {
                least = at;
                best = i;
            }
        }
        return best;
    }

    /** How far along a line it meets a seat or whoever would be in it, or infinity. */
    public static double distance(SeatSpec seat, Vec3 eyes, Vec3 toward) {
        Vec3 h = seat.hips();
        return new Box(h.x() - HALF, h.y() - 0.25, h.z() - HALF, h.x() + HALF, h.y() + 1.0, h.z() + HALF)
                .enteredAt(eyes, toward);
    }

    /** The seat whose door is nearest to where someone stands, of those that will do, or -1. */
    public static int nearest(VehicleSpec spec, Vec3 feet, IntPredicate willDo) {
        int best = -1;
        for (int i = 0; i < spec.seats().size(); i++) {
            if (willDo.test(i) && (best < 0 || spec.seats().get(i).exit().distance(feet)
                    < spec.seats().get(best).exit().distance(feet))) {
                best = i;
            }
        }
        return best;
    }
}
