package com.conasg.overpressure.core.spec;

import com.conasg.overpressure.core.math.Vec3;

import java.util.Objects;

/**
 * Immutable specification for any detonation submitted to Overpressure.
 *
 * <p>All physical radii (crater, structural damage, glass/pottery, lethal, thermal ignition,
 * flash blindness, fireball, and mushroom cloud) derive continuously from {@code energyMJ},
 * {@code burstGeometry}, {@code profile}, and {@code worldScale}.
 */
public record BlastSpec(
        Vec3 origin,
        double energyMJ,
        BurstGeometry burstGeometry,
        BlastProfile profile,
        double worldScale,
        boolean destroysTerrain,
        double maxEffectRadiusBlocks,
        long seed,
        NuclearVariant nuclearVariant,
        int durationTicks,
        int tintRgb,
        double fuelMassKg) {

    /** Specific detonation energy of 1 kg of TNT in megajoules. */
    public static final double TNT_MJ_PER_KG = 4.184;

    /** Default world scale (blocks per physical meter) tuned for playable Minecraft base scale. */
    public static final double DEFAULT_WORLD_SCALE = 0.35;

    /** Default safety cap on server block/wavefront evaluation radius (blocks). */
    public static final double DEFAULT_MAX_EFFECT_RADIUS = 256.0;

    public BlastSpec {
        Objects.requireNonNull(origin, "origin");
        Objects.requireNonNull(burstGeometry, "burstGeometry");
        Objects.requireNonNull(profile, "profile");
        nuclearVariant = nuclearVariant == null ? NuclearVariant.STANDARD : nuclearVariant;
        if (energyMJ <= 0.0 || !Double.isFinite(energyMJ)) {
            throw new IllegalArgumentException("energyMJ must be positive and finite: " + energyMJ);
        }
        if (worldScale <= 0.0 || !Double.isFinite(worldScale)) {
            throw new IllegalArgumentException("worldScale must be positive and finite: " + worldScale);
        }
        if (maxEffectRadiusBlocks <= 0.0 || !Double.isFinite(maxEffectRadiusBlocks)) {
            throw new IllegalArgumentException("maxEffectRadiusBlocks must be positive and finite: " + maxEffectRadiusBlocks);
        }
        if (durationTicks < 0) {
            durationTicks = 0;
        }
        if (!(fuelMassKg > 0.0) || !Double.isFinite(fuelMassKg)) {
            fuelMassKg = 0.0;
        }
    }

    /**
     * Compatibility constructor without residual fuel (pure explosive charge).
     */
    public BlastSpec(
            Vec3 origin, double energyMJ, BurstGeometry burstGeometry, BlastProfile profile, double worldScale,
            boolean destroysTerrain, double maxEffectRadiusBlocks, long seed, NuclearVariant nuclearVariant,
            int durationTicks, int tintRgb) {
        this(origin, energyMJ, burstGeometry, profile, worldScale, destroysTerrain, maxEffectRadiusBlocks, seed,
                nuclearVariant, durationTicks, tintRgb, 0.0);
    }

    /** Copy with a different origin (e.g. seated onto the ground for a contact-fuzed surface burst). */
    public BlastSpec withOrigin(Vec3 newOrigin) {
        return new BlastSpec(newOrigin, energyMJ, burstGeometry, profile, worldScale, destroysTerrain,
                maxEffectRadiusBlocks, seed, nuclearVariant, durationTicks, tintRgb, fuelMassKg);
    }

    /** Copy constrained by server operator caps (terrain destruction toggle and max effect radius). */
    public BlastSpec withServerCaps(boolean allowTerrainDestruction, double maxRadiusCapBlocks) {
        boolean nextDestroys = destroysTerrain && allowTerrainDestruction;
        double nextMaxRadius = Math.min(maxEffectRadiusBlocks, Math.max(8.0, maxRadiusCapBlocks));
        if (nextDestroys == destroysTerrain && nextMaxRadius == maxEffectRadiusBlocks) {
            return this;
        }
        return new BlastSpec(origin, energyMJ, burstGeometry, profile, worldScale, nextDestroys,
                nextMaxRadius, seed, nuclearVariant, durationTicks, tintRgb, fuelMassKg);
    }

    /** Convenience constructor preserving 8-arg compatibility. */
    public BlastSpec(
            Vec3 origin,
            double energyMJ,
            BurstGeometry burstGeometry,
            BlastProfile profile,
            double worldScale,
            boolean destroysTerrain,
            double maxEffectRadiusBlocks,
            long seed) {
        this(origin, energyMJ, burstGeometry, profile, worldScale, destroysTerrain,
                maxEffectRadiusBlocks, seed, NuclearVariant.STANDARD, 0, 0);
    }

    /** TNT-equivalent explosive mass in kilograms. */
    public double tntEquivalentKg() {
        return energyMJ / TNT_MJ_PER_KG;
    }

    /** Cube root of TNT-equivalent mass (kg^(1/3)), the Hopkinson-Cranz scaling basis. */
    public double cubeRootMass() {
        return Math.cbrt(tntEquivalentKg());
    }

    public static Builder builder(Vec3 origin) {
        return new Builder(origin);
    }

    public static Builder builder(double x, double y, double z) {
        return new Builder(new Vec3(x, y, z));
    }

    // --- Named Ordnance & Munition Presets ---

    /** Anti-personnel mine or cluster bomblet (~1 kg TNT eq., ~4.2 MJ). */
    public static BlastSpec clusterBomblet(Vec3 origin, double worldScale) {
        return builder(origin).tntEquivalentKg(1.0).profile(BlastProfile.FRAG_BOMBLET).worldScale(worldScale).build();
    }

    /** One-way attack / strike drone warhead (~30 kg, 150 MJ). */
    public static BlastSpec strikeDrone(Vec3 origin, double worldScale) {
        return builder(origin).energyMJ(150.0).profile(BlastProfile.HIGH_EXPLOSIVE).worldScale(worldScale).build();
    }

    /** Small cruise missile (~100 kg, 500 MJ). */
    public static BlastSpec cruiseMissileSmall(Vec3 origin, double worldScale) {
        return builder(origin).energyMJ(500.0).profile(BlastProfile.HIGH_EXPLOSIVE).worldScale(worldScale).build();
    }

    /** MIRV individual re-entry warhead (~150 kg, 600 MJ). */
    public static BlastSpec mirvWarhead(Vec3 origin, double worldScale) {
        return builder(origin).energyMJ(600.0).profile(BlastProfile.HIGH_EXPLOSIVE).worldScale(worldScale).build();
    }

    /** Medium cruise missile (~400 kg, 1.7 GJ). */
    public static BlastSpec cruiseMissileMedium(Vec3 origin, double worldScale) {
        return builder(origin).energyMJ(1_700.0).profile(BlastProfile.HIGH_EXPLOSIVE).worldScale(worldScale).build();
    }

    /** Ballistic missile unitary warhead (~500 kg, 2.1 GJ). */
    public static BlastSpec ballisticMissile(Vec3 origin, double worldScale) {
        return builder(origin).energyMJ(2_100.0).profile(BlastProfile.HIGH_EXPLOSIVE).worldScale(worldScale).build();
    }

    /** Hypervelocity non-explosive kinetic impact (e.g. inert ballistic missile / dummy RV). */
    public static BlastSpec kineticImpact(Vec3 origin, double energyMJ, double worldScale) {
        return builder(origin).energyMJ(energyMJ).profile(BlastProfile.KINETIC_IMPACT).worldScale(worldScale).build();
    }

    /** Large heavy cruise missile (~900 kg, 3.8 GJ). */
    public static BlastSpec cruiseMissileLarge(Vec3 origin, double worldScale) {
        return builder(origin).energyMJ(3_800.0).profile(BlastProfile.HIGH_EXPLOSIVE).worldScale(worldScale).build();
    }

    /** Napalm incendiary warhead (simultaneous flash-fire splash). */
    public static BlastSpec napalm(Vec3 origin, double energyMJ, double worldScale) {
        return builder(origin).energyMJ(energyMJ).profile(BlastProfile.NAPALM).worldScale(worldScale).build();
    }

    /** White phosphorus airburst (slow-falling smoke-trailing burning rain). */
    public static BlastSpec whitePhosphorus(Vec3 origin, double heightAboveGround, double energyMJ, double worldScale) {
        return builder(origin)
                .energyMJ(energyMJ)
                .burstGeometry(BurstGeometry.airburst(heightAboveGround))
                .profile(BlastProfile.WHITE_PHOSPHORUS)
                .worldScale(worldScale)
                .build();
    }

    /** Dense chemical / toxic gas dispersion munition. */
    public static BlastSpec toxicGas(Vec3 origin, double energyMJ, double worldScale) {
        return builder(origin).energyMJ(energyMJ).profile(BlastProfile.TOXIC_GAS).worldScale(worldScale).build();
    }

    /** Tactical nuclear weapon (500 tons TNT eq. = 0.5 kt = 2.092 TJ). */
    public static BlastSpec tacticalNuke500t(Vec3 origin, BurstGeometry geometry, double worldScale) {
        return builder(origin)
                .tntEquivalentKg(500_000.0)
                .burstGeometry(geometry)
                .profile(BlastProfile.TACTICAL_NUCLEAR)
                .worldScale(worldScale)
                .maxEffectRadiusBlocks(180.0)
                .build();
    }

    public static final class Builder {
        private final Vec3 origin;
        private double energyMJ = 150.0;
        private BurstGeometry burstGeometry = BurstGeometry.SURFACE;
        private BlastProfile profile = BlastProfile.HIGH_EXPLOSIVE;
        private double worldScale = DEFAULT_WORLD_SCALE;
        private boolean destroysTerrain = true;
        private double maxEffectRadiusBlocks = DEFAULT_MAX_EFFECT_RADIUS;
        private long seed = 0x5EED_B1A5L;
        private NuclearVariant nuclearVariant = NuclearVariant.STANDARD;
        private int durationTicks = 0;
        private int tintRgb = 0;
        private double fuelMassKg = 0.0;

        private Builder(Vec3 origin) {
            this.origin = Objects.requireNonNull(origin, "origin");
        }

        public Builder energyMJ(double energyMJ) {
            this.energyMJ = energyMJ;
            return this;
        }

        public Builder tntEquivalentKg(double kg) {
            this.energyMJ = kg * TNT_MJ_PER_KG;
            return this;
        }

        public Builder burstGeometry(BurstGeometry burstGeometry) {
            this.burstGeometry = burstGeometry;
            return this;
        }

        public Builder profile(BlastProfile profile) {
            this.profile = profile;
            return this;
        }

        public Builder worldScale(double worldScale) {
            this.worldScale = worldScale;
            return this;
        }

        public Builder destroysTerrain(boolean destroysTerrain) {
            this.destroysTerrain = destroysTerrain;
            return this;
        }

        public Builder maxEffectRadiusBlocks(double maxEffectRadiusBlocks) {
            this.maxEffectRadiusBlocks = maxEffectRadiusBlocks;
            return this;
        }

        public Builder seed(long seed) {
            this.seed = seed;
            return this;
        }

        public Builder nuclearVariant(NuclearVariant nuclearVariant) {
            this.nuclearVariant = nuclearVariant == null ? NuclearVariant.STANDARD : nuclearVariant;
            return this;
        }

        public Builder durationTicks(int durationTicks) {
            this.durationTicks = Math.max(0, durationTicks);
            return this;
        }

        public Builder tintRgb(int tintRgb) {
            this.tintRgb = tintRgb;
            return this;
        }

        /**
         * Unburnt hydrocarbon fuel carried by the delivery vehicle (jet fuel / petrol, kg). It flashes into a
         * large, long-burning fuel fireball (CCPS: D = 5.8 M^1/3 m, t = 0.45 M^1/3 s) around the charge's own
         * short detonation fireball — the dominant fireball seen in cruise-missile / drone strike footage.
         */
        public Builder fuelMassKg(double fuelMassKg) {
            this.fuelMassKg = Math.max(0.0, fuelMassKg);
            return this;
        }

        public BlastSpec build() {
            return new BlastSpec(origin, energyMJ, burstGeometry, profile, worldScale,
                    destroysTerrain, maxEffectRadiusBlocks, seed, nuclearVariant, durationTicks, tintRgb, fuelMassKg);
        }
    }
}
