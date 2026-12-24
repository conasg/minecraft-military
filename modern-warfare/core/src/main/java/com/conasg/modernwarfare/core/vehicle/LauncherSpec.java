package com.conasg.modernwarfare.core.vehicle;

import com.conasg.modernwarfare.core.math.Vec3;

import java.util.List;
import java.util.Optional;

/**
 * A rack of rocket tubes on a turntable. Must match the model. Angles are degrees; a positive turn is to the left.
 *
 * @param turntable  its middle, in the vehicle's space
 * @param hinge      what the tubes tip about, from the turntable's middle
 * @param tubes      the mouth of each tube from the hinge, with the launcher level and facing forwards, in the order
 *                   they fire
 * @param tubeLength from mouth to back end
 * @param lowest     flattest the tubes can lie
 * @param highest    steepest they can point
 * @param turning    degrees a second round
 * @param raising    degrees a second up and down
 * @param gunner     the seat that works it
 * @param gunnerTurns whether that seat rides on the turntable
 * @param jacks      where the legs that steady it come down, if it needs any
 * @param crane      for a launcher that takes whole pods. Its tubes are those of a pod of rockets
 */
public record LauncherSpec(Vec3 turntable, Vec3 hinge, List<Vec3> tubes, double tubeLength, double lowest,
                           double highest, double turning, double raising, int gunner, boolean gunnerTurns,
                           List<Vec3> jacks, Optional<CraneSpec> crane) {

    /** From the top of a jack to its foot when drawn up, and when as long as it gets. */
    private static final double JACK_FOOT = 0.24;
    private static final double JACK_REACH = 1.1;

    public LauncherSpec {
        tubes = List.copyOf(tubes);
        jacks = List.copyOf(jacks);
    }

    /** Whether a seat turns with the launcher. */
    public boolean carries(int seat) {
        return gunnerTurns && seat == gunner;
    }

    /** The way the tubes point, in the vehicle's space. */
    public static Vec3 direction(double turn, double raise) {
        double t = Math.toRadians(turn);
        double r = Math.toRadians(raise);
        return new Vec3(Math.sin(t) * Math.cos(r), Math.sin(r), Math.cos(t) * Math.cos(r));
    }

    /** Something fixed to the turntable, given from its middle, in the vehicle's space. */
    public Vec3 onTurntable(Vec3 at, double turn) {
        return turntable.add(turned(at, turn));
    }

    /** Where a place on the vehicle that rides on the turntable has got to, such as the gunner's seat. */
    public Vec3 swing(Vec3 place, double turn) {
        return onTurntable(place.sub(turntable), turn);
    }

    /** How far a jack's foot must come down to stand on the ground. */
    public double jackDrop(int jack, VehicleState state, Ground ground) {
        Vec3 at = state.toWorld(jacks.get(jack));
        double top = at.y() - JACK_REACH;
        for (Box b : ground.boxes()) {
            if (at.x() > b.minX() && at.x() < b.maxX() && at.z() > b.minZ() && at.z() < b.maxZ() && b.maxY() < at.y()) {
                top = Math.max(top, b.maxY());
            }
        }
        return Math.max(0, at.y() - top - JACK_FOOT);
    }

    /** The mouth of a tube, in the vehicle's space. */
    public Vec3 mouth(int tube, double turn, double raise) {
        return tipped(tubes.get(tube), turn, raise);
    }

    /** Something fixed to the tubes, given from the hinge with the launcher level, in the vehicle's space. */
    public Vec3 tipped(Vec3 m, double turn, double raise) {
        double r = Math.toRadians(raise);
        Vec3 tipped = new Vec3(m.x(), m.y() * Math.cos(r) + m.z() * Math.sin(r), m.z() * Math.cos(r) - m.y() * Math.sin(r));
        return onTurntable(hinge.add(tipped), turn);
    }

    private static Vec3 turned(Vec3 v, double turn) {
        double t = Math.toRadians(turn);
        return new Vec3(v.x() * Math.cos(t) + v.z() * Math.sin(t), v.y(), v.z() * Math.cos(t) - v.x() * Math.sin(t));
    }
}
