package com.conasg.modernwarfare.core.thermal;

/**
 * Pure-Java Long-Wave Infrared (LWIR 8-14 um) physical thermal signature model.
 *
 * <p>Computes realistic temperatures in Celsius for environments, daytime solar loading / bloom,
 * living organisms (warm-blooded vs cold-blooded/undead/fiery), engines &amp; rocket motors,
 * explosions, and sensor AGC (Automatic Gain Control) operating windows.
 */
public final class ThermalSignatureModel {

    /** Thermal emitter geometry types uploaded to {@code thermal.fsh}. */
    public static final int SHAPE_CAPSULE = 0;
    public static final int SHAPE_SPHERE = 1;
    public static final int SHAPE_EXHAUST_PLUME = 2;

    /** Dimension environment presets for baseline thermal ambiance. */
    public enum EnvironmentKind {
        OVERWORLD,
        NETHER,
        END
    }

    /** Biological / mechanical thermal class for entities. */
    public enum EntityThermalClass {
        /** Human player (~37 C core; clothing/armor slightly insulates outer surface). */
        PLAYER,
        /** Warm-blooded mammals, birds, villagers, illagers (~36-39 C). */
        WARM_BLOODED,
        /** Undead (zombie, skeleton, drowned, phantom) — near ambient with faint residual chill/warmth. */
        UNDEAD,
        /** Cold-blooded / aquatic / insectoid / slime / iron golem — tracks near ambient. */
        COLD_BLOODED,
        /** Creeper — warm metabolic core (~31 C), rapidly superheating during fuse ignition! */
        CREEPER,
        /** Fiery Nether entities (Blaze, Magma Cube, Strider, Ghast fireball) — blazing hot. */
        FIERY_ENTITY,
        /** Electric quadcopter FPV drone — warm brushless motors + LiPo pack scaled by throttle/spool. */
        FPV_DRONE,
        /** Piston/2-stroke OWA attack drone (Shahed) — hot pusher engine + warm exhaust. */
        OWA_DRONE,
        /** Jet/rocket-propelled cruise or ballistic missile — blazing motor exhaust & aerodynamic heating. */
        ROCKET_MISSILE
    }

    /** Computed per-frame AGC & environmental thermal sensor parameters. */
    public record SensorFrameParams(
            float ambientTempC,
            float skyTempC,
            float minDisplayTempC,
            float maxDisplayTempC,
            float solarHeatBoostC,
            float solarWashout,
            float atmosphericHaze
    ) {}

    private ThermalSignatureModel() {
    }

    /**
     * Computes ambient air temperature, daytime solar heating, daytime solar washout/bloom, and
     * sensor AGC display range for the current frame.
     *
     * @param env           dimension type (Overworld / Nether / End)
     * @param biomeBaseTemp Minecraft biome base temperature (typically -0.5 snowy .. 2.0 desert)
     * @param altitudeY     camera world Y (sea level ~64)
     * @param sunElevation  sine of sun elevation above horizon in {@code [-1, 1]} (+1 = noon, -1 = midnight)
     * @param rainLevel     precipitation factor in {@code [0, 1]}
     * @param skyExposure   fraction of open sky above camera in {@code [0, 1]} (0 = deep cave/bunker)
     * @param hottestSceneC hottest nearby emitter visible in frustum (nudges AGC slightly like real FLIR)
     */
    public static SensorFrameParams computeSensorFrame(
            EnvironmentKind env,
            float biomeBaseTemp,
            double altitudeY,
            float sunElevation,
            float rainLevel,
            float skyExposure,
            float hottestSceneC) {

        float rain = clamp01(rainLevel);
        float sky = clamp01(skyExposure);
        float sunPos = Math.max(0.0f, sunElevation);

        float ambientC;
        float skyTempC;
        float solarHeatBoostC;
        float solarWashout;
        float haze;

        if (env == EnvironmentKind.NETHER) {
            ambientC = 64.0f;
            skyTempC = 82.0f;
            solarHeatBoostC = 0.0f;
            solarWashout = 0.22f; // ambient geothermal shimmer compresses contrast slightly
            haze = 0.35f;
        } else if (env == EnvironmentKind.END) {
            ambientC = -22.0f;
            skyTempC = -45.0f;
            solarHeatBoostC = 0.0f;
            solarWashout = 0.0f;
            haze = 0.04f;
        } else {
            // Overworld: map Minecraft biome temp (-0.5..2.0) to realistic -12 C .. +34 C base
            float clampedBiome = Math.max(-0.6f, Math.min(2.2f, biomeBaseTemp));
            float baseBiomeC = 2.0f + clampedBiome * 15.0f;
            float lapseC = (float) Math.max(-18.0, Math.min(8.0, -(altitudeY - 64.0) * 0.065));
            float clearFactor = 1.0f - 0.72f * rain;
            // Diurnal swing: cool pre-dawn/night (-5 C), warm sunlit midday (+10 C)
            float diurnalC = (-4.5f + 14.0f * (float) Math.pow(sunPos, 0.75)) * clearFactor;
            ambientC = baseBiomeC + lapseC + diurnalC - 3.5f * rain;

            // Clear night sky radiates into space (-30 C); daytime sunlit sky is much warmer
            skyTempC = (-28.0f + 34.0f * sunPos) * clearFactor + (ambientC - 4.0f) * (1.0f - clearFactor);

            // Sunlit solid surfaces (stone, sand, roofs) absorb strong solar radiation during daytime
            solarHeatBoostC = 24.0f * (float) Math.pow(sunPos, 0.85) * clearFactor;

            // Daytime solar washout / bloom: strong when outdoors in clear bright midday sun,
            // minimal at night, indoors/underground, or during heavy overcast rain
            float rawDaySun = (float) Math.pow(Math.max(0.0f, (sunPos - 0.12f) / 0.88f), 1.15) * clearFactor;
            solarWashout = clamp01(rawDaySun * (0.28f + 0.72f * sky));

            // Rain/fog attenuates LWIR over distance
            haze = 0.08f + 0.42f * rain;
        }

        // Sensor AGC window:
        // At night (solarWashout ~ 0): tight high-contrast window [ambient - 10, ambient + 30] so a
        // 37 C human or animal against 12 C terrain sits near 0.83 (bright yellow/white-hot!).
        // In bright midday sun (solarWashout ~ 1): ground approaches 35-48 C and AGC expands & lifts
        // so terrain washes hot and blooms out, just like real LWIR goggles used in direct daylight.
        float hotAgcLift = Math.max(0.0f, Math.min(18.0f, (hottestSceneC - 120.0f) * 0.014f));
        float minDisplayC = ambientC - 10.0f - 4.0f * (1.0f - solarWashout);
        float maxDisplayC = ambientC + 29.0f + 12.0f * solarWashout + hotAgcLift;
        // Guarantee humans at 37 C remain hotter than cold night ambient even in hot deserts
        if (env == EnvironmentKind.OVERWORLD && maxDisplayC < 44.0f) {
            maxDisplayC = 44.0f;
        }

        return new SensorFrameParams(
                ambientC,
                skyTempC,
                minDisplayC,
                maxDisplayC,
                solarHeatBoostC,
                solarWashout,
                haze
        );
    }

    /**
     * Computes realistic surface/radiative temperature in Celsius for an entity.
     *
     * @param thermalClass   biological or mechanical category
     * @param ambientC       local ambient air temperature in Celsius
     * @param onFire         whether the entity is currently burning
     * @param activityFactor normalized activity: sprint [0..1] for players, fuse [0..1] for creepers,
     *                       rotor spool/throttle [0..1] for drones, thrust/reentry [0..1] for missiles
     * @param insulationFrac clothing/armor thermal insulation in {@code [0, 1]} (e.g. heavy/CBRN armor)
     */
    public static float entityTemperatureC(
            EntityThermalClass thermalClass,
            float ambientC,
            boolean onFire,
            float activityFactor,
            float insulationFrac) {

        float act = clamp01(activityFactor);
        float ins = clamp01(insulationFrac);

        float base = switch (thermalClass) {
            case PLAYER -> {
                float core = 37.2f + 2.8f * act;
                // Heavy armor or CBRN suit dampens surface signature slightly without making player invisible
                yield core - ins * Math.max(0.0f, (core - ambientC) * 0.24f);
            }
            case WARM_BLOODED -> 37.8f + 1.8f * act;
            case UNDEAD -> ambientC + 2.5f; // Eerie near-ambient cool signature
            case COLD_BLOODED -> ambientC + 3.5f + 2.0f * act;
            case CREEPER -> 31.5f + 360.0f * act * act; // Rapidly spikes blazing hot when about to detonate!
            case FIERY_ENTITY -> 760.0f + 220.0f * act;
            case FPV_DRONE -> Math.max(ambientC + 6.0f, 34.0f + 46.0f * act); // Warm brushless motors + LiPo
            case OWA_DRONE -> 240.0f + 140.0f * act; // Hot 2-stroke pusher engine
            case ROCKET_MISSILE -> 420.0f + 880.0f * act; // Blistering rocket/turbojet exhaust & aero heating
        };

        if (onFire) {
            return Math.max(base, 540.0f);
        }
        return base;
    }

    /**
     * Computes realistic radiative temperature (Celsius) of an active explosion fireball / hot plume
     * as it cools over time after detonation.
     *
     * @param energyMJ    blast yield in megajoules
     * @param ageSec      seconds since detonation
     * @param durationSec visual plume duration in seconds
     * @param isNuclear   true for nuclear double-flash/fireball (much hotter & longer glowing core)
     */
    public static float blastTemperatureC(double energyMJ, double ageSec, double durationSec, boolean isNuclear) {
        if (ageSec < 0.0 || durationSec <= 0.0 || ageSec > durationSec * 1.1) {
            return 0.0f;
        }
        double norm = Math.max(0.0, Math.min(1.0, ageSec / durationSec));
        double peakC = isNuclear
                ? 4200.0
                : Math.min(2600.0, 1200.0 + 180.0 * Math.log10(Math.max(10.0, energyMJ)));
        // Fast initial radiative cooling followed by lingering hot embers / buoyant stem
        double cool = Math.pow(1.0 - norm, isNuclear ? 1.35 : 2.1);
        return (float) (55.0 + (peakC - 55.0) * cool);
    }

    /**
     * Computes block-material baseline temperature offset relative to ambient air for passive terrain
     * (water/ice are thermal sinks, foliage transpires cool, metal/stone hold moderate heat).
     */
    public static float passiveTerrainTempC(float ambientC, float materialOffsetC) {
        return ambientC + materialOffsetC;
    }

    private static float clamp01(float v) {
        return Math.max(0.0f, Math.min(1.0f, v));
    }
}
