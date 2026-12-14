package com.conasg.modernwarfare.core.drone;

import com.conasg.modernwarfare.core.math.Vec3;

/**
 * The control/video link model: quality in [0, 1] driving the FPV static (alpha ≈ 1 − quality)
 * and the lost-link cutoff. <b>Distance-only, by design</b>: an early build factored in line of
 * sight, and ducking behind any small object instantly wrecked the picture — realistic, terrible
 * gameplay. So the link is a gentle function of range alone: perfect close in, static fading in
 * from about a third of {@code linkRange} and building smoothly to nothing at the edge.
 *
 * <p>{@link Tracker} smooths the value over a couple of seconds (no step changes on screen) and
 * applies the lost-link dwell: only a sustained dead link drops the drone.
 */
public final class LinkQuality {

    /** Fraction of {@code linkRange} inside which the link is perfect. */
    private static final double FULL_QUALITY_FRACTION = 0.35;
    /** Falloff shape beyond the knee — near-linear, so the static builds evenly with distance. */
    private static final double FALLOFF_EXPONENT = 1.2;

    private LinkQuality() {
    }

    /** Instantaneous link quality for a drone at {@code distance} from its operator. */
    public static double quality(double distance, double linkRange) {
        double d = Math.max(0, distance) / Math.max(1e-9, linkRange);
        if (d <= FULL_QUALITY_FRACTION) {
            return 1.0;
        }
        if (d >= 1.0) {
            return 0.0;
        }
        double t = (d - FULL_QUALITY_FRACTION) / (1.0 - FULL_QUALITY_FRACTION);
        return Vec3.clamp(Math.pow(1.0 - t, FALLOFF_EXPONENT), 0, 1);
    }

    /** Smoothed link state with a lost-link dwell timer. One per control session. */
    public static final class Tracker {

        /** Per-second smoothing rate — low, so the static glides in over a couple of seconds. */
        private static final double SMOOTHING_PER_SECOND = 2.0;
        private static final double LOST_THRESHOLD = 0.05;
        private static final double LOST_DWELL_SECONDS = 1.5;

        private double smoothed = 1.0;
        private double lostSeconds;

        /** Advance with this step's raw inputs; returns the smoothed quality. */
        public double update(double distance, double linkRange, double dt) {
            double raw = LinkQuality.quality(distance, linkRange);
            double alpha = 1.0 - Math.exp(-SMOOTHING_PER_SECOND * dt);
            smoothed += (raw - smoothed) * alpha;
            if (smoothed < LOST_THRESHOLD) {
                lostSeconds += dt;
            } else {
                lostSeconds = 0;
            }
            return smoothed;
        }

        public double quality() {
            return smoothed;
        }

        /** True once the link has been dead long enough — the drone is gone. */
        public boolean lost() {
            return lostSeconds >= LOST_DWELL_SECONDS;
        }
    }
}
