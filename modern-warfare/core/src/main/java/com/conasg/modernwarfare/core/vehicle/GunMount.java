package com.conasg.modernwarfare.core.vehicle;

import com.conasg.modernwarfare.core.math.Quat;
import com.conasg.modernwarfare.core.math.Vec3;

/**
 * Where the gun under an aircraft's nose points. It follows a direction in the world as far as it can turn, and never
 * goes round behind.
 */
public final class GunMount {

    private static final double TICK = 0.05;

    private final ArmsSpec.Gun spec;
    /** Where it looks at rest, in degrees to the left of the nose. */
    private final double facing;
    private double turn;
    private double raise;

    public GunMount(ArmsSpec.Gun spec) {
        this(spec, 0);
    }

    public GunMount(ArmsSpec.Gun spec, double facing) {
        this.spec = spec;
        this.facing = facing;
    }

    /** Degrees to the left of where it faces. */
    public double turn() {
        return turn;
    }

    /** Degrees above the vehicle's floor. */
    public double raise() {
        return raise;
    }

    public void set(double newTurn, double newRaise) {
        turn = newTurn;
        raise = newRaise;
    }

    /** One tick of its motors toward a direction in the world. */
    public void step(Quat vehicle, Vec3 wanted, boolean grounded) {
        Vec3 local = vehicle.inverse().rotate(wanted).normalize();
        approach(Math.IEEEremainder(Math.toDegrees(Math.atan2(local.x(), local.z())) - facing, 360), raiseOf(local), grounded);
    }

    /** One tick of its motors toward facing ahead. */
    public void rest(boolean grounded) {
        approach(0, 0, grounded);
    }

    private void approach(double toTurn, double toRaise, boolean grounded) {
        double most = spec.turning() * TICK;
        turn += Vec3.clamp(Vec3.clamp(toTurn, -spec.sideways(), spec.sideways()) - turn, -most, most);
        double low = grounded ? spec.parked() : spec.lowest();
        raise += Vec3.clamp(Vec3.clamp(toRaise, low, spec.highest()) - raise, -most, most);
    }

    /** How far the barrel is from a direction in the world, in degrees. */
    public double off(Quat vehicle, Vec3 wanted) {
        Vec3 local = vehicle.inverse().rotate(wanted).normalize();
        return Math.toDegrees(Math.acos(Vec3.clamp(local.dot(LauncherSpec.direction(facing + turn, raise)), -1, 1)));
    }

    static double raiseOf(Vec3 way) {
        return Math.toDegrees(Math.asin(Vec3.clamp(way.y(), -1, 1)));
    }
}
