package com.conasg.modernwarfare.core.warhead;

/**
 * Chemical agent: bursts above the target and disperses persistent harmful clouds across the
 * area. No blast, no terrain damage — the area denial <i>is</i> the effect. The specific
 * {@link ChemicalAgent} (a lethal nerve agent, an incapacitating blister agent, …) is data the
 * integration layer realises as a status-effect mix; this warhead just names which agent it carries.
 */
public final class ChemicalWarhead implements Warhead {

    private final ChemicalAgent agent;
    private final double radius;
    private final double fuzeHeight;

    public ChemicalWarhead(ChemicalAgent agent, double radius, double fuzeHeight) {
        this.agent = agent;
        this.radius = radius;
        this.fuzeHeight = fuzeHeight;
    }

    /** Defaults: an ~8-block agent field, dispersed from a low burst. */
    public ChemicalWarhead(ChemicalAgent agent) {
        this(agent, 8.0, 10.0);
    }

    /** The agent this warhead disperses (its effect mix is realised by the integration layer). */
    public ChemicalAgent agent() {
        return agent;
    }

    @Override
    public String id() {
        return agent.id();
    }

    @Override
    public double fuzeHeight() {
        return fuzeHeight;
    }

    @Override
    public ImpactReport detonate(ImpactContext ctx) {
        return ImpactReport.chemical(ctx.impactPoint(), agent, radius, ctx.impactVelocity());
    }
}
