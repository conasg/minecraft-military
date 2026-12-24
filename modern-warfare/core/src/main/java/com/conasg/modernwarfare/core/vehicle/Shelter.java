package com.conasg.modernwarfare.core.vehicle;

import com.conasg.modernwarfare.core.math.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * What a vehicle keeps out. Shots and blows reach somebody inside only through an opening: a broken window, one that
 * is wound down, or the ramp. All in the vehicle's own space.
 */
public final class Shelter {

    /** The share of a blast that comes in through each square metre of opening on the side it is on. */
    private static final double PER_SQUARE_METRE = 0.5;
    private static final double EDGE = 0.06;

    private Shelter() {
    }

    /** @param windows one bit for each of the spec's windows that is open */
    public static List<Box> openings(VehicleSpec spec, VehicleDamage damage, int windows, boolean rampDown) {
        List<Box> open = new ArrayList<>();
        for (int i = 0; i < spec.parts().size(); i++) {
            if (spec.parts().get(i).kind() == PartSpec.Kind.WINDOW && damage.isBroken(i)) {
                open.add(spec.parts().get(i).box());
            }
        }
        for (int i = 0; i < spec.fittings().windows().size(); i++) {
            if ((windows & 1 << i) != 0 && !spec.fittings().windows().get(i).shutter()) {
                open.addAll(spec.fittings().windows().get(i).panes());
            }
        }
        if (rampDown && spec.ramp().isPresent()) {
            open.add(spec.ramp().orElseThrow().doorway());
        }
        return open;
    }

    /** Whether there are walls round a place, as there are not round the bed of a truck. */
    public static boolean isInside(VehicleSpec spec, Vec3 at) {
        return spec.hull().stream().anyMatch(b -> b.contains(at));
    }

    /** Whether something going in a straight line gets to somebody. */
    public static boolean reaches(VehicleSpec spec, List<Box> openings, Vec3 from, Vec3 at) {
        return !isInside(spec, at) || openings.stream().anyMatch(b -> b.grow(EDGE).enteredAt(from, at.sub(from)) <= 1);
    }

    /** What share of an explosion somebody feels, from 0 to 1. */
    public static double blastShare(VehicleSpec spec, List<Box> openings, Vec3 from, Vec3 at) {
        if (!isInside(spec, at)) {
            return 1;
        }
        double share = spec.fittings().muffled();
        for (Box box : openings) {
            if (box.middle().sub(at).dot(from.sub(at)) > 0) {
                share += PER_SQUARE_METRE * area(box);
            }
        }
        return Math.min(1, share);
    }

    /** The largest of its sides. */
    private static double area(Box b) {
        double x = b.maxX() - b.minX();
        double y = b.maxY() - b.minY();
        double z = b.maxZ() - b.minZ();
        return Math.max(x * y, Math.max(y * z, x * z));
    }
}
