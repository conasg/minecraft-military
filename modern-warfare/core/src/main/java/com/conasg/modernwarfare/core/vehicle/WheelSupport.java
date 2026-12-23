package com.conasg.modernwarfare.core.vehicle;

import com.conasg.modernwarfare.core.math.Vec3;

/**
 * How high the ground holds a wheel up. Minecraft's ground is all square ledges, so a wheel starts to rise a
 * little before it reaches one, in a smooth S, and comes down the same way.
 *
 * @param height where the bottom of the tyre rests, or negative infinity over a drop
 * @param slope  how steeply that rises for each block rolled forwards
 */
record WheelSupport(double height, double slope) {

    private static final WheelSupport NONE = new WheelSupport(Double.NEGATIVE_INFINITY, 0);
    private static final double HALF_TYRE = 0.16;

    /**
     * @param at      the wheel
     * @param heading unit vector along the ground, the way it rolls
     * @param highest ledges above this are walls, not steps
     */
    static WheelSupport under(Vec3 at, Vec3 heading, double highest, VehicleSpec.Suspension spring, Ground ground) {
        double best = Double.NEGATIVE_INFINITY;
        double bestSlope = 0;
        for (int i = 0; i < ground.boxes().size(); i++) {
            Box box = ground.boxes().get(i);
            if (!ground.open()[i] || box.maxY() > highest || box.maxY() <= best) {
                continue;
            }
            double ahead = distanceAlong(at, heading, box, spring.reach());
            double off = Math.abs(ahead);
            if (off >= spring.reach()) {
                continue;
            }
            double phase = Math.PI * off / spring.reach();
            double height = box.maxY() - spring.climb() * (1 - Math.cos(phase)) / 2;
            if (height > best) {
                best = height;
                bestSlope = Math.signum(ahead) * spring.climb() * Math.sin(phase) * Math.PI / spring.reach() / 2;
            }
        }
        return best == Double.NEGATIVE_INFINITY ? NONE : new WheelSupport(best, bestSlope);
    }

    /** How far to roll before the tyre is over the box. Negative if it is behind; {@code miss} or more if never. */
    private static double distanceAlong(Vec3 at, Vec3 heading, Box box, double miss) {
        double from = -miss;
        double to = miss;
        double[] lo = {box.minX() - HALF_TYRE - at.x(), box.minZ() - HALF_TYRE - at.z()};
        double[] hi = {box.maxX() + HALF_TYRE - at.x(), box.maxZ() + HALF_TYRE - at.z()};
        double[] dir = {heading.x(), heading.z()};
        for (int i = 0; i < 2; i++) {
            if (Math.abs(dir[i]) < 1e-6) {
                if (lo[i] > 0 || hi[i] < 0) {
                    return miss;
                }
                continue;
            }
            double a = lo[i] / dir[i];
            double b = hi[i] / dir[i];
            from = Math.max(from, Math.min(a, b));
            to = Math.min(to, Math.max(a, b));
        }
        if (from > to) {
            return miss;
        }
        return from > 0 ? from : Math.min(to, 0);
    }
}
