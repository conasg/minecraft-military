package com.conasg.modernwarfare.core.vehicle;

import com.conasg.modernwarfare.core.math.Vec3;

import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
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
 * @param racks        how many of each kind it has room for
 * @param ticksPerShot how long a gun fed from a belt takes over each shell
 * @param loader       how the gun is loaded, if that is done by hand
 * @param kick         how far the barrel slides back as it fires
 * @param port         the end of the machine gun beside the cannon, from the trunnion with the gun level
 * @param ticksPerBullet how long the machine gun takes over each bullet
 * @param tow      its missile launcher, if it has one
 * @param artillery how it fires at things out of sight, if it can
 * @param apart     for a pair of guns, one on each side, how far each is from the middle. 0 for a single one
 * @param radar     what finds aircraft for it, if it has that
 */
public record TurretSpec(Vec3 ring, Vec3 trunnion, double muzzle, Vec3 sight, double lowest, double lowestBehind,
                         double highest, double turning, double raising, int gunner, int commander,
                         List<Integer> riders, Map<ShellKind, Integer> racks, int ticksPerShot,
                         Optional<LoaderSpec> loader, double kick, Vec3 port, double ticksPerBullet,
                         Optional<TowSpec> tow, Optional<ArtillerySpec> artillery, double apart, Optional<SearchRadar> radar) {

    /** What the gunner goes through when changing over, starting with what a new turret has chosen. */
    private static final List<ShellKind> ORDER = List.of(ShellKind.EXPLOSIVE, ShellKind.ARMOUR_PIERCING, ShellKind.HEAT,
            ShellKind.SABOT, ShellKind.HOWITZER, ShellKind.THERMITE, ShellKind.MINES, ShellKind.SMOKE,
            ShellKind.ILLUMINATION, ShellKind.MISSILE, ShellKind.FLAK, ShellKind.FLAK_PIERCING);

    private static final double BEHIND = 100;

    public TurretSpec {
        riders = List.copyOf(riders);
        racks = Collections.unmodifiableMap(new EnumMap<>(racks));
    }

    /** One with a single gun and no radar. */
    public TurretSpec(Vec3 ring, Vec3 trunnion, double muzzle, Vec3 sight, double lowest, double lowestBehind,
                      double highest, double turning, double raising, int gunner, int commander,
                      List<Integer> riders, Map<ShellKind, Integer> racks, int ticksPerShot,
                      Optional<LoaderSpec> loader, double kick, Vec3 port, double ticksPerBullet,
                      Optional<TowSpec> tow, Optional<ArtillerySpec> artillery) {
        this(ring, trunnion, muzzle, sight, lowest, lowestBehind, highest, turning, raising, gunner, commander, riders, racks,
                ticksPerShot, loader, kick, port, ticksPerBullet, tow, artillery, 0, Optional.empty());
    }

    public boolean isTwin() {
        return apart > 0;
    }

    /** How many of a kind it has room for. */
    public int room(ShellKind kind) {
        return racks.getOrDefault(kind, 0);
    }

    /** What its gunner can choose from: everything but the machine gun, which is always to hand. */
    public List<ShellKind> choices() {
        return ORDER.stream().filter(kind -> room(kind) > 0).toList();
    }

    /** What comes after this one when the gunner changes over. */
    public ShellKind after(ShellKind kind) {
        List<ShellKind> all = choices();
        return all.get((all.indexOf(kind) + 1) % all.size());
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

    /** The end of one barrel of a pair, in the vehicle's space. {@code side} is 1 for the left one, -1 for the right. */
    public Vec3 muzzleAt(double turn, double raise, int side) {
        return muzzleAt(turn, raise).add(turned(new Vec3(side * apart, 0, 0), turn));
    }

    /** The end of the barrel, in the vehicle's space. For a pair, the middle between both. */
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

    /** The middle of the radar's antenna while it is up, in the vehicle's space. */
    public Vec3 antennaAt(double turn) {
        return radar.map(r -> ring.add(turned(r.foot().add(0, r.arm(), 0), turn))).orElseGet(() -> sightAt(turn));
    }

    /** A direction, turned with the turret. */
    public static Vec3 turned(Vec3 v, double turn) {
        double t = Math.toRadians(turn);
        return new Vec3(v.x() * Math.cos(t) + v.z() * Math.sin(t), v.y(), v.z() * Math.cos(t) - v.x() * Math.sin(t));
    }
}
