package com.conasg.modernwarfare.core.vehicle;

import com.conasg.modernwarfare.core.math.Quat;
import com.conasg.modernwarfare.core.math.Vec3;

/**
 * Where a turret and its gun point. Its motors work toward a direction in the world, not on the vehicle, so the gun
 * stays on it while the vehicle turns and pitches underneath.
 */
public final class Turret {

    private static final double TICK = 0.05;

    private final TurretSpec spec;
    private double turn;
    private double raise;

    public Turret(TurretSpec spec) {
        this.spec = spec;
    }

    /** Degrees to the left of the vehicle's nose, from -180 to 180. */
    public double turn() {
        return turn;
    }

    /** Degrees above the vehicle's floor. */
    public double raise() {
        return raise;
    }

    public void set(double newTurn, double newRaise) {
        turn = wrap(newTurn);
        raise = newRaise;
    }

    /**
     * One tick of the motors.
     *
     * @param vehicle how the vehicle lies
     * @param wanted  which way the gun should point, in the world
     * @return how hard they worked, from 0 to 1
     */
    public double step(Quat vehicle, Vec3 wanted) {
        Vec3 local = vehicle.inverse().rotate(wanted).normalize();
        double most = spec.turning() * TICK;
        double across = Vec3.clamp(wrap(Math.toDegrees(Math.atan2(local.x(), local.z())) - turn), -most, most);
        turn = wrap(turn + across);
        double up = Vec3.clamp(Math.toDegrees(Math.asin(Vec3.clamp(local.y(), -1, 1))), spec.lowestAt(turn), spec.highest());
        double climb = spec.raising() * TICK;
        raise += Vec3.clamp(up - raise, -climb, climb);
        return Math.abs(across) / most;
    }

    /** Which way the gun points, in the vehicle's space. */
    public Vec3 direction() {
        return LauncherSpec.direction(turn, raise);
    }

    /** The end of the barrel, in the vehicle's space. */
    public Vec3 muzzle() {
        return spec.muzzleAt(turn, raise);
    }

    public static double wrap(double degrees) {
        return degrees - 360 * Math.floor((degrees + 180) / 360);
    }
}
