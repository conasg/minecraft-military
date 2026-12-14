package com.conasg.acoustics.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ExplosionAudioSynthesizerTest {

    @Test
    void closeBlastIsSharperAndBrighterThanDistantMuffledBoom() {
        short[] closePcm = ExplosionAudioSynthesizer.synthesizeDirect(100.0, 18.0, 12345L);
        short[] farPcm = ExplosionAudioSynthesizer.synthesizeDirect(100.0, 900.0, 12345L);

        assertTrue(closePcm.length > ExplosionAudioSynthesizer.SAMPLE_RATE / 2);
        assertTrue(farPcm.length > closePcm.length, "Distant boom should stretch longer than close blast");

        // Verify peak normalization without clipping
        int closePeak = peakAbs(closePcm);
        int farPeak = peakAbs(farPcm);
        assertTrue(closePeak > 20_000 && closePeak <= 32_767);
        assertTrue(farPeak > 20_000 && farPeak <= 32_767);

        // Close blast has razor-sharp initial transient (first 10 ms RMS >> far blast first 10 ms RMS)
        double closeAttackRms = windowRms(closePcm, 0, 441); // first 10 ms
        double farAttackRms = windowRms(farPcm, 0, 441);
        assertTrue(closeAttackRms > farAttackRms * 2.5,
                "Close explosion should have a much sharper attack transient than distant boom: close="
                        + closeAttackRms + " far=" + farAttackRms);

        // Close blast has significantly more high-frequency spectral energy than distant boom
        double closeBright = ExplosionAudioSynthesizer.spectralBrightnessMetric(closePcm);
        double farBright = ExplosionAudioSynthesizer.spectralBrightnessMetric(farPcm);
        assertTrue(closeBright > farBright * 2.0,
                "Close explosion should be spectrally brighter than distant muffled boom: close="
                        + closeBright + " far=" + farBright);
    }

    @Test
    void reflectionPulseIsSofterAndDarkerThanCloseDirectBlast() {
        short[] directClose = ExplosionAudioSynthesizer.synthesizeDirect(100.0, 25.0, 77L);
        short[] reflection = ExplosionAudioSynthesizer.synthesizeReflection(100.0, 240.0, 680.0, 77L);

        assertTrue(reflection.length > ExplosionAudioSynthesizer.SAMPLE_RATE / 2);
        assertTrue(peakAbs(reflection) > 15_000);

        // Reflection pulse swells softly (no dry duplicate click in the first 10 ms)
        double directAttack = windowRms(directClose, 0, 441);
        double reflAttack = windowRms(reflection, 0, 441);
        assertTrue(reflAttack < directAttack * 0.25,
                "Reflection should have a much softer attack than direct close blast");

        // Reflection is spectrally darker than direct close blast
        assertTrue(ExplosionAudioSynthesizer.spectralBrightnessMetric(reflection)
                < ExplosionAudioSynthesizer.spectralBrightnessMetric(directClose) * 0.45);
    }

    @Test
    void synthesisIsDeterministicForSameSeed() {
        short[] a = ExplosionAudioSynthesizer.synthesizeDirect(250.0, 320.0, 999L);
        short[] b = ExplosionAudioSynthesizer.synthesizeDirect(250.0, 320.0, 999L);
        assertArrayEquals(a, b);
    }

    @Test
    void directAndReflectionWaveformsFadeSmoothlyToSilenceWithoutAbruptCutoff() {
        short[][] clips = {
                ExplosionAudioSynthesizer.synthesizeDirect(100.0, 40.0, 11L),
                ExplosionAudioSynthesizer.synthesizeDirect(50_000.0, 1_000.0, 22L),
                ExplosionAudioSynthesizer.synthesizeReflection(50_000.0, 1_180.0, 450.0, 33L)
        };
        int win100ms = ExplosionAudioSynthesizer.SAMPLE_RATE / 10;
        for (short[] pcm : clips) {
            double peak = peakAbs(pcm) / 32768.0;
            double penultimateRms = windowRms(pcm, pcm.length - 3 * win100ms, 2 * win100ms);
            double tail100msRms = windowRms(pcm, pcm.length - win100ms, win100ms);
            assertTrue(penultimateRms < peak * 0.035,
                    "Clip should already be quiet before final 100ms fade (penultimateRms="
                            + penultimateRms + ", peak=" + peak + ")");
            assertTrue(tail100msRms < peak * 0.008,
                    "Final 100ms must fade smoothly to near-silence (tail100msRms="
                            + tail100msRms + ", peak=" + peak + ")");
            assertTrue(Math.abs(pcm[pcm.length - 1]) <= 4,
                    "Last sample must end at silence, got " + pcm[pcm.length - 1]);
        }
    }

    @Test
    void highEnergyDistantBlastHasZeroClippingOrFlatTopSaturation() {
        short[] nukeFar = ExplosionAudioSynthesizer.synthesizeDirect(500_000.0, 1_000.0, 42L);
        int peak = peakAbs(nukeFar);
        assertTrue(peak > 20_000 && peak <= 28_000,
                "Peak should stay safely normalized with headroom (~0.82), got " + peak);
        // Healthy crest factor in the energetic first second proves the bass wave is NOT squashed flat
        double firstSecRms = windowRms(nukeFar, 0, ExplosionAudioSynthesizer.SAMPLE_RATE);
        double crest = (peak / 32768.0) / Math.max(1e-6, firstSecRms);
        assertTrue(crest >= 2.6,
                "High-energy boom should preserve clean dynamic crest factor (not brickwall clipped), got " + crest);
        // Distant 1,000-block boom must remain deeply low-passed with zero post-filter clipping fizz
        double bright = ExplosionAudioSynthesizer.spectralBrightnessMetric(nukeFar);
        assertTrue(bright < 0.05,
                "1,000-block distant boom must remain dark and distortion-free, got brightness=" + bright);
    }

    @Test
    void blastDecayTailHasSmoothContinuousEnvelopeWithoutAmChop() {
        short[] nuke = ExplosionAudioSynthesizer.synthesizeDirect(500_000.0, 100.0, 42L);
        int win = ExplosionAudioSynthesizer.SAMPLE_RATE / 10; // 100 ms windows
        double prev = windowRms(nuke, 3 * win, win);
        for (int i = 4 * win; i + win <= nuke.length; i += win) {
            double cur = windowRms(nuke, i, win);
            if (prev > 0.015) {
                assertTrue(cur <= prev * 1.38,
                        "Tail envelope should roll smoothly without choppy amplitude spikes (prev="
                                + prev + ", cur=" + cur + " at t=" + (i / (double) ExplosionAudioSynthesizer.SAMPLE_RATE) + "s)");
            }
            prev = cur;
        }
    }

    @Test
    void kineticSlamIsSignificantlyBassierThanExplosionAndFadesSmoothly() {
        short[] heClose = ExplosionAudioSynthesizer.synthesizeDirect(400.0, 25.0, 555L);
        short[] slamClose = ExplosionAudioSynthesizer.synthesizeKineticSlam(400.0, 25.0, 555L);
        short[] slamFar = ExplosionAudioSynthesizer.synthesizeKineticSlam(400.0, 600.0, 555L);

        assertTrue(peakAbs(slamClose) > 20_000 && peakAbs(slamClose) <= 32_767);
        assertTrue(peakAbs(slamFar) > 20_000 && peakAbs(slamFar) <= 32_767);

        double heBright = ExplosionAudioSynthesizer.spectralBrightnessMetric(heClose);
        double slamCloseBright = ExplosionAudioSynthesizer.spectralBrightnessMetric(slamClose);
        double slamFarBright = ExplosionAudioSynthesizer.spectralBrightnessMetric(slamFar);
        assertTrue(slamCloseBright < heBright * 0.45,
                "Kinetic ground slam must be much bassier/darker than a sharp HE detonation (slam="
                        + slamCloseBright + ", he=" + heBright + ")");
        assertTrue(slamFarBright < slamCloseBright,
                "Distant kinetic slam must roll off darker than close-range slam");

        int win100ms = ExplosionAudioSynthesizer.SAMPLE_RATE / 10;
        double tailRms = windowRms(slamClose, slamClose.length - win100ms, win100ms);
        assertTrue(tailRms < (peakAbs(slamClose) / 32768.0) * 0.008,
                "Kinetic slam must fade cleanly to silence");
        assertTrue(Math.abs(slamClose[slamClose.length - 1]) <= 4);
    }

    private static int peakAbs(short[] pcm) {
        int max = 0;
        for (short s : pcm) {
            int a = Math.abs((int) s);
            if (a > max) max = a;
        }
        return max;
    }

    private static double windowRms(short[] pcm, int start, int len) {
        int end = Math.min(pcm.length, start + len);
        double sumSq = 0.0;
        for (int i = start; i < end; i++) {
            double v = pcm[i] / 32768.0;
            sumSq += v * v;
        }
        return Math.sqrt(sumSq / Math.max(1, end - start));
    }
}
