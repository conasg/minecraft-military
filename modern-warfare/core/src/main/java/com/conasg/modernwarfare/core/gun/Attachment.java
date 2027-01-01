package com.conasg.modernwarfare.core.gun;

import java.util.Locale;
import java.util.Set;

/**
 * What can be put on a gun and taken off again at a weapon bench. Most fit more than one gun. Saves use their names, and packets
 * their order.
 */
public enum Attachment {
    /** Quick to aim with, and hardly magnifies. */
    RED_DOT(Place.SIGHT, Does.nothing(), Guns.ALL),
    /** A short scope that always magnifies four times. */
    SCOPE(Place.SIGHT, Does.slows(2), Guns.ALL),
    /** A long scope that zooms. There is no room for it on the cover of a machine gun. */
    LONG_SCOPE(Place.SIGHT, Does.slows(3), Guns.RIFLES),
    /** A thermal camera in front of a scope, which looks at its screen. */
    THERMAL_OPTICS(Place.FRONT, Does.slows(1), Guns.RIFLES),
    /** Hides the flash and most of the noise. What is longer and heavier comes up more slowly. */
    SUPPRESSOR(Place.MUZZLE, Does.slows(2), Guns.ALL),
    /** Little more than a frame, so that less of the kick is caught. */
    LIGHT_STOCK(Place.STOCK, new Does(-0.8, 1.2, 1, 1, 1), Guns.ALL),
    /** Its weight and its rest for the cheek keep the gun still. */
    HEAVY_STOCK(Place.STOCK, new Does(1, 0.82, 0.9, 1, 1), Guns.ALL),
    /** Fills the hand. */
    RUBBER_GRIP(Place.REAR_GRIP, new Does(0.4, 1, 0.8, 1, 1), Guns.ALL),
    /** Thin, so that the hand is round it sooner. */
    SLIM_GRIP(Place.REAR_GRIP, new Does(-0.4, 1, 1.25, 1, 1), Guns.ALL),
    /** An upright grip for the other hand. */
    FOREGRIP(Place.LOWER_RAIL, new Does(0.5, 0.85, 1, 1, 1), Guns.ALL),
    /** Two legs that fold out as soon as there is something to stand them on. */
    BIPOD(Place.LOWER_RAIL, new Does(1.2, 1, 1, 0.5, 1), Guns.ALL),
    /** Lights the way, and shows everybody where its owner is. */
    TORCH(Place.SIDE_RAIL, Does.slows(0.3), Guns.ALL),
    /** Its dot shows where a shot from the hip will go, to everybody. */
    LASER(Place.SIDE_RAIL, Does.slows(0.5), Guns.ALL),
    /** Magazines are made for one gun each. */
    ASSAULT_RIFLE_EXTENDED_MAGAZINE(45, GunKind.ASSAULT_RIFLE),
    ASSAULT_RIFLE_SHORT_MAGAZINE(20, GunKind.ASSAULT_RIFLE),
    MARKSMAN_RIFLE_EXTENDED_MAGAZINE(30, GunKind.MARKSMAN_RIFLE),
    MARKSMAN_RIFLE_SHORT_MAGAZINE(10, GunKind.MARKSMAN_RIFLE),
    LIGHT_MACHINE_GUN_EXTENDED_MAGAZINE(300, GunKind.LIGHT_MACHINE_GUN),
    LIGHT_MACHINE_GUN_SHORT_MAGAZINE(100, GunKind.LIGHT_MACHINE_GUN);

    /** Where on a gun there is room for one. */
    public enum Place {
        SIGHT, FRONT, MUZZLE, STOCK, REAR_GRIP, MAGAZINE, LOWER_RAIL, SIDE_RAIL;

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /**
     * What one changes. All but the first are shares of what it is without.
     *
     * @param slows  ticks it adds until the gun is aimed
     * @param kick   how hard the gun kicks
     * @param strays how far an aimed gun wanders and its bullets stray
     * @param rested the same once more, while the gun lies on something
     * @param reload how long a reload takes
     */
    public record Does(double slows, double kick, double strays, double rested, double reload) {
        static Does nothing() {
            return slows(0);
        }

        static Does slows(double ticks) {
            return new Does(ticks, 1, 1, 1, 1);
        }
    }

    private static final class Guns {
        static final GunKind[] RIFLES = {GunKind.ASSAULT_RIFLE, GunKind.MARKSMAN_RIFLE};
        static final GunKind[] ALL = {GunKind.ASSAULT_RIFLE, GunKind.MARKSMAN_RIFLE, GunKind.LIGHT_MACHINE_GUN};
    }

    /** A full one is heavier to lift and to handle, a small one lighter. */
    private static final Does LARGE = new Does(0.8, 1, 1, 1, 1.15);
    private static final Does SMALL = new Does(-0.5, 1, 1, 1, 0.85);

    private final Place place;
    private final Does does;
    private final int rounds;
    private final Set<GunKind> guns;

    Attachment(Place place, Does does, GunKind... guns) {
        this.place = place;
        this.does = does;
        rounds = 0;
        this.guns = Set.of(guns);
    }

    Attachment(int rounds, GunKind gun) {
        place = Place.MAGAZINE;
        does = null;
        this.rounds = rounds;
        guns = Set.of(gun);
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** What it is called where the gun is known anyway: the same for the magazines of all guns. */
    public String shortId() {
        return place != Place.MAGAZINE ? id() : isLarge() ? "extended_magazine" : "short_magazine";
    }

    public Place place() {
        return place;
    }

    public Does does() {
        return does != null ? does : isLarge() ? LARGE : SMALL;
    }

    /** How many rounds a magazine holds, and 0 for everything else. */
    public int rounds() {
        return rounds;
    }

    private boolean isLarge() {
        return guns.stream().allMatch(gun -> rounds > gun.magazine());
    }

    public boolean fits(GunKind gun) {
        return guns.contains(gun);
    }

    public boolean isScope() {
        return this == SCOPE || this == LONG_SCOPE;
    }
}
