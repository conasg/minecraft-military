package com.conasg.acoustics.core;

/**
 * One prioritized directional slap-back echo reflection computed by {@link SlapBackSolver} from
 * a real cached terrain/structural reflector around the listener.
 *
 * @param reflectionX        world X of the terrain/cliff bounce point (where the spatialized echo plays)
 * @param reflectionY        world Y of the bounce point
 * @param reflectionZ        world Z of the bounce point
 * @param extraDelaySeconds  additional round-trip arrival delay after the direct wavefront ({@code 0.15s -> 3.5s})
 * @param totalPathBlocks    total acoustic path length {@code |S - R| + |R - L|}
 * @param gain               linear reflection gain relative to direct arrival ({@code 0..1})
 * @param lowPassCutoffHz    low-pass cutoff frequency ({@code Hz}) for this reflection (darker than direct)
 * @param bearingDeg         compass bearing from listener to bounce point ({@code 0 = North/-Z, 90 = East/+X})
 * @param score              priority ranking score used for voice-budgeted playback
 */
public record ReflectionTap(
        double reflectionX,
        double reflectionY,
        double reflectionZ,
        double extraDelaySeconds,
        double totalPathBlocks,
        double gain,
        double lowPassCutoffHz,
        double bearingDeg,
        double score) {

    /** Extra arrival delay in simulation ticks (20 ticks/s). */
    public double extraDelayTicks() {
        return extraDelaySeconds * AcousticPhysics.TICKS_PER_SECOND;
    }
}
