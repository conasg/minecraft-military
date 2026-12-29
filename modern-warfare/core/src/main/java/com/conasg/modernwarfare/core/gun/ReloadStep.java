package com.conasg.modernwarfare.core.gun;

/**
 * The parts of a reload that can be heard, and when they come as a share of a reload with a round left in the gun. A gun fed
 * from a belt has a cover over it, which has to be opened first.
 */
public enum ReloadStep {
    OPEN(Double.NaN, 0.13),
    /** The old magazine, or the box with the old belt, comes off. */
    OUT(0.20, 0.28),
    IN(0.70, 0.60),
    CLOSE(Double.NaN, 0.83),
    /** Only after the last round. The bolt goes home, or is pulled back by its handle. A jammer is switched on again. */
    BOLT(1.08, 1.06);

    private final double magazine;
    private final double belt;

    ReloadStep(double magazine, double belt) {
        this.magazine = magazine;
        this.belt = belt;
    }

    /** A new tube is laid against the sight. The old one is gone by then. */
    private static final double TUBE = 0.72;

    /** Not a number if this gun has no such step. */
    public double share(GunKind gun) {
        if (gun.locksOn()) {
            return this == IN ? TUBE : Double.NaN;
        }
        return gun.isBeltFed() ? belt : magazine;
    }
}
