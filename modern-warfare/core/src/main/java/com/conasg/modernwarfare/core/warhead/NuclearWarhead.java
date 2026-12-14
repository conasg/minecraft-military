package com.conasg.modernwarfare.core.warhead;

/**
 * Endgame tactical nuclear warhead parameterized by {@link NuclearSubtype}, TNT-equivalent yield
 * (in metric tons), and proximity fuze height (0 for ground-contact surface/salted bursts,
 * elevated for airburst/neutron/high-altitude EMP).
 */
public final class NuclearWarhead implements Warhead {

    public static final double DEFAULT_YIELD_TONS = 500.0;

    private final NuclearSubtype subtype;
    private final double yieldTonsTnt;
    private final double fuzeHeight;

    public NuclearWarhead(NuclearSubtype subtype, double yieldTonsTnt, double fuzeHeight) {
        this.subtype = subtype;
        this.yieldTonsTnt = yieldTonsTnt;
        this.fuzeHeight = fuzeHeight;
    }

    public static NuclearWarhead surface() {
        return new NuclearWarhead(NuclearSubtype.SURFACE, DEFAULT_YIELD_TONS, 0.0);
    }

    public static NuclearWarhead airburst() {
        return new NuclearWarhead(NuclearSubtype.AIRBURST, DEFAULT_YIELD_TONS, 48.0);
    }

    public static NuclearWarhead emp() {
        return new NuclearWarhead(NuclearSubtype.EMP, DEFAULT_YIELD_TONS, 140.0);
    }

    public static NuclearWarhead salted() {
        return new NuclearWarhead(NuclearSubtype.SALTED, DEFAULT_YIELD_TONS, 0.0);
    }

    public static NuclearWarhead neutron() {
        return new NuclearWarhead(NuclearSubtype.NEUTRON, DEFAULT_YIELD_TONS, 32.0);
    }

    public NuclearSubtype subtype() {
        return subtype;
    }

    public double yieldTonsTnt() {
        return yieldTonsTnt;
    }

    @Override
    public String id() {
        return subtype.id();
    }

    @Override
    public double fuzeHeight() {
        return fuzeHeight;
    }

    @Override
    public ImpactReport detonate(ImpactContext ctx) {
        return ImpactReport.nuclear(ctx.impactPoint(), subtype, yieldTonsTnt, fuzeHeight, ctx.impactVelocity());
    }
}
