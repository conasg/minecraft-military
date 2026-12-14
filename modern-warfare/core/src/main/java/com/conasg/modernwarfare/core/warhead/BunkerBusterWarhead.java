package com.conasg.modernwarfare.core.warhead;

/**
 * Penetrator: a contact-fuzed round that punches {@code depth} blocks straight down through
 * the ground before the main charge detonates at the bottom — the counter to "I'll just
 * build my magazine under ten metres of stone".
 */
public final class BunkerBusterWarhead implements Warhead {

    private final double depth;
    private final double power;

    public BunkerBusterWarhead(double depth, double power) {
        this.depth = depth;
        this.power = power;
    }

    /** Defaults: ~8 blocks of penetration through stone/brick (stopped by reinforced concrete/obsidian). */
    public BunkerBusterWarhead() {
        this(8.0, 7.0);
    }

    /** Depleted-Uranium deep penetrator: ~14 blocks of penetration, punches through reinforced concrete/obsidian. */
    public static BunkerBusterWarhead depletedUranium() {
        return new BunkerBusterWarhead(14.0, 10.5);
    }

    @Override
    public String id() {
        return "bunker_buster";
    }

    @Override
    public ImpactReport detonate(ImpactContext ctx) {
        return ImpactReport.bunkerBuster(ctx.impactPoint(), depth, power, ctx.impactVelocity());
    }
}
