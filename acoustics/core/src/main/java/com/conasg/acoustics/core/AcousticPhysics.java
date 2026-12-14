package com.conasg.acoustics.core;

/**
 * Pure-Java acoustic propagation, attenuation, atmospheric absorption, and LOD physics.
 *
 * <p>All calculations are {@code O(1)} and chunk-free so servers can evaluate 1,000–3,500+ block
 * acoustic propagation across all players without ever touching or loading world chunks.
 */
public final class AcousticPhysics {

    /** Dry air speed of sound at ~20 C (1 block == 1 meter). */
    public static final double SPEED_OF_SOUND = 343.0;

    /** Standard Minecraft simulation tick rate. */
    public static final double TICKS_PER_SECOND = 20.0;

    /** Acoustic propagation distance per server/client tick (17.15 blocks/tick). */
    public static final double BLOCKS_PER_TICK = SPEED_OF_SOUND / TICKS_PER_SECOND;

    /** TNT energy equivalence in MJ/kg (4.184 MJ == 1 kg TNT). */
    public static final double MJ_PER_KG_TNT = 4.184;

    /** Outdoor ambient noise floor / audibility threshold in dB SPL. */
    public static final double AUDIBILITY_THRESHOLD_DB = 42.0;

    /** Hard upper cap on propagation range (blocks) for extreme multi-kiloton events. */
    public static final double MAX_PROPAGATION_RANGE_BLOCKS = 4_500.0;

    /** OpenAL Soft EFX reference frequency for single-pole low-pass {@code AL_LOWPASS_GAINHF}. */
    public static final double OPENAL_EFX_HF_REF_HZ = 5_000.0;

    /** Minimum & maximum continuous atmospheric low-pass cutoff frequencies (Hz). */
    public static final double MIN_CUTOFF_HZ = 150.0;
    public static final double MAX_CUTOFF_HZ = 16_000.0;

    /** Low-frequency atmospheric broadband attenuation (dB per block) for long-range rumble. */
    private static final double BROADBAND_ATMOSPHERIC_DB_PER_BLOCK = 0.010;

    /** LOD distance boundaries (blocks). */
    private static final double HIGH_LOD_MAX_DIST = 140.0;
    private static final double MEDIUM_LOD_MAX_DIST = 520.0;

    private AcousticPhysics() {}

    /**
     * Effective reference sound pressure level at 1 block ({@code dB SPL}).
     *
     * <p>If {@link AcousticEventSpec#customSourceSplDb()} is positive, it is returned directly;
     * otherwise it is derived logarithmically from {@code energyMJ}:
     * <ul>
     *   <li>{@code 0.5 MJ} (small blast) -> {@code ~108.8 dB} (audible ~760 b, culled at 1,000 b)</li>
     *   <li>{@code 100 MJ} (cruise HE) -> {@code ~133.0 dB} (audible ~2,350 b)</li>
     *   <li>{@code 500,000 MJ} (tactical nuke) -> {@code ~171.8 dB} (audible past 3,500+ b)</li>
     * </ul>
     */
    public static double sourceSplAt1mDb(AcousticEventSpec spec) {
        if (spec.customSourceSplDb() > 0.0) {
            return spec.customSourceSplDb();
        }
        return sourceSplFromEnergyDb(spec.energyMJ());
    }

    /** Reference effective SPL at 1 m derived from energetic yield in megajoules. */
    public static double sourceSplFromEnergyDb(double energyMJ) {
        double safeE = Math.max(1e-3, energyMJ);
        return 112.0 + 10.5 * Math.log10(safeE);
    }

    /**
     * Computes received SPL ({@code dB}) at {@code distBlocks} incorporating spherical geometric
     * spreading ({@code 20 log10(r)}) and Stokes–Kirchhoff atmospheric absorption across
     * {@code 0 -> 3,000+} blocks.
     */
    public static double receivedSplDb(AcousticEventSpec spec, double distBlocks) {
        return receivedSplDb(sourceSplAt1mDb(spec), distBlocks);
    }

    /** Computes received SPL ({@code dB}) given reference SPL @ 1 m and distance in blocks. */
    public static double receivedSplDb(double sourceSplAt1mDb, double distBlocks) {
        double r = Math.max(1.0, distBlocks);
        double geometricLossDb = 20.0 * Math.log10(r);
        double airLossDb = broadbandAirLossDb(r);
        return sourceSplAt1mDb - geometricLossDb - airLossDb;
    }

    /**
     * Broadband atmospheric absorption loss ({@code dB}) over {@code distBlocks}, modeling the
     * rapid stripping of high-frequency energy (Stokes–Kirchhoff {@code ~ f^2}) followed by slow
     * low-frequency attenuation that allows heavy explosions to travel multiple kilometers.
     */
    public static double broadbandAirLossDb(double distBlocks) {
        double r = Math.max(0.0, distBlocks);
        // High-frequency component dissipates within the first ~250 m (~3.5 dB shelf),
        // while sub-bass/low-mid rumble attenuates gently at ~0.010 dB/m.
        double hfShelfDb = 3.5 * (1.0 - Math.exp(-r / 220.0));
        return hfShelfDb + BROADBAND_ATMOSPHERIC_DB_PER_BLOCK * r;
    }

    /**
     * Stokes–Kirchhoff frequency-specific attenuation coefficient in {@code dB/block} at
     * {@code frequencyHz} (standard sea-level air ~20 C, 50% RH approximation).
     */
    public static double stokesKirchhoffDbPerBlock(double frequencyHz) {
        double fKHz = Math.max(0.02, frequencyHz / 1000.0);
        // Classic viscous/thermal f^2 term + O2/N2 vibrational relaxation approximation
        double relaxationN2 = 0.0012 * (fKHz * fKHz) / (0.04 + fKHz * fKHz);
        double relaxationO2 = 0.014 * (fKHz * fKHz) / (1.8 + fKHz * fKHz);
        double classical = 0.00018 * fKHz * fKHz;
        return relaxationN2 + relaxationO2 + classical;
    }

    /**
     * Exact maximum audible range in blocks where {@link #receivedSplDb} reaches
     * {@link #AUDIBILITY_THRESHOLD_DB}, solved monotonically in O(1) via fixed-iteration bisection.
     */
    public static double maxAudibleRangeBlocks(AcousticEventSpec spec) {
        return maxAudibleRangeBlocks(sourceSplAt1mDb(spec));
    }

    /** Computes maximum audible range in blocks for a given reference SPL @ 1 m. */
    public static double maxAudibleRangeBlocks(double sourceSplAt1mDb) {
        if (sourceSplAt1mDb <= AUDIBILITY_THRESHOLD_DB) {
            return 0.0;
        }
        if (receivedSplDb(sourceSplAt1mDb, MAX_PROPAGATION_RANGE_BLOCKS) >= AUDIBILITY_THRESHOLD_DB) {
            return MAX_PROPAGATION_RANGE_BLOCKS;
        }
        double lo = 1.0;
        double hi = MAX_PROPAGATION_RANGE_BLOCKS;
        for (int i = 0; i < 24; i++) {
            double mid = 0.5 * (lo + hi);
            if (receivedSplDb(sourceSplAt1mDb, mid) >= AUDIBILITY_THRESHOLD_DB) {
                lo = mid;
            } else {
                hi = mid;
            }
        }
        return lo;
    }

    /**
     * Assigns an {@link AcousticLod} tier for a listener at {@code distBlocks} in {@code O(1)}
     * with zero chunk access.
     */
    public static AcousticLod classifyLod(AcousticEventSpec spec, double distBlocks) {
        double r = Math.max(0.0, distBlocks);
        if (r > MAX_PROPAGATION_RANGE_BLOCKS) {
            return AcousticLod.CULL;
        }
        double rxDb = receivedSplDb(spec, r);
        if (rxDb < AUDIBILITY_THRESHOLD_DB) {
            return AcousticLod.CULL;
        }
        if (r <= HIGH_LOD_MAX_DIST) {
            return AcousticLod.HIGH;
        }
        if (r <= MEDIUM_LOD_MAX_DIST) {
            return AcousticLod.MEDIUM;
        }
        return AcousticLod.LOW;
    }

    /**
     * Converts received SPL ({@code dB}) into a normalized playback gain in {@code [0, 1]} for
     * client mixing while preserving realistic dynamic contrast between close blasts and distant
     * horizon rumbles.
     */
    public static float receivedSplToGain(double receivedSplDb) {
        if (receivedSplDb <= AUDIBILITY_THRESHOLD_DB) {
            return 0.0f;
        }
        // Map [42 dB .. 112 dB] smoothly onto [0.045 .. 0.58] for a comfortable, speaker-friendly game mix
        double norm = Math.min(1.0, (receivedSplDb - AUDIBILITY_THRESHOLD_DB) / 70.0);
        double curved = 0.045 + 0.535 * Math.pow(norm, 1.18);
        return (float) Math.max(0.0, Math.min(0.58, curved));
    }

    /** Pure linear speed-of-sound propagation delay ({@code dist / 343.0} seconds). */
    public static double acousticTravelTimeSeconds(double distBlocks) {
        return Math.max(0.0, distBlocks) / SPEED_OF_SOUND;
    }

    /**
     * Arrival time in seconds for {@code spec} at {@code distBlocks}.
     *
     * <p>When {@link AcousticEventSpec#supersonicNearField()} is enabled for energetic blasts,
     * the shock front starts slightly supersonic inside the Hopkinson–Cranz strong-shock zone and
     * decays smoothly to Mach 1.0 ({@code 343 blocks/s}) far-field. Strictly monotonic in distance.
     */
    public static double propagationTimeSeconds(AcousticEventSpec spec, double distBlocks) {
        double r = Math.max(0.0, distBlocks);
        double acousticSec = r / SPEED_OF_SOUND;
        if (!spec.supersonicNearField() || spec.energyMJ() <= 1.0 || r <= 0.0) {
            return acousticSec;
        }
        double tntKg = spec.energyMJ() / MJ_PER_KG_TNT;
        double strongShockRadius = Math.min(160.0, 2.2 * Math.cbrt(tntKg));
        // Smooth, strictly monotonic supersonic lead: dt/dr >= (1 - 0.55 / 1.5) / c = 0.633 / c > 0
        double leadSec = (strongShockRadius / SPEED_OF_SOUND)
                * 0.55 * (1.0 - Math.exp(-r / (1.5 * strongShockRadius)));
        return Math.max(0.0, acousticSec - leadSec);
    }

    /** Arrival time in whole/fractional simulation ticks (20 ticks/s). */
    public static double propagationTimeTicks(AcousticEventSpec spec, double distBlocks) {
        return propagationTimeSeconds(spec, distBlocks) * TICKS_PER_SECOND;
    }

    /**
     * Continuous atmospheric low-pass cutoff frequency ({@code 16,000 Hz -> 150 Hz}) modeling
     * progressive Stokes–Kirchhoff high-frequency stripping over distance.
     */
    public static double atmosphericCutoffHz(double distBlocks) {
        double r = Math.max(0.0, distBlocks);
        double hz = MIN_CUTOFF_HZ + (MAX_CUTOFF_HZ - MIN_CUTOFF_HZ) / (1.0 + Math.pow(r / 75.0, 1.35));
        return Math.max(MIN_CUTOFF_HZ, Math.min(MAX_CUTOFF_HZ, hz));
    }

    /**
     * Combines atmospheric cutoff with local block occlusion ({@code occlusion in [0..1]},
     * where {@code 0} = clear line of sight and {@code 1} = heavily walled/underground).
     */
    public static double effectiveCutoffHz(double distBlocks, double occlusion) {
        double airHz = atmosphericCutoffHz(distBlocks);
        double occ = Math.max(0.0, Math.min(1.0, occlusion));
        if (occ <= 1e-4) {
            return airHz;
        }
        // Heavy occlusion drags cutoff down toward ~220 Hz on a smooth exponential curve
        double occCutoffHz = 220.0 + (MAX_CUTOFF_HZ - 220.0) * Math.pow(1.0 - occ, 2.4);
        // Cascaded low-pass combination (harmonic/minimum dominated)
        double combined = 1.0 / Math.sqrt((1.0 / (airHz * airHz)) + (1.0 / (occCutoffHz * occCutoffHz)));
        return Math.max(MIN_CUTOFF_HZ, Math.min(airHz, combined));
    }

    /**
     * Maps a target low-pass cutoff frequency ({@code Hz}) to OpenAL Soft EFX
     * {@code AL_LOWPASS_GAINHF} ({@code [0.015 .. 1.0]}) using OpenAL Soft's 5 kHz reference pole:
     * {@code H(f_ref) = 1 / sqrt(1 + (f_ref / f_c)^2)}.
     */
    public static float cutoffHzToEfxGainHf(double cutoffHz) {
        double fc = Math.max(MIN_CUTOFF_HZ, Math.min(MAX_CUTOFF_HZ, cutoffHz));
        if (fc >= 15_500.0) {
            return 1.0f;
        }
        double ratio = OPENAL_EFX_HF_REF_HZ / fc;
        double gainHf = 1.0 / Math.sqrt(1.0 + ratio * ratio);
        return (float) Math.max(0.015, Math.min(1.0, gainHf));
    }

    /**
     * Maps local block occlusion ({@code [0..1]}) to OpenAL EFX {@code AL_LOWPASS_GAIN}
     * ({@code [0.18 .. 1.0]}), preserving transmitted sub-bass thump through walls while attenuating
     * direct broadband level.
     */
    public static float occlusionToEfxGain(double occlusion) {
        double occ = Math.max(0.0, Math.min(1.0, occlusion));
        return (float) (1.0 - 0.82 * Math.pow(occ, 1.25));
    }
}
