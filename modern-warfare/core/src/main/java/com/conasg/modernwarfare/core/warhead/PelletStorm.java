package com.conasg.modernwarfare.core.warhead;

import com.conasg.modernwarfare.core.math.Vec3;

import java.util.random.RandomGenerator;

/**
 * Thousands of small tungsten balls flying out to every side. Nobody follows them one by one: how many there are to the square metre
 * says how many should strike something of that size there, and luck says how many do. So somebody well away may get off without
 * a scratch where the one beside them is hit.
 */
public final class PelletStorm {

    /** Beyond this they have lost their speed. */
    public static final double REACH = 64;
    /** What one does to somebody. 20 kills. */
    public static final double WOUND = 24;
    private static final double PELLETS = 16000;
    /** Steel they go through, in millimetres: right beside the burst, and how much of that they lose on the way. */
    private static final double PIERCES = 75;
    private static final double SLOWS = 0.6;
    /** Somebody fills this much of the box round them. */
    private static final double FILLS = 0.6;
    private static final double MANY = 30;

    private PelletStorm() {
    }

    /** How many cross each square metre at that distance. */
    public static double density(double away) {
        if (away >= REACH) {
            return 0;
        }
        double near = Math.max(away, 1);
        return PELLETS / (4 * Math.PI * near * near) * (1 - Math.pow(away / REACH, 4));
    }

    /** How much steel one still goes through there, in millimetres. */
    public static double pierces(double away) {
        return PIERCES * Math.max(0, 1 - SLOWS * away / REACH);
    }

    /**
     * How many should strike somebody with nothing in between.
     *
     * @param to   from the burst to their middle
     * @param wide along the ground
     * @param tall upwards
     */
    public static double onBody(Vec3 to, double wide, double tall) {
        return onBox(to, wide, wide, tall) * FILLS;
    }

    /** The same for a box that is not square on the ground, seen from that side. */
    public static double onBox(Vec3 to, double wide, double deep, double tall) {
        double away = to.length();
        if (away < 1.0e-6) {
            return density(0) * wide * deep;
        }
        double down = Math.abs(to.y()) / away;
        double flat = to.horizontalLength() / away;
        return density(away) * (wide * deep * down + (wide + deep) / 2 * tall * flat);
    }

    /** How many really do. */
    public static int roll(double expected, RandomGenerator random) {
        if (expected <= 0) {
            return 0;
        }
        if (expected > MANY) {
            return (int) Math.max(0, Math.round(expected + Math.sqrt(expected) * random.nextGaussian()));
        }
        double stop = Math.exp(-expected);
        double left = random.nextDouble();
        int count = 0;
        while (left > stop) {
            left *= random.nextDouble();
            count++;
        }
        return count;
    }
}
