package com.conasg.modernwarfare.core.warhead;

/**
 * Anti-personnel airburst: detonates at proximity-fuze height above the ground — high blast
 * power against entities under it, but it never touches terrain ({@code destroysTerrain}
 * false), so structures survive what players don't.
 */
public final class AirburstWarhead implements Warhead {

    private final double power;
    private final double radius;
    private final double fuzeHeight;

    public AirburstWarhead(double power, double radius, double fuzeHeight) {
        this.power = power;
        this.radius = radius;
        this.fuzeHeight = fuzeHeight;
    }

    /** Defaults: a hard-hitting burst ~7 blocks up — lethal underneath, harmless to builds. */
    public AirburstWarhead() {
        this(5.0, 9.0, 7.0);
    }

    @Override
    public String id() {
        return "airburst";
    }

    @Override
    public double fuzeHeight() {
        return fuzeHeight;
    }

    @Override
    public boolean burstsOverhead() {
        return true;
    }

    @Override
    public ImpactReport detonate(ImpactContext ctx) {
        return ImpactReport.airburst(ctx.impactPoint(), radius, power, ctx.impactVelocity());
    }
}
