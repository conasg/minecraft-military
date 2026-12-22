package com.conasg.modernwarfare.core.warhead;

import com.conasg.modernwarfare.core.math.Vec3;

/**
 * A description of the effect to apply at impact — the core's <i>output</i>, which the
 * integration layer turns into an actual game effect (or which a test simply asserts on).
 * This is the seam that answers the spec's open impact-effect decision: the core decides
 * <i>what</i> should happen; Minecraft decides <i>how</i>.
 *
 * @param type             which effect
 * @param center           where to apply it (for fuzed warheads this is the burst point, above ground)
 * @param radius           effect radius in blocks (0 for INERT)
 * @param power            effect strength (e.g. explosion power); 0 for non-destructive effects
 * @param destroysTerrain  whether the integration layer should let it damage blocks
 * @param impactVelocity   the missile's velocity at impact (blocks/s) — submunitions inherit it,
 *                         and it carries the impact speed/angle for fuzing/telemetry
 * @param submunitions     bomblet count for CLUSTER; 0 otherwise
 * @param penetrationDepth blocks of ground to punch through for BUNKER_BUSTER; 0 otherwise
 * @param chemicalAgent    which agent a CHEMICAL warhead disperses; {@link ChemicalAgent#NONE} otherwise
 */
public record ImpactReport(
        WarheadType type,
        Vec3 center,
        double radius,
        double power,
        boolean destroysTerrain,
        Vec3 impactVelocity,
        int submunitions,
        double penetrationDepth,
        ChemicalAgent chemicalAgent,
        NuclearSubtype nuclearSubtype) {

    /** Backwards-compatible 9-argument constructor for non-nuclear warheads. */
    public ImpactReport(
            WarheadType type,
            Vec3 center,
            double radius,
            double power,
            boolean destroysTerrain,
            Vec3 impactVelocity,
            int submunitions,
            double penetrationDepth,
            ChemicalAgent chemicalAgent) {
        this(type, center, radius, power, destroysTerrain, impactVelocity,
                submunitions, penetrationDepth, chemicalAgent, NuclearSubtype.NONE);
    }

    /** Impact speed in blocks/s. */
    public double impactSpeed() {
        return impactVelocity.length();
    }

    public static ImpactReport inert(Vec3 center, Vec3 impactVelocity) {
        return new ImpactReport(WarheadType.INERT, center, 0, 0, false, impactVelocity, 0, 0, ChemicalAgent.NONE);
    }

    public static ImpactReport marker(Vec3 center, double radius, Vec3 impactVelocity) {
        return new ImpactReport(WarheadType.MARKER, center, radius, 0, false, impactVelocity, 0, 0, ChemicalAgent.NONE);
    }

    public static ImpactReport highExplosive(Vec3 center, double radius, double power,
                                             boolean destroysTerrain, Vec3 impactVelocity) {
        return new ImpactReport(WarheadType.HIGH_EXPLOSIVE, center, radius, power, destroysTerrain,
                impactVelocity, 0, 0, ChemicalAgent.NONE);
    }

    public static ImpactReport airburst(Vec3 center, double radius, double power, Vec3 impactVelocity) {
        return new ImpactReport(WarheadType.AIRBURST, center, radius, power, false, impactVelocity, 0, 0, ChemicalAgent.NONE);
    }

    public static ImpactReport chemical(Vec3 center, ChemicalAgent agent, double radius, Vec3 impactVelocity) {
        return new ImpactReport(WarheadType.CHEMICAL, center, radius, 0, false, impactVelocity, 0, 0, agent);
    }

    public static ImpactReport bunkerBuster(Vec3 center, double depth, double power, Vec3 impactVelocity) {
        return new ImpactReport(WarheadType.BUNKER_BUSTER, center, 0, power, true, impactVelocity, 0, depth, ChemicalAgent.NONE);
    }

    public static ImpactReport cluster(Vec3 center, double spreadRadius, int submunitions, Vec3 impactVelocity) {
        return new ImpactReport(WarheadType.CLUSTER, center, spreadRadius, 0, true, impactVelocity, submunitions, 0, ChemicalAgent.NONE);
    }

    public static ImpactReport napalm(Vec3 center, double radius, Vec3 impactVelocity) {
        return new ImpactReport(WarheadType.NAPALM, center, radius, 0, false, impactVelocity, 0, 0, ChemicalAgent.NONE);
    }

    /** {@code power} carries the TNT equivalent in kilograms. */
    public static ImpactReport thermobaric(Vec3 center, double tntKg, Vec3 impactVelocity) {
        return new ImpactReport(WarheadType.THERMOBARIC, center, 0, tntKg, true, impactVelocity, 0, 0, ChemicalAgent.NONE);
    }

    public static ImpactReport nuclear(Vec3 center, NuclearSubtype subtype, double yieldTonsTnt,
                                       double fuzeHeight, Vec3 impactVelocity) {
        boolean destroys = subtype != NuclearSubtype.EMP;
        return new ImpactReport(WarheadType.NUCLEAR, center, fuzeHeight, yieldTonsTnt, destroys,
                impactVelocity, 0, 0, ChemicalAgent.NONE, subtype);
    }
}
