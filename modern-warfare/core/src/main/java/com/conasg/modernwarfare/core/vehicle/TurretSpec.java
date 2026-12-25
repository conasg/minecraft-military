package com.conasg.modernwarfare.core.vehicle;

import com.conasg.modernwarfare.core.math.Vec3;

import java.util.List;
import java.util.Optional;

/**
 * A turret with a gun. Must match the model. Angles are degrees; a positive turn is to the left.
 *
 * @param ring         the middle of what it turns on, in the vehicle's space
 * @param trunnion     what the gun tips about, from the ring with the turret facing forwards
 * @param muzzle       from there to the end of the barrel
 * @param sight        where the gunner's sight looks out, from the ring
 * @param lowest       the furthest the gun can point down
 * @param lowestBehind the same over the vehicle's back, where the roof is in the way
 * @param highest      the furthest it can point up
 * @param turning      degrees a second round
 * @param raising      degrees a second up and down
 * @param gunner       the seat that works it
 * @param commander    the seat that shares the sight and can take the gun, or -1
 * @param riders       the seats that turn with it
 * @param racks        how many shells it holds ready, for each {@link ShellKind}
 * @param ticksPerShot how long the gun takes to load the next shell
 * @param port         the end of the machine gun beside the cannon, from the trunnion with the gun level
 * @param ticksPerBullet how long the machine gun takes over each bullet
 * @param tow      its missile launcher, if it has one
 */
public record TurretSpec(Vec3 ring, Vec3 trunnion, double muzzle, Vec3 sight, double lowest, double lowestBehind,
                         double highest, double turning, double raising, int gunner, int commander,
                         List<Integer> riders, List<Integer> racks, int ticksPerShot, Vec3 port, double ticksPerBullet,
                         Optional<TowSpec> tow) {

    private static final double BEHIND = 100;

    public TurretSpec {
        riders = List.copyOf(riders);
        racks = List.copyOf(racks);
    }

    /** Whether a seat turns with it. */
    public boolean carries(int seat) {
        return riders.contains(seat);
    }

    public double lowestAt(double turn) {
        return Math.abs(turn) > BEHIND ? lowestBehind : lowest;
    }

    /** Where a place in or on the turret has got to, given where it is with the turret facing forwards. */
    public Vec3 swing(Vec3 place, double turn) {
        return ring.add(turned(place.sub(ring), turn));
    }

    /** The end of the barrel, in the vehicle's space. */
    public Vec3 muzzleAt(double turn, double raise) {
        return ring.add(turned(trunnion, turn)).add(LauncherSpec.direction(turn, raise).scale(muzzle));
    }

    /** The end of the machine gun, in the vehicle's space. */
    public Vec3 portAt(double turn, double raise) {
        return ring.add(turned(trunnion, turn)).add(turned(new Vec3(1, 0, 0), turn).scale(port.x()))
                .add(LauncherSpec.direction(turn, raise + 90).scale(port.y()))
                .add(LauncherSpec.direction(turn, raise).scale(port.z()));
    }

    /** Where the gunner's sight looks out, in the vehicle's space. */
    public Vec3 sightAt(double turn) {
        return ring.add(turned(sight, turn));
    }

    /** A direction, turned with the turret. */
    public static Vec3 turned(Vec3 v, double turn) {
        double t = Math.toRadians(turn);
        return new Vec3(v.x() * Math.cos(t) + v.z() * Math.sin(t), v.y(), v.z() * Math.cos(t) - v.x() * Math.sin(t));
    }
}
