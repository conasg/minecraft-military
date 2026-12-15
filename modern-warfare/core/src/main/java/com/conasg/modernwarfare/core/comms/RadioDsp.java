package com.conasg.modernwarfare.core.comms;

import java.util.Arrays;

/**
 * Pure-Java 48 kHz mono 16-bit PCM tactical military radio DSP engine:
 * <ul>
 *   <li>300 Hz – 3,000 Hz cascaded 2nd-order Butterworth bandpass filter</li>
 *   <li>Analog/intercom {@code tanh} soft-clipping dynamic compression</li>
 *   <li>Physical SNR degradation: band-limited speaker static, multipath flutter,
 *       20–60 ms squelch micro-dropouts, and subtle low-SNR digital grit</li>
 *   <li>Distinctive swept EW barrage-jamming tone when {@code jamDominated} is active</li>
 *   <li>Squelch gate cutoff below {@link RfAttenuation#SQUELCH_CUTOFF} + PTT click / squelch tail</li>
 * </ul>
 */
public final class RadioDsp {

    public static final int DEFAULT_SAMPLE_RATE = 48_000;

    private RadioDsp() {
    }

    /** Stateful per-speaker audio chain so consecutive 20 ms voice frames process click-free. */
    public static final class Session {
        private final int sampleRate;
        private final Biquad voiceHp;
        private final Biquad voiceLp;
        private final Biquad noiseHp;
        private final Biquad noiseLp;

        private long rngState;
        private double flutterPhase;
        private double jamPhase;
        private int dropoutSamples;
        private int quantHoldCounter;
        private double quantHeldSample;
        private boolean squelchOpen;

        public Session() {
            this(DEFAULT_SAMPLE_RATE, 0x9E3779B97F4A7C15L);
        }

        public Session(int sampleRate, long seed) {
            this.sampleRate = Math.max(8_000, sampleRate);
            this.voiceHp = Biquad.highPass(this.sampleRate, 320.0, 0.7071);
            this.voiceLp = Biquad.lowPass(this.sampleRate, 2900.0, 0.7071);
            this.noiseHp = Biquad.highPass(this.sampleRate, 380.0, 0.7071);
            this.noiseLp = Biquad.lowPass(this.sampleRate, 3200.0, 0.7071);
            this.rngState = seed == 0L ? 0x517CC1B727220A95L : seed;
        }

        /**
         * Processes one mono 16-bit PCM frame in place.
         *
         * @param pcm          signed 16-bit mono samples (e.g. 960 samples = 20 ms @ 48 kHz)
         * @param snr          link signal-to-noise ratio in {@code [0, 1]}
         * @param jamDominated true if enemy EW jamming is the primary interference source
         */
        public void processFrame(short[] pcm, double snr, boolean jamDominated) {
            if (pcm == null || pcm.length == 0) {
                return;
            }
            double q = Math.max(0.0, Math.min(1.0, snr));
            if (q < RfAttenuation.SQUELCH_CUTOFF) {
                if (squelchOpen) {
                    // Brief squelch-close static burst on link drop, then clean silence
                    squelchOpen = false;
                    int tailLen = Math.min(pcm.length, sampleRate / 40);
                    for (int i = 0; i < tailLen; i++) {
                        double env = 1.0 - (double) i / tailLen;
                        double n = noiseLp.process(noiseHp.process(nextNoise())) * 0.28 * env;
                        pcm[i] = toShort(n);
                    }
                    Arrays.fill(pcm, tailLen, pcm.length, (short) 0);
                } else {
                    Arrays.fill(pcm, (short) 0);
                }
                return;
            }
            squelchOpen = true;

            double noiseFloor = 0.015 + Math.pow(1.0 - q, 1.65) * 0.58;
            double dropoutProb = q < 0.65 ? Math.pow((0.65 - q) / 0.65, 2.0) * 0.00045 : 0.0;
            int quantHoldPeriod = q < 0.42 ? (q < 0.25 ? 4 : 2) : 1;
            double flutterDepth = q < 0.75 ? (0.75 - q) * 0.55 : 0.0;
            double flutterStep = (2.0 * Math.PI * (7.0 + (1.0 - q) * 9.0)) / sampleRate;

            for (int i = 0; i < pcm.length; i++) {
                double in = pcm[i] / 32768.0;

                // 1. Military voice bandpass (320 Hz – 2.9 kHz)
                double bp = voiceLp.process(voiceHp.process(in));

                // 2. Soft-clip compression (PRC-152 intercom punch)
                double comp = Math.tanh(bp * 1.75) * 0.82;

                // 3. Low-SNR digital vocoder / sample-hold grit
                if (quantHoldPeriod > 1) {
                    if (++quantHoldCounter >= quantHoldPeriod) {
                        quantHoldCounter = 0;
                        quantHeldSample = Math.round(comp * 28.0) / 28.0;
                    }
                    comp = quantHeldSample;
                }

                // 4. Multipath flutter + squelch micro-dropouts
                flutterPhase += flutterStep;
                if (flutterPhase > Math.PI * 2.0) {
                    flutterPhase -= Math.PI * 2.0;
                }
                double fade = 1.0 - flutterDepth * (0.5 + 0.5 * Math.sin(flutterPhase));

                if (dropoutSamples > 0) {
                    dropoutSamples--;
                    comp = 0.0;
                } else if (dropoutProb > 0.0 && nextUnit() < dropoutProb) {
                    // 18–55 ms realistic VHF/digital dropout
                    dropoutSamples = (int) (sampleRate * (0.018 + nextUnit() * 0.037));
                    comp = 0.0;
                }

                // 5. Band-limited radio speaker static
                double staticNoise = noiseLp.process(noiseHp.process(nextNoise())) * noiseFloor;

                // 6. Distinctive EW barrage-jamming swept buzz when actively jammed
                double jamTone = 0.0;
                if (jamDominated) {
                    double jamIntensity = Math.min(1.0, (1.0 - q) * 1.15);
                    double sweepHz = 210.0 + 380.0 * (0.5 + 0.5 * Math.sin(flutterPhase * 1.7));
                    jamPhase += (2.0 * Math.PI * sweepHz) / sampleRate;
                    if (jamPhase > Math.PI * 2.0) {
                        jamPhase -= Math.PI * 2.0;
                    }
                    double buzz = Math.tanh(Math.sin(jamPhase) * 2.2) * 0.24 * jamIntensity;
                    jamTone = buzz;
                    staticNoise *= (1.0 + 0.55 * jamIntensity);
                }

                double voiceGain = 0.40 + 0.60 * q;
                double mixed = comp * fade * voiceGain + staticNoise + jamTone;
                pcm[i] = toShort(Math.tanh(mixed * 1.1));
            }
        }

        private double nextNoise() {
            return nextUnit() * 2.0 - 1.0;
        }

        private double nextUnit() {
            long x = rngState;
            x ^= (x << 13);
            x ^= (x >>> 7);
            x ^= (x << 17);
            rngState = x;
            return ((x >>> 11) * 0x1.0p-53);
        }
    }

    /** Generates a crisp 18 ms tactical PTT key-down chirp/click frame. */
    public static short[] generatePttClick(int sampleRate) {
        int len = Math.max(128, (sampleRate * 18) / 1000);
        short[] out = new short[len];
        for (int i = 0; i < len; i++) {
            double t = (double) i / sampleRate;
            double env = Math.sin(Math.PI * i / len);
            double wave = Math.sin(2.0 * Math.PI * 1350.0 * t) * 0.22 * env;
            out[i] = toShort(wave);
        }
        return out;
    }

    /** Generates a 45 ms FM squelch-release tail ("kssht"). */
    public static short[] generateSquelchTail(int sampleRate) {
        int len = Math.max(256, (sampleRate * 45) / 1000);
        short[] out = new short[len];
        Session tmp = new Session(sampleRate, 0x123456789ABCDEF0L);
        for (int i = 0; i < len; i++) {
            double env = Math.pow(1.0 - (double) i / len, 1.2);
            double n = tmp.noiseLp.process(tmp.noiseHp.process(tmp.nextNoise()));
            out[i] = toShort(Math.tanh(n * 1.15) * 0.55 * env);
        }
        return out;
    }

    private static short toShort(double sample) {
        double clamped = Math.max(-1.0, Math.min(1.0, sample));
        return (short) Math.round(clamped * 32767.0);
    }

    /** Standard RBJ 2nd-order Butterworth IIR biquad filter. */
    private static final class Biquad {
        private final double b0, b1, b2, a1, a2;
        private double x1, x2, y1, y2;

        private Biquad(double b0, double b1, double b2, double a1, double a2) {
            this.b0 = b0;
            this.b1 = b1;
            this.b2 = b2;
            this.a1 = a1;
            this.a2 = a2;
        }

        static Biquad lowPass(int sampleRate, double cutoffHz, double q) {
            double w0 = 2.0 * Math.PI * cutoffHz / sampleRate;
            double cosW0 = Math.cos(w0);
            double alpha = Math.sin(w0) / (2.0 * q);
            double a0 = 1.0 + alpha;
            return new Biquad(
                    ((1.0 - cosW0) * 0.5) / a0,
                    (1.0 - cosW0) / a0,
                    ((1.0 - cosW0) * 0.5) / a0,
                    (-2.0 * cosW0) / a0,
                    (1.0 - alpha) / a0);
        }

        static Biquad highPass(int sampleRate, double cutoffHz, double q) {
            double w0 = 2.0 * Math.PI * cutoffHz / sampleRate;
            double cosW0 = Math.cos(w0);
            double alpha = Math.sin(w0) / (2.0 * q);
            double a0 = 1.0 + alpha;
            return new Biquad(
                    ((1.0 + cosW0) * 0.5) / a0,
                    -(1.0 + cosW0) / a0,
                    ((1.0 + cosW0) * 0.5) / a0,
                    (-2.0 * cosW0) / a0,
                    (1.0 - alpha) / a0);
        }

        double process(double x0) {
            double y0 = b0 * x0 + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2;
            x2 = x1;
            x1 = x0;
            y2 = y1;
            y1 = y0;
            return y0;
        }
    }
}
