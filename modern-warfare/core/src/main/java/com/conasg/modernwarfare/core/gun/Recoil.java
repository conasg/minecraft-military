package com.conasg.modernwarfare.core.gun;

/**
 * How a gun throws the eye of whoever fires it. Each shot lifts it at once, and part of the way it sinks back by itself.
 * The rest has to be pulled down again with the mouse.
 */
public final class Recoil {

    /** The share of each kick that comes back by itself. */
    private static final double RETURNS = 0.6;
    private static final double CROUCHED = 0.75;
    private static final double FROM_THE_HIP = 1.25;
    /** Seconds until a third is left: of the way still to go up, of the way to sink back, and of the shove. */
    private static final double RISE = 0.028;
    private static final double SINK = 0.16;
    private static final double SHOVE = 0.055;
    /** The gun twists in the hands and swings back like a stiff spring: how stiff, and how soon it is still. */
    private static final double STIFF = 2100;
    private static final double STILLS = 30;
    private static final double TWIST = 42;
    private static final double STEP = 0.004;

    private double upToCome;
    private double sideToCome;
    private double toSink;
    private double shove;
    private double twist;
    private double twisting;

    /** @param side between -1 and 1, by chance */
    public void shot(GunKind gun, double side, boolean aimed, boolean crouching) {
        double hard = (aimed ? 1 : FROM_THE_HIP) * (crouching ? CROUCHED : 1);
        upToCome += gun.kick() * hard;
        toSink += gun.kick() * hard * RETURNS;
        sideToCome += gun.sway() * hard * side;
        shove = Math.min(1.4, shove + 1);
        twisting += TWIST * (side < 0 ? side - 0.4 : side + 0.4);
    }

    /** What to turn the eye by over the next moment, in degrees: up, and to the right. */
    public Turn after(double seconds) {
        double rises = 1 - Math.exp(-seconds / RISE);
        double sinks = 1 - Math.exp(-seconds / SINK);
        double up = upToCome * rises - toSink * sinks;
        double right = sideToCome * rises;
        upToCome *= 1 - rises;
        sideToCome *= 1 - rises;
        toSink *= 1 - sinks;
        shove *= Math.exp(-seconds / SHOVE);
        int steps = (int) Math.ceil(Math.min(seconds, 0.25) / STEP);
        for (int i = 0; i < steps; i++) {
            double dt = Math.min(seconds, 0.25) / steps;
            twisting += (-twist * STIFF - twisting * STILLS) * dt;
            twist += twisting * dt;
        }
        return new Turn(up, right);
    }

    /** How far the gun is pushed back into the shoulder: 1 just after a shot. */
    public double shove() {
        return shove;
    }

    /** How far the gun is twisted to one side in the hands, about 1 at most after a single shot. */
    public double twist() {
        return twist;
    }

    public void settle() {
        upToCome = 0;
        sideToCome = 0;
        toSink = 0;
        shove = 0;
        twist = 0;
        twisting = 0;
    }

    /** Degrees. */
    public record Turn(double up, double right) {
    }
}
