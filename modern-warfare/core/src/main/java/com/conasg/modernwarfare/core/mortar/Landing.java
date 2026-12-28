package com.conasg.modernwarfare.core.mortar;

import com.conasg.modernwarfare.core.math.Vec3;

/**
 * Where a round came down, as somebody watching would call it: no better than by eye.
 *
 * @param marked whether there is a target. If so {@code along} is how far beyond it the round fell, below 0 if short of it.
 *               If not, it is how far from the mortar it fell
 * @param left   how far to the left of the target, or of where the sight pointed
 */
public record Landing(boolean marked, int along, int left) {

    /** Up to here a guess is good to the block. */
    private static final int CLOSE = 10;
    private static final int GUESS = 5;

    public static Landing from(Vec3 mortar, Vec3 target, Vec3 hit) {
        double heading = Math.atan2(target.x() - mortar.x(), target.z() - mortar.z());
        return new Landing(true, guess(along(target, heading, hit)), guess(left(target, heading, hit)));
    }

    public static Landing from(Vec3 mortar, double heading, Vec3 hit) {
        return new Landing(false, guess(along(mortar, heading, hit)), guess(left(mortar, heading, hit)));
    }

    private static double along(Vec3 from, double heading, Vec3 hit) {
        return (hit.x() - from.x()) * Math.sin(heading) + (hit.z() - from.z()) * Math.cos(heading);
    }

    private static double left(Vec3 from, double heading, Vec3 hit) {
        return (hit.x() - from.x()) * Math.cos(heading) - (hit.z() - from.z()) * Math.sin(heading);
    }

    private static int guess(double blocks) {
        return Math.abs(blocks) < CLOSE ? (int) Math.round(blocks) : (int) Math.round(blocks / GUESS) * GUESS;
    }
}
