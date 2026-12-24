package com.conasg.modernwarfare.core.vehicle;

import com.conasg.modernwarfare.core.ballistic.BallisticConfig;
import com.conasg.modernwarfare.core.ballistic.BallisticSolver;
import com.conasg.modernwarfare.core.math.Vec3;

import java.util.Optional;
import java.util.random.RandomGenerator;

/**
 * Where to point a rocket launcher so that its rockets land on a target.
 *
 * @param turn    for the launcher, degrees to the left. Allows for the way the vehicle leans
 * @param raise   for the launcher, degrees up
 * @param range   blocks to the target
 * @param seconds how long a rocket takes
 * @param scatter most of them land within this many blocks of the target
 */
public record FireMission(double turn, double raise, double range, double seconds, double scatter) {

    private static final double SCATTER = 6;
    private static final double SCATTER_PER_BLOCK = 0.04;
    /** The mouth of the tubes moves as they do, so the aim is worked out again from where they end up. */
    private static final int PASSES = 3;

    /** @return nothing if it is too near or too far */
    public static Optional<FireMission> plan(VehicleState vehicle, LauncherSpec launcher, Vec3 target,
                                             BallisticConfig rocket) {
        double turn = 0;
        double raise = 30;
        FireMission plan = null;
        for (int i = 0; i < PASSES; i++) {
            Vec3 from = vehicle.toWorld(middle(launcher, turn, raise));
            Optional<BallisticSolver.Solution> found = BallisticSolver.solveFlat(from, target, rocket);
            if (found.isEmpty()) {
                return Optional.empty();
            }
            double loft = found.get().loftRad();
            double bearing = found.get().azimuthRad();
            Vec3 way = new Vec3(Math.sin(bearing) * Math.cos(loft), Math.sin(loft), Math.cos(bearing) * Math.cos(loft));
            Vec3 local = vehicle.rotation().inverse().rotate(way);
            turn = Math.toDegrees(Math.atan2(local.x(), local.z()));
            raise = Math.toDegrees(Math.asin(Vec3.clamp(local.y(), -1, 1)));
            double range = from.horizontalDistance(target);
            plan = new FireMission(turn, raise, range, found.get().flightTime(), scatterAt(range));
        }
        return Optional.of(plan);
    }

    /** How far apart rockets land at this range. */
    public static double scatterAt(double range) {
        return SCATTER + SCATTER_PER_BLOCK * range;
    }

    /** The middle of the front of the launcher, in the vehicle's space. */
    public static Vec3 middle(LauncherSpec launcher, double turn, double raise) {
        Vec3 sum = Vec3.ZERO;
        for (int i = 0; i < launcher.tubes().size(); i++) {
            sum = sum.add(launcher.mouth(i, turn, raise));
        }
        return sum.scale(1.0 / launcher.tubes().size());
    }

    /**
     * One rocket on its way. No two motors burn quite alike and no tube is perfectly straight, so each strays a
     * little from where the launcher points.
     *
     * @param aim where it would come down, for the fuse and for loading the land there
     */
    public record Shot(double loft, double bearing, BallisticConfig rocket, Vec3 aim, double seconds) {
    }

    /**
     * @param from  the mouth of the tube, in the world
     * @param way   which way it points, in the world
     * @param floor height of the ground where it should come down
     */
    public static Shot shoot(Vec3 from, Vec3 way, double floor, BallisticConfig rocket, RandomGenerator random) {
        double loft = Math.asin(Vec3.clamp(way.y(), -1, 1));
        double bearing = Math.atan2(way.x(), way.z());
        double range = BallisticSolver.fly(from, loft, bearing, floor, rocket)
                .map(s -> s.impact().horizontalDistance(from)).orElse(0.0);
        double out = Math.sqrt(random.nextDouble()) * scatterAt(range) / Math.max(range, 100);
        double round = random.nextDouble() * Math.PI * 2;
        // Range grows with the square of the speed the motor gives it
        BallisticConfig motor = rocket.withBurnTime(rocket.burnTime() * (1 + out * Math.cos(round) / 2));
        double astray = bearing + out * Math.sin(round);
        Optional<BallisticSolver.Solution> landing = BallisticSolver.fly(from, loft, astray, floor, motor);
        Vec3 far = from.add(way.horizontalUnit().scale(range)).withY(floor);
        return new Shot(loft, astray, motor, landing.map(BallisticSolver.Solution::impact).orElse(far),
                landing.map(BallisticSolver.Solution::flightTime).orElse(0.0));
    }
}
