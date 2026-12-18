package com.conasg.modernwarfare.core.warhead;

/**
 * A high-explosive blast. {@code power} is the integration layer's explosion strength;
 * {@code radius} its effect radius. {@code destroysTerrain} lets a server make impacts
 * non-destructive (or not) without changing the warhead.
 */
public final class HighExplosiveWarhead implements Warhead {

    private final double power;
    private final double radius;
    private final boolean destroysTerrain;

    public HighExplosiveWarhead(double power, double radius, boolean destroysTerrain) {
        this.power = power;
        this.radius = radius;
        this.destroysTerrain = destroysTerrain;
    }

    /** A medium HE warhead: power 4, radius 6, terrain-damaging. */
    public HighExplosiveWarhead() {
        this(4.0, 6.0, true);
    }

    public double power() {
        return power;
    }

    @Override
    public String id() {
        return "high_explosive";
    }

    @Override
    public ImpactReport detonate(ImpactContext ctx) {
        return ImpactReport.highExplosive(ctx.impactPoint(), radius, power, destroysTerrain, ctx.impactVelocity());
    }
}
