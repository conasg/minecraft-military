package com.conasg.overpressure.core;

import com.conasg.overpressure.core.math.Vec3;
import com.conasg.overpressure.core.physics.BlastPhysics;
import com.conasg.overpressure.core.physics.BlastRadii;
import com.conasg.overpressure.core.spec.BlastProfile;
import com.conasg.overpressure.core.spec.BlastSpec;
import com.conasg.overpressure.core.spec.BurstGeometry;
import com.conasg.overpressure.core.visual.CloudNoiseVolume;
import com.conasg.overpressure.core.visual.FireballCloudModel;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FireballVisualsTest {

    private static final Vec3 O = new Vec3(0, 64, 0);

    private static FireballCloudModel model(BlastSpec spec, double lifeSec, boolean mushroom) {
        BlastRadii radii = BlastPhysics.characteristicRadii(spec);
        double plumeScale = Math.max(0.28, Math.min(9.5, 0.22 * spec.cubeRootMass() * spec.worldScale() * 1.45));
        return FireballCloudModel.of(spec, radii, plumeScale, lifeSec, false, mushroom, true);
    }

    private static FireballCloudModel nuke() {
        return model(BlastSpec.tacticalNuke500t(O, BurstGeometry.SURFACE, BlastSpec.DEFAULT_WORLD_SCALE), 80.0, true);
    }

    @Test
    void capRisesMonotonicallyAndStabilises() {
        FireballCloudModel m = nuke();
        double prevY = -1, prevMajor = -1, prevRoll = -1;
        for (double t = 0; t <= 80.0; t += 0.25) {
            FireballCloudModel.State s = m.sample(t);
            assertTrue(s.capCenterY() >= prevY - 1e-9, "cap must never sink at t=" + t);
            assertTrue(s.capMajorRadius() >= prevMajor - 1e-9, "cap must never shrink at t=" + t);
            assertTrue(s.rollAngleRad() >= prevRoll - 1e-9, "roll must accumulate at t=" + t);
            assertEquals(0.48, s.capMinorRadius() / s.capMajorRadius(), 1e-9);
            prevY = s.capCenterY();
            prevMajor = s.capMajorRadius();
            prevRoll = s.rollAngleRad();
        }
        assertTrue(m.sample(0.55 * 80.0).capCenterY() >= 0.85 * m.capTargetY(), "≈risen by 55% of life");
        assertTrue(m.sample(80.0).capFlatten() > 0.3, "stabilised mushroom cap flattens/spreads");
        assertEquals(0.0, m.sample(1.0).capFlatten(), 1e-6, "young cap is still round");
    }

    @Test
    void riseStartsGentlyThenAccelerates() {
        FireballCloudModel m = nuke();
        double v0 = m.sample(0.5).capCenterY() - m.sample(0.0).capCenterY();
        double vMid = m.sample(10.5).capCenterY() - m.sample(10.0).capCenterY();
        assertTrue(vMid > v0, "buoyant rise accelerates from rest");
    }

    @Test
    void nuclearFireballIsWhiteHotWithDoubleFlashAndCoolsToDullRed() {
        FireballCloudModel m = nuke();
        FireballCloudModel.State t0 = m.sample(0.0);
        FireballCloudModel.State dip = m.sample(0.12);
        FireballCloudModel.State second = m.sample(0.35);
        assertTrue(t0.fireballTemperatureK() > 6500.0);
        assertTrue(dip.fireballTemperatureK() < second.fireballTemperatureK(), "thermal minimum then second pulse");
        // Plasma fireball stays fiercely incandescent well past daylight flash-blindness recovery
        FireballCloudModel.State t5 = m.sample(5.0);
        assertTrue(t5.fireballTemperatureK() > 3500.0, "nuclear plasma still blazing white-gold at 5 s");
        assertTrue(t5.fireballLuminosity() > 0.85, "nuclear fireball still bright at 5 s");
        assertTrue(m.sample(30.0).fireballTemperatureK() < 1500.0, "cooled down to ember glow");
        assertTrue(t0.fireballTurbulence() < 0.15, "early nuclear fireball is a smooth sphere");
        assertTrue(m.sample(9.0).fireballTurbulence() > 0.9, "decelerated fireball is turbulent");
        // The rising fireball becomes the torus.
        assertEquals(m.sample(5.0).capCenterY(), m.sample(5.0).fireballCenterY(), 1e-9);
    }

    @Test
    void fireballRadiusGrowsMonotonicallyToItsMaximum() {
        FireballCloudModel m = nuke();
        double prev = -1;
        for (double t = 0; t <= 10.0; t += 0.05) {
            double r = m.sample(t).fireballRadius();
            assertTrue(r >= prev);
            prev = r;
        }
        double fbR = BlastPhysics.fireballRadiusBlocks(BlastSpec.tacticalNuke500t(O, BurstGeometry.SURFACE, BlastSpec.DEFAULT_WORLD_SCALE));
        assertEquals(fbR * 1.15, m.sample(30.0).fireballRadius(), fbR * 0.01);
    }

    @Test
    void profileDrivesSootAndTemperature() {
        BlastSpec he = BlastSpec.builder(O).energyMJ(2_000).profile(BlastProfile.HIGH_EXPLOSIVE).build();
        BlastSpec tb = BlastSpec.builder(O).energyMJ(2_000).profile(BlastProfile.THERMOBARIC).build();
        BlastSpec np = BlastSpec.builder(O).energyMJ(2_000).profile(BlastProfile.NAPALM).build();
        FireballCloudModel mHe = model(he, 20, false);
        FireballCloudModel mTb = model(tb, 20, false);
        FireballCloudModel mNp = model(np, 20, false);
        FireballCloudModel mNuke = nuke();

        assertTrue(mNp.soot() > mHe.soot());
        assertTrue(mHe.soot() > mTb.soot());
        assertTrue(mTb.soot() > mNuke.soot());

        assertTrue(mTb.peakTemperatureK() > mHe.peakTemperatureK(), "thermobaric burns hotter/brighter");
        assertTrue(mNp.peakTemperatureK() < mHe.peakTemperatureK(), "sooty napalm reads as a cooler orange");
        assertTrue(mHe.peakTemperatureK() > 2000 && mHe.peakTemperatureK() < 4000);
        assertTrue(mTb.luminousDurationSec() > mHe.luminousDurationSec(), "thermobaric fireball lingers");
    }

    @Test
    void kineticImpactHasNoFireAtAll() {
        BlastSpec k = BlastSpec.kineticImpact(O, 3_000, BlastSpec.DEFAULT_WORLD_SCALE);
        FireballCloudModel m = model(k, 20, false);
        for (double t = 0; t < 20; t += 0.5) {
            FireballCloudModel.State s = m.sample(t);
            assertEquals(0.0, s.fireballLuminosity());
            assertEquals(0.0, s.coreHeat());
            assertEquals(0.0, s.fireballTemperatureK());
        }
    }

    @Test
    void no2TintOnlyForNuclearMidLife() {
        FireballCloudModel n = nuke();
        assertEquals(0.0, n.sample(0.5).no2Tint(), 1e-6);
        assertTrue(n.sample(12.0).no2Tint() > 0.3);
        assertTrue(n.sample(79.0).no2Tint() < 0.05, "condensation whitens the cap late");

        FireballCloudModel he = model(BlastSpec.builder(O).energyMJ(2_000).build(), 20, false);
        for (double t = 0; t < 20; t += 0.5) {
            assertEquals(0.0, he.sample(t).no2Tint());
        }
    }

    @Test
    void heAndFuelFireballsMatchObservedMunitionSizesAndDurations() {
        // Bare HE warheads (~50 kg and ~450 kg) + oxygen-deficient afterburning
        BlastSpec bare50 = BlastSpec.builder(O).tntEquivalentKg(50).profile(BlastProfile.HIGH_EXPLOSIVE).build();
        BlastSpec bare450 = BlastSpec.builder(O).tntEquivalentKg(450).profile(BlastProfile.HIGH_EXPLOSIVE).build();
        assertEquals(13.5, 2.0 * BlastPhysics.fireballRadiusMeters(bare50), 1.5);
        assertEquals(27.3, 2.0 * BlastPhysics.fireballRadiusMeters(bare450), 2.5);
        assertEquals(0.39, model(bare50, 10, false).luminousDurationSec(), 0.08);
        assertEquals(0.78, model(bare450, 20, false).luminousDurationSec(), 0.12);

        // Fuel-laden airframes (Shahed ~45 kg petrol, Storm Shadow ~240 kg Jet-A1): CCPS buoyant fuel fireball
        BlastSpec shahed = BlastSpec.builder(O).tntEquivalentKg(50).fuelMassKg(45.0).profile(BlastProfile.HIGH_EXPLOSIVE).build();
        BlastSpec storm = BlastSpec.builder(O).tntEquivalentKg(450).fuelMassKg(240.0).profile(BlastProfile.HIGH_EXPLOSIVE).build();
        assertTrue(BlastPhysics.fireballRadiusMeters(shahed) > BlastPhysics.fireballRadiusMeters(bare50) * 1.35,
                "Shahed petrol load expands fireball substantially");
        assertTrue(BlastPhysics.fireballRadiusMeters(storm) > BlastPhysics.fireballRadiusMeters(bare450) * 1.35,
                "Storm Shadow Jet-A1 load expands fireball substantially");
        FireballCloudModel mShahed = model(shahed, 15, false);
        FireballCloudModel mStorm = model(storm, 25, false);
        assertEquals(1.4, mShahed.luminousDurationSec(), 0.3, "Shahed fuel fireball is brief");
        assertEquals(2.5, mStorm.luminousDurationSec(), 0.4, "Storm Shadow fuel fireball rolls on a little longer");
        // Combustion plateau stays blazing hot (>= 2000 K) halfway through the burn (not dull brown!)
        assertTrue(mStorm.sample(mStorm.luminousDurationSec() * 0.5).fireballTemperatureK() >= 2000.0);

        // Fuel-rich fills burn bigger and longer
        BlastSpec tb = BlastSpec.builder(O).tntEquivalentKg(450).profile(BlastProfile.THERMOBARIC).build();
        assertTrue(BlastPhysics.fireballRadiusMeters(tb) > BlastPhysics.fireballRadiusMeters(bare450));
        assertTrue(model(tb, 20, true).luminousDurationSec() > model(bare450, 20, true).luminousDurationSec());
    }

    @Test
    void biggerYieldMakesBiggerCloud() {
        FireballCloudModel small = model(BlastSpec.builder(O).energyMJ(150).build(), 15, false);
        FireballCloudModel large = model(BlastSpec.builder(O).energyMJ(3_800).build(), 25, false);
        assertTrue(large.sample(10).capCenterY() > small.sample(10).capCenterY());
        assertTrue(large.sample(10).capMajorRadius() > small.sample(10).capMajorRadius());
        assertTrue(large.sample(10).fireballRadius() > small.sample(10).fireballRadius());
    }

    // --- Noise volume ---

    @Test
    void noiseVolumeIsDeterministicAndFullRange() {
        byte[] a = CloudNoiseVolume.bake(32, 42L);
        byte[] b = CloudNoiseVolume.bake(32, 42L);
        assertEquals(32 * 32 * 32 * 4, a.length);
        assertArrayEquals(a, b);
        // R (billow) uses full [0..255]; GBA (isotropic curl) are symmetric around 128 and span wide
        int bLo = 255, bHi = 0;
        for (int i = 0; i < a.length; i += 4) {
            int v = a[i] & 0xFF;
            bLo = Math.min(bLo, v);
            bHi = Math.max(bHi, v);
        }
        assertTrue(bLo < 10 && bHi > 245, "billow channel uses full 8-bit range");
        for (int c = 1; c < 4; c++) {
            int lo = 255, hi = 0;
            long sum = 0;
            for (int i = c; i < a.length; i += 4) {
                int v = a[i] & 0xFF;
                lo = Math.min(lo, v);
                hi = Math.max(hi, v);
                sum += v;
            }
            double mean = (double) sum / (32 * 32 * 32);
            assertTrue(Math.abs(mean - 128.0) < 2.0, "curl channel " + c + " zero-centered around 128, got " + mean);
            assertTrue(lo < 45 && hi > 210, "curl channel " + c + " spans wide symmetric range: " + lo + ".." + hi);
        }
        assertThrows(IllegalArgumentException.class, () -> CloudNoiseVolume.bake(40, 1L));
    }

    @Test
    void curlFieldIsDivergenceFree() {
        int n = 32;
        byte[] v = CloudNoiseVolume.bake(n, 13L);
        double divAbsSum = 0.0;
        double gradMagSum = 0.0;
        for (int z = 0; z < n; z++) {
            int zm = (z - 1) & (n - 1);
            int zp = (z + 1) & (n - 1);
            for (int y = 0; y < n; y++) {
                int ym = (y - 1) & (n - 1);
                int yp = (y + 1) & (n - 1);
                for (int x = 0; x < n; x++) {
                    int xm = (x - 1) & (n - 1);
                    int xp = (x + 1) & (n - 1);
                    double dCx = (voxel(v, n, xp, y, z, 1) - voxel(v, n, xm, y, z, 1));
                    double dCy = (voxel(v, n, x, yp, z, 2) - voxel(v, n, x, ym, z, 2));
                    double dCz = (voxel(v, n, x, y, zp, 3) - voxel(v, n, x, y, zm, 3));
                    divAbsSum += Math.abs(dCx + dCy + dCz);
                    gradMagSum += Math.abs(dCx) + Math.abs(dCy) + Math.abs(dCz);
                }
            }
        }
        // Only 8-bit quantization noise remains: discrete divergence is < 6% of component gradients
        assertTrue(divAbsSum / gradMagSum < 0.06,
                "curl field must be divergence-free, ratio=" + (divAbsSum / gradMagSum));
    }

    private static int voxel(byte[] v, int n, int x, int y, int z, int c) {
        return (v[((z * n + y) * n + x) * 4 + c] & 0xFF) - 128;
    }

    @Test
    void noiseVolumeTilesSeamlesslyOnEveryAxis() {
        int n = 32;
        byte[] v = CloudNoiseVolume.bake(n, 7L);
        for (int c = 0; c < 4; c++) {
            for (int axis = 0; axis < 3; axis++) {
                double seam = 0, interior = 0;
                int count = 0;
                for (int a = 0; a < n; a++) {
                    for (int b = 0; b < n; b++) {
                        seam += Math.abs(at(v, n, axis, n - 1, a, b, c) - at(v, n, axis, 0, a, b, c));
                        interior += Math.abs(at(v, n, axis, n / 2, a, b, c) - at(v, n, axis, n / 2 + 1, a, b, c));
                        count++;
                    }
                }
                seam /= count;
                interior /= count;
                assertTrue(seam < interior * 1.35 + 1.0,
                        "channel " + c + " axis " + axis + " seam " + seam + " vs interior " + interior);
            }
        }
    }

    private static int at(byte[] v, int n, int axis, int i, int a, int b, int c) {
        int x, y, z;
        switch (axis) {
            case 0 -> { x = i; y = a; z = b; }
            case 1 -> { x = a; y = i; z = b; }
            default -> { x = a; y = b; z = i; }
        }
        return v[((z * n + y) * n + x) * 4 + c] & 0xFF;
    }
}
