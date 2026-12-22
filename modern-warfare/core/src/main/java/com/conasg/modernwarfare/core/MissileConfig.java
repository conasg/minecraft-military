package com.conasg.modernwarfare.core;

/**
 * All tunable constants for a missile, in blocks and seconds. The pure-Java core receives these
 * as injected values, so profiles can be tuned in fast unit simulations and selected by the
 * Minecraft integration without coupling guidance to game classes.
 *
 * <p>Build with {@link #builder()} or start from {@link #defaults()} and override.
 *
 * @param gravity             downward acceleration (blocks/s²)
 * @param maxThrustAccel      along-body acceleration at full throttle (blocks/s²)
 * @param dragCoeff           quadratic drag coefficient; terminal speed = sqrt(maxThrustAccel/dragCoeff)
 * @param aeroTurnCoeff       lift/turn authority coefficient; max aero lateral accel = aeroTurnCoeff·speed²
 * @param maxLateralG         structural turn limit, in multiples of {@code gravity}
 * @param ejectSpeed          cold-eject muzzle speed (blocks/s), motor off
 * @param ignitionDelay       seconds of motor-off coast after eject before ignition
 * @param clearanceHeight     blocks above the launch point that also triggers ignition
 * @param tipOverTime         seconds over which cold-eject tips the nose toward target azimuth
 * @param acquisitionExitSpeed speed (blocks/s) above which acquisition may hand off to cruise
 * @param cruiseClearance     terrain-following clearance above ground (blocks)
 * @param lookAhead           terrain-following look-ahead distance (blocks)
 * @param maxClimbAngleRad    cruise climb-angle clamp (radians)
 * @param maxDescentAngleRad  cruise descent-angle clamp (radians) — keeps it out of gullies
 * @param terminalRange       horizontal range to target at which terminal phase begins (blocks)
 * @param popUpHeight         height above the target the pop-up climbs to (blocks)
 * @param commitRange         horizontal range to target at which the terminal phase commits to the dive (blocks)
 * @param hitRadius           swept proximity hit radius (blocks)
 * @param maxFlightTime       seconds before the missile self-expires
 * @param minWorldY           y below which the missile is considered lost
 * @param burnTime            seconds the motor burns; after that the missile coasts
 * @param coastDragCoeff      quadratic drag once the motor is out. While it burns, {@code dragCoeff} stands for
 *                            whatever holds the missile at its top speed, which is far more than the air does
 * @param turnDrag            share of its speed a missile loses for each radian it turns
 * @param seekerLag           seconds a homing missile takes to notice that its target has turned
 */
public record MissileConfig(
        double gravity,
        double maxThrustAccel,
        double dragCoeff,
        double aeroTurnCoeff,
        double maxLateralG,
        double ejectSpeed,
        double ignitionDelay,
        double clearanceHeight,
        double tipOverTime,
        double acquisitionExitSpeed,
        double cruiseClearance,
        double lookAhead,
        double maxClimbAngleRad,
        double maxDescentAngleRad,
        double terminalRange,
        double popUpHeight,
        double commitRange,
        double hitRadius,
        double maxFlightTime,
        double minWorldY,
        double burnTime,
        double coastDragCoeff,
        double turnDrag,
        double seekerLag) {

    private static final MissileConfig DEFAULT = builder().build();

    /** Terminal speed at full throttle (thrust balances drag): sqrt(thrust/drag). */
    public double terminalSpeed() {
        return Math.sqrt(maxThrustAccel / dragCoeff);
    }

    /** Structural limit on lateral acceleration (blocks/s²). */
    public double maxStructuralLateralAccel() {
        return maxLateralG * gravity;
    }

    public static MissileConfig defaults() {
        return DEFAULT;
    }

    public static Builder builder() {
        return new Builder();
    }

    public Builder toBuilder() {
        return new Builder()
                .gravity(gravity).maxThrustAccel(maxThrustAccel).dragCoeff(dragCoeff)
                .aeroTurnCoeff(aeroTurnCoeff).maxLateralG(maxLateralG)
                .ejectSpeed(ejectSpeed).ignitionDelay(ignitionDelay).clearanceHeight(clearanceHeight)
                .tipOverTime(tipOverTime).acquisitionExitSpeed(acquisitionExitSpeed)
                .cruiseClearance(cruiseClearance).lookAhead(lookAhead)
                .maxClimbAngleRad(maxClimbAngleRad).maxDescentAngleRad(maxDescentAngleRad)
                .terminalRange(terminalRange).popUpHeight(popUpHeight).commitRange(commitRange)
                .hitRadius(hitRadius).maxFlightTime(maxFlightTime).minWorldY(minWorldY)
                .burnTime(burnTime).coastDragCoeff(coastDragCoeff).turnDrag(turnDrag).seekerLag(seekerLag);
    }

    /** Mutable builder seeded with the unit-tested cruise-missile defaults. */
    public static final class Builder {
        private double gravity = 20.0;
        private double maxThrustAccel = 22.0;
        private double dragCoeff = 0.0125;          // -> terminal speed ~42 blocks/s
        private double aeroTurnCoeff = 0.10;        // -> corner speed ~ sqrt(maxLatG·g/coeff)
        private double maxLateralG = 8.0;           // -> 160 blocks/s² structural limit
        private double ejectSpeed = 16.0;
        private double ignitionDelay = 0.30;
        private double clearanceHeight = 4.0;
        private double tipOverTime = 0.6;
        private double acquisitionExitSpeed = 28.0;
        private double cruiseClearance = 12.0;
        private double lookAhead = 24.0;
        private double maxClimbAngleRad = Math.toRadians(35);
        private double maxDescentAngleRad = Math.toRadians(25);
        private double terminalRange = 70.0;
        private double popUpHeight = 22.0;
        private double commitRange = 18.0;
        private double hitRadius = 2.0;
        private double maxFlightTime = 90.0;
        private double minWorldY = -64.0;
        private double burnTime = Double.POSITIVE_INFINITY;
        private double coastDragCoeff = Double.NaN;  // -> the same as dragCoeff
        private double turnDrag;
        private double seekerLag;

        public Builder gravity(double v) { this.gravity = v; return this; }
        public Builder maxThrustAccel(double v) { this.maxThrustAccel = v; return this; }
        public Builder dragCoeff(double v) { this.dragCoeff = v; return this; }
        public Builder aeroTurnCoeff(double v) { this.aeroTurnCoeff = v; return this; }
        public Builder maxLateralG(double v) { this.maxLateralG = v; return this; }
        public Builder ejectSpeed(double v) { this.ejectSpeed = v; return this; }
        public Builder ignitionDelay(double v) { this.ignitionDelay = v; return this; }
        public Builder clearanceHeight(double v) { this.clearanceHeight = v; return this; }
        public Builder tipOverTime(double v) { this.tipOverTime = v; return this; }
        public Builder acquisitionExitSpeed(double v) { this.acquisitionExitSpeed = v; return this; }
        public Builder cruiseClearance(double v) { this.cruiseClearance = v; return this; }
        public Builder lookAhead(double v) { this.lookAhead = v; return this; }
        public Builder maxClimbAngleRad(double v) { this.maxClimbAngleRad = v; return this; }
        public Builder maxDescentAngleRad(double v) { this.maxDescentAngleRad = v; return this; }
        public Builder terminalRange(double v) { this.terminalRange = v; return this; }
        public Builder popUpHeight(double v) { this.popUpHeight = v; return this; }
        public Builder commitRange(double v) { this.commitRange = v; return this; }
        public Builder hitRadius(double v) { this.hitRadius = v; return this; }
        public Builder maxFlightTime(double v) { this.maxFlightTime = v; return this; }
        public Builder minWorldY(double v) { this.minWorldY = v; return this; }

        public Builder burnTime(double v) { this.burnTime = v; return this; }
        public Builder coastDragCoeff(double v) { this.coastDragCoeff = v; return this; }
        public Builder turnDrag(double v) { this.turnDrag = v; return this; }
        public Builder seekerLag(double v) { this.seekerLag = v; return this; }

        public MissileConfig build() {
            return new MissileConfig(gravity, maxThrustAccel, dragCoeff, aeroTurnCoeff, maxLateralG,
                    ejectSpeed, ignitionDelay, clearanceHeight, tipOverTime, acquisitionExitSpeed,
                    cruiseClearance, lookAhead, maxClimbAngleRad, maxDescentAngleRad, terminalRange,
                    popUpHeight, commitRange, hitRadius, maxFlightTime, minWorldY, burnTime,
                    Double.isNaN(coastDragCoeff) ? dragCoeff : coastDragCoeff, turnDrag, seekerLag);
        }
    }
}
