package com.conasg.modernwarfare.core.vehicle;

import com.conasg.modernwarfare.core.math.Vec3;

import java.util.List;

/**
 * A missile launcher that folds against the left side of a turret. Must match the model. Its tubes lie one above the other
 * when it is folded, and side by side once it has swung out.
 *
 * @param hinge     what it folds about, from the turret's ring with the turret facing forwards. It turns about a line
 *                  from front to back
 * @param pivot     what it tips about once it is out, from the hinge
 * @param mouths    the front of each tube, from there
 * @param swingTicks how long it takes to come out
 * @param highest   the furthest it can tip up, in degrees. Past that the gun goes on alone
 */
public record TowSpec(Vec3 hinge, Vec3 pivot, List<Vec3> mouths, int swingTicks, double highest) {

    public TowSpec {
        mouths = List.copyOf(mouths);
    }

    /** How far it tips when the gun is raised this far. */
    public double tip(double raise) {
        return Math.min(raise, highest);
    }

    /** The front of a tube in the vehicle's space, with the launcher out. */
    public Vec3 mouthAt(TurretSpec turret, int tube, double turn, double raise) {
        double up = Math.toRadians(tip(raise));
        Vec3 m = mouths.get(tube);
        Vec3 tipped = new Vec3(m.x(), m.y() * Math.cos(up) + m.z() * Math.sin(up), m.z() * Math.cos(up) - m.y() * Math.sin(up));
        return turret.ring().add(TurretSpec.turned(hinge.add(pivot).add(tipped), turn));
    }

    /** The middle of a tube while the launcher is folded, from the hinge. */
    public Vec3 folded(int tube) {
        Vec3 out = pivot.add(mouths.get(tube));
        return new Vec3(out.y(), -out.x(), pivot.z());
    }
}
