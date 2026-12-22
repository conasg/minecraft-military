package com.conasg.modernwarfare.core.intercept;

import com.conasg.modernwarfare.core.math.Vec3;

import java.util.List;
import java.util.Locale;

/** How an air-defence site shares targets between its costly missiles and its cheap guns and lasers. */
public enum WeaponPriority {
    /** Guns and lasers get the small threats that will come within their reach; missiles get the rest. */
    SMART("SMART"),
    /** Missiles are kept for whatever the guns and lasers cannot reach, large or small. */
    GUNS_FIRST("GUNS 1ST"),
    /** Every weapon fires at whatever it can reach. */
    ALL("ALL FIRE");

    /** Small threats one gun can be trusted with at a time; missiles help with a bigger swarm. */
    private static final int THREATS_PER_GUN = 4;
    /** A gun needs its target well inside its reach, not brushing the edge. */
    private static final double WELL_INSIDE = 0.8;
    /** Further ahead than this, a straight line says nothing about where a threat is going. */
    private static final double LOOK_AHEAD_SECONDS = 45.0;
    /** Guns barely point below the horizon. */
    private static final double LOWEST = -6.0;

    private final String label;

    WeaponPriority(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public WeaponPriority next() {
        return byOrdinal((ordinal() + 1) % values().length);
    }

    public static WeaponPriority byOrdinal(int ordinal) {
        return ordinal >= 0 && ordinal < values().length ? values()[ordinal] : SMART;
    }

    public static WeaponPriority byId(String id) {
        for (WeaponPriority p : values()) {
            if (p.id().equals(id)) {
                return p;
            }
        }
        return SMART;
    }

    /**
     * A gun or laser that is loaded, switched on and allowed to fire.
     *
     * @param canHitNow whether the threat in question is in reach and in clear sight
     */
    public record Gun(Vec3 position, double range, boolean canHitNow) {

        private boolean covers(Vec3 threat, Vec3 velocity) {
            if (canHitNow) {
                return true;
            }
            Vec3 toGun = position.sub(threat);
            double speedSq = velocity.lengthSq();
            if (toGun.length() <= range || speedSq < 1.0) {
                return false; // in reach but hidden, or not going anywhere
            }
            double nearest = toGun.dot(velocity) / speedSq;
            if (nearest <= 0.0 || nearest > LOOK_AHEAD_SECONDS) {
                return false;
            }
            Vec3 there = threat.add(velocity.scale(nearest));
            return there.distance(position) <= range * WELL_INSIDE && there.y() - position.y() >= LOWEST;
        }
    }

    /** Whether guns are the first choice for a threat of this size, wherever it is. */
    public boolean prefersGuns(boolean small) {
        return this == GUNS_FIRST || (this == SMART && small);
    }

    /**
     * Whether a missile battery should leave this threat to the guns.
     *
     * @param small       a drone or a creature, which a short burst brings down
     * @param givenToGuns threats already left to the guns that will reach them sooner
     */
    public boolean leaveToGuns(boolean small, Vec3 threat, Vec3 velocity, List<Gun> guns, int givenToGuns) {
        return prefersGuns(small) && givenToGuns < guns.size() * THREATS_PER_GUN
                && guns.stream().anyMatch(g -> g.covers(threat, velocity));
    }
}
