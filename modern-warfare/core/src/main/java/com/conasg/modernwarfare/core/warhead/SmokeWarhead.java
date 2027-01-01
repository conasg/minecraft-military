package com.conasg.modernwarfare.core.warhead;

/**
 * Hides whoever is behind it. A large shell opens above the target and drops canisters, which pour out smoke where they land; a
 * small round bursts on the ground. Rounds that come down near each other feed one cloud.
 *
 * @param canisters  how many there are
 * @param spread     they land within this many blocks
 * @param fuzeHeight how high above the ground it opens
 */
public record SmokeWarhead(int canisters, double spread, double fuzeHeight) implements Warhead {

    public static final SmokeWarhead HOWITZER = new SmokeWarhead(5, 9, 26);
    public static final SmokeWarhead MORTAR = new SmokeWarhead(1, 0, 0);
    /** Blocks to each side that the cloud can fill. All have the same, so that any of them can join any other. */
    public static final int CLOUD = 34;
    /** Ticks for which a canister gives off smoke, and until the last of it is gone. */
    public static final int POURS = 700;
    public static final int LASTS = 1300;

    @Override
    public String id() {
        return "smoke";
    }

    @Override
    public ImpactReport detonate(ImpactContext ctx) {
        return ImpactReport.smoke(ctx.impactPoint(), spread, canisters, ctx.impactVelocity());
    }
}
