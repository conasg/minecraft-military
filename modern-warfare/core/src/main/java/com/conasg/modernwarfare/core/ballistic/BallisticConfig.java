package com.conasg.modernwarfare.core.ballistic;

/**
 * All tunable constants for a ballistic (boost–coast) missile, in blocks and seconds. Same
 * philosophy as {@code MissileConfig}: injected values, tuned in JUnit, fed from data in the mod.
 *
 * <p>The flight profile: vertical tube eject, motor lights and the attitude program pitches the
 * nose from vertical over to the solver's loft angle across the burn, then burnout and a pure
 * gravity+drag coast over the top. Without {@code steering} there is no guidance after burnout — accuracy
 * then comes entirely from {@link BallisticSolver} picking the loft angle, which is why the solver and the flight
 * share one physics ({@link BallisticMissile#integrate}).
 *
 * @param gravity         downward acceleration (blocks/s²)
 * @param boostAccel      motor acceleration along the body axis while burning (blocks/s²)
 * @param burnTime        motor burn duration (s)
 * @param pitchOverStart  seconds of pure-vertical flight before the pitch-over program begins
 * @param dragCoeff       quadratic drag: decel = dragCoeff · speed² (blocks/s² at speed in blocks/s)
 * @param ejectSpeed      vertical tube-eject speed at motor light (blocks/s)
 * @param minLoftDeg      flattest allowed loft angle (the max-range trajectory), degrees
 * @param maxLoftDeg      steepest allowed loft angle (the min-range trajectory), degrees
 * @param hitRadius       proximity/accuracy radius (blocks) — the SRBM's CEP
 * @param maxFlightTime   seconds before the missile self-expires
 * @param minWorldY       y below which the missile is considered lost
 * @param reentryHandoff  height above the target (blocks) below which the descending missile is
 *                        back in "terminal" airspace — the integration layer re-materialises the
 *                        entity here (the core just reports the phase change)
 * @param railLaunch      true = the round leaves a rail already AT the loft attitude (rocket
 *                        artillery), instead of vertical eject + pitch-over (the missile tube).
 *                        Required for the flat branch: a vertical launch program buries it.
 * @param coastTime       seconds between leaving the tube and motor light; the climb slows meanwhile
 * @param steering        how hard it can turn itself towards its target once the motor is out (blocks/s²);
 *                        0 for one without guidance
 */
public record BallisticConfig(
        double gravity,
        double boostAccel,
        double burnTime,
        double pitchOverStart,
        double dragCoeff,
        double ejectSpeed,
        double minLoftDeg,
        double maxLoftDeg,
        double hitRadius,
        double maxFlightTime,
        double minWorldY,
        double reentryHandoff,
        boolean railLaunch,
        double coastTime,
        double steering) {

    /** Thrown clear of the silo, and lit just before it stops climbing. */
    private static final BallisticConfig DEFAULT = builder().ejectSpeed(20.0).coastTime(0.85).build();

    /** Whether the motor is lit {@code t} seconds after launch. */
    public boolean motorLit(double t) {
        return t >= coastTime && t < burnoutTime();
    }

    /** Seconds from launch to burnout. */
    public double burnoutTime() {
        return coastTime + burnTime;
    }

    public static BallisticConfig defaults() {
        return DEFAULT;
    }

    /** This config with a different burn — the artillery "reduced charge" for short fire missions. */
    public BallisticConfig withBurnTime(double newBurnTime) {
        return new BallisticConfig(gravity, boostAccel, newBurnTime, pitchOverStart, dragCoeff,
                ejectSpeed, minLoftDeg, maxLoftDeg, hitRadius, maxFlightTime, minWorldY,
                reentryHandoff, railLaunch, coastTime, steering);
    }

    /** This config with a different loft band — high-angle (plunging) fire uses the lofted side. */
    public BallisticConfig withLoftBand(double newMinLoftDeg, double newMaxLoftDeg) {
        return new BallisticConfig(gravity, boostAccel, burnTime, pitchOverStart, dragCoeff,
                ejectSpeed, newMinLoftDeg, newMaxLoftDeg, hitRadius, maxFlightTime, minWorldY,
                reentryHandoff, railLaunch, coastTime, steering);
    }

    public static Builder builder() {
        return new Builder();
    }

    /** Mutable builder seeded with the unit-tested SRBM defaults. */
    public static final class Builder {
        private double gravity = 20.0;
        private double boostAccel = 52.0;
        private double burnTime = 6.0;
        private double pitchOverStart = 0.8;
        private double dragCoeff = 0.00003;
        private double ejectSpeed = 15.0;
        private double minLoftDeg = 45.0;
        private double maxLoftDeg = 89.0;
        private double hitRadius = 6.0;
        private double maxFlightTime = 120.0;
        private double minWorldY = -64.0;
        private double reentryHandoff = 225.0;
        private boolean railLaunch = false;
        private double coastTime = 0.0;
        private double steering = 0.0;

        public Builder gravity(double v) { this.gravity = v; return this; }
        public Builder boostAccel(double v) { this.boostAccel = v; return this; }
        public Builder burnTime(double v) { this.burnTime = v; return this; }
        public Builder pitchOverStart(double v) { this.pitchOverStart = v; return this; }
        public Builder dragCoeff(double v) { this.dragCoeff = v; return this; }
        public Builder ejectSpeed(double v) { this.ejectSpeed = v; return this; }
        public Builder minLoftDeg(double v) { this.minLoftDeg = v; return this; }
        public Builder maxLoftDeg(double v) { this.maxLoftDeg = v; return this; }
        public Builder hitRadius(double v) { this.hitRadius = v; return this; }
        public Builder maxFlightTime(double v) { this.maxFlightTime = v; return this; }
        public Builder minWorldY(double v) { this.minWorldY = v; return this; }
        public Builder reentryHandoff(double v) { this.reentryHandoff = v; return this; }
        public Builder railLaunch(boolean v) { this.railLaunch = v; return this; }
        public Builder coastTime(double v) { this.coastTime = v; return this; }
        public Builder steering(double v) { this.steering = v; return this; }

        public BallisticConfig build() {
            return new BallisticConfig(gravity, boostAccel, burnTime, pitchOverStart, dragCoeff,
                    ejectSpeed, minLoftDeg, maxLoftDeg, hitRadius, maxFlightTime, minWorldY,
                    reentryHandoff, railLaunch, coastTime, steering);
        }
    }
}
