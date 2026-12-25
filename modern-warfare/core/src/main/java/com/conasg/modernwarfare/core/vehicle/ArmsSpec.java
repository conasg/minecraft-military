package com.conasg.modernwarfare.core.vehicle;

import com.conasg.modernwarfare.core.math.Vec3;

import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * What an aircraft fights with: a gun on a mount, rockets in pods and guided missiles on rails. Must match the model.
 * Angles are degrees; a positive turn is to the left. Unlike a turret's, these are worked by both of the crew at once,
 * and by a pilot who flies alone.
 *
 * @param sight  where the crew's cameras look out, in the vehicle's space
 * @param gunner the seat that has the gun while somebody is in it. The pilot has it otherwise
 * @param racks  how many of each kind it has room for
 * @param decoys how many times it can throw out decoys
 */
public record ArmsSpec(Gun gun, Pods pods, Rails rails, Vec3 sight, int gunner, Map<ShellKind, Integer> racks, int decoys) {

    /**
     * @param pivot    what the gun turns and tips about, in the vehicle's space
     * @param muzzle   from there to the end of the barrel
     * @param sideways the furthest it turns to either side
     * @param parked   the furthest down while the vehicle stands on the ground, where the barrel would dig in
     * @param turning  degrees a second round, and up and down
     */
    public record Gun(Vec3 pivot, double muzzle, double sideways, double lowest, double parked, double highest, double turning,
                      int ticksPerShot) {

        public Vec3 muzzleAt(double turn, double raise) {
            return pivot.add(LauncherSpec.direction(turn, raise).scale(muzzle));
        }
    }

    /**
     * @param pivots what each pod tips about, in the vehicle's space
     * @param length from there to its front
     * @param tips   the furthest a pod tips up or down
     * @param aside  how far off the nose may be when one goes. The rocket makes up the rest
     */
    public record Pods(List<Vec3> pivots, double length, double tips, double aside, int ticksPerRocket) {

        public Pods {
            pivots = List.copyOf(pivots);
        }

        public Vec3 mouthAt(int pod, double raise) {
            return pivots.get(pod).add(LauncherSpec.direction(0, raise).scale(length));
        }
    }

    /** @param places the middle of each missile, in the vehicle's space. The last one goes first */
    public record Rails(List<Vec3> places, int ticksPerMissile) {

        public Rails {
            places = List.copyOf(places);
        }
    }

    public ArmsSpec {
        racks = Collections.unmodifiableMap(new EnumMap<>(racks));
    }

    public int room(ShellKind kind) {
        return racks.getOrDefault(kind, 0);
    }

    /** What somebody can fire from their seat. Alone, either of the crew has everything they can aim. */
    public List<ShellKind> choices(int seat, boolean hasGunner) {
        if (seat == gunner) {
            return List.of(ShellKind.CHAIN_GUN, ShellKind.HUNTER);
        }
        return hasGunner ? List.of(ShellKind.ROCKET, ShellKind.HUNTER) : List.of(ShellKind.CHAIN_GUN, ShellKind.ROCKET, ShellKind.HUNTER);
    }

    /** What comes next when somebody changes over, or the first if they cannot have what they had. */
    public static ShellKind after(ShellKind kind, List<ShellKind> choices) {
        return choices.get((choices.indexOf(kind) + 1) % choices.size());
    }

    int ticksBetween(ShellKind kind) {
        return switch (kind) {
            case ROCKET -> pods.ticksPerRocket();
            case HUNTER -> rails.ticksPerMissile();
            default -> gun.ticksPerShot();
        };
    }
}
