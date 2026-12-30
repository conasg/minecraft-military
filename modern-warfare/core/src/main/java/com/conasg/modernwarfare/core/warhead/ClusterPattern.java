package com.conasg.modernwarfare.core.warhead;

import com.conasg.modernwarfare.core.math.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.random.RandomGenerator;

/**
 * How a cluster warhead opens in the air. The casing bursts, and the bomblets fan out as they fall, so that they cover a round
 * patch of ground where the weapon itself would have come down.
 */
public final class ClusterPattern {

    /** How a bomblet falls, in blocks and ticks. */
    public static final double GRAVITY = 0.05;
    public static final double DRAG = 0.99;
    /** The burst throws some up and some down a little, or all would land at the same moment. */
    private static final double DOWN = -0.25;
    private static final double UP = 0.30;
    /** However flat it came in, they do not fly on further than this many times the height. */
    private static final double FURTHEST = 1.5;
    private static final double GOLDEN = Math.PI * (3 - Math.sqrt(5));
    private static final int LONGEST_FALL = 400;

    private ClusterPattern() {
    }

    /**
     * @param velocity what the weapon was flying at, in any unit
     * @param height   how high above the ground it opens
     * @param radius   how wide a patch they cover
     * @return how each bomblet sets out, in blocks per tick
     */
    public static List<Vec3> open(Vec3 velocity, double height, int count, double radius, RandomGenerator random) {
        double fall = Math.max(1, height);
        double level = Math.hypot(velocity.x(), velocity.z());
        double ahead = level < 1e-6 ? 0 : Math.min(FURTHEST * fall, velocity.y() < 0 ? fall * level / -velocity.y() : Double.MAX_VALUE);
        Vec3 middle = level < 1e-6 ? Vec3.ZERO : new Vec3(velocity.x() / level * ahead, 0, velocity.z() / level * ahead);
        double first = 2 * Math.PI * random.nextDouble();
        List<Vec3> bomblets = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            // From the middle outwards, each turned well away from the one before, so that no gap is left
            double way = first + i * GOLDEN + 0.6 * random.nextDouble();
            double out = radius * Math.sqrt((i + random.nextDouble()) / count);
            double climb = DOWN + (UP - DOWN) * random.nextDouble();
            double reach = reach(climb, fall);
            bomblets.add(new Vec3((middle.x() + Math.cos(way) * out) / reach, climb, (middle.z() + Math.sin(way) * out) / reach));
        }
        return bomblets;
    }

    /** How far something gets over the ground before it lands, for each block per tick it sets out with. */
    private static double reach(double climb, double height) {
        double up = height;
        double speed = climb;
        double share = 1;
        double reach = 0;
        for (int tick = 0; tick < LONGEST_FALL && up > 0; tick++) {
            speed = (speed - GRAVITY) * DRAG;
            share *= DRAG;
            up += speed;
            reach += share;
        }
        return reach;
    }
}
