package com.conasg.modernwarfare.core.drone;

/**
 * Tunables for a small FPV quadcopter in "angle mode" (self-levelling: stick deflection commands
 * a tilt, i.e. a horizontal acceleration; centred sticks command a hover with altitude hold —
 * the playable mode; nobody wants keyboard acro). Units: blocks and seconds.
 *
 * @param tiltAccel       horizontal acceleration at full stick (blocks/s²)
 * @param horizDamping    linear horizontal damping (1/s) — top speed ≈ tiltAccel / horizDamping
 * @param maxClimbRate    vertical speed at full climb stick (blocks/s)
 * @param maxDescentRate  vertical speed at full descend stick (blocks/s)
 * @param vertGain        vertical-rate controller gain (1/s) — how crisply it chases the target rate
 * @param maxVertAccel    vertical acceleration limit (blocks/s²) — also bounds the altitude hold
 * @param maxYawRateRad   yaw slew at full rudder (radians/s)
 * @param gravity         downward acceleration when UNPOWERED (lost link / dead battery) (blocks/s²)
 * @param crashSpeed      a collision that sheds more speed than this breaks the airframe (blocks/s)
 * @param linkRange       control-link range (blocks) — quality falls off toward this, zero beyond
 * @param batterySeconds  flight endurance at hover (s); hard manoeuvring drains up to ~1.6×
 */
public record DroneConfig(
        double tiltAccel,
        double horizDamping,
        double maxClimbRate,
        double maxDescentRate,
        double vertGain,
        double maxVertAccel,
        double maxYawRateRad,
        double gravity,
        double crashSpeed,
        double linkRange,
        double batterySeconds) {

    private static final DroneConfig DEFAULT = builder().build();

    public static DroneConfig defaults() {
        return DEFAULT;
    }

    /** Top horizontal speed at full stick (where tilt thrust balances damping). */
    public double maxHorizontalSpeed() {
        return tiltAccel / horizDamping;
    }

    public static Builder builder() {
        return new Builder();
    }

    /** Mutable builder seeded with the unit-tested FPV-quad defaults. */
    public static final class Builder {
        private double tiltAccel = 18.0;
        private double horizDamping = 0.8;          // -> top speed ~22 blocks/s
        private double maxClimbRate = 12.0;
        private double maxDescentRate = 16.0;
        private double vertGain = 4.0;
        private double maxVertAccel = 30.0;
        private double maxYawRateRad = Math.toRadians(200);
        private double gravity = 20.0;
        private double crashSpeed = 9.0;
        private double linkRange = 200.0;
        private double batterySeconds = 180.0;

        public Builder tiltAccel(double v) { this.tiltAccel = v; return this; }
        public Builder horizDamping(double v) { this.horizDamping = v; return this; }
        public Builder maxClimbRate(double v) { this.maxClimbRate = v; return this; }
        public Builder maxDescentRate(double v) { this.maxDescentRate = v; return this; }
        public Builder vertGain(double v) { this.vertGain = v; return this; }
        public Builder maxVertAccel(double v) { this.maxVertAccel = v; return this; }
        public Builder maxYawRateRad(double v) { this.maxYawRateRad = v; return this; }
        public Builder gravity(double v) { this.gravity = v; return this; }
        public Builder crashSpeed(double v) { this.crashSpeed = v; return this; }
        public Builder linkRange(double v) { this.linkRange = v; return this; }
        public Builder batterySeconds(double v) { this.batterySeconds = v; return this; }

        public DroneConfig build() {
            return new DroneConfig(tiltAccel, horizDamping, maxClimbRate, maxDescentRate, vertGain,
                    maxVertAccel, maxYawRateRad, gravity, crashSpeed, linkRange, batterySeconds);
        }
    }
}
