package com.conasg.overpressure.core.physics;

import com.conasg.overpressure.core.math.Vec3;
import com.conasg.overpressure.core.spec.BlastSpec;

/**
 * Two-stage biological & sensory blast trauma model grounded in Bowen Pressure-Impulse (P-I)
 * curves, eardrum/concussion thresholds, cased fragmentation, and radiative thermal ignition.
 */
public final class TraumaModel {

    private TraumaModel() {}

    /**
     * Evaluates Stage 1 (t = 0, speed of light) prompt optical flash and radiative thermal burn.
     *
     * @param spec       detonation spec
     * @param entityPos  target entity eye position
     * @param lookDir    normalized camera / eye forward vector
     * @param losVisible true if a direct optical ray from blast origin reaches the entity unobstructed
     */
    public static PromptExposure evaluatePrompt(BlastSpec spec, Vec3 entityPos, Vec3 lookDir, boolean losVisible) {
        double dist = spec.origin().distanceTo(entityPos);
        double flashIdx = BlastPhysics.opticalFlashIndex(spec, dist);
        if (flashIdx < 0.005) {
            return PromptExposure.NONE;
        }

        Vec3 toBlast = spec.origin().subtract(entityPos).normalize();
        double gazeDot = lookDir.lengthSquared() > 1e-9 ? lookDir.normalize().dot(toBlast) : 0.0;

        // Even facing away or in partial shadow, bright blasts light the surrounding sky/fog.
        double skyGlare = Math.min(0.65, Math.sqrt(flashIdx) * 0.25);

        if (!losVisible) {
            return new PromptExposure(skyGlare * 0.5, 0, spec.profile().doubleFlash(), 0.0, false, 0, 0.0);
        }

        // Retinal flash blindness requires looking roughly toward the detonation (gazeDot > 0.15, ~81 deg FOV cone).
        double gazeFactor = smoothstep(0.15, 0.85, gazeDot);
        double directFlash = Math.min(1.0, Math.sqrt(flashIdx) * (0.45 + 0.55 * gazeFactor));
        double flashIntensity = Math.max(skyGlare, directFlash);

        int blindTicks = 0;
        double effectiveBlindIdx = flashIdx * gazeFactor;
        if (effectiveBlindIdx >= 0.45) {
            // Daylight constricted-pupil retinal flash blindness (Glasstone & Dolan §12.79):
            // ~1.5 s near threshold up to ~6.5 s staring directly at a close nuclear detonation,
            // so the player feels the blinding double flash and recovers in time to see the plasma fireball climb.
            double seconds = Math.min(6.5, 1.2 + 1.35 * Math.log1p(effectiveBlindIdx * 1.6));
            blindTicks = (int) Math.round(seconds * BlastPhysics.TICKS_PER_SECOND);
        }

        // Radiative thermal pulse (speed of light, strictly LOS-gated)
        double fluence = BlastPhysics.thermalFluenceJPerCm2(spec, dist);
        boolean ignites = fluence >= BlastPhysics.THERMAL_IGNITION_ENTITY_J_CM2;
        int burnTicks = 0;
        double thermalDamage = 0.0;
        if (ignites) {
            // 4s..15s burn duration; severe skin burns deal immediate flash-burn HP damage
            double excess = fluence / BlastPhysics.THERMAL_IGNITION_ENTITY_J_CM2;
            burnTicks = (int) Math.min(300, Math.round((4.0 + 3.0 * Math.log1p(excess)) * BlastPhysics.TICKS_PER_SECOND));
            thermalDamage = Math.min(18.0, 2.0 + 3.5 * Math.log1p(excess - 1.0));
        }

        return new PromptExposure(
                flashIntensity,
                blindTicks,
                spec.profile().doubleFlash(),
                fluence,
                ignites,
                burnTicks,
                thermalDamage
        );
    }

    /**
     * What share of the splinters that would hit somebody upright hit them lying on the ground. Those from a burst on the
     * ground mostly pass over, while one overhead sees all of them.
     */
    public static double reachesLying(Vec3 burst, Vec3 body) {
        double away = burst.distanceTo(body);
        double steep = away < 0.5 ? 1 : clamp01((burst.y() - body.y()) / away);
        return 0.35 + 0.65 * steep;
    }

    /**
     * Evaluates Stage 2 (delayed, speed of sound) shockwave, concussion, deafness, blur, knockback, and shrapnel.
     *
     * @param spec                detonation spec
     * @param entityPos           target entity position
     * @param localOverpressureKPa diffracted/attenuated peak overpressure from wavefront solver (kPa)
     * @param localImpulseKPaMs   attenuated positive-phase impulse (kPa * ms)
     * @param losExposureFraction fraction of direct LOS rays reaching the entity [0..1] (0 behind wall/trench, 1 in open)
     */
    public static ShockwaveExposure evaluateShockwave(
            BlastSpec spec,
            Vec3 entityPos,
            double localOverpressureKPa,
            double localImpulseKPaMs,
            double losExposureFraction) {

        double dist = spec.origin().distanceTo(entityPos);
        int arrivalTicks = BlastPhysics.shockwaveArrivalTicks(spec, dist);
        double clampedLos = clamp01(losExposureFraction);

        // Shrapnel requires direct LOS (blocked completely by concrete walls, trenches, foxholes).
        double fragIntensity = BlastPhysics.fragmentationIntensity(spec, dist) * clampedLos;
        double fragDamage = fragIntensity >= 0.08 ? Math.min(30.0, 22.0 * Math.pow(fragIntensity, 0.85)) : 0.0;

        // Inside the incandescent fireball with exposure -> guaranteed lethal vaporization.
        double fireballR = BlastPhysics.fireballRadiusBlocks(spec);
        boolean insideFireball = dist <= fireballR * 0.95 && (localOverpressureKPa > 25.0 || clampedLos > 0.1);

        // Bowen Pressure-Impulse (P-I) effective injury metric:
        // Combines peak overpressure (kPa) with duration-weighted impulse so large yields hurt harder at equal P.
        double impulseBoost = 1.0 + 0.35 * Math.tanh(localImpulseKPaMs / 450.0);
        double effectiveP = localOverpressureKPa * impulseBoost;

        if (effectiveP < 1.2 && fragDamage <= 0.0 && !insideFireball) {
            if (dist <= BlastPhysics.characteristicRadii(spec).visualRange()) {
                double rumbleShake = Math.min(0.25, 0.25 * (effectiveP / 1.2));
                return new ShockwaveExposure(
                        ShockwaveExposure.TraumaTier.DISTANT, arrivalTicks,
                        localOverpressureKPa, localImpulseKPaMs,
                        0.0, 0.0, 0.0, false, Vec3.ZERO,
                        0, 0.0, 0, 0.0, rumbleShake);
            }
            return ShockwaveExposure.NONE;
        }

        // Primary blast barotrauma damage (HP; 20 HP = full unarmored player)
        double blastDamage = 0.0;
        if (insideFireball || effectiveP >= 115.0) {
            blastDamage = 40.0;
        } else if (effectiveP >= 35.0) {
            // Severe lung/internal trauma: 10..26 HP
            double t = (effectiveP - 35.0) / 80.0;
            blastDamage = 10.0 + 16.0 * t;
        } else if (effectiveP >= 10.0) {
            // Concussive blast: 2..10 HP
            double t = (effectiveP - 10.0) / 25.0;
            blastDamage = 2.0 + 8.0 * t;
        } else if (effectiveP >= 3.5) {
            // Light jolt: 0..2 HP
            blastDamage = 2.0 * ((effectiveP - 3.5) / 6.5);
        }

        double totalDamage = blastDamage + fragDamage;
        boolean lethal = insideFireball || totalDamage >= 20.0 || effectiveP >= 115.0;

        // Classify trauma tier
        ShockwaveExposure.TraumaTier tier;
        if (lethal) {
            tier = ShockwaveExposure.TraumaTier.LETHAL;
        } else if (effectiveP >= 35.0 || totalDamage >= 12.0) {
            tier = ShockwaveExposure.TraumaTier.SEVERE;
        } else if (effectiveP >= 10.0 || totalDamage >= 4.5) {
            tier = ShockwaveExposure.TraumaTier.CONCUSSION;
        } else if (effectiveP >= 3.0 || fragDamage > 0.0) {
            tier = ShockwaveExposure.TraumaTier.JOLT;
        } else {
            tier = ShockwaveExposure.TraumaTier.DISTANT;
        }

        // Knockback velocity (blocks/tick), driven by impulse + slight upward loft so players visibly stumble/fly
        Vec3 away = entityPos.subtract(spec.origin()).normalize();
        if (away.lengthSquared() < 1e-9) {
            away = Vec3.UP;
        }
        double kbMag = Math.min(3.2, 0.045 * Math.pow(Math.max(0.0, localImpulseKPaMs), 0.52)
                + 0.012 * Math.min(80.0, effectiveP));
        if (effectiveP < 3.0) {
            kbMag *= (effectiveP / 3.0);
        }
        Vec3 knockback = new Vec3(away.x() * kbMag, Math.max(0.08 * kbMag, away.y() * kbMag + 0.28 * kbMag), away.z() * kbMag);

        // Concussion, blur, deafness, tinnitus ringing, camera shake — calibrated so a 1 kg bomblet at ~20m
        // (~5 kPa + sharp impulse/frag) still jolts, blurs briefly, and rings your ears for a few seconds!
        int concussionTicks = 0;
        double blur = 0.0;
        int deafnessTicks = 0;
        double tinnitus = 0.0;
        double shake = clamp01(0.15 + 0.85 * Math.tanh(effectiveP / 30.0));

        if (effectiveP >= 3.0 || fragDamage > 0.5) {
            double pFloor = Math.max(effectiveP, fragDamage > 0.5 ? 5.0 : 0.0);
            double logP = Math.log1p(Math.max(0.0, pFloor - 2.5));
            concussionTicks = (int) Math.min(320, Math.round((1.5 + 3.2 * logP) * BlastPhysics.TICKS_PER_SECOND));
            blur = clamp01(0.18 + 0.26 * logP);
            deafnessTicks = (int) Math.min(380, Math.round((2.0 + 3.8 * logP) * BlastPhysics.TICKS_PER_SECOND));
            tinnitus = clamp01(0.22 + 0.28 * logP);
        }

        return new ShockwaveExposure(
                tier,
                arrivalTicks,
                localOverpressureKPa,
                localImpulseKPaMs,
                blastDamage,
                fragDamage,
                totalDamage,
                lethal,
                knockback,
                concussionTicks,
                blur,
                deafnessTicks,
                tinnitus,
                shake
        );
    }

    private static double smoothstep(double edge0, double edge1, double x) {
        double t = clamp01((x - edge0) / (edge1 - edge0));
        return t * t * (3.0 - 2.0 * t);
    }

    private static double clamp01(double v) {
        return Math.max(0.0, Math.min(1.0, v));
    }
}
