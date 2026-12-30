package com.conasg.modernwarfare.core.warhead;

/**
 * Cluster munition: opens at fuze height and scatters {@code submunitions} bomblets over
 * {@code spreadRadius}. The bomblets fall ballistically and detonate on ragged individual
 * timers — the integration layer realises that crackle; this just describes it.
 */
public final class ClusterWarhead implements Warhead {

    private final int submunitions;
    private final double spreadRadius;
    private final double fuzeHeight;

    public ClusterWarhead(int submunitions, double spreadRadius, double fuzeHeight) {
        this.submunitions = submunitions;
        this.spreadRadius = spreadRadius;
        this.fuzeHeight = fuzeHeight;
    }

    /** Defaults: 16 bomblets within 9 blocks, opened high enough to spread (but below the
     * dive-entry clearance of ~popUpHeight, or it would burst the moment the dive begins). */
    public ClusterWarhead() {
        this(16, 9.0, 16.0);
    }

    @Override
    public String id() {
        return "cluster";
    }

    @Override
    public double fuzeHeight() {
        return fuzeHeight;
    }

    @Override
    public ImpactReport detonate(ImpactContext ctx) {
        return ImpactReport.cluster(ctx.impactPoint(), spreadRadius, submunitions, ctx.impactVelocity());
    }
}
