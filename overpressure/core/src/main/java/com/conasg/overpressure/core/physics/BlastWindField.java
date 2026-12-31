package com.conasg.overpressure.core.physics;

import com.conasg.overpressure.core.math.Vec3;
import com.conasg.overpressure.core.spec.BlastSpec;
import com.conasg.overpressure.core.spec.BurstGeometry;

/**
 * Pure-Java physical wind field for large detonations, modelling all three post-shock wind phases:
 * <ol>
 *   <li><b>Positive phase (outward)</b> — Friedlander overpressure gust sweeping away from ground
 *       zero ({@code 0 <= tau < t_+}). Applied to non-living entities (items, projectiles, boats,
 *       minecarts, particles); living entities already receive Stage 2 shockwave knockback.</li>
 *   <li><b>Negative phase (inward reversal)</b> — sub-atmospheric rarefaction trough behind the
 *       shock front ({@code t_+ < tau < t_+ + t_-}) pulling loose entities and smoke back toward
 *       ground zero.</li>
 *   <li><b>Thermal afterwind (sustained inward suction + stem updraft)</b> — buoyant chimney inflow
 *       feeding a rising mushroom column for nuclear and heavy HE detonations.</li>
 * </ol>
 *
 * <p>Forces are deliberately bounded per {@link EntityClass} so players feel a tactile, eerie tug
 * they can easily resist while lighter items, projectiles, boats, and embers visibly blow outward,
 * reverse inward, and swirl into the rising stem.
 */
public final class BlastWindField {

    public enum EntityClass {
        /** Noticeable inward tug on ground (~2-3 b/s slide if standing still, easily outwalked); never lifts players. */
        PLAYER(0.068, 0.0, false, 0.85),
        /** Clear stagger/pull on mobs (Stage 2 already delivers initial outward blast). */
        MOB(0.065, 0.018, false, 0.85),
        /** Boats & minecarts slide outward on the shockwave, then drift back inward. */
        VEHICLE(0.075, 0.015, true, 0.90),
        /** Dropped items & projectiles visibly blow out, stall, reverse in, and loft up the stem. */
        ITEM_OR_PROJECTILE(0.095, 0.068, true, 1.05),
        /** Client embers & debris flecks riding the exact same flow field. */
        PARTICLE(0.115, 0.090, true, 1.30);

        final double maxHorizPerTick;
        final double maxUpPerTick;
        final boolean includePositivePhase;
        final double responsiveness;

        EntityClass(double maxHorizPerTick, double maxUpPerTick, boolean includePositivePhase, double responsiveness) {
            this.maxHorizPerTick = maxHorizPerTick;
            this.maxUpPerTick = maxUpPerTick;
            this.includePositivePhase = includePositivePhase;
            this.responsiveness = responsiveness;
        }
    }

    /** Minimum explosive energy (MJ) for non-nuclear blasts to generate appreciable reversal winds. */
    public static final double MIN_WIND_ENERGY_MJ = 1_200.0;

    private final BlastSpec spec;
    private final BlastRadii radii;
    private final boolean active;
    private final boolean nuclear;
    private final boolean hasAfterwind;
    private final double maxRadiusBlocks;
    private final double stemFootRadiusBlocks;
    private final double durationSeconds;
    private final double windScale;

    private BlastWindField(BlastSpec spec, BlastRadii radii) {
        this.spec = spec;
        this.radii = radii;
        this.nuclear = spec.profile().doubleFlash();
        boolean subsurface = spec.burstGeometry() instanceof BurstGeometry.Subsurface;
        boolean highAlt = spec.burstGeometry() instanceof BurstGeometry.Airburst(double h) && h >= 60.0;
        boolean explosive = spec.profile().overpressureMultiplier() > 0.20;

        this.active = explosive && !subsurface && !highAlt
                && (nuclear || spec.energyMJ() >= MIN_WIND_ENERGY_MJ);
        this.hasAfterwind = active && (nuclear || spec.energyMJ() >= 1_500.0);

        if (!active) {
            this.maxRadiusBlocks = 0.0;
            this.stemFootRadiusBlocks = 0.0;
            this.durationSeconds = 0.0;
            this.windScale = 0.0;
            return;
        }

        double wKg = spec.tntEquivalentKg();
        this.maxRadiusBlocks = Math.min(
                spec.maxEffectRadiusBlocks(),
                Math.max(28.0, Math.min(115.0, radii.moderateStructuralRadius() * 2.15))
        );
        this.stemFootRadiusBlocks = Math.max(4.5, radii.fireballRadius() * 1.15);
        this.durationSeconds = nuclear
                ? clamp(16.0 * Math.pow(wKg / 500_000.0, 0.15), 12.0, 22.0)
                : clamp(4.0 + 1.35 * Math.log1p(spec.energyMJ() / 1_000.0), 4.5, 8.5);
        this.windScale = nuclear ? 1.0 : clamp(0.48 + 0.18 * Math.log1p(spec.energyMJ() / 1_200.0), 0.48, 0.82);
    }

    public static BlastWindField of(BlastSpec spec, BlastRadii radii) {
        return new BlastWindField(spec, radii);
    }

    public boolean active() { return active; }
    public double maxRadiusBlocks() { return maxRadiusBlocks; }
    public double durationSeconds() { return durationSeconds; }
    public int durationTicks() { return (int) Math.ceil(durationSeconds * BlastPhysics.TICKS_PER_SECOND); }
    public double stemFootRadiusBlocks() { return stemFootRadiusBlocks; }

    /**
     * Computes the bounded velocity delta (blocks/tick * {@code dtTicks}) imparted by the blast wind
     * at {@code pos} and {@code ageSeconds}, attenuated by {@code shelterFactor} in {@code [0..1]}.
     */
    public Vec3 velocityDelta(Vec3 pos, double ageSeconds, double dtTicks,
                              double shelterFactor, EntityClass entityClass) {
        if (!active || dtTicks <= 0.0 || shelterFactor <= 0.005
                || ageSeconds < 0.0 || ageSeconds > durationSeconds) {
            return Vec3.ZERO;
        }
        double shelter = clamp(shelterFactor, 0.0, 1.0);
        Vec3 rel = pos.subtract(spec.origin());
        double dist = rel.length();
        if (dist > maxRadiusBlocks) {
            return Vec3.ZERO;
        }

        double arrivalSec = BlastPhysics.shockwaveArrivalSeconds(spec, dist);
        double tau = ageSeconds - arrivalSec;
        if (tau < 0.0) {
            return Vec3.ZERO;
        }

        double rHoriz = Math.sqrt(rel.x() * rel.x() + rel.z() * rel.z());
        double dirX = rHoriz > 1e-3 ? rel.x() / rHoriz : 0.0;
        double dirZ = rHoriz > 1e-3 ? rel.z() / rHoriz : 0.0;
        double hAbove = rel.y();

        double tPos = clamp(BlastPhysics.positivePhaseDurationMs(spec, dist) / 1000.0, 0.25, 1.35);
        double tNeg = clamp(tPos * 2.5, 0.85, 3.2);

        // Distance attenuation across the wind zone (smoothly approaches 0 at maxRadiusBlocks)
        double rFrac = dist / maxRadiusBlocks;
        double outerFade = 1.0 - smoothstep(0.65, 1.0, rFrac);
        double distAtten = (1.0 / (1.0 + Math.pow(dist / Math.max(8.0, maxRadiusBlocks * 0.38), 1.5))) * outerFade;

        double radialAccel = 0.0; // + = outward away from blast, - = inward toward blast
        double upAccel = 0.0;

        // 1. Friedlander positive phase (outward gust) for non-living entities / particles
        if (entityClass.includePositivePhase && tau < tPos) {
            double u = tau / tPos;
            double fPos = (1.0 - u) * Math.exp(-1.15 * u);
            double mag = 0.125 * windScale * distAtten * fPos;
            radialAccel += mag;
            upAccel += mag * 0.30;
        }

        // 2. Friedlander negative phase (inward rarefaction suction right after the positive phase)
        if (tau > tPos && tau < tPos + tNeg) {
            double u = (tau - tPos) / tNeg;
            double fNeg = Math.sin(Math.PI * u) * Math.exp(-0.65 * u);
            double mag = 0.095 * windScale * distAtten * fNeg;
            radialAccel -= mag;
        }

        // 3. Buoyant thermal afterwind (sustained inward surface suction turning upward into the stem)
        if (hasAfterwind && tau > tPos * 0.85) {
            double rampIn = smoothstep(0.0, 1.2, tau - tPos * 0.85);
            double fadeOut = 1.0 - smoothstep(durationSeconds * 0.52, durationSeconds, ageSeconds);
            double env = rampIn * fadeOut * windScale * outerFade;
            if (env > 0.005) {
                // Continuity radial inflow: peaks at the stem pedestal (r == stemFootR), falls off ~1/r outside
                double rn = rHoriz / stemFootRadiusBlocks;
                double inflowProfile = (2.0 * rn) / (1.0 + rn * rn);
                double groundLayer = 1.0 - smoothstep(5.0, 24.0, Math.max(0.0, hAbove));
                radialAccel -= 0.055 * env * inflowProfile * groundLayer;

                // Inside the funnel throat, radial inflow turns smoothly into an upward chimney draft
                double inThroat = 1.0 - smoothstep(stemFootRadiusBlocks * 0.45, stemFootRadiusBlocks * 1.45, rHoriz);
                double belowCap = 1.0 - smoothstep(radii.plumeHeight() * 0.35, radii.plumeHeight() * 0.72, Math.max(0.0, hAbove));
                double aboveFloor = smoothstep(-4.0, 0.5, hAbove);
                upAccel += 0.060 * env * inThroat * belowCap * aboveFloor;
            }
        }

        double scale = shelter * entityClass.responsiveness;
        double hPerTick = clamp(radialAccel * scale, -entityClass.maxHorizPerTick, entityClass.maxHorizPerTick);
        double yPerTick = clamp(upAccel * scale, 0.0, entityClass.maxUpPerTick);

        if (Math.abs(hPerTick) < 1e-5 && Math.abs(yPerTick) < 1e-5) {
            return Vec3.ZERO;
        }
        return new Vec3(dirX * hPerTick * dtTicks, yPerTick * dtTicks, dirZ * hPerTick * dtTicks);
    }

    private static double smoothstep(double e0, double e1, double v) {
        double k = clamp((v - e0) / (e1 - e0), 0.0, 1.0);
        return k * k * (3.0 - 2.0 * k);
    }

    private static double clamp(double v, double lo, double hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
