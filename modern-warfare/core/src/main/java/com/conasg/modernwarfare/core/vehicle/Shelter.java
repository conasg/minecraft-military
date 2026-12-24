package com.conasg.modernwarfare.core.vehicle;

import com.conasg.modernwarfare.core.math.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * What a vehicle keeps out. Shots and blows reach somebody inside only through an opening: a broken window with no
 * shutter over it, one that is wound down, or the ramp. All in the vehicle's own space.
 */
public final class Shelter {

    /** The share of a blast that comes in through each square metre of opening on the side it is on. */
    private static final double PER_SQUARE_METRE = 0.5;

    private Shelter() {
    }

    /** @param windows one bit for each of the spec's windows that is open */
    public static List<Opening> openings(VehicleSpec spec, VehicleDamage damage, int windows, boolean rampDown) {
        List<Opening> open = new ArrayList<>();
        for (int i = 0; i < spec.parts().size(); i++) {
            PartSpec part = spec.parts().get(i);
            if (part.kind() == PartSpec.Kind.WINDOW && damage.isBroken(i) && !isShuttered(spec, part, windows)) {
                open.add(new Opening(part.box(), spec, spec.isOnTurret(part) ? damage.turretTurn() : 0));
            }
        }
        for (int i = 0; i < spec.fittings().windows().size(); i++) {
            if ((windows & 1 << i) != 0 && !spec.fittings().windows().get(i).shutter()) {
                spec.fittings().windows().get(i).panes().forEach(pane -> open.add(new Opening(pane, spec, 0)));
            }
        }
        if (rampDown && spec.ramp().isPresent()) {
            open.add(new Opening(spec.ramp().orElseThrow().doorway(), spec, 0));
        }
        return open;
    }

    /** Whether a steel plate covers a pane. */
    static boolean isShuttered(VehicleSpec spec, PartSpec pane, int windows) {
        WindowSpec window = spec.window(pane);
        return window != null && window.shutter() && (windows & 1 << spec.fittings().windows().indexOf(window)) == 0;
    }

    /** Whether there are walls round a place, as there are not round the bed of a truck. */
    public static boolean isInside(VehicleSpec spec, Vec3 at) {
        return spec.hull().stream().anyMatch(b -> b.contains(at));
    }

    /** Whether something going in a straight line gets to somebody. */
    public static boolean reaches(VehicleSpec spec, List<Opening> openings, Vec3 from, Vec3 at) {
        return !isInside(spec, at) || openings.stream().anyMatch(o -> o.isBetween(from, at));
    }

    /** What share of an explosion somebody feels, from 0 to 1. */
    public static double blastShare(VehicleSpec spec, List<Opening> openings, Vec3 from, Vec3 at) {
        if (!isInside(spec, at)) {
            return 1;
        }
        double share = spec.fittings().muffled();
        for (Opening opening : openings) {
            if (opening.middle().sub(at).dot(from.sub(at)) > 0) {
                share += PER_SQUARE_METRE * opening.area();
            }
        }
        return Math.min(1, share);
    }
}
