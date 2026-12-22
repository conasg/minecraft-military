package com.conasg.overpressure.core.physics;

/**
 * How far a bracket-mounted device, such as a camera, swings when a shockwave hits it. The bracket is
 * a stiff spring: it is knocked over at once, then rings for a second or two.
 */
public record MountShake(double yawDeg, double pitchDeg) {

    public static final MountShake STILL = new MountShake(0, 0);

    private static final double MAX_SWING_DEG = 7.0;
    /** Overpressure that swings the mount to about two thirds of its limit. */
    private static final double STIFFNESS_KPA = 20.0;
    private static final double SMALLEST_SWING_DEG = 0.03;

    /**
     * @param peakKPa      peak overpressure at the device
     * @param sinceArrival seconds since the shockwave reached it; negative before it does
     * @param fromRight    how much of the push comes from the device's right: 1 all of it, -1 from its left
     */
    public static MountShake at(double peakKPa, double sinceArrival, double fromRight) {
        if (sinceArrival < 0 || peakKPa <= 0) {
            return STILL;
        }
        double kick = MAX_SWING_DEG * (1 - Math.exp(-peakKPa / STIFFNESS_KPA));
        double swing = kick * Math.exp(-sinceArrival / (0.35 + 0.05 * kick));
        if (swing < SMALLEST_SWING_DEG) {
            return STILL;
        }
        double side = Math.clamp(fromRight, -1.0, 1.0);
        double t = sinceArrival * 2 * Math.PI;
        // Starts at rest and is a quarter swing out within a frame or two. Turned away from the blast.
        double yaw = -side * Math.sin(t * 3.4) + 0.3 * Math.sin(t * 5.3);
        double pitch = -(1 - 0.5 * Math.abs(side)) * Math.sin(t * 4.1) + 0.25 * Math.sin(t * 6.7);
        return new MountShake(swing * yaw, swing * pitch);
    }

    public MountShake plus(MountShake other) {
        return new MountShake(yawDeg + other.yawDeg, pitchDeg + other.pitchDeg);
    }
}
