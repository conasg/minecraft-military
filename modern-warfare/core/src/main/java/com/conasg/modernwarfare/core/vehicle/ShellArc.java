package com.conasg.modernwarfare.core.vehicle;

import com.conasg.modernwarfare.core.ballistic.BallisticConfig;
import com.conasg.modernwarfare.core.ballistic.BallisticSolver;

import java.util.Optional;

/**
 * One of the many ways to throw a shell onto a target: the steeper, the longer it is in the air. It allows for the
 * small steps in which the game moves things, so a shell that flies it lands exactly.
 *
 * @param loft    how steeply it leaves, in radians
 * @param speed   blocks per second at the muzzle
 * @param seconds how long it flies
 */
public record ShellArc(double loft, double speed, double seconds) {

    private static final double STEP = ShellKind.GRAVITY * BallisticSolver.DT / 2;

    /**
     * The arc that leaves at this angle.
     *
     * @param across how far away the target is over the ground
     * @param up     how much higher it is
     * @return nothing if a shell fired so flat can never climb to it
     */
    public static Optional<ShellArc> at(double across, double up, double loft) {
        double climb = across * Math.tan(loft) - up;
        if (across <= 0 || climb <= 0) {
            return Optional.empty();
        }
        // climb = STEP t + G/2 t^2
        double seconds = (Math.sqrt(STEP * STEP + 2 * ShellKind.GRAVITY * climb) - STEP) / ShellKind.GRAVITY;
        return Optional.of(new ShellArc(loft, across / seconds / Math.cos(loft), seconds));
    }

    /** The arc that takes this long. */
    public static ShellArc lasting(double across, double up, double seconds) {
        double loft = Math.atan2(up + STEP * seconds + ShellKind.GRAVITY * seconds * seconds / 2, across);
        return new ShellArc(loft, across / seconds / Math.cos(loft), seconds);
    }

    /** How a shell given this speed flies: no motor, no steering, nothing but its weight. */
    public BallisticConfig flight() {
        return BallisticConfig.builder().gravity(ShellKind.GRAVITY).boostAccel(0).burnTime(0).pitchOverStart(0).dragCoeff(0)
                .ejectSpeed(speed).railLaunch(true).minLoftDeg(0).maxLoftDeg(89).hitRadius(12).maxFlightTime(90)
                .reentryHandoff(140).build();
    }
}
