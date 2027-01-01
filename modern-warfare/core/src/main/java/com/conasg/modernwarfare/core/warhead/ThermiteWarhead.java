package com.conasg.modernwarfare.core.warhead;

/**
 * Magnesium thermite: a small charge bursts the shell high above the target. Bright burning pieces rain down slowly, trailing
 * white smoke, and light fires where they land that keep coming back until the pieces have burnt away. Set off on the ground,
 * it throws them out in arcs instead.
 *
 * @param megajoules the bursting charge, which says how many pieces there are and how far they fly
 * @param fuzeHeight how high above the ground it bursts
 */
public record ThermiteWarhead(double megajoules, double fuzeHeight) implements Warhead {

    public static final ThermiteWarhead HOWITZER = new ThermiteWarhead(30, 42);
    public static final ThermiteWarhead MORTAR = new ThermiteWarhead(2, 24);
    public static final ThermiteWarhead ROCKET = new ThermiteWarhead(1, 26);

    @Override
    public String id() {
        return "thermite";
    }

    @Override
    public ImpactReport detonate(ImpactContext ctx) {
        return ImpactReport.thermite(ctx.impactPoint(), megajoules, ctx.impactVelocity());
    }
}
