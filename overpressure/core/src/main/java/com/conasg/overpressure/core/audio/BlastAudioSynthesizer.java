package com.conasg.overpressure.core.audio;

import com.conasg.overpressure.core.physics.BlastPhysics;
import com.conasg.overpressure.core.sim.FuelAirField;
import com.conasg.overpressure.core.spec.BlastProfile;
import com.conasg.overpressure.core.spec.BlastSpec;

import java.util.SplittableRandom;

/**
 * Pure-Java physically grounded procedural explosion audio synthesizer.
 *
 * <p>Generates bespoke mono 44.1 kHz 16-bit PCM waveforms directly from a detonation's physical
 * parameters ({@link BlastSpec}: yield, profile, burst geometry, seed) and observer distance:
 * <ul>
 *   <li><b>Close range:</b> razor-sharp supersonic Friedlander N-wave shock crack (&lt;1 ms rise),
 *       violent saturated broadband blast roar, and near-field debris/shrapnel crackle.</li>
 *   <li><b>Mid-to-far range:</b> realistic nonlinear shock-thickening plus cascaded Stokes–Kirchhoff
 *       atmospheric low-pass filtering strip high-frequency snap, leaving a deep, visceral,
 *       thudding low-frequency boom whose duration and sub-bass weight scale with {@code W^(1/3)}.</li>
 *   <li><b>Profile character:</b> distinct signatures for HE, frag bomblet, thermobaric fuel-air,
 *       bunker buster, napalm canister whoomph, magnesium thermite airburst, underground seismic thump,
 *       high-altitude EMP, and multi-second tactical nuclear blasts.</li>
 * </ul>
 */
public final class BlastAudioSynthesizer {

    public static final int SAMPLE_RATE = 44_100;

    private BlastAudioSynthesizer() {}

    /**
     * Synthesizes a mono 16-bit signed PCM waveform for {@code spec} heard at {@code distBlocks},
     * using moderate rolling-hills terrain relief ({@code 0.45}) for outdoor landscape echoes.
     */
    public static short[] synthesizeMono16(
            BlastSpec spec, double distBlocks, boolean containedUnderground, boolean highAltEmp) {
        return synthesizeMono16(spec, distBlocks, containedUnderground, highAltEmp, 0.45);
    }

    /**
     * Synthesizes a mono 16-bit signed PCM waveform for {@code spec} heard at {@code distBlocks}.
     * Output is normalized cleanly for 3D positional playback (headroom ~ -1.2 dB peak).
     *
     * @param terrainRelief normalized outdoor relief around blast &amp; listener ({@code 0.0} = flat
     *                      plains/ocean, {@code 1.0} = mountains, cliffs, canyons, or tall buildings)
     */
    public static short[] synthesizeMono16(
            BlastSpec spec,
            double distBlocks,
            boolean containedUnderground,
            boolean highAltEmp,
            double terrainRelief) {

        double wKg = Math.max(0.05, spec.tntEquivalentKg());
        double cbrtW = Math.cbrt(wKg);
        double logW = Math.log1p(wKg);
        double dist = Math.max(0.5, distBlocks);
        double relief = Math.max(0.0, Math.min(1.0, terrainRelief));

        BlastProfile profile = spec.profile();
        BlastProfile.FieldType fieldType = profile.fieldType();
        boolean isNuclear = profile.doubleFlash();
        boolean isNapalm = fieldType == BlastProfile.FieldType.NAPALM_FIRE;
        boolean isThermite = fieldType == BlastProfile.FieldType.THERMITE;
        boolean thermiteRain = isThermite && com.conasg.overpressure.core.sim.IncendiaryPlanner.rains(spec);
        boolean isThermobaric = "thermobaric".equals(profile.id());
        boolean isBomblet = "frag_bomblet".equals(profile.id());

        // Distance factor [0 = point blank, 1 = very far]
        double farFrac = Math.min(1.0, dist / Math.max(160.0, 140.0 + 48.0 * logW));
        double closeFrac = Math.max(0.0, 1.0 - dist / 140.0);

        // Duration scales naturally with cube-root yield (Hopkinson-Cranz positive phase) + landscape echo room
        double echoRoomSec = containedUnderground
                ? 0.0
                : (isBomblet ? (0.45 + 0.55 * farFrac)
                : (1.15 + 1.35 * (0.35 + 0.65 * relief) * (0.40 + 0.60 * farFrac)));
        double baseDur;
        if (isNuclear) {
            baseDur = 5.4 + Math.min(2.2, dist * 0.003 + 0.9 * relief);
        } else if (highAltEmp) {
            baseDur = 3.0 + Math.min(1.8, dist * 0.0025 + 0.6 * relief);
        } else if (containedUnderground) {
            baseDur = 1.8 + Math.min(1.8, 0.25 * logW);
        } else if (isNapalm) {
            baseDur = 2.4 + Math.min(1.4, 0.16 * logW) + echoRoomSec * 0.55;
        } else if (isThermite) {
            baseDur = 1.8 + Math.min(0.9, 0.10 * logW) + echoRoomSec * 0.55;
        } else {
            baseDur = 0.85 + 0.34 * Math.pow(cbrtW, 0.65) + Math.min(1.1, dist * 0.0028) + echoRoomSec;
        }
        double durationSec = Math.max(0.95, Math.min(7.8, baseDur));
        int n = (int) Math.round(durationSec * SAMPLE_RATE);

        double[] buf = new double[n];
        SplittableRandom rng = new SplittableRandom(spec.seed() ^ Double.doubleToLongBits(Math.floor(dist)) ^ 0x9E37_79B9L);

        // Shock-front rise time thickens with distance (0.4 ms violent crack close -> 28-65 ms thud far)
        double attackSec = isNapalm
                ? (0.045 + 0.035 * farFrac)
                : (containedUnderground ? 0.035 : (0.0004 + 0.042 * Math.pow(farFrac, 1.45) * (0.7 + 0.3 * Math.min(2.5, cbrtW / 4.0))));

        // Fundamental sub-bass punch frequency drops with yield (bomblet ~115 Hz -> HE ~55 Hz -> Nuke ~28 Hz)
        double subFreqStart = isNuclear ? 52.0
                : (isBomblet ? 165.0
                : (isThermobaric ? 92.0 : Math.max(46.0, 135.0 / Math.pow(cbrtW, 0.28))));
        double subFreqEnd = Math.max(22.0, subFreqStart * (isNuclear ? 0.48 : 0.42));

        // Positive-phase & roar decay times scale with W^(1/3)
        double crackDecay = isBomblet ? 0.038 : (isNuclear ? 0.32 : (0.045 + 0.025 * Math.min(6.0, cbrtW)));
        double roarDecay = isNuclear ? 1.85 : (isNapalm ? 0.85 : (0.16 + 0.14 * Math.pow(cbrtW, 0.62) + 0.25 * farFrac));
        double subDecay = isNuclear ? 1.55 : (isThermobaric ? 0.58 : (0.14 + 0.11 * Math.pow(cbrtW, 0.60) + 0.22 * farFrac));

        // Layer weights tuned by profile & distance
        double crackGain = isNapalm ? 0.08 : (containedUnderground ? 0.05 : (isThermite ? 1.15 : (1.15 * (0.30 + 0.70 * closeFrac))));
        double roarGain = isNapalm ? 0.95 : (isThermobaric ? 1.10 : (isNuclear ? 1.25 : 0.95));
        double subGain = isThermite ? 0.22 : (isNapalm ? 0.45 : (isThermobaric ? 1.20 : (isNuclear ? 1.45 : (0.68 + 0.10 * logW))));
        double debrisGain = (!containedUnderground && !highAltEmp && !isNapalm && dist < 135.0)
                ? (0.42 * closeFrac * closeFrac * (isBomblet ? 1.15 : (thermiteRain ? 1.4 : 0.9)))
                : 0.0;

        // Pre-shape two noise streams: warm low-mid blast roar & crisp turbulent rush
        double[] rawNoise = new double[n];
        double[] crispNoise = new double[n];
        for (int i = 0; i < n; i++) {
            rawNoise[i] = rng.nextDouble() * 2.0 - 1.0;
            crispNoise[i] = rng.nextDouble() * 2.0 - 1.0;
        }
        // Pink-ish warm blast body filter on rawNoise
        double[] bodyNoise = biquadLowPass(rawNoise, isNuclear ? 420.0 : (isBomblet ? 1800.0 : 950.0), 0.72);
        double[] subNoise = biquadLowPass(rawNoise, isNuclear ? 95.0 : 165.0, 0.80);

        // Pre-generate stochastic debris / shrapnel micro-impacts near the blast
        double[] debris = new double[n];
        if (debrisGain > 0.005) {
            int pops = thermiteRain ? 42 : (int) Math.min(55, 14 + 5 * logW);
            double spanSec = thermiteRain ? 1.1 : Math.min(0.85, 0.25 + 0.08 * logW);
            for (int p = 0; p < pops; p++) {
                double tPop = 0.03 + Math.pow(rng.nextDouble(), 1.35) * spanSec;
                int start = (int) (tPop * SAMPLE_RATE);
                double amp = (0.35 + 0.65 * rng.nextDouble()) * (1.0 - tPop / (spanSec + 0.1));
                int len = (int) ((0.003 + 0.012 * rng.nextDouble()) * SAMPLE_RATE);
                for (int j = 0; j < len && start + j < n; j++) {
                    double env = Math.exp(-j / (len * 0.28));
                    debris[start + j] += (rng.nextDouble() * 2.0 - 1.0) * amp * env;
                }
            }
        }

        // Synthesize main detonation waveform
        double subPhase = 0.0;
        double subPhase2 = 0.0;
        double secondWaveDelay = isNuclear ? (0.14 + 0.06 * farFrac) : -1.0;
        for (int i = 0; i < n; i++) {
            double t = (double) i / SAMPLE_RATE;

            // Smooth attack ramp (prevents artificial sample-0 click when far away, razor-sharp when close)
            double attackEnv = attackSec < 1e-4 ? 1.0 : Math.min(1.0, t / attackSec);
            double smoothAttack = attackEnv * attackEnv * (3.0 - 2.0 * attackEnv);

            // 1. Friedlander supersonic shock front: sharp N-wave impulse + snapped high-energy transient
            double shockEnv = smoothAttack * Math.exp(-t / crackDecay);
            double friedlander = (1.0 - t / Math.max(0.012, crackDecay * 0.9)) * shockEnv;
            double shockCrack = (friedlander * 0.72 + crispNoise[i] * shockEnv * 1.15) * crackGain;

            // 2. Yield-scaled pitch-dropping sub-bass boom (gives chesty thud up close AND deep thump far away)
            double freqT = Math.exp(-t / Math.max(0.08, subDecay * 0.65));
            double fInst = subFreqEnd + (subFreqStart - subFreqEnd) * freqT;
            subPhase += 2.0 * Math.PI * fInst / SAMPLE_RATE;
            subPhase2 += 2.0 * Math.PI * (fInst * 0.52) / SAMPLE_RATE;
            double subEnv = smoothAttack * Math.exp(-t / subDecay);
            double subBoom = (Math.sin(subPhase) * 0.62 + Math.sin(subPhase2) * 0.38 + subNoise[i] * 0.95) * subEnv * subGain;

            // 3. Turbulent broadband blast & fireball roar
            double roarAttack = Math.min(1.0, t / Math.max(0.008, attackSec * 1.6));
            double roarEnv = roarAttack * Math.exp(-t / roarDecay);
            double roar = (bodyNoise[i] * 1.25 + crispNoise[i] * (0.45 * closeFrac + 0.10)) * roarEnv * roarGain;

            // 4. Optional secondary reflected / nuclear Mach-stem surge
            double surge2 = 0.0;
            if (secondWaveDelay > 0.0 && t > secondWaveDelay) {
                double t2 = t - secondWaveDelay;
                double e2 = Math.min(1.0, t2 / 0.045) * Math.exp(-t2 / (roarDecay * 1.15));
                surge2 = (bodyNoise[i] * 0.95 + subNoise[i] * 1.10) * e2 * 0.72;
            }

            // 5. Combine + nonlinear shockwave saturation (close blasts clip violently & punchily!)
            double raw = shockCrack + subBoom + roar + surge2 + debris[i] * debrisGain;
            double drive = 1.0 + 1.45 * closeFrac + (isNuclear ? 0.75 : 0.0);
            buf[i] = Math.tanh(raw * drive) / Math.tanh(drive);
        }

        // 6. Stokes–Kirchhoff atmospheric low-pass filtering (cascaded 2-pole Butterworths)
        //    Close (<20 b): wide open ~12 kHz (violent & sharp); 180 b: ~1000 Hz (heavy boom); 400 b: ~350 Hz (deep thud)
        double cutoffHz;
        if (containedUnderground) {
            cutoffHz = 165.0;
        } else if (highAltEmp) {
            cutoffHz = Math.max(280.0, 4200.0 / (1.0 + Math.pow(dist / 90.0, 1.3)));
        } else {
            double airScale = 28.0 + 6.0 * Math.min(6.0, cbrtW);
            cutoffHz = Math.max(155.0, 14_500.0 / (1.0 + Math.pow(dist / airScale, 1.42)));
        }
        buf = biquadLowPass(buf, cutoffHz, 0.707);
        if (dist > 45.0 || containedUnderground) {
            // Second pass steepens atmospheric treble rolloff cleanly to 24 dB/oct in the mid/far field
            buf = biquadLowPass(buf, cutoffHz * 1.15, 0.707);
        }

        // 7. High-pass at 24 Hz to remove sub-audible DC drift so speakers/OpenAL stay clean and punchy
        buf = biquadHighPass(buf, 24.0, 0.707);

        // 8. Multi-stage diffused rolling landscape echoes & valley slap-back:
        //    Sound Physics Remastered only clones terrain within ~64 blocks of the listener, so outdoor
        //    distant blasts need genuine multi-second hill/ridge/horizon rolling echoes right in the waveform.
        if (!containedUnderground) {
            double echoScale = (0.30 + 0.68 * relief)
                    * (0.65 + 0.45 * farFrac)
                    * (isBomblet ? 0.48 : (isNuclear ? 1.25 : 1.0));
            double timeStretch = (0.76 + 0.42 * farFrac) * (0.88 + 0.18 * Math.min(2.2, cbrtW / 3.0));

            double[] baseDelaysSec = {0.24, 0.48, 0.80, 1.18, 1.65, 2.20, 2.85};
            double[] tapWeights = {0.46, 0.40, 0.35, 0.29, 0.23, 0.17, 0.12};
            int[] smearOffsets = {0, (int) (SAMPLE_RATE * 0.042), (int) (SAMPLE_RATE * 0.105)};
            double[] smearWeights = {0.55, 0.30, 0.15};

            double[] earlyEcho = new double[n];
            double[] lateEcho = new double[n];
            for (int tIdx = 0; tIdx < baseDelaysSec.length; tIdx++) {
                double jitter = 0.87 + 0.26 * rng.nextDouble();
                int dBase = (int) Math.round(SAMPLE_RATE * baseDelaysSec[tIdx] * timeStretch * jitter);
                if (dBase >= n) {
                    continue;
                }
                double[] target = tIdx < 3 ? earlyEcho : lateEcho;
                double tapGain = tapWeights[tIdx] * echoScale;
                for (int sIdx = 0; sIdx < smearOffsets.length; sIdx++) {
                    int dSamp = dBase + smearOffsets[sIdx];
                    if (dSamp >= n) {
                        continue;
                    }
                    double g = tapGain * smearWeights[sIdx];
                    for (int i = dSamp; i < n; i++) {
                        target[i] += buf[i - dSamp] * g;
                    }
                }
            }
            // Progressively darken early vs late reflections like real air absorption across valleys & ridges
            earlyEcho = biquadLowPass(earlyEcho, Math.min(cutoffHz * 0.85, 820.0), 0.707);
            lateEcho = biquadLowPass(lateEcho, Math.min(cutoffHz * 0.65, 380.0), 0.707);
            for (int i = 0; i < n; i++) {
                buf[i] += earlyEcho[i] + lateEcho[i];
            }
        }

        // 9. Smooth fade-out at buffer tail (last 8% of clip) so OpenAL stops with zero click
        int fadeSamples = Math.max(256, (int) (n * 0.08));
        for (int i = 0; i < fadeSamples; i++) {
            int idx = n - 1 - i;
            double w = (double) i / fadeSamples;
            buf[idx] *= w * w;
        }

        // 10. Peak normalize cleanly to -3.6 dB (0.66) for comfortable headroom without blasting speakers
        double peak = 1e-9;
        for (double v : buf) {
            double a = Math.abs(v);
            if (a > peak) {
                peak = a;
            }
        }
        double norm = 0.66 / peak;
        short[] pcm = new short[n];
        for (int i = 0; i < n; i++) {
            int q = (int) Math.round(buf[i] * norm * 32767.0);
            pcm[i] = (short) Math.max(-32767, Math.min(32767, q));
        }
        return pcm;
    }

    /**
     * Synthesizes a thermobaric warhead bursting open: a sharp crack of the casing, then fuel rushing out
     * under pressure in a building hiss and whoosh that dies as the mist ignites.
     */
    public static short[] synthesizeFuelRelease(double distBlocks, long seed) {
        double dist = Math.max(0.5, distBlocks);
        double ignite = FuelAirField.IGNITION_DELAY_SEC;
        int n = (int) Math.round((ignite + 0.45) * SAMPLE_RATE);
        SplittableRandom rng = new SplittableRandom(seed ^ 0x5F0E_1A1AL);
        double[] noise = new double[n];
        for (int i = 0; i < n; i++) {
            noise[i] = rng.nextDouble() * 2.0 - 1.0;
        }
        double[] hiss = biquadHighPass(noise, 1_600.0, 0.707);
        double[] rush = biquadLowPass(noise, 520.0, 0.9);
        double[] buf = new double[n];
        double thumpPhase = 0.0;
        for (int i = 0; i < n; i++) {
            double t = (double) i / SAMPLE_RATE;
            double onset = Math.min(1.0, t / 0.0015);
            thumpPhase += 2.0 * Math.PI * (70.0 + 170.0 * Math.exp(-t / 0.045)) / SAMPLE_RATE;
            double crack = onset * (noise[i] * 1.1 * Math.exp(-t / 0.016)
                    + Math.sin(thumpPhase) * 0.95 * Math.exp(-t / 0.085)
                    + (Math.sin(2.0 * Math.PI * 655.0 * t) + 0.6 * Math.sin(2.0 * Math.PI * 1_045.0 * t)) * 0.20 * Math.exp(-t / 0.06));
            double swell = Math.min(1.0, t / 0.05) * (0.60 + 0.40 * Math.min(1.0, t / ignite));
            double spent = t > ignite ? Math.exp(-(t - ignite) / 0.09) : 1.0;
            // Sputtering keeps the jet from sounding like plain static
            double flutter = 0.86 + 0.14 * Math.sin(2.0 * Math.PI * (23.0 * t + 6.0 * t * t));
            buf[i] = Math.tanh(crack * 1.3 + (hiss[i] * 0.40 + rush[i] * 2.1 * swell) * swell * flutter * spent);
        }
        buf = biquadLowPass(buf, Math.max(420.0, 14_500.0 / (1.0 + Math.pow(dist / 55.0, 1.3))), 0.707);
        buf = biquadHighPass(buf, 30.0, 0.707);
        double peak = 1e-9;
        for (double v : buf) {
            peak = Math.max(peak, Math.abs(v));
        }
        int fade = (int) (0.12 * SAMPLE_RATE);
        short[] pcm = new short[n];
        for (int i = 0; i < n; i++) {
            double tail = Math.min(1.0, (double) (n - 1 - i) / fade);
            pcm[i] = (short) Math.round(buf[i] / peak * 0.66 * tail * 32767.0);
        }
        return pcm;
    }

    /** Computes the recommended audible reach (in blocks) for {@code spec}. */
    public static double audibleRangeBlocks(BlastSpec spec, boolean highAltEmp) {
        double visualRange = BlastPhysics.characteristicRadii(spec).visualRange();
        if (highAltEmp) {
            return Math.max(240.0, visualRange);
        }
        return Math.max(240.0, Math.min(visualRange, 210.0 + 115.0 * Math.log1p(spec.tntEquivalentKg())));
    }

    private static double[] biquadLowPass(double[] in, double fc, double q) {
        double f = Math.max(20.0, Math.min(SAMPLE_RATE * 0.45, fc));
        double w0 = 2.0 * Math.PI * f / SAMPLE_RATE;
        double cos = Math.cos(w0);
        double sin = Math.sin(w0);
        double alpha = sin / (2.0 * q);
        double a0 = 1.0 + alpha;
        double b0 = ((1.0 - cos) * 0.5) / a0;
        double b1 = (1.0 - cos) / a0;
        double b2 = b0;
        double a1 = (-2.0 * cos) / a0;
        double a2 = (1.0 - alpha) / a0;
        return applyBiquad(in, b0, b1, b2, a1, a2);
    }

    private static double[] biquadHighPass(double[] in, double fc, double q) {
        double f = Math.max(10.0, Math.min(SAMPLE_RATE * 0.45, fc));
        double w0 = 2.0 * Math.PI * f / SAMPLE_RATE;
        double cos = Math.cos(w0);
        double sin = Math.sin(w0);
        double alpha = sin / (2.0 * q);
        double a0 = 1.0 + alpha;
        double b0 = ((1.0 + cos) * 0.5) / a0;
        double b1 = -(1.0 + cos) / a0;
        double b2 = b0;
        double a1 = (-2.0 * cos) / a0;
        double a2 = (1.0 - alpha) / a0;
        return applyBiquad(in, b0, b1, b2, a1, a2);
    }

    private static double[] applyBiquad(double[] in, double b0, double b1, double b2, double a1, double a2) {
        double[] out = new double[in.length];
        double x1 = 0.0, x2 = 0.0, y1 = 0.0, y2 = 0.0;
        for (int i = 0; i < in.length; i++) {
            double x0 = in[i];
            double y0 = b0 * x0 + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2;
            out[i] = y0;
            x2 = x1;
            x1 = x0;
            y2 = y1;
            y1 = y0;
        }
        return out;
    }
}
