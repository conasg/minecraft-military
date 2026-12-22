package com.conasg.overpressure.core;

import com.conasg.overpressure.core.audio.BlastAudioSynthesizer;
import com.conasg.overpressure.core.math.Vec3;
import com.conasg.overpressure.core.spec.BlastProfile;
import com.conasg.overpressure.core.spec.BlastSpec;
import com.conasg.overpressure.core.spec.BurstGeometry;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

class BlastAudioSynthesizerTest {

    @Test
    void closeBlastIsSharperAndHigherFrequencyThanDistantThuddingBoom() {
        BlastSpec cruise = BlastSpec.cruiseMissileMedium(new Vec3(0, 64, 0), BlastSpec.DEFAULT_WORLD_SCALE);
        short[] close = BlastAudioSynthesizer.synthesizeMono16(cruise, 15.0, false, false);
        short[] far = BlastAudioSynthesizer.synthesizeMono16(cruise, 260.0, false, false);

        assertTrue(close.length >= BlastAudioSynthesizer.SAMPLE_RATE, "close clip should be >= 1s");
        assertTrue(far.length > close.length, "distant boom should stretch longer with acoustic dispersion");

        // Zero-crossing rate in the initial 250ms reflects high-frequency sharpness vs muffled distant thud
        double closeZcr = zeroCrossingRate(close, 0, BlastAudioSynthesizer.SAMPLE_RATE / 4);
        double farZcr = zeroCrossingRate(far, 0, BlastAudioSynthesizer.SAMPLE_RATE / 4);
        assertTrue(closeZcr > farZcr * 2.0,
                "close blast should be dramatically sharper/higher-frequency than 260-block distant boom (close="
                        + String.format("%.4f", closeZcr) + ", far=" + String.format("%.4f", farZcr) + ")");
    }

    @Test
    void durationAndCharacterScaleAcrossBombletFuelHeAndNuclear() {
        Vec3 o = new Vec3(0, 64, 0);
        double scale = BlastSpec.DEFAULT_WORLD_SCALE;
        short[] bomblet = BlastAudioSynthesizer.synthesizeMono16(
                BlastSpec.builder(o).tntEquivalentKg(0.30).profile(BlastProfile.FRAG_BOMBLET).worldScale(scale).build(),
                120.0, false, false);
        short[] fuel = BlastAudioSynthesizer.synthesizeMono16(
                BlastSpec.builder(o).tntEquivalentKg(8.0).profile(BlastProfile.THERMOBARIC).worldScale(scale).build(),
                120.0, false, false);
        short[] nuke = BlastAudioSynthesizer.synthesizeMono16(
                BlastSpec.tacticalNuke500t(o, BurstGeometry.SURFACE, scale),
                240.0, false, false);
        short[] napalm = BlastAudioSynthesizer.synthesizeMono16(
                BlastSpec.napalm(o, 180.0, scale), 40.0, false, false);

        assertTrue(bomblet.length < fuel.length, "Storm Shadow fuel boom should outlast bomblet pop");
        assertTrue(fuel.length < nuke.length, "500t nuke boom should be dramatically longer than fuel crash");
        assertTrue(rms(bomblet) > 0.05 && rms(nuke) > 0.05 && rms(napalm) > 0.05,
                "all synthesized blast clips must carry healthy audible signal");
    }

    @Test
    void ruggedTerrainProducesStrongerRollingLandscapeEchoTailThanFlatPlains() {
        BlastSpec cruise = BlastSpec.cruiseMissileMedium(new Vec3(0, 64, 0), BlastSpec.DEFAULT_WORLD_SCALE);
        short[] flat = BlastAudioSynthesizer.synthesizeMono16(cruise, 180.0, false, false, 0.0);
        short[] hills = BlastAudioSynthesizer.synthesizeMono16(cruise, 180.0, false, false, 1.0);

        assertTrue(hills.length > flat.length, "mountain/valley terrain should sustain a longer rolling echo tail");
        int start = BlastAudioSynthesizer.SAMPLE_RATE; // 1.0s..3.0s rolling echo window
        int end = Math.min(flat.length, BlastAudioSynthesizer.SAMPLE_RATE * 3);
        double flatTailRms = rmsSlice(flat, start, end);
        double hillsTailRms = rmsSlice(hills, start, end);
        assertTrue(hillsTailRms > flatTailRms * 1.35,
                "rugged terrain should produce noticeably stronger rolling echoes (flat="
                        + String.format("%.4f", flatTailRms) + ", hills=" + String.format("%.4f", hillsTailRms) + ")");
    }

    @Test
    void fuelReleaseCracksThenHissesUntilIgnition() {
        int rate = BlastAudioSynthesizer.SAMPLE_RATE;
        for (double dist : new double[] {10.0, 60.0, 200.0}) {
            short[] pcm = BlastAudioSynthesizer.synthesizeFuelRelease(dist, 5L);
            double crack = rmsSlice(pcm, 0, rate / 20);
            double hiss = rmsSlice(pcm, rate / 4, rate * 7 / 10);
            double after = rmsSlice(pcm, rate * 105 / 100, pcm.length);
            assertTrue(hiss > 0.05, "hiss must stay clearly audible at " + dist + ", got " + hiss);
            assertTrue(crack > hiss, "the casing burst opens it at " + dist + ", " + crack + " vs " + hiss);
            assertTrue(after < hiss * 0.2, "it is spent once the mist ignites, got " + after);
        }
    }

    private static double zeroCrossingRate(short[] pcm, int start, int len) {
        int end = Math.min(pcm.length - 1, start + len);
        int crossings = 0;
        for (int i = start; i < end; i++) {
            if ((pcm[i] >= 0) != (pcm[i + 1] >= 0)) {
                crossings++;
            }
        }
        return (double) crossings / Math.max(1, end - start);
    }

    private static double rms(short[] pcm) {
        return rmsSlice(pcm, 0, pcm.length);
    }

    private static double rmsSlice(short[] pcm, int start, int end) {
        int s0 = Math.max(0, start);
        int s1 = Math.min(pcm.length, end);
        if (s1 <= s0) {
            return 0.0;
        }
        double sum = 0.0;
        for (int i = s0; i < s1; i++) {
            double v = pcm[i] / 32768.0;
            sum += v * v;
        }
        return Math.sqrt(sum / (s1 - s0));
    }
}
