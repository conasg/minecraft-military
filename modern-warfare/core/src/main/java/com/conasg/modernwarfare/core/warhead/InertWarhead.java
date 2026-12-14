package com.conasg.modernwarfare.core.warhead;

/** No payload — the missile strikes and nothing detonates. The spec's v1 default. */
public final class InertWarhead implements Warhead {

    @Override
    public String id() {
        return "inert";
    }

    @Override
    public ImpactReport detonate(ImpactContext ctx) {
        return ImpactReport.inert(ctx.impactPoint(), ctx.impactVelocity());
    }
}
