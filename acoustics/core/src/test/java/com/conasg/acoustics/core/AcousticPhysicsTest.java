package com.conasg.acoustics.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class AcousticPhysicsTest {

    @Test
    void energyAndDistanceScaleAudibilityAndLodAcrossOneThousandPlusBlocks() {
        AcousticEventSpec small = AcousticEventSpec.explosion(0, 64, 0, 0.5, 1L);
        AcousticEventSpec cruise = AcousticEventSpec.explosion(0, 64, 0, 100.0, 2L);
        AcousticEventSpec nuke = AcousticEventSpec.explosion(0, 64, 0, 500_000.0, 3L);

        // 0.5 MJ small blast: loud close, culled at 1,000 blocks
        assertEquals(AcousticLod.HIGH, AcousticPhysics.classifyLod(small, 30.0));
        assertEquals(AcousticLod.MEDIUM, AcousticPhysics.classifyLod(small, 220.0));
        assertEquals(AcousticLod.CULL, AcousticPhysics.classifyLod(small, 1_000.0));
        assertTrue(AcousticPhysics.maxAudibleRangeBlocks(small) < 900.0);

        // 100 MJ cruise HE: audible well past 1,000 blocks with HIGH / MEDIUM / LOW tiers
        assertEquals(AcousticLod.HIGH, AcousticPhysics.classifyLod(cruise, 30.0));
        assertEquals(AcousticLod.MEDIUM, AcousticPhysics.classifyLod(cruise, 220.0));
        assertEquals(AcousticLod.LOW, AcousticPhysics.classifyLod(cruise, 950.0));
        assertEquals(AcousticLod.LOW, AcousticPhysics.classifyLod(cruise, 1_200.0));
        assertTrue(AcousticPhysics.maxAudibleRangeBlocks(cruise) > 1_200.0);

        // 500,000 MJ tactical nuke: audible past 3,000+ blocks
        assertTrue(AcousticPhysics.receivedSplDb(nuke, 3_000.0) > AcousticPhysics.AUDIBILITY_THRESHOLD_DB);
        assertEquals(AcousticLod.LOW, AcousticPhysics.classifyLod(nuke, 3_000.0));
        assertTrue(AcousticPhysics.maxAudibleRangeBlocks(nuke) > 3_200.0);
    }

    @Test
    void receivedSplDecreasesMonotonicallyWithDistance() {
        AcousticEventSpec spec = AcousticEventSpec.explosion(0, 64, 0, 500.0, 42L);
        double prev = Double.POSITIVE_INFINITY;
        for (double r : new double[]{1, 10, 50, 150, 400, 1000, 2000, 3500}) {
            double db = AcousticPhysics.receivedSplDb(spec, r);
            assertTrue(db < prev, "SPL should strictly decrease at r=" + r);
            prev = db;
        }
    }

    @Test
    void speedOfSoundAndSupersonicNearFieldCurveAreMonotonic() {
        AcousticEventSpec linear = AcousticEventSpec.builder(0, 64, 0)
                .energyMJ(100.0).supersonicNearField(false).build();
        AcousticEventSpec shock = AcousticEventSpec.builder(0, 64, 0)
                .energyMJ(10_000.0).supersonicNearField(true).build();

        assertEquals(1000.0 / 343.0, AcousticPhysics.propagationTimeSeconds(linear, 1000.0), 1e-6);

        double prevT = -1.0;
        for (double r = 0.0; r <= 2000.0; r += 25.0) {
            double t = AcousticPhysics.propagationTimeSeconds(shock, r);
            assertTrue(t > prevT, "Shock arrival time must strictly increase at r=" + r);
            assertTrue(t <= r / AcousticPhysics.SPEED_OF_SOUND + 1e-9,
                    "Supersonic shock must arrive no later than acoustic speed");
            prevT = t;
        }
        // Near-field supersonic arrival should be noticeably faster than acoustic speed
        assertTrue(AcousticPhysics.propagationTimeSeconds(shock, 40.0)
                < AcousticPhysics.acousticTravelTimeSeconds(40.0));
    }

    @Test
    void atmosphericAbsorptionAndEfxGainHfDecreaseSmoothlyWithDistance() {
        double c0 = AcousticPhysics.atmosphericCutoffHz(0.0);
        double c100 = AcousticPhysics.atmosphericCutoffHz(100.0);
        double c500 = AcousticPhysics.atmosphericCutoffHz(500.0);
        double c1500 = AcousticPhysics.atmosphericCutoffHz(1500.0);

        assertEquals(AcousticPhysics.MAX_CUTOFF_HZ, c0, 1e-6);
        assertTrue(c0 > c100 && c100 > c500 && c500 > c1500 && c1500 >= AcousticPhysics.MIN_CUTOFF_HZ);

        float hf0 = AcousticPhysics.cutoffHzToEfxGainHf(c0);
        float hf500 = AcousticPhysics.cutoffHzToEfxGainHf(c500);
        float hf1500 = AcousticPhysics.cutoffHzToEfxGainHf(c1500);
        assertEquals(1.0f, hf0, 1e-5f);
        assertTrue(hf0 > hf500 && hf500 > hf1500 && hf1500 >= 0.015f);

        // Local occlusion lowers effective cutoff further
        assertTrue(AcousticPhysics.effectiveCutoffHz(100.0, 0.8) < c100);
        assertTrue(AcousticPhysics.occlusionToEfxGain(0.8) < AcousticPhysics.occlusionToEfxGain(0.0));
    }
}
