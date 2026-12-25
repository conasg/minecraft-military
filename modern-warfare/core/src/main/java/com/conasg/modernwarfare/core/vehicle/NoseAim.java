package com.conasg.modernwarfare.core.vehicle;

import com.conasg.modernwarfare.core.math.Quat;
import com.conasg.modernwarfare.core.math.Vec3;

/**
 * Pointing a whole helicopter at something, for weapons that only go straight ahead.
 *
 * @param turn  how far to the left of the nose it is, in degrees
 * @param raise how far above it
 */
public record NoseAim(double turn, double raise) {

    /** How eagerly the pilot's foot answers, per radian. More would swing past. */
    private static final double EAGER = 1.7;
    private static final double FIN_HOLDS = 7;

    /** @param wanted a direction in the world */
    public static NoseAim at(Quat vehicle, Vec3 wanted) {
        // By the compass and the horizon, as leaning into a turn must not look like being off to one side
        Vec3 nose = vehicle.rotate(new Vec3(0, 0, 1));
        double heading = Math.toDegrees(Math.atan2(wanted.x(), wanted.z()) - Math.atan2(nose.x(), nose.z()));
        return new NoseAim(Turret.wrap(heading), GunMount.raiseOf(wanted.normalize()) - GunMount.raiseOf(nose));
    }

    /** Whether rockets could go there now, with the pods tipped as far as they are. */
    public boolean isOn(ArmsSpec.Pods pods, double podRaise) {
        return Math.abs(turn) <= pods.aside() && Math.abs(raise - podRaise) <= pods.aside();
    }

    /**
     * How the pilot should steer to bring the nose round, from -1 to 1.
     *
     * @param speed blocks per second. At speed the tail fin holds the nose into the wind, and it takes more foot
     */
    public double steer(RotorSpec rotor, double speed) {
        return Vec3.clamp(Math.toRadians(turn) * EAGER * (1 + speed / FIN_HOLDS) / rotor.turning(), -1, 1);
    }
}
