package com.conasg.overpressure.core.spec;

/**
 * Physical channel weights and visual/lingering behavior for a detonation family.
 * Any warhead, munition, or industrial accident can select a preset or build a custom profile.
 *
 * @param id                     stable registry/wire identifier
 * @param craterCoupling         multiplier on crater excavation energy (0 = no crater, >1 = tamped/deep)
 * @param overpressureMultiplier multiplier on incident blast overpressure (e.g. thermobaric > 1)
 * @param impulseMultiplier      multiplier on positive-phase duration / impulse (drives knockback & lung trauma)
 * @param fragDensity            relative cased shrapnel flux (high for mines/bomblets/HE, 0 for pure nuclear/gas)
 * @param thermalFraction        fraction of total yield radiated as prompt thermal/incendiary energy [0..1]
 * @param flashLuminosity        relative prompt optical flash intensity (drives sky illumination & retinal blindness)
 * @param doubleFlash            true for nuclear double-pulse optical signature
 * @param fieldType              lingering secondary effect family
 * @param plumeStyle             client visual plume personality
 */
public record BlastProfile(
        String id,
        double craterCoupling,
        double overpressureMultiplier,
        double impulseMultiplier,
        double fragDensity,
        double thermalFraction,
        double flashLuminosity,
        boolean doubleFlash,
        FieldType fieldType,
        PlumeStyle plumeStyle) {

    public enum FieldType {
        NONE,
        NAPALM_FIRE,
        THERMITE,
        TOXIC_GAS,
        TACTICAL_SMOKE,
        NUCLEAR_FALLOUT
    }

    public enum PlumeStyle {
        CONVENTIONAL_HE,
        KINETIC_DUST,
        NAPALM_OILY,
        THERMITE_RAIN,
        TOXIC_MIST,
        TACTICAL_SMOKE,
        NUCLEAR_MUSHROOM
    }

    /** Fuel-air fill. Compares ids because clients rebuild profiles from the wire. */
    public boolean isFuelAir() {
        return "thermobaric".equals(id);
    }

    /**
     * Standard cased military high-explosive warhead (drones, cruise & ballistic missiles). Its crater is close to
     * real size, not shrunk with the rest of the blast: otherwise a block of TNT digs more than a cruise missile.
     */
    public static final BlastProfile HIGH_EXPLOSIVE = new BlastProfile(
            "high_explosive", 3.4, 1.0, 1.0, 1.0, 0.08, 1.0, false,
            FieldType.NONE, PlumeStyle.CONVENTIONAL_HE);

    /**
     * Pure hypervelocity kinetic impact (dummy/inert ballistic RV, kinetic penetrator):
     * punches a deep crater with upturned rubble/soil rim, heavy earth-shaking shock knockback,
     * and a dense cold dust plume — zero fireball, zero flash blindness, zero thermal scorch/fire.
     */
    public static final BlastProfile KINETIC_IMPACT = new BlastProfile(
            "kinetic_impact", 4.2, 0.42, 1.25, 0.30, 0.0, 0.0, false,
            FieldType.NONE, PlumeStyle.KINETIC_DUST);

    /** An aircraft flown into the ground: its weight digs the hole, its fuel makes the fire, and there is little shock. */
    public static final BlastProfile AIR_CRASH = new BlastProfile(
            "air_crash", 14.0, 0.42, 1.0, 0.3, 0.30, 1.4, false,
            FieldType.NONE, PlumeStyle.CONVENTIONAL_HE);

    /** Made to burst overhead: most of it goes into splinters, and little into the blast. */
    public static final BlastProfile FRAGMENTATION = new BlastProfile(
            "fragmentation", 0.0, 0.50, 0.60, 1.6, 0.04, 0.9, false,
            FieldType.NONE, PlumeStyle.CONVENTIONAL_HE);

    /** High-fragmentation anti-personnel mine or cluster bomblet. */
    public static final BlastProfile FRAG_BOMBLET = new BlastProfile(
            "frag_bomblet", 0.45, 0.90, 0.85, 2.6, 0.04, 0.7, false,
            FieldType.NONE, PlumeStyle.CONVENTIONAL_HE);

    /** A hand grenade: next to no blast, but a casing made to throw splinters. Its charge is far smaller than a bomblet's. */
    public static final BlastProfile HAND_GRENADE = new BlastProfile(
            "hand_grenade", 0.45, 0.90, 0.85, 26.0, 0.04, 0.7, false,
            FieldType.NONE, PlumeStyle.CONVENTIONAL_HE);

    /** Explosive without a casing, or one whose splinters are worked out by whoever sets it off. */
    public static final BlastProfile BARE_CHARGE = new BlastProfile(
            "bare_charge", 3.4, 1.0, 1.0, 0.0, 0.08, 1.0, false,
            FieldType.NONE, PlumeStyle.CONVENTIONAL_HE);

    /** Penetrating hardened-target charge (strong crater/internal blast, lower surface frag). */
    public static final BlastProfile BUNKER_BUSTER = new BlastProfile(
            "bunker_buster", 4.0, 1.15, 1.25, 0.4, 0.06, 0.6, false,
            FieldType.NONE, PlumeStyle.CONVENTIONAL_HE);

    /** Fuel-air / volumetric blast: long overpressure pulse, strong corner-wrap, intense flash heat. */
    public static final BlastProfile THERMOBARIC = new BlastProfile(
            "thermobaric", 0.45, 1.55, 1.85, 0.1, 0.30, 1.8, false,
            FieldType.NONE, PlumeStyle.CONVENTIONAL_HE);

    /** Incendiary gel canister rupture: zero crater, low-order flash-splash + dense black oily smoke. */
    public static final BlastProfile NAPALM = new BlastProfile(
            "napalm", 0.0, 0.18, 0.25, 0.0, 0.72, 1.5, false,
            FieldType.NAPALM_FIRE, PlumeStyle.NAPALM_OILY);

    /** High-altitude airburst magnesium thermite canister: small burster pop (zero crater) + burning smoke-curtain rain. */
    public static final BlastProfile THERMITE = new BlastProfile(
            "thermite", 0.0, 0.14, 0.15, 0.05, 0.45, 2.0, false,
            FieldType.THERMITE, PlumeStyle.THERMITE_RAIN);

    /** Non-explosive chemical burster dispersing a dense, gravity-hugging toxic gas cloud through doors & trenches. */
    public static final BlastProfile TOXIC_GAS = new BlastProfile(
            "toxic_gas", 0.0, 0.04, 0.04, 0.0, 0.0, 0.02, false,
            FieldType.TOXIC_GAS, PlumeStyle.TOXIC_MIST);

    /** Harmless tactical screening smoke canister: zero blast/damage, blocks visual & optical targeting. */
    public static final BlastProfile TACTICAL_SMOKE = new BlastProfile(
            "tactical_smoke", 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, false,
            FieldType.TACTICAL_SMOKE, PlumeStyle.TACTICAL_SMOKE);

    /** Sub-kiloton / tactical nuclear device: blinding double-flash, LOS thermal ignition, delayed lethal shockwave. */
    public static final BlastProfile TACTICAL_NUCLEAR = new BlastProfile(
            "tactical_nuclear", 1.15, 1.10, 1.50, 0.0, 0.35, 8.0, true,
            FieldType.NUCLEAR_FALLOUT, PlumeStyle.NUCLEAR_MUSHROOM);
}
