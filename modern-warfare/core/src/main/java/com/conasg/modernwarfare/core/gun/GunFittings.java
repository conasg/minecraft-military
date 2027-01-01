package com.conasg.modernwarfare.core.gun;

import com.conasg.modernwarfare.core.gun.Attachment.Place;

/**
 * Where attachments sit on each gun, in blocks: up from the middle of the grip, and back from it, so that the muzzle is at less than 0.
 * The numbers must match {@code build_gun_attachments.py} and the scripts of the guns.
 */
public final class GunFittings {

    /** The middle of the barrel, on all guns that take anything. */
    public static final double BORE = 0.046;
    /** How much longer a suppressor makes a gun. */
    private static final double SUPPRESSOR = 0.170;
    private static final double DOT_HIGH = 0.0395;
    private static final double SCOPE_HIGH = 0.0465;
    private static final double LONG_BACK = 0.085;
    private static final double LONG_FRONT = -0.201;
    private static final double SHORT_BACK = 0.052;
    private static final double SHORT_FRONT = -0.078;
    /** Between a scope and the camera before it. */
    private static final double GAP = 0.009;

    private static final double LOWER_HAND = 0.024;

    private GunFittings() {
    }

    /** The top of the rail. */
    public static double railHeight(GunKind kind) {
        return switch (kind) {
            case MARKSMAN_RIFLE -> 0.0815;
            case LIGHT_MACHINE_GUN -> 0.1045;
            default -> 0.0805;
        };
    }

    /** Where on the rail a sight stands. */
    public static double railAt(GunKind kind) {
        return kind.isBeltFed() ? -0.085 : -0.035;
    }

    /** Where the camera begins that sits before a scope. */
    public static double thermalAt(GunSetup gun) {
        return railAt(gun.kind()) + (gun.sight() == Attachment.LONG_SCOPE ? LONG_FRONT : SHORT_FRONT) - GAP;
    }

    /** Where its stock begins. */
    public static double stockAt(GunKind kind) {
        return switch (kind) {
            case MARKSMAN_RIFLE -> 0.080;
            case LIGHT_MACHINE_GUN -> 0.105;
            default -> 0.075;
        };
    }

    /** The underside of the handguard, and the middle of an upright grip there, as up and back. */
    public static double[] lowerRail(GunKind kind) {
        return switch (kind) {
            case MARKSMAN_RIFLE -> new double[] {0.0205, -0.330};
            case LIGHT_MACHINE_GUN -> new double[] {-0.0060, -0.305};
            default -> new double[] {0.0165, -0.300};
        };
    }

    /** The left side of the handguard and the back of what sits there, as to the right, up and back. */
    public static double[] sideRail(GunKind kind) {
        return switch (kind) {
            case MARKSMAN_RIFLE -> new double[] {-0.0245, 0.0455, -0.400};
            case LIGHT_MACHINE_GUN -> new double[] {-0.0250, 0.0300, -0.320};
            default -> new double[] {-0.0290, 0.0460, -0.345};
        };
    }

    /** The pin that the legs of a bipod turn on, as up and back. */
    public static double[] bipodAt(GunKind kind) {
        return switch (kind) {
            case MARKSMAN_RIFLE -> new double[] {0.0165, -0.495};
            case LIGHT_MACHINE_GUN -> new double[] {0.0220, -0.425};
            default -> new double[] {0.0125, -0.385};
        };
    }

    /** How much higher the front hand is than with what the gun is made with: round an upright grip, or under the handguard. */
    public static double frontHand(GunSetup gun) {
        boolean grips = gun.at(Place.LOWER_RAIL) == Attachment.FOREGRIP;
        boolean gripped = GunSetup.first(gun.kind(), Place.LOWER_RAIL) == Attachment.FOREGRIP;
        return grips == gripped ? 0 : grips ? -LOWER_HAND : LOWER_HAND;
    }

    /** How much higher the hand holds a magazine than the one the gun is made with, so that it is not below it. */
    public static double magazineHand(GunSetup gun) {
        return gun.at(Place.MAGAZINE) == Attachment.ASSAULT_RIFLE_SHORT_MAGAZINE ? 0.045 : gun.at(Place.MAGAZINE) == Attachment.MARKSMAN_RIFLE_SHORT_MAGAZINE ? 0.035 : 0;
    }

    /** How far the end of the barrel is before the grip, without anything on it. */
    public static double muzzle(GunKind kind) {
        return switch (kind) {
            case ASSAULT_RIFLE -> 0.60;
            case MARKSMAN_RIFLE -> 0.80;
            case LIGHT_MACHINE_GUN -> 0.72;
            case ANTI_TANK_LAUNCHER, JAVELIN, STINGER -> 0.55;
            case DRONE_JAMMER -> 0.61;
        };
    }

    /** The same with what is on it, which is where the flash and the bullets come from. */
    public static double barrel(GunSetup gun) {
        return muzzle(gun.kind()) + (gun.suppressed() ? SUPPRESSOR : 0);
    }

    /** How far its own stock reaches back. */
    public static double stock(GunKind kind) {
        return switch (kind) {
            case MARKSMAN_RIFLE -> 0.334;
            case LIGHT_MACHINE_GUN -> 0.356;
            default -> 0.312;
        };
    }

    /** How high the line is along which its owner looks. */
    public static double sightHeight(GunSetup gun) {
        if (gun.sight() == null) {
            return gun.kind() == GunKind.LIGHT_MACHINE_GUN ? 0.1260 : gun.kind() == GunKind.MARKSMAN_RIFLE ? 0.1160 : 0.1150;
        }
        return railHeight(gun.kind()) + (gun.hasScope() ? SCOPE_HIGH : DOT_HIGH);
    }

    /** Where the glass, the eyepiece or the ring is that the eye comes up to. */
    public static double sightAt(GunSetup gun) {
        if (gun.sight() == null) {
            return gun.kind() == GunKind.LIGHT_MACHINE_GUN ? -0.030 : gun.kind() == GunKind.MARKSMAN_RIFLE ? 0.030 : 0.044;
        }
        return railAt(gun.kind()) + (!gun.hasScope() ? 0 : gun.sight() == Attachment.LONG_SCOPE ? LONG_BACK : SHORT_BACK);
    }

    /** The middle of what can be fitted at a place, as up and back, for pointing at it. */
    public static double[] middle(GunSetup gun, Place place) {
        return switch (place) {
            case SIGHT -> new double[] {sightHeight(gun), gun.sight() == null ? sightAt(gun) : railAt(gun.kind()) - (gun.sight() == Attachment.LONG_SCOPE ? 0.06 : 0.01)};
            case FRONT -> new double[] {railHeight(gun.kind()) + SCOPE_HIGH, (gun.hasScope() ? thermalAt(gun) : railAt(gun.kind()) - 0.12) - 0.08};
            case MUZZLE -> new double[] {BORE, -muzzle(gun.kind()) - (gun.suppressed() ? SUPPRESSOR / 2 : 0)};
            case SIDE_RAIL -> new double[] {sideRail(gun.kind())[1], sideRail(gun.kind())[2] - 0.040};
            case STOCK -> new double[] {0.030, stockAt(gun.kind()) + 0.190};
            case REAR_GRIP -> new double[] {-0.070, 0.045};
            case MAGAZINE -> new double[] {-0.090, gun.kind() == GunKind.LIGHT_MACHINE_GUN ? -0.115 : -0.105};
            case LOWER_RAIL -> gun.hasBipod() ? new double[] {bipodAt(gun.kind())[0] - 0.008, bipodAt(gun.kind())[1] + 0.060}
                    : new double[] {lowerRail(gun.kind())[0] - (gun.at(place) == null ? 0 : 0.040), lowerRail(gun.kind())[1]};
        };
    }
}
