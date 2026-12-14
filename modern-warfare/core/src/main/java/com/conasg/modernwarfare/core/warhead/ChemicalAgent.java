package com.conasg.modernwarfare.core.warhead;

/**
 * The chemical agent a {@link WarheadType#CHEMICAL} warhead disperses. The pure-Java core only
 * names the agent and gives it a stable id; the integration layer maps it to the actual status
 * effects, so the effect mix (which is a Minecraft concern) stays out of the core — the same
 * "core decides what, MC decides how" seam as {@link ImpactReport}.
 *
 * <p>{@link #NONE} is the value every non-chemical {@link ImpactReport} carries (mirroring the
 * record's "0 otherwise" fields).
 */
public enum ChemicalAgent {

    /** Not a chemical warhead — the value carried by every non-{@code CHEMICAL} report. */
    NONE("none"),

    /**
     * Incapacitating blister agent (mustard-class): debilitates without killing — poison floors
     * at half a heart, plus blindness, slowed movement, weakened attacks, mining fatigue and
     * nausea. Area denial that takes a position out of the fight rather than killing what's in it.
     */
    BLISTER("blister_agent"),

    /**
     * Lethal nerve agent (VX-class): a wither dose kills outright, layered on the convulsive
     * incapacitation (slowed, weakened, mining-fatigued, nauseous).
     */
    NERVE("nerve_agent");

    private final String id;

    ChemicalAgent(String id) {
        this.id = id;
    }

    /** Stable id used for warhead-registry lookup, datapack references and tests. */
    public String id() {
        return id;
    }
}
