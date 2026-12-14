package com.conasg.acoustics.core;

import java.util.SplittableRandom;

/**
 * Standalone pure-Java procedural explosion audio synthesizer (mono 44.1 kHz, 16-bit signed PCM).
 *
 * <p>Uses strictly unpitched physical blast components (no sinusoidal kick-drum oscillators):
 * <ul>
 *   <li>{@link #synthesizeDirect(double, double, long)}: non-oscillating Friedlander N-wave air
 *       pressure pulse, supersonic shock crack, RMS-balanced multi-band chaotic low-frequency
 *       blast rumble with organic pressure turbulence, near-field debris crackle, Stokes–Kirchhoff
 *       atmospheric low-pass filtering, speaker-safe 28 Hz high-pass, and long smooth decay to silence.</li>
 *   <li>{@link #synthesizeReflection(double, double, double, long)}: pure unpitched, softened,
 *       darkened, diffused mountain/cliff slap-back thunder rumble for directional terrain echoes.</li>
 * </ul>
 */
public final class ExplosionAudioSynthesizer {

    public static final int SAMPLE_RATE = 44_100;

    private ExplosionAudioSynthesizer() {}

    /**
     * Synthesizes a direct explosion arrival waveform (mono 16-bit PCM, 44.1 kHz) scaled by
     * {@code energyMJ} and observer distance {@code distBlocks}.
     */
    public static short[] synthesizeDirect(double energyMJ, double distBlocks, long seed) {
        double safeE = Math.max(0.05, energyMJ);
        double tntKg = safeE / AcousticPhysics.MJ_PER_KG_TNT;
        double cbrtW = Math.cbrt(Math.max(0.05, tntKg));
        double logE = Math.log10(Math.max(0.1, safeE) + 1.0);
        double dist = Math.max(0.5, distBlocks);

        // Normalized distance progression [0 = point blank, 1 = long-range horizon boom]
        double farFrac = clamp(dist / Math.max(180.0, 150.0 + 75.0 * logE), 0.0, 1.0);
        double closeFrac = clamp(1.0 - dist / 135.0, 0.0, 1.0);

        // Shock-front attack thickens dramatically with distance (<0.4 ms close crack -> ~58 ms distant thud)
        double attackSec = 0.00035 + 0.058 * Math.pow(farFrac, 1.55) * (0.75 + 0.25 * Math.min(2.5, logE * 0.5));

        // Positive-phase N-wave duration scales with cube-root yield (Hopkinson-Cranz) + distance stretch
        double nWavePosSec = clamp(0.018 + 0.012 * Math.min(8.0, cbrtW) + 0.045 * farFrac, 0.018, 0.14);
        double crackDecay = clamp(0.030 + 0.020 * Math.min(7.0, cbrtW), 0.030, 0.19);
        double chestDecay = clamp(0.14 + 0.095 * Math.pow(cbrtW, 0.48) + 0.24 * farFrac, 0.14, 0.85);
        double roarDecay = clamp(0.20 + 0.14 * Math.pow(cbrtW, 0.52) + 0.36 * farFrac, 0.20, 1.25);
        double deepDecay = clamp(0.22 + 0.14 * Math.pow(cbrtW, 0.52) + 0.42 * farFrac, 0.22, 1.35);

        // Guarantee buffer runs >= 5.2x the slowest decay constant (naturally below -45 dB)
        // plus room for soft atmospheric horizon scatter so it dissolves cleanly into silence.
        double longestDecay = Math.max(roarDecay, deepDecay);
        double durationSec = clamp(
                longestDecay * 5.2 + 0.85 + Math.min(0.95, dist * 0.0009),
                2.4,
                8.2);
        int n = (int) Math.round(durationSec * SAMPLE_RATE);

        SplittableRandom rng = new SplittableRandom(
                seed ^ Double.doubleToLongBits(Math.floor(dist)) ^ 0x9E37_79B9_7F4A_7C15L);

        // Independent chaotic broadband streams (zero periodic oscillators!)
        double[] whiteA = new double[n];
        double[] whiteB = new double[n];
        double[] crisp = new double[n];
        double[] turbRaw = new double[n];
        for (int i = 0; i < n; i++) {
            whiteA[i] = rng.nextDouble() * 2.0 - 1.0;
            whiteB[i] = rng.nextDouble() * 2.0 - 1.0;
            crisp[i] = rng.nextDouble() * 2.0 - 1.0;
            turbRaw[i] = rng.nextDouble() * 2.0 - 1.0;
        }

        // Unpitched chaotic low-frequency air-displacement rumble (30..135 Hz) & heavy chest punch (65..340 Hz)
        double deepCutoff = clamp(135.0 - 14.0 * Math.min(5.0, logE) - 25.0 * farFrac, 65.0, 140.0);
        double[] deepNoise = biquadLowPass(biquadLowPass(whiteA, deepCutoff, 0.72), deepCutoff * 1.15, 0.72);
        normalizeRmsInPlace(deepNoise, 1.0);

        double chestHigh = clamp(340.0 - 30.0 * Math.min(5.0, logE) - 90.0 * farFrac, 155.0, 340.0);
        double[] chestNoise = biquadHighPass(biquadLowPass(whiteB, chestHigh, 0.72), 55.0, 0.707);
        normalizeRmsInPlace(chestNoise, 1.0);

        // Turbulent mid-band fireball & shock-tail roar (140..1900 Hz)
        double roarHigh = clamp(1850.0 - 1150.0 * farFrac, 300.0, 1900.0);
        double[] roarNoise = biquadHighPass(biquadLowPass(whiteA, roarHigh, 0.70), 130.0, 0.707);
        normalizeRmsInPlace(roarNoise, 1.0);

        // Gentle, slow geological thunder-roll modulation (~2.0..3.2 Hz, ±12% depth) so the blast
        // breathes naturally without any audible tremolo or choppy flutter in the tail.
        double[] turb = biquadLowPass(biquadLowPass(turbRaw, 3.2 - 1.2 * farFrac, 0.707), 3.6, 0.707);
        normalizeRmsInPlace(turb, 1.0);

        // Stochastic near-field debris / shrapnel micro-impacts (adds raw realism up close)
        double[] debris = new double[n];
        double debrisGain = closeFrac > 0.05 ? (0.45 * closeFrac * closeFrac) : 0.0;
        if (debrisGain > 0.005) {
            int pops = (int) clamp(14 + 5 * logE, 14, 42);
            double spanSec = clamp(0.22 + 0.08 * logE, 0.22, 0.70);
            for (int p = 0; p < pops; p++) {
                double tPop = 0.018 + Math.pow(rng.nextDouble(), 1.35) * spanSec;
                int start = (int) (tPop * SAMPLE_RATE);
                double amp = (0.35 + 0.65 * rng.nextDouble()) * (1.0 - tPop / (spanSec + 0.12));
                int len = (int) ((0.003 + 0.011 * rng.nextDouble()) * SAMPLE_RATE);
                for (int j = 0; j < len && start + j < n; j++) {
                    double e = Math.exp(-j / (len * 0.26));
                    debris[start + j] += (rng.nextDouble() * 2.0 - 1.0) * amp * e;
                }
            }
        }

        // Layer balances scaled naturally by yield & distance (strictly bounded, zero bass-drum tone)
        double nWaveGain = clamp(0.65 + 0.10 * Math.min(5.0, logE) + 0.25 * farFrac, 0.65, 1.30);
        double crackGain = 1.45 * (0.14 + 0.86 * closeFrac * closeFrac);
        double chestGain = clamp(0.70 + 0.07 * Math.min(5.0, logE) + 0.20 * farFrac, 0.70, 1.20);
        double deepGain = clamp(0.62 + 0.09 * Math.min(5.0, logE) + 0.34 * farFrac, 0.62, 1.30);
        double roarGain = 0.92 * (0.55 + 0.45 * closeFrac);

        // Pre-filter soft shock saturation: gives violent close-up punch while distant LP stays 100% clean
        double drive = 1.25 + 0.55 * closeFrac;
        double invTanhDrive = 1.0 / Math.tanh(drive);

        double[] buf = new double[n];
        for (int i = 0; i < n; i++) {
            double t = (double) i / SAMPLE_RATE;
            double a = attackSec < 1e-4 ? 1.0 : Math.min(1.0, t / attackSec);
            double smoothAttack = a * a * (3.0 - 2.0 * a);

            // Subtle, continuous geological roll [0.86 .. 1.14] — smooth thunder without AM chopping
            double billow = clamp(1.0 + 0.10 * turb[i], 0.86, 1.14);

            // 1. Single unpitched Friedlander N-wave air-displacement pressure pulse (no repeating pitch!)
            double tau = Math.max(0.0, t - attackSec * 0.25);
            double friedlander = (1.0 - tau / nWavePosSec) * Math.exp(-tau / (nWavePosSec * 0.68));
            double pressurePunch = nWaveGain * friedlander;

            // 2. Violent broadband shock crack & snap (dominant up close)
            double snapEnv = 0.60 * Math.exp(-t / (crackDecay * 0.28)) + 0.40 * Math.exp(-t / crackDecay);
            double crack = crackGain * crisp[i] * snapEnv;

            // 3. Chaotic chest-punch & deep unpitched blast rumble
            double chest = chestGain * chestNoise[i] * Math.exp(-t / chestDecay) * billow;
            double deep = deepGain * deepNoise[i] * Math.exp(-t / deepDecay) * (0.90 + 0.10 * billow);

            // 4. Turbulent fireball roar & near-field debris
            double roar = roarGain * roarNoise[i] * Math.exp(-t / roarDecay) * billow;

            double raw = smoothAttack * (pressurePunch + crack + chest + deep + roar) + debris[i] * debrisGain;
            buf[i] = Math.tanh(raw * drive) * invTanhDrive;
        }

        // Physical atmospheric low-pass cascade driven by Stokes-Kirchhoff cutoff frequency
        double cutoffHz = AcousticPhysics.atmosphericCutoffHz(dist);
        if (cutoffHz < 14_500.0) {
            buf = biquadLowPass(buf, cutoffHz, 0.707);
            if (dist > 140.0) {
                // Second cascaded stage gives realistic 24 dB/oct roll-off for distant rumbles
                buf = biquadLowPass(buf, Math.max(AcousticPhysics.MIN_CUTOFF_HZ, cutoffHz * 1.15), 0.707);
            }
        }

        // Strip sub-audible <28 Hz DC/infrasound so normal speakers and headphones stay clean & punchy
        buf = biquadHighPass(buf, 28.0, 0.707);

        // Smooth, continuous horizon / ground scatter bed (softly attacked diffused low-frequency tail
        // with zero discrete re-triggered transient spikes so even flat terrain dissolves seamlessly).
        double tailMix = 0.18 + 0.12 * farFrac;
        double tailAttack = 0.28 + 0.18 * farFrac;
        double tailDecay = longestDecay * 1.12;
        double[] tailBed = new double[n];
        for (int i = 0; i < n; i++) {
            double t = (double) i / SAMPLE_RATE;
            double swell = 1.0 - Math.exp(-t / tailAttack);
            double env = swell * swell * Math.exp(-t / tailDecay);
            tailBed[i] = (0.58 * deepNoise[i] + 0.42 * chestNoise[i]) * env * tailMix;
        }
        tailBed = biquadLowPass(tailBed, Math.min(cutoffHz * 0.58, 340.0), 0.707);
        for (int i = 0; i < n; i++) {
            buf[i] += tailBed[i];
        }

        // Long, silky fade-out over the final 28% (at least 0.75 s) so it vanishes imperceptibly into silence
        applyFadeOut(buf, (int) Math.max(SAMPLE_RATE * 0.75, n * 0.28));
        return normalizeToPcm16(buf, 0.74);
    }

    /**
     * Synthesizes a heavy, bassy, earth-shaking kinetic ground-slam waveform (mono 16-bit PCM, 44.1 kHz)
     * for hypervelocity ballistic missiles and inert reentry vehicles slamming into the earth.
     *
     * <p>Unlike an explosive detonation ({@link #synthesizeDirect}), this omits sharp high-frequency
     * detonation crack/fizz and focuses energy into a massive earth-coupled seismic sub-thud (32–95 Hz),
     * bedrock/soil fracture crunch (65–340 Hz), and a deep, smooth subterranean rumble tail that reads
     * unmistakably both standalone (dummy ballistic) and layered under a simultaneous warhead explosion.
     */
    public static short[] synthesizeKineticSlam(double energyMJ, double distBlocks, long seed) {
        double safeE = Math.max(1.0, energyMJ);
        double logE = Math.log10(safeE + 1.0);
        double dist = Math.max(0.5, distBlocks);

        double farFrac = clamp(dist / Math.max(180.0, 160.0 + 75.0 * logE), 0.0, 1.0);
        double closeFrac = clamp(1.0 - dist / 150.0, 0.0, 1.0);

        // Weighty earth-coupled attack: solid heavy thud up close (~2.5 ms) thickening to a deep distant seismic roll (~42 ms)
        double attackSec = 0.0025 + 0.040 * Math.pow(farFrac, 1.45);
        double thudDecay = clamp(0.11 + 0.045 * Math.min(5.0, logE) + 0.14 * farFrac, 0.11, 0.48);
        double crunchDecay = clamp(0.065 + 0.030 * Math.min(5.0, logE) + 0.09 * farFrac, 0.065, 0.28);
        double seismicDecay = clamp(0.38 + 0.14 * Math.min(5.0, logE) + 0.40 * farFrac, 0.38, 1.38);

        double durationSec = clamp(seismicDecay * 5.0 + 0.85, 2.8, 7.6);
        int n = (int) Math.round(durationSec * SAMPLE_RATE);

        SplittableRandom rng = new SplittableRandom(
                seed ^ Double.doubleToLongBits(Math.floor(dist)) ^ 0xB529_7A4D_68E3_1F9BL);

        double[] whiteA = new double[n];
        double[] whiteB = new double[n];
        double[] whiteC = new double[n];
        double[] turbRaw = new double[n];
        for (int i = 0; i < n; i++) {
            whiteA[i] = rng.nextDouble() * 2.0 - 1.0;
            whiteB[i] = rng.nextDouble() * 2.0 - 1.0;
            whiteC[i] = rng.nextDouble() * 2.0 - 1.0;
            turbRaw[i] = rng.nextDouble() * 2.0 - 1.0;
        }

        // Deep subterranean earth-rumble band (28..95 Hz) — heavily low-passed, zero high fizz
        double subCutoff = clamp(98.0 - 10.0 * Math.min(4.0, logE) - 22.0 * farFrac, 56.0, 102.0);
        double[] subEarth = biquadLowPass(biquadLowPass(whiteA, subCutoff, 0.74), subCutoff * 1.12, 0.72);
        normalizeRmsInPlace(subEarth, 1.0);

        // Chest-thumping kinetic mass impact body (48..195 Hz)
        double bodyHigh = clamp(195.0 - 20.0 * Math.min(4.0, logE) - 55.0 * farFrac, 105.0, 200.0);
        double[] bodyThump = biquadHighPass(biquadLowPass(whiteB, bodyHigh, 0.72), 42.0, 0.707);
        normalizeRmsInPlace(bodyThump, 1.0);

        // Rock & soil fracture crunch (90..580 Hz, prominent up close, fades softly with distance)
        double crunchHigh = clamp(580.0 - 340.0 * farFrac, 180.0, 600.0);
        double[] rockCrunch = biquadHighPass(biquadLowPass(whiteC, crunchHigh, 0.70), 88.0, 0.707);
        normalizeRmsInPlace(rockCrunch, 1.0);

        // Slow geological rolling modulation (~2.0..2.8 Hz, ±10%)
        double[] turb = biquadLowPass(biquadLowPass(turbRaw, 2.6 - 0.8 * farFrac, 0.707), 3.0, 0.707);
        normalizeRmsInPlace(turb, 1.0);

        // Scattered earth/stone ejecta clods near impact (darker than explosive shrapnel!)
        double[] clods = new double[n];
        double clodGain = closeFrac > 0.08 ? (0.32 * closeFrac * closeFrac) : 0.0;
        if (clodGain > 0.005) {
            int hits = (int) clamp(12 + 4 * logE, 12, 32);
            double spanSec = clamp(0.28 + 0.09 * logE, 0.28, 0.75);
            for (int p = 0; p < hits; p++) {
                double tHit = 0.025 + Math.pow(rng.nextDouble(), 1.3) * spanSec;
                int start = (int) (tHit * SAMPLE_RATE);
                double amp = (0.35 + 0.65 * rng.nextDouble()) * (1.0 - tHit / (spanSec + 0.14));
                int len = (int) ((0.008 + 0.018 * rng.nextDouble()) * SAMPLE_RATE);
                for (int j = 0; j < len && start + j < n; j++) {
                    double e = Math.exp(-j / (len * 0.30));
                    clods[start + j] += (rng.nextDouble() * 2.0 - 1.0) * amp * e;
                }
            }
            clods = biquadLowPass(clods, 420.0, 0.707);
        }

        // Single heavily-damped earth-wave half-cycle / Rayleigh thump (~54 Hz dropping rapidly to 30 Hz,
        // decays within ~140 ms so it feels like massive solid ground compression, NOT a tonal synth drum!)
        double rayleighPhase = 0.0;
        double rayleighDecay = clamp(0.085 + 0.028 * Math.min(4.0, logE) + 0.045 * farFrac, 0.085, 0.24);
        double rayleighGain = clamp(1.15 + 0.14 * Math.min(4.0, logE) + 0.22 * farFrac, 1.15, 1.85);
        double subGain = clamp(1.10 + 0.12 * Math.min(4.0, logE) + 0.28 * farFrac, 1.10, 1.75);
        double bodyGain = clamp(0.95 + 0.08 * Math.min(4.0, logE) + 0.12 * farFrac, 0.95, 1.38);
        double crunchGain = 0.72 * (0.18 + 0.82 * closeFrac);

        double drive = 1.18 + 0.32 * closeFrac;
        double invTanhDrive = 1.0 / Math.tanh(drive);

        double[] buf = new double[n];
        for (int i = 0; i < n; i++) {
            double t = (double) i / SAMPLE_RATE;
            double a = attackSec < 1e-4 ? 1.0 : Math.min(1.0, t / attackSec);
            double smoothAttack = a * a * (3.0 - 2.0 * a);
            double billow = clamp(1.0 + 0.09 * turb[i], 0.88, 1.12);

            // Rapidly falling seismic ground-wave impulse (zero sustained pitch!)
            double instFreq = 30.0 + 28.0 * Math.exp(-t / 0.045);
            rayleighPhase += 2.0 * Math.PI * instFreq / SAMPLE_RATE;
            double seismicPulse = rayleighGain * Math.sin(rayleighPhase) * Math.exp(-t / rayleighDecay);

            double body = bodyGain * bodyThump[i] * Math.exp(-t / thudDecay) * billow;
            double sub = subGain * subEarth[i] * Math.exp(-t / seismicDecay) * (0.90 + 0.10 * billow);
            double crunch = crunchGain * rockCrunch[i] * Math.exp(-t / crunchDecay);

            double raw = smoothAttack * (seismicPulse + body + sub + crunch) + clods[i] * clodGain;
            buf[i] = Math.tanh(raw * drive) * invTanhDrive;
        }

        // Darker ceiling than an explosion so even at close range it sounds like solid earth-shattering mass, not TNT
        double maxKineticCutoff = Math.min(AcousticPhysics.atmosphericCutoffHz(dist), 880.0 - 520.0 * farFrac);
        buf = biquadLowPass(buf, Math.max(AcousticPhysics.MIN_CUTOFF_HZ, maxKineticCutoff), 0.707);
        if (dist > 110.0) {
            buf = biquadLowPass(buf, Math.max(AcousticPhysics.MIN_CUTOFF_HZ, maxKineticCutoff * 1.15), 0.707);
        }

        // Speaker-safe 28 Hz high-pass preserves chest-shaking sub-bass while preventing speaker bottom-out
        buf = biquadHighPass(buf, 28.0, 0.707);

        // Smooth continuous geological fade-out into silence
        applyFadeOut(buf, (int) Math.max(SAMPLE_RATE * 0.80, n * 0.30));
        return normalizeToPcm16(buf, 0.78);
    }

    /**
     * Synthesizes a purely unpitched, softened, darkened, diffused slap-back reflection pulse for
     * spatialized mountain/cliff/canyon echoes (rolls like real distant thunder, zero synth tone).
     */
    public static short[] synthesizeReflection(
            double energyMJ, double totalPathBlocks, double lowPassCutoffHz, long seed) {
        double safeE = Math.max(0.05, energyMJ);
        double logE = Math.log10(Math.max(0.1, safeE) + 1.0);
        double path = Math.max(30.0, totalPathBlocks);
        double cutoff = clamp(lowPassCutoffHz, AcousticPhysics.MIN_CUTOFF_HZ, 4_500.0);

        // Soft diffused attack (35..95 ms) so echoes swell off terrain ridges instead of clicking
        double attackSec = clamp(0.035 + 0.000045 * path, 0.035, 0.095);
        double bodyDecay = clamp(0.28 + 0.11 * logE + Math.min(0.45, path * 0.0004), 0.28, 1.05);

        // Rolling echo pulse duration: always >= 5.2x bodyDecay + tap span so it fades naturally into silence
        double durationSec = clamp(bodyDecay * 5.2 + 0.65, 2.2, 6.4);
        int n = (int) Math.round(durationSec * SAMPLE_RATE);

        SplittableRandom rng = new SplittableRandom(
                seed ^ Double.doubleToLongBits(Math.floor(path)) ^ 0xD1B5_4A32_D192_ED03L);

        double[] noiseA = new double[n];
        double[] noiseB = new double[n];
        double[] turbRaw = new double[n];
        for (int i = 0; i < n; i++) {
            noiseA[i] = rng.nextDouble() * 2.0 - 1.0;
            noiseB[i] = rng.nextDouble() * 2.0 - 1.0;
            turbRaw[i] = rng.nextDouble() * 2.0 - 1.0;
        }
        double[] warmNoise = biquadLowPass(noiseA, Math.min(cutoff * 1.1, 1_050.0), 0.70);
        normalizeRmsInPlace(warmNoise, 1.0);
        double[] deepNoise = biquadLowPass(biquadLowPass(noiseB, Math.min(cutoff * 0.55, 175.0), 0.75), 200.0, 0.75);
        normalizeRmsInPlace(deepNoise, 1.0);
        double[] turb = biquadLowPass(biquadLowPass(turbRaw, 2.4, 0.707), 3.0, 0.707);
        normalizeRmsInPlace(turb, 1.0);

        // Multi-micro-tap diffusion simulating rough rock/tree ridge scatter
        double[] tapOffsets = { 0.0, 0.045, 0.112, 0.210 };
        double[] tapWeights = { 1.0, 0.58, 0.36, 0.22 };

        double[] buf = new double[n];
        for (int i = 0; i < n; i++) {
            double t = (double) i / SAMPLE_RATE;
            double billow = clamp(1.0 + 0.10 * turb[i], 0.86, 1.14);

            double env = 0.0;
            for (int k = 0; k < tapOffsets.length; k++) {
                double dt = t - tapOffsets[k];
                if (dt <= 0.0) {
                    continue;
                }
                double a = Math.min(1.0, dt / attackSec);
                double smoothA = a * a * (3.0 - 2.0 * a);
                env += tapWeights[k] * smoothA * Math.exp(-dt / bodyDecay);
            }

            double body = (0.62 * warmNoise[i] + 0.68 * deepNoise[i]) * billow;
            buf[i] = env * body;
        }

        // Strict 24 dB/oct low-pass at the reflection cutoff frequency + 28 Hz high-pass for clean bass
        buf = biquadLowPass(buf, cutoff, 0.707);
        buf = biquadLowPass(buf, Math.max(AcousticPhysics.MIN_CUTOFF_HZ, cutoff * 1.10), 0.707);
        buf = biquadHighPass(buf, 28.0, 0.707);

        // Long gentle fade-out over final 30% (>= 0.75 s) for a seamless vanish into silence
        applyFadeOut(buf, (int) Math.max(SAMPLE_RATE * 0.75, n * 0.30));
        return normalizeToPcm16(buf, 0.64);
    }

    /**
     * Computes high-frequency energy ratio via first-order difference energy (useful for spectral
     * diagnostics &amp; unit tests).
     */
    public static double spectralBrightnessMetric(short[] pcm) {
        if (pcm == null || pcm.length < 2) {
            return 0.0;
        }
        double totalSq = 0.0;
        double diffSq = 0.0;
        for (int i = 1; i < pcm.length; i++) {
            double x = pcm[i] / 32768.0;
            double dx = (pcm[i] - pcm[i - 1]) / 32768.0;
            totalSq += x * x;
            diffSq += dx * dx;
        }
        return totalSq <= 1e-12 ? 0.0 : Math.sqrt(diffSq / totalSq);
    }

    private static void normalizeRmsInPlace(double[] buf, double targetRms) {
        double sumSq = 0.0;
        for (double v : buf) {
            sumSq += v * v;
        }
        double rms = Math.sqrt(sumSq / Math.max(1, buf.length));
        if (rms > 1e-9) {
            double scale = targetRms / rms;
            for (int i = 0; i < buf.length; i++) {
                buf[i] *= scale;
            }
        }
    }

    /** Standard RBJ Audio EQ Cookbook 2nd-order Butterworth/biquad low-pass filter. */
    private static double[] biquadLowPass(double[] in, double cutoffHz, double q) {
        double fc = clamp(cutoffHz, 20.0, SAMPLE_RATE * 0.45);
        double w0 = 2.0 * Math.PI * fc / SAMPLE_RATE;
        double cosW0 = Math.cos(w0);
        double sinW0 = Math.sin(w0);
        double alpha = sinW0 / (2.0 * Math.max(0.2, q));

        double b0 = (1.0 - cosW0) * 0.5;
        double b1 = 1.0 - cosW0;
        double b2 = (1.0 - cosW0) * 0.5;
        double a0 = 1.0 + alpha;
        double a1 = -2.0 * cosW0;
        double a2 = 1.0 - alpha;

        double nb0 = b0 / a0, nb1 = b1 / a0, nb2 = b2 / a0;
        double na1 = a1 / a0, na2 = a2 / a0;

        double[] out = new double[in.length];
        double x1 = 0.0, x2 = 0.0, y1 = 0.0, y2 = 0.0;
        for (int i = 0; i < in.length; i++) {
            double x0 = in[i];
            double y0 = nb0 * x0 + nb1 * x1 + nb2 * x2 - na1 * y1 - na2 * y2;
            out[i] = y0;
            x2 = x1;
            x1 = x0;
            y2 = y1;
            y1 = y0;
        }
        return out;
    }

    /** Standard RBJ Audio EQ Cookbook 2nd-order Butterworth/biquad high-pass filter. */
    private static double[] biquadHighPass(double[] in, double cutoffHz, double q) {
        double fc = clamp(cutoffHz, 10.0, SAMPLE_RATE * 0.45);
        double w0 = 2.0 * Math.PI * fc / SAMPLE_RATE;
        double cosW0 = Math.cos(w0);
        double sinW0 = Math.sin(w0);
        double alpha = sinW0 / (2.0 * Math.max(0.2, q));

        double b0 = (1.0 + cosW0) * 0.5;
        double b1 = -(1.0 + cosW0);
        double b2 = (1.0 + cosW0) * 0.5;
        double a0 = 1.0 + alpha;
        double a1 = -2.0 * cosW0;
        double a2 = 1.0 - alpha;

        double nb0 = b0 / a0, nb1 = b1 / a0, nb2 = b2 / a0;
        double na1 = a1 / a0, na2 = a2 / a0;

        double[] out = new double[in.length];
        double x1 = 0.0, x2 = 0.0, y1 = 0.0, y2 = 0.0;
        for (int i = 0; i < in.length; i++) {
            double x0 = in[i];
            double y0 = nb0 * x0 + nb1 * x1 + nb2 * x2 - na1 * y1 - na2 * y2;
            out[i] = y0;
            x2 = x1;
            x1 = x0;
            y2 = y1;
            y1 = y0;
        }
        return out;
    }

    private static void applyFadeOut(double[] buf, int fadeSamples) {
        int fade = Math.max(1, Math.min(fadeSamples, buf.length));
        int start = buf.length - fade;
        for (int i = 0; i < fade; i++) {
            double t = (double) i / fade;
            // Raised-cosine fade-out for zero DC click
            double w = 0.5 * (1.0 + Math.cos(Math.PI * t));
            buf[start + i] *= w;
        }
    }

    private static short[] normalizeToPcm16(double[] buf, double targetPeak) {
        double maxAbs = 0.0;
        for (double v : buf) {
            double a = Math.abs(v);
            if (a > maxAbs) {
                maxAbs = a;
            }
        }
        double scale = maxAbs > 1e-6 ? (targetPeak / maxAbs) : 0.0;
        short[] pcm = new short[buf.length];
        for (int i = 0; i < buf.length; i++) {
            double s = clamp(buf[i] * scale, -1.0, 1.0);
            pcm[i] = (short) Math.round(s * 32767.0);
        }
        return pcm;
    }

    private static double clamp(double v, double lo, double hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
