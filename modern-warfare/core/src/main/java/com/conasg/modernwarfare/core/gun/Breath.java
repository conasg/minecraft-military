package com.conasg.modernwarfare.core.gun;

/**
 * How the cross of a scope wanders over what it points at: a slow rise and fall with the breath, and a quick small tremble. It
 * never comes back quite the same way, and always stays around the point aimed at.
 */
public final class Breath {

    /** Radians per second of each part, across and up. None is a whole number of times another. */
    private static final double[] ACROSS = {0.83, 1.97, 5.3};
    private static final double[] UP = {1.31, 2.71, 6.1};
    private static final double[] SHARES = {0.58, 0.31, 0.11};
    /** Seconds until a third of a change in how steady the gun is remains. */
    private static final double SETTLES = 0.25;

    private double time;
    private double far;
    private double across;
    private double up;

    /**
     * What to turn the eye by over the next moment, in degrees.
     *
     * @param wanders how far it goes to either side at most
     */
    public Recoil.Turn after(double seconds, double wanders) {
        time += seconds;
        far += (wanders - far) * (1 - Math.exp(-seconds / SETTLES));
        double nowAcross = far * sum(ACROSS);
        double nowUp = far * sum(UP);
        Recoil.Turn turn = new Recoil.Turn(nowUp - up, nowAcross - across);
        across = nowAcross;
        up = nowUp;
        return turn;
    }

    private double sum(double[] speeds) {
        double sum = 0;
        for (int i = 0; i < speeds.length; i++) {
            sum += SHARES[i] * Math.sin(speeds[i] * time);
        }
        return sum;
    }

    /** Starts anew, without turning anything back. */
    public void settle() {
        far = 0;
        across = 0;
        up = 0;
    }
}
