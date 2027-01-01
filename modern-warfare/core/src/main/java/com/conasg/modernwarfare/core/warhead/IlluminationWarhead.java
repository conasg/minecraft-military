package com.conasg.modernwarfare.core.warhead;

import com.conasg.modernwarfare.core.flare.Flare;

/** Opens high above the target and lets out a flare under a parachute, which lights up everything below, friends as well. */
public record IlluminationWarhead(Flare.Kind kind) implements Warhead {

    public static final IlluminationWarhead HOWITZER = new IlluminationWarhead(Flare.Kind.HOWITZER);
    public static final IlluminationWarhead MORTAR = new IlluminationWarhead(Flare.Kind.MORTAR);

    @Override
    public String id() {
        return "illumination";
    }

    @Override
    public double fuzeHeight() {
        return kind.height();
    }

    @Override
    public ImpactReport detonate(ImpactContext ctx) {
        return ImpactReport.illumination(ctx.impactPoint(), kind, ctx.impactVelocity());
    }
}
