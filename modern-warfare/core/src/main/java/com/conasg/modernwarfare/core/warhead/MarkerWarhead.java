package com.conasg.modernwarfare.core.warhead;

/**
 * A non-destructive marker at the impact point — a visible "hit here" with no world damage.
 * Useful as the default for testing strikes without consuming worlds, and as the harmless
 * stand-in while flight is being tuned.
 */
public final class MarkerWarhead implements Warhead {

    private final double radius;

    public MarkerWarhead(double radius) {
        this.radius = radius;
    }

    public MarkerWarhead() {
        this(3.0);
    }

    @Override
    public String id() {
        return "marker";
    }

    @Override
    public ImpactReport detonate(ImpactContext ctx) {
        return ImpactReport.marker(ctx.impactPoint(), radius, ctx.impactVelocity());
    }
}
