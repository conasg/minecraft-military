package com.conasg.modernwarfare.core.warhead;

/**
 * The kind of effect a warhead requests at impact. The pure-Java core only names and
 * parameterises the effect; the Minecraft integration layer realises it (vanilla-style
 * explosion, particle marker, …) — keeping world side-effects out of the core.
 */
public enum WarheadType {
    /** No effect at all — the spec's v1 default ("initially, no explosion"). */
    INERT,
    /** A non-destructive visual marker (good for testing without chewing up worlds). */
    MARKER,
    /** A blast with a radius and power; may or may not damage terrain. */
    HIGH_EXPLOSIVE,
    /** A blast at proximity-fuze height above ground — lethal to soft targets, no terrain damage. */
    AIRBURST,
    /** Disperses a persistent harmful agent (lingering effect clouds) over the area. */
    CHEMICAL,
    /** Penetrates {@code penetrationDepth} blocks of ground, then detonates at the bottom. */
    BUNKER_BUSTER,
    /** Opens at fuze height and scatters {@code submunitions} bomblets that detonate raggedly. */
    CLUSTER,
    /** Scatters incendiary fire across the area. */
    NAPALM,
    /** Spreads a fuel mist through openings, then ignites it. */
    THERMOBARIC,
    /** Tactical nuclear detonation (surface, airburst, EMP, salted, or neutron). */
    NUCLEAR,
    /** Bursts into burning pieces of magnesium and thermite. */
    THERMITE,
    /** Opens in the air and scatters {@code submunitions} small anti-tank mines, which lie there and wait. */
    MINES,
    /** Drops {@code submunitions} canisters that pour out smoke. */
    SMOKE,
    /** Lets out a flare under a parachute. */
    ILLUMINATION,
    /** Throws out thousands of tungsten balls: see {@link PelletStorm}. */
    TUNGSTEN
}
