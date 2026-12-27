package com.conasg.modernwarfare.core.vehicle;

/**
 * The chop a boat feels. The game draws its water flat, so the waves have to stay low; they are there for the hull to
 * knock against.
 */
final class Waves {

    /** Each runs its own way: blocks from crest to crest, direction in radians, share of the height. */
    private static final double[][] TRAINS = {{13.0, 0.4, 0.45}, {7.3, 1.3, 0.33}, {4.6, -0.5, 0.22}};
    private static final double SPEED = 1.1;

    private Waves() {
    }

    /** From -1 to 1. */
    static double height(double x, double z, double seconds) {
        double sum = 0;
        for (double[] train : TRAINS) {
            double waves = 2 * Math.PI / train[0];
            double along = x * Math.cos(train[1]) + z * Math.sin(train[1]);
            // Long waves run faster than short ones
            sum += train[2] * Math.sin(along * waves - seconds * SPEED * Math.sqrt(VehicleBody.GRAVITY * waves));
        }
        return sum;
    }
}
