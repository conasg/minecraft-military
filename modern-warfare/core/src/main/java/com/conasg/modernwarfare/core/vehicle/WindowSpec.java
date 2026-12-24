package com.conasg.modernwarfare.core.vehicle;

import com.conasg.modernwarfare.core.math.Vec3;

import java.util.List;
import java.util.function.IntPredicate;

/**
 * A window somebody can open from their seat.
 *
 * @param id      for glass, the same as its part's
 * @param panes   what moves, all at one height
 * @param seats   whose it is, then who else can reach it
 * @param shutter whether it is a steel plate over armoured glass, which nothing small gets through. It starts open
 */
public record WindowSpec(String id, List<Box> panes, List<Integer> seats, boolean shutter) {

    /** How long one takes to open, in seconds. */
    public static final double SECONDS = 0.7;

    public WindowSpec {
        panes = List.copyOf(panes);
        seats = List.copyOf(seats);
    }

    /**
     * The window someone means: the one they look at, unless it is another occupant's, otherwise their own.
     *
     * @param taken whether somebody sits in a seat
     * @return its place in the list, or -1
     */
    public static int choose(VehicleSpec spec, int seat, Vec3 eyes, Vec3 toward, IntPredicate taken) {
        int own = -1;
        int seen = -1;
        double nearest = Double.POSITIVE_INFINITY;
        for (int i = 0; i < spec.fittings().windows().size(); i++) {
            WindowSpec window = spec.fittings().windows().get(i);
            int owner = window.seats.getFirst();
            if (owner == seat) {
                own = i;
            }
            if (!window.seats.contains(seat) || (owner != seat && taken.test(owner))) {
                continue;
            }
            for (Box pane : window.panes) {
                double at = pane.grow(0.05).enteredAt(eyes, toward);
                if (at < nearest) {
                    nearest = at;
                    seen = i;
                }
            }
        }
        return seen >= 0 ? seen : own;
    }

    /** One bit for each window, as they are on a new vehicle: glass up, shutters open. */
    public static int asNew(VehicleSpec spec) {
        int open = 0;
        for (int i = 0; i < spec.fittings().windows().size(); i++) {
            if (spec.fittings().windows().get(i).shutter()) {
                open |= 1 << i;
            }
        }
        return open;
    }
}
