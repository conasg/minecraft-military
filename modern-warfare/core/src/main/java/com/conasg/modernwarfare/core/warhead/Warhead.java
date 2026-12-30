package com.conasg.modernwarfare.core.warhead;

/**
 * A warhead: maps an impact into an {@link ImpactReport}. This is the extension seam for the
 * "different types of warhead" goal — reimplements the ICBM effect-registry pattern (see
 * design note D4: a registry of effect factories + a uniform execute→report) as pure logic.
 * New warhead types are new {@code Warhead} implementations registered by id; the entity,
 * launcher and guidance never change.
 *
 * <p>Instant and side-effect-free: it returns a description, it does not touch the world.
 * Multi-stage effects (MIRV deploy, submunitions) are still described here as data
 * (e.g. {@link ImpactReport#submunitions()}); the integration layer spawns the pieces.
 */
public interface Warhead {

    /** Stable id used for registry lookup and datapack references. */
    String id();

    /** Produce the effect description for this impact. */
    ImpactReport detonate(ImpactContext ctx);

    /**
     * Height above ground (blocks) at which a proximity fuze fires during the <i>final</i>
     * guidance phase; 0 = contact fuze (detonate on the surface). The {@code FlightController}
     * only arms this in the last phase, so a terrain-hugging cruise leg can fly below fuze
     * height without bursting en route.
     */
    default double fuzeHeight() {
        return 0.0;
    }

    /**
     * Whether it has to be right above the target when it goes off, because it throws its splinters to every side. Others burst
     * on their way there, and what is in them flies on to the target.
     */
    default boolean burstsOverhead() {
        return false;
    }
}
