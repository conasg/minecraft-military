package com.conasg.modernwarfare.core.warhead;

import com.conasg.modernwarfare.core.flare.Flare;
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

    private static final double SHOT_DOWN_AIRBURST_HEIGHT = 5.0;
    private static final double TRIGGER_POWER = 3.5;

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

    /**
     * What this warhead does when it is shot down instead of arriving. A nuclear weapon only sets off its
     * conventional trigger, because a chain reaction needs perfect timing. Explosives hit well above the
     * ground burst in the air, so they dig no crater.
     */
    public ImpactReport shotDown(double heightAboveGround) {
        boolean inTheAir = heightAboveGround > SHOT_DOWN_AIRBURST_HEIGHT;
        return switch (type) {
            case NUCLEAR -> inTheAir ? airburst(center, 6.0, TRIGGER_POWER, impactVelocity)
                    : highExplosive(center, 4.0, TRIGGER_POWER, true, impactVelocity);
            case HIGH_EXPLOSIVE, BUNKER_BUSTER -> inTheAir ? airburst(center, radius, power, impactVelocity) : this;
            case THERMOBARIC -> inTheAir ? airburst(center, 6.0, 5.0, impactVelocity) : this;
            default -> this;
        };
    }

    /** Impact speed in blocks/s. */
    public double impactSpeed() {
        return impactVelocity.length();
    }

    public static ImpactReport inert(Vec3 center, Vec3 impactVelocity) {
        return new ImpactReport(WarheadType.INERT, center, 0, 0, false, impactVelocity, 0, 0, ChemicalAgent.NONE);
    }

    /** {@code power} is the charge in kilograms. */
    public static ImpactReport tungsten(Vec3 center, double kilograms, Vec3 impactVelocity) {
        return new ImpactReport(WarheadType.TUNGSTEN, center, PelletStorm.REACH, kilograms, false, impactVelocity, 0, 0, ChemicalAgent.NONE);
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

    /** {@code power} carries the energy of the bursting charge in megajoules. */
    public static ImpactReport thermite(Vec3 center, double megajoules, Vec3 impactVelocity) {
        return new ImpactReport(WarheadType.THERMITE, center, 0, megajoules, false, impactVelocity, 0, 0, ChemicalAgent.NONE);
    }

    public static ImpactReport mines(Vec3 center, double spreadRadius, int mines, Vec3 impactVelocity) {
        return new ImpactReport(WarheadType.MINES, center, spreadRadius, 0, false, impactVelocity, mines, 0, ChemicalAgent.NONE);
    }

    public static ImpactReport smoke(Vec3 center, double spreadRadius, int canisters, Vec3 impactVelocity) {
        return new ImpactReport(WarheadType.SMOKE, center, spreadRadius, 0, false, impactVelocity, canisters, 0, ChemicalAgent.NONE);
    }

    /** {@code submunitions} carries the number of the {@link Flare.Kind}. */
    public static ImpactReport illumination(Vec3 center, Flare.Kind kind, Vec3 impactVelocity) {
        return new ImpactReport(WarheadType.ILLUMINATION, center, 0, 0, false, impactVelocity, kind.ordinal(), 0, ChemicalAgent.NONE);
    }

    public static ImpactReport nuclear(Vec3 center, NuclearSubtype subtype, double yieldTonsTnt,
                                       double fuzeHeight, Vec3 impactVelocity) {
        boolean destroys = subtype != NuclearSubtype.EMP;
        return new ImpactReport(WarheadType.NUCLEAR, center, fuzeHeight, yieldTonsTnt, destroys,
                impactVelocity, 0, 0, ChemicalAgent.NONE, subtype);
    }
}
