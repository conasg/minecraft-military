package com.conasg.modernwarfare.core.warhead;

/**
 * Bursts right above the target and throws out {@link PelletStorm tungsten balls}. Buildings stay up.
 *
 * @param kilograms  the charge. Its blast only reaches whoever is close
 * @param fuzeHeight how high above the ground it bursts
 */
public record TungstenWarhead(double kilograms, double fuzeHeight) implements Warhead {

    public static final TungstenWarhead ROCKET = new TungstenWarhead(25, 9);

    @Override
    public String id() {
        return "tungsten";
    }

    @Override
    public boolean burstsOverhead() {
        return true;
    }

    @Override
    public ImpactReport detonate(ImpactContext ctx) {
        return ImpactReport.tungsten(ctx.impactPoint(), kilograms, ctx.impactVelocity());
    }
}
