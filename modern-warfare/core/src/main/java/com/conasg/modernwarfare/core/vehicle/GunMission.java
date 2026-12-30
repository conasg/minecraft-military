package com.conasg.modernwarfare.core.vehicle;

import com.conasg.modernwarfare.core.math.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.random.RandomGenerator;

/**
 * Where to point a howitzer so that its shells come down on a target.
 *
 * @param turn    for the turret, degrees to the left. Allows for the way the vehicle leans
 * @param raise   for the gun, degrees up
 * @param way     the same in the world
 * @param range   blocks to the target
 * @param arc     how the shell gets there
 * @param scatter shells land within this many blocks of the target
 */
public record GunMission(double turn, double raise, Vec3 way, double range, ShellArc arc, double scatter) {

    /** The muzzle moves with the gun, so the aim is worked out again from where it ends up. */
    private static final int PASSES = 4;
    /** Between one arc and the next when looking through all of them, in degrees. */
    private static final double APART = 2;

    /** Which arc to take, once it is known how far it is. */
    private interface Choice {
        Optional<ShellArc> of(double across, double up);
    }

    /**
     * @param loft how steeply, in degrees above level
     * @return nothing if it is out of reach, or the gun cannot point there
     */
    public static Optional<GunMission> plan(VehicleState vehicle, TurretSpec turret, ArtillerySpec gun, Vec3 target, double loft) {
        return plan(vehicle, turret, gun, target, Math.toRadians(loft), (across, up) -> ShellArc.at(across, up, Math.toRadians(loft)));
    }

    /** The same for a shell that takes this long to get there. */
    public static Optional<GunMission> lasting(VehicleState vehicle, TurretSpec turret, ArtillerySpec gun, Vec3 target, double seconds) {
        return plan(vehicle, turret, gun, target, Math.PI / 4, (across, up) -> Optional.of(ShellArc.lasting(across, up, seconds)));
    }

    /**
     * Every arc it could take, a few degrees apart, from the flattest to the steepest. Empty if it cannot hit the target.
     */
    public static List<GunMission> all(VehicleState vehicle, TurretSpec turret, ArtillerySpec gun, Vec3 target) {
        List<GunMission> found = new ArrayList<>();
        for (double loft = gun.flattest(); loft <= gun.steepest(); loft += APART) {
            plan(vehicle, turret, gun, target, loft).ifPresent(found::add);
        }
        return found;
    }

    private static Optional<GunMission> plan(VehicleState vehicle, TurretSpec turret, ArtillerySpec gun, Vec3 target, double firstLoft, Choice choice) {
        Vec3 local = vehicle.rotation().inverse().rotate(way(vehicle.position(), target, firstLoft));
        for (int i = 0; ; i++) {
            double turn = Math.toDegrees(Math.atan2(local.x(), local.z()));
            double raise = Math.toDegrees(Math.asin(Vec3.clamp(local.y(), -1, 1)));
            Vec3 from = vehicle.toWorld(turret.muzzleAt(turn, raise));
            double across = from.horizontalDistance(target);
            Optional<ShellArc> arc = choice.of(across, target.y() - from.y());
            if (arc.isEmpty()) {
                return Optional.empty();
            }
            Vec3 way = way(from, target, arc.get().loft());
            local = vehicle.rotation().inverse().rotate(way);
            if (i == PASSES) {
                boolean reaches = arc.get().speed() <= gun.fastest() && across >= gun.nearest()
                        && raise >= turret.lowestAt(turn) && raise <= turret.highest();
                return reaches ? Optional.of(new GunMission(turn, raise, way, across, arc.get(), gun.scatterAt(across))) : Optional.empty();
            }
        }
    }

    private static Vec3 way(Vec3 from, Vec3 target, double loft) {
        return target.sub(from).horizontalUnit().scale(Math.cos(loft)).add(0, Math.sin(loft), 0);
    }

    /**
     * One shell on its way. No two charges burn quite alike, so each strays a little.
     *
     * @param bearing which way over the ground, as {@code atan2(x, z)}
     * @param aim     where it comes down
     */
    public record Shot(ShellArc arc, double bearing, Vec3 aim) {
    }

    /** The same for a shell that bursts this high above the ground: it has to be right over the target by then, not on its way there. */
    public static Optional<Shot> shootOver(Vec3 from, double loft, Vec3 target, double height, ArtillerySpec gun, RandomGenerator random) {
        double climbs = height + Math.max(0, target.y() - from.y());
        boolean comesDown = Math.tan(loft) * from.horizontalDistance(target) > 2.5 * climbs;
        return shoot(from, loft, height > 0 && comesDown ? target.add(0, height, 0) : target, gun, random);
    }

    /**
     * @param from the muzzle, in the world
     * @param loft how steeply the gun points now, in radians
     * @return nothing if the gun points nowhere near the right way
     */
    public static Optional<Shot> shoot(Vec3 from, double loft, Vec3 target, ArtillerySpec gun, RandomGenerator random) {
        double off = Math.sqrt(random.nextDouble()) * gun.scatterAt(from.horizontalDistance(target));
        double round = random.nextDouble() * Math.PI * 2;
        Vec3 aim = target.add(Math.sin(round) * off, 0, Math.cos(round) * off);
        return ShellArc.at(from.horizontalDistance(aim), aim.y() - from.y(), loft)
                .map(arc -> new Shot(arc, Math.atan2(aim.x() - from.x(), aim.z() - from.z()), aim));
    }
}
