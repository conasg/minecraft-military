package com.conasg.overpressure.core.spec;

/**
 * Radiological profile variants for nuclear detonations, allowing downstream mods (such as Ordnance)
 * to tune prompt vs. residual radiation and half-life parametrically.
 *
 * @param id                       stable wire/command identifier
 * @param promptRadiationMult      multiplier on prompt LOS {@code Irradiated} radius (high for neutron)
 * @param residualRadiusMult       multiplier on surface radioactive-block radius (high for salted)
 * @param residualRateMult         multiplier on peak block radiation rate (µSv/h)
 * @param blockHalfLifeSeconds     radioactive decay half-life in seconds ({@code <= 0} = non-decaying until cleaned)
 */
public enum NuclearVariant {
    /** Balanced fission/tactical device: ~45 min half-life on crater/surface blocks. */
    STANDARD("standard", 1.0, 1.0, 1.0, 2_700.0f),
    /** Cobalt / salted denial weapon: wide, hot, 3-hour half-life radioactive terrain. */
    SALTED("salted", 1.15, 1.75, 2.6, 10_800.0f),
    /** Enhanced-radiation (neutron) weapon: huge prompt {@code Irradiated} flash & EMP, minimal residual ground rad. */
    NEUTRON("neutron", 2.15, 0.55, 0.25, 720.0f),
    /** Persistent Chernobyl-style contamination: non-decaying until mined out or buried. */
    PERSISTENT("persistent", 1.0, 1.35, 1.8, 0.0f);

    private final String id;
    private final double promptRadiationMult;
    private final double residualRadiusMult;
    private final double residualRateMult;
    private final float blockHalfLifeSeconds;

    NuclearVariant(String id, double promptRadiationMult, double residualRadiusMult,
                   double residualRateMult, float blockHalfLifeSeconds) {
        this.id = id;
        this.promptRadiationMult = promptRadiationMult;
        this.residualRadiusMult = residualRadiusMult;
        this.residualRateMult = residualRateMult;
        this.blockHalfLifeSeconds = blockHalfLifeSeconds;
    }

    public String id() { return id; }
    public double promptRadiationMult() { return promptRadiationMult; }
    public double residualRadiusMult() { return residualRadiusMult; }
    public double residualRateMult() { return residualRateMult; }
    public float blockHalfLifeSeconds() { return blockHalfLifeSeconds; }

    public static NuclearVariant byId(String id) {
        if (id == null) {
            return STANDARD;
        }
        for (NuclearVariant v : values()) {
            if (v.id.equalsIgnoreCase(id)) {
                return v;
            }
        }
        return STANDARD;
    }
}
