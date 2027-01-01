package com.conasg.modernwarfare.core.flare;

import com.conasg.modernwarfare.core.math.Vec3;

/**
 * A flare that hangs under a small parachute and lights up the land below. Where it is and how bright follows from nothing but
 * the time, so every game works it out alone and all of them agree.
 *
 * @param from where the shell opened
 * @param seed which way the wind takes it, and how it swings
 */
public record Flare(Kind kind, Vec3 from, long seed) {

    /** Saves and packets use the order. */
    public enum Kind {
        HOWITZER(75, 45, 1.25, 115),
        MORTAR(50, 32, 1.15, 80);

        private final double height;
        private final double burns;
        private final double sinks;
        private final double reach;

        Kind(double height, double burns, double sinks, double reach) {
            this.height = height;
            this.burns = burns;
            this.sinks = sinks;
            this.reach = reach;
        }

        /** How high above the ground the shell opens. */
        public double height() {
            return height;
        }

        /** Seconds until it has burnt out. */
        public double burns() {
            return burns;
        }

        /** Blocks that its light gets. */
        public double reach() {
            return reach;
        }
    }

    /** Blocks per second, sideways. */
    private static final double DRIFTS = 0.7;
    /** Seconds until the parachute is full, and how far it falls before that besides. */
    private static final double OPENS = 1.2;
    private static final double DROPS = 2.5;
    private static final double SWINGS = 1.1;
    /** Seconds for one swing round. */
    private static final double SWING = 5.5;
    private static final double LIGHTS = 0.7;
    private static final double DIES = 4.0;

    public Vec3 at(double seconds) {
        double way = turn(0);
        double open = ramp(seconds / OPENS);
        double drift = DRIFTS * seconds;
        double swing = SWINGS * open;
        double phase = turn(20) + seconds / SWING * 2 * Math.PI;
        // Round and round, but not in a circle
        double x = Math.sin(way) * drift + swing * (Math.sin(phase) - Math.sin(turn(20)));
        double z = Math.cos(way) * drift + swing * 0.6 * (Math.cos(phase * 0.83) - Math.cos(turn(20) * 0.83));
        return from.add(x, -DROPS * open - kind.sinks * seconds, z);
    }

    /** From 0 to 1. It flickers a little all the time, and sputters before it goes out. */
    public double strength(double seconds) {
        if (seconds <= 0 || seconds >= kind.burns) {
            return 0;
        }
        double left = Math.min(1, (kind.burns - seconds) / DIES);
        double own = turn(40);
        double unsteady = 0.04 + 0.22 * (1 - left);
        double flicker = 1 - unsteady * (0.5 + 0.28 * Math.sin(seconds * 23 + own) + 0.22 * Math.sin(seconds * 37.7 + 2 * own));
        return ramp(seconds / LIGHTS) * Math.sqrt(left) * flicker;
    }

    /** How much of the parachute is open, from 0 to 1. */
    public double open(double seconds) {
        return ramp(seconds / OPENS);
    }

    /** An angle of its own, from some bits of the seed. */
    private double turn(int bits) {
        return ((seed >>> bits) & 0xFFFF) / 65536.0 * 2 * Math.PI;
    }

    private static double ramp(double t) {
        double x = Math.clamp(t, 0.0, 1.0);
        return x * x * (3 - 2 * x);
    }
}
