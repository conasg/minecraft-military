package com.conasg.modernwarfare.core.gun;

/**
 * A movement drawn as a few poses at certain times. Between them it runs smoothly, without stopping at each pose and
 * without swinging past any of them, so that a hand arrives exactly where the pose says.
 */
public final class Track {

    private final double[][] keys;
    private final double[][] slopes;

    /** @param keys a time and then the numbers of the pose, all rows equally long and in order of time */
    public Track(double[]... keys) {
        this.keys = keys.clone();
        int last = keys.length - 1;
        slopes = new double[keys.length][keys[0].length - 1];
        for (int k = 1; k < last; k++) {
            for (int i = 0; i < slopes[k].length; i++) {
                double before = slope(k - 1, i);
                double after = slope(k, i);
                // Where it turns back it stands still for a moment. Elsewhere the gentler of the two sides counts more
                slopes[k][i] = before * after <= 0 ? 0 : 2 * before * after / (before + after);
            }
        }
    }

    private double slope(int k, int i) {
        return (keys[k + 1][i + 1] - keys[k][i + 1]) / (keys[k + 1][0] - keys[k][0]);
    }

    public double end() {
        return keys[keys.length - 1][0];
    }

    /** The pose at a time. Before the first and after the last one it holds still. */
    public double[] at(double time) {
        int k = 0;
        while (k < keys.length - 2 && time >= keys[k + 1][0]) {
            k++;
        }
        double[] from = keys[k];
        double[] to = keys[k + 1];
        double length = to[0] - from[0];
        double t = Math.clamp((time - from[0]) / length, 0, 1);
        double[] pose = new double[from.length - 1];
        for (int i = 0; i < pose.length; i++) {
            double rest = 1 - t;
            pose[i] = (1 + 2 * t) * rest * rest * from[i + 1] + t * rest * rest * length * slopes[k][i]
                    + t * t * (3 - 2 * t) * to[i + 1] - t * t * rest * length * slopes[k + 1][i];
        }
        return pose;
    }
}
