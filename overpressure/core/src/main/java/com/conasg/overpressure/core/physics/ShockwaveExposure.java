package com.conasg.overpressure.core.physics;

import com.conasg.overpressure.core.math.Vec3;

/**
 * Stage 2 (t = arrivalTicks, speed of sound) delayed blast overpressure, impulse, and shrapnel exposure.
 *
 * @param tier                discrete physiological severity tier
 * @param arrivalTicks        server ticks after detonation until the shockwave hits this entity
 * @param effectiveOverpressureKPa diffracted/attenuated local peak overpressure (kPa)
 * @param effectiveImpulseKPaMs    local positive-phase impulse (kPa * ms)
 * @param blastDamageHp       internal barotrauma / blast damage (HP)
 * @param fragDamageHp        direct LOS shrapnel damage (HP)
 * @param totalDamageHp       combined shockwave + shrapnel damage (HP)
 * @param lethal              true if exposure exceeds primary lethality threshold
 * @param knockbackVelocity   impulse velocity vector (blocks/tick) pushing entity away from blast
 * @param concussionTicks     duration of disorientation / movement stagger
 * @param blurIntensity       peak RenderPearl radial concussion blur [0..1]
 * @param deafnessTicks       duration of world audio muffling + tinnitus ringing
 * @param tinnitusIntensity   peak ear-ringing audio gain [0..1]
 * @param cameraShake         peak camera punch/rumble amplitude [0..1]
 */
public record ShockwaveExposure(
        TraumaTier tier,
        int arrivalTicks,
        double effectiveOverpressureKPa,
        double effectiveImpulseKPaMs,
        double blastDamageHp,
        double fragDamageHp,
        double totalDamageHp,
        boolean lethal,
        Vec3 knockbackVelocity,
        int concussionTicks,
        double blurIntensity,
        int deafnessTicks,
        double tinnitusIntensity,
        double cameraShake) {

    public enum TraumaTier {
        NONE,
        DISTANT,
        JOLT,
        CONCUSSION,
        SEVERE,
        LETHAL
    }

    public static final ShockwaveExposure NONE = new ShockwaveExposure(
            TraumaTier.NONE, 0, 0.0, 0.0, 0.0, 0.0, 0.0, false,
            Vec3.ZERO, 0, 0.0, 0, 0.0, 0.0);
}
