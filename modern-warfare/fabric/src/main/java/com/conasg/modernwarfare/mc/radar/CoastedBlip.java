package com.conasg.modernwarfare.mc.radar;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

/**
 * Memory / coasted contact retained on the Air Defence Monitor after radar line-of-sight is lost
 * (or after entering EMCON). Carries the exact last-seen position, last-known velocity vector, and
 * elapsed time since loss so operators can project its dead-reckoning trajectory across blind spots.
 */
public record CoastedBlip(
        long id,
        float lastDx,
        float lastDz,
        float vx,
        float vz,
        float ageSeconds,
        boolean friendly
) {

    public static final float COAST_DURATION_SECONDS = 15.0f;

    public static final Codec<CoastedBlip> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.LONG.fieldOf("Id").forGetter(CoastedBlip::id),
            Codec.FLOAT.fieldOf("Dx").forGetter(CoastedBlip::lastDx),
            Codec.FLOAT.fieldOf("Dz").forGetter(CoastedBlip::lastDz),
            Codec.FLOAT.optionalFieldOf("Vx", 0f).forGetter(CoastedBlip::vx),
            Codec.FLOAT.optionalFieldOf("Vz", 0f).forGetter(CoastedBlip::vz),
            Codec.FLOAT.optionalFieldOf("Age", 0f).forGetter(CoastedBlip::ageSeconds),
            Codec.BOOL.optionalFieldOf("Frd", false).forGetter(CoastedBlip::friendly)
    ).apply(instance, CoastedBlip::new));

    /** Dead-reckoning X offset (relative to the monitor) extrapolated along the last known velocity. */
    public float predictedDx(float extraSeconds) {
        float dt = Math.min(COAST_DURATION_SECONDS, Math.max(0f, ageSeconds + extraSeconds));
        return lastDx + vx * dt;
    }

    /** Dead-reckoning Z offset (relative to the monitor) extrapolated along the last known velocity. */
    public float predictedDz(float extraSeconds) {
        float dt = Math.min(COAST_DURATION_SECONDS, Math.max(0f, ageSeconds + extraSeconds));
        return lastDz + vz * dt;
    }
}
