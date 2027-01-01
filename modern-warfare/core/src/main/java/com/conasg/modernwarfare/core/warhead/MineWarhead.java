package com.conasg.modernwarfare.core.warhead;

/**
 * Opens high above the target and lets small anti-tank mines fall on it, to close a road or cut somebody off. They lie in the
 * open, where a careful driver sees them, and are gone after a while.
 *
 * @param mines      how many there are
 * @param spread     they cover a patch this many blocks to each side
 * @param fuzeHeight how high above the ground it opens
 */
public record MineWarhead(int mines, double spread, double fuzeHeight) implements Warhead {

    public static final MineWarhead HOWITZER = new MineWarhead(9, 10, 40);
    public static final MineWarhead ROCKET = new MineWarhead(5, 8, 30);
    /** Ticks until the mines clear themselves away: one day of the game. */
    public static final int LASTS = 24000;

    @Override
    public String id() {
        return "mines";
    }

    @Override
    public ImpactReport detonate(ImpactContext ctx) {
        return ImpactReport.mines(ctx.impactPoint(), spread, mines, ctx.impactVelocity());
    }
}
