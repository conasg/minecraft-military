package com.conasg.modernwarfare.core.warhead;

/**
 * Incendiary: bursts low and splashes fire across the area. Little blast — the burning
 * ground (and burning defenders) is the payload.
 */
public final class NapalmWarhead implements Warhead {

    private final double radius;
    private final double fuzeHeight;

    public NapalmWarhead(double radius, double fuzeHeight) {
        this.radius = radius;
        this.fuzeHeight = fuzeHeight;
    }

    /** Defaults: a ~10-block fire field, splashed from a low burst. */
    public NapalmWarhead() {
        this(10.0, 6.0);
    }

    @Override
    public String id() {
        return "napalm";
    }

    @Override
    public double fuzeHeight() {
        return fuzeHeight;
    }

    @Override
    public ImpactReport detonate(ImpactContext ctx) {
        return ImpactReport.napalm(ctx.impactPoint(), radius, ctx.impactVelocity());
    }
}
