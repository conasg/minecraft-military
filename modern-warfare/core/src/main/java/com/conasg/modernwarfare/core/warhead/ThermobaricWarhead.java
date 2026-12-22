package com.conasg.modernwarfare.core.warhead;

/**
 * Fuel-air: releases a mist that seeps into dugouts, caves and buildings through any opening, then
 * ignites it. Weak against terrain and hard targets, deadly to anyone in cover that is not sealed.
 */
public final class ThermobaricWarhead implements Warhead {

    /** Sized for a one-way attack drone. */
    public static final double LIGHT_TNT_KG = 60.0;
    /** Sized for a cruise or ballistic missile. */
    public static final double HEAVY_TNT_KG = 300.0;

    private final String id;
    private final double tntKg;

    private ThermobaricWarhead(String id, double tntKg) {
        this.id = id;
        this.tntKg = tntKg;
    }

    public static ThermobaricWarhead light() {
        return new ThermobaricWarhead("thermobaric_light", LIGHT_TNT_KG);
    }

    public static ThermobaricWarhead heavy() {
        return new ThermobaricWarhead("thermobaric", HEAVY_TNT_KG);
    }

    @Override
    public String id() {
        return id;
    }

    @Override
    public ImpactReport detonate(ImpactContext ctx) {
        return ImpactReport.thermobaric(ctx.impactPoint(), tntKg, ctx.impactVelocity());
    }
}
