package com.conasg.overpressure.core;

import com.conasg.overpressure.core.math.Vec3;
import com.conasg.overpressure.core.physics.BlastPhysics;
import com.conasg.overpressure.core.physics.BlastRadii;
import com.conasg.overpressure.core.physics.PromptExposure;
import com.conasg.overpressure.core.physics.ShockwaveExposure;
import com.conasg.overpressure.core.physics.TraumaModel;
import com.conasg.overpressure.core.spec.BlastSpec;
import com.conasg.overpressure.core.spec.BurstGeometry;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class BlastPhysicsCalibrationTest {

    @Test
    void printAndVerifyFullMunitionCalibrationTable() {
        double scale = BlastSpec.DEFAULT_WORLD_SCALE; // 0.60 blocks/m
        Vec3 origin = new Vec3(0, 64, 0);

        Map<String, BlastSpec> arsenal = new LinkedHashMap<>();
        arsenal.put("Bomblet (1kg)", BlastSpec.clusterBomblet(origin, scale));
        arsenal.put("Strike Drone (30kg)", BlastSpec.strikeDrone(origin, scale));
        arsenal.put("Cruise Small (100kg)", BlastSpec.cruiseMissileSmall(origin, scale));
        arsenal.put("MIRV Warhead (150kg)", BlastSpec.mirvWarhead(origin, scale));
        arsenal.put("Cruise Med (400kg)", BlastSpec.cruiseMissileMedium(origin, scale));
        arsenal.put("Ballistic (500kg)", BlastSpec.ballisticMissile(origin, scale));
        arsenal.put("Cruise Large (900kg)", BlastSpec.cruiseMissileLarge(origin, scale));
        arsenal.put("Napalm (150MJ)", BlastSpec.napalm(origin, 150.0, scale));
        arsenal.put("White Phos (150MJ)", BlastSpec.thermite(origin, 28.0, 150.0, scale));
        arsenal.put("Toxic Gas (50MJ)", BlastSpec.toxicGas(origin, 50.0, scale));
        arsenal.put("Tactical Nuke (500t)", BlastSpec.tacticalNuke500t(origin, BurstGeometry.SURFACE, scale));

        System.out.println("\n=== OVERPRESSURE CALIBRATION TABLE (worldScale = " + scale + " blocks/m) ===");
        System.out.printf("%-22s | %5s | %9s | %9s | %6s | %6s | %6s | %6s | %6s | %5s%n",
                "Munition", "Fball", "Soil(R/D)", "Rock(R/D)", "Struct", "Lethal", "Glass", "Therm", "Blind", "Plume");
        System.out.println("-".repeat(114));

        for (Map.Entry<String, BlastSpec> e : arsenal.entrySet()) {
            BlastRadii r = BlastPhysics.characteristicRadii(e.getValue());
            System.out.printf("%-22s | %5.1f | %4.1f/%4.1f | %4.1f/%4.1f | %6.1f | %6.1f | %6.1f | %6.1f | %6.1f | %5.1f%n",
                    e.getKey(),
                    r.fireballRadius(),
                    r.craterRadiusSoil(), r.craterDepthSoil(),
                    r.craterRadiusStone(), r.craterDepthStone(),
                    r.moderateStructuralRadius(),
                    r.lethalOpenRadius(),
                    r.fragileGlassRadius(),
                    r.thermalIgnitionRadius(),
                    r.flashBlindnessRadius(),
                    r.plumeHeight());
        }

        // Verify strict monotonic growth across HE warheads
        BlastRadii drone = BlastPhysics.characteristicRadii(arsenal.get("Strike Drone (30kg)"));
        BlastRadii smallC = BlastPhysics.characteristicRadii(arsenal.get("Cruise Small (100kg)"));
        BlastRadii medC = BlastPhysics.characteristicRadii(arsenal.get("Cruise Med (400kg)"));
        BlastRadii largeC = BlastPhysics.characteristicRadii(arsenal.get("Cruise Large (900kg)"));
        BlastRadii nuke = BlastPhysics.characteristicRadii(arsenal.get("Tactical Nuke (500t)"));

        assertTrue(drone.craterRadiusSoil() < smallC.craterRadiusSoil());
        assertTrue(smallC.craterRadiusSoil() < medC.craterRadiusSoil());
        assertTrue(medC.craterRadiusSoil() < largeC.craterRadiusSoil());
        assertTrue(largeC.craterRadiusSoil() < nuke.craterRadiusSoil());
        assertTrue(drone.craterRadiusStone() < drone.craterRadiusSoil(), "Stone crater must be smaller than soil");
        assertTrue(nuke.plumeHeight() <= 286.0 && nuke.plumeHeight() > 200.0,
                "500t nuke mushroom cloud should crest dramatically inside Minecraft skybox");
    }

    @Test
    void tacticalNukeBlindsWhenLookingSetsFireImmediatelyAndKillsOnDelayedShockwave() {
        BlastSpec nuke = BlastSpec.tacticalNuke500t(new Vec3(0, 64, 0), BurstGeometry.SURFACE, 0.60);
        Vec3 playerPos = new Vec3(100, 65, 0); // 100 blocks (~167 m real) away

        // Stage 1a: Player looking directly AT the detonation in LOS
        PromptExposure lookingAt = TraumaModel.evaluatePrompt(nuke, playerPos, new Vec3(-1, 0, 0), true);
        assertTrue(lookingAt.doubleFlash(), "Nuclear detonation must trigger double-flash");
        assertTrue(lookingAt.flashBlindnessTicks() >= 100,
                "Looking straight at a 500t nuke from 100 blocks must cause strong flash blindness, got " + lookingAt.flashBlindnessTicks());
        assertTrue(lookingAt.ignitesEntity(), "Exposed player in LOS at 100 blocks must immediately catch fire");
        assertTrue(lookingAt.burnTicks() >= 100);

        // Stage 1b: Player looking AWAY in LOS -> NO flash blindness, still catches thermal burn on exposed back
        PromptExposure lookingAway = TraumaModel.evaluatePrompt(nuke, playerPos, new Vec3(1, 0, 0), true);
        assertEquals(0, lookingAway.flashBlindnessTicks(), "Facing away must not cause retinal blindness");
        assertTrue(lookingAway.flashIntensity() > 0.2, "Sky glare should still be visible when facing away");
        assertTrue(lookingAway.ignitesEntity(), "Exposed player in LOS still receives thermal radiation");

        // Stage 1c: Player behind an opaque wall -> NO blindness and NO thermal ignition
        PromptExposure occluded = TraumaModel.evaluatePrompt(nuke, playerPos, new Vec3(-1, 0, 0), false);
        assertEquals(0, occluded.flashBlindnessTicks());
        assertFalse(occluded.ignitesEntity());

        // Stage 2: Delayed shockwave arrives shortly after flash (at 100 blocks, ~5-6 ticks at 343 blocks/s) and kills!
        double openP = BlastPhysics.peakOverpressureKPa(nuke, 100.0);
        double openI = BlastPhysics.specificImpulseKPaMs(nuke, 100.0);
        ShockwaveExposure delayedHit = TraumaModel.evaluateShockwave(nuke, playerPos, openP, openI, 1.0);
        assertTrue(delayedHit.arrivalTicks() >= 4,
                "Shockwave at 100 blocks must arrive after prompt flash, got " + delayedHit.arrivalTicks() + " ticks");
        assertTrue(delayedHit.lethal(), "Open-ground shockwave 100 blocks from 500t nuke must be lethal");
        assertEquals(ShockwaveExposure.TraumaTier.LETHAL, delayedHit.tier());
    }

    @Test
    void ballisticMissileAt60BlocksIsSurvivableConcussionNotInstaKill() {
        BlastSpec ballistic = BlastSpec.ballisticMissile(new Vec3(0, 64, 0), BlastSpec.DEFAULT_WORLD_SCALE);
        Vec3 playerPos = new Vec3(60, 65, 0);

        double p = BlastPhysics.peakOverpressureKPa(ballistic, 60.0);
        double imp = BlastPhysics.specificImpulseKPaMs(ballistic, 60.0);
        ShockwaveExposure exp = TraumaModel.evaluateShockwave(ballistic, playerPos, p, imp, 1.0);

        assertFalse(exp.lethal(), "Ballistic missile at 60 blocks should not insta-kill, got dmg=" + exp.totalDamageHp());
        assertTrue(exp.totalDamageHp() < 12.0, "Damage at 60 blocks should be light/survivable, got " + exp.totalDamageHp());
        assertTrue(exp.cameraShake() > 0.2, "Should still feel strong shockwave shake at 60 blocks");
    }

    @Test
    void smallBombletAt20MetersHurtsAndDisorientsWithoutInstaKilling() {
        // 1:1 meter scale, 1 kg cluster bomblet 20 meters away in open LOS
        BlastSpec bomblet = BlastSpec.clusterBomblet(new Vec3(0, 64, 0), 1.0);
        Vec3 playerPos = new Vec3(20, 65, 0);

        double p = BlastPhysics.peakOverpressureKPa(bomblet, 20.0);
        double imp = BlastPhysics.specificImpulseKPaMs(bomblet, 20.0);
        ShockwaveExposure openHit = TraumaModel.evaluateShockwave(bomblet, playerPos, p, imp, 1.0);

        assertFalse(openHit.lethal(), "1 kg bomblet at 20 m should not insta-kill");
        assertTrue(openHit.totalDamageHp() > 1.0 && openHit.totalDamageHp() < 14.0,
                "Expected wounding non-lethal damage, got " + openHit.totalDamageHp());
        assertTrue(openHit.concussionTicks() >= 40, "Should disorient/concuss for at least 2s");
        assertTrue(openHit.deafnessTicks() >= 50, "Should ring ears/muffle audio for at least 2.5s");
        assertTrue(openHit.blurIntensity() > 0.2, "Should trigger concussion blur");
        assertTrue(openHit.tinnitusIntensity() > 0.25, "Should trigger ear-ringing");
        assertTrue(openHit.knockbackVelocity().length() > 0.05, "Should apply physical knockback");
    }

    @Test
    void airburstAmplifiesMidFieldOverpressureAndEliminatesCrater() {
        BlastSpec surface = BlastSpec.builder(0, 64, 0).energyMJ(500.0)
                .burstGeometry(BurstGeometry.SURFACE).worldScale(1.0).build();
        BlastSpec airburst = BlastSpec.builder(0, 74, 0).energyMJ(500.0)
                .burstGeometry(BurstGeometry.airburst(10.0)).worldScale(1.0).build();

        assertTrue(BlastPhysics.effectiveCraterCoupling(airburst) < 0.05,
                "High airburst should produce virtually no ground crater");
        assertTrue(BlastPhysics.peakOverpressureKPa(airburst, 25.0) > BlastPhysics.peakOverpressureKPa(surface, 25.0),
                "Optimal airburst Mach stem should amplify mid-field overpressure");
    }

    @Test
    void highAltitudeNuclearAirburstAmplifiesEmpReachWhileConventionalHasNone() {
        double scale = BlastSpec.DEFAULT_WORLD_SCALE;
        BlastSpec surfaceNuke = BlastSpec.tacticalNuke500t(new Vec3(0, 64, 0), BurstGeometry.SURFACE, scale);
        BlastSpec empNuke = BlastSpec.tacticalNuke500t(new Vec3(0, 204, 0), BurstGeometry.airburst(140.0), scale);
        BlastSpec ballistic = BlastSpec.ballisticMissile(new Vec3(0, 64, 0), scale);

        double surfaceEmp = BlastPhysics.empRadiusBlocks(surfaceNuke);
        double highEmp = BlastPhysics.empRadiusBlocks(empNuke);

        assertEquals(0.0, BlastPhysics.empRadiusBlocks(ballistic), 1e-6, "Conventional HE must not emit EMP");
        assertTrue(surfaceEmp >= 60.0, "Surface nuke should have moderate EMP radius, got " + surfaceEmp);
        assertTrue(highEmp >= surfaceEmp * 3.0 && highEmp >= 300.0,
                "High-altitude EMP (+140 AGL) must multiply EMP radius dramatically, got " + highEmp);
    }

    @Test
    void shockwaveRadiusAndArrivalTimeAreExactInversesAndMatchMach1FarField() {
        double scale = BlastSpec.DEFAULT_WORLD_SCALE;
        BlastSpec bomblet = BlastSpec.clusterBomblet(new Vec3(0, 64, 0), scale);
        BlastSpec cruise = BlastSpec.cruiseMissileMedium(new Vec3(0, 64, 0), scale);
        BlastSpec nuke = BlastSpec.tacticalNuke500t(new Vec3(0, 64, 0), BurstGeometry.SURFACE, scale);

        for (BlastSpec spec : new BlastSpec[]{bomblet, cruise, nuke}) {
            for (double dist : new double[]{10.0, 50.0, 120.0, 343.0, 686.0}) {
                double t = BlastPhysics.shockwaveArrivalSeconds(spec, dist);
                double r = BlastPhysics.shockwaveRadiusBlocks(spec, t);
                assertEquals(dist, r, 1e-3, "shockwaveRadiusBlocks(shockwaveArrivalSeconds(d)) must equal d");
            }
            // Far-field propagation from 343 -> 686 blocks must take ~1.000s (exact Mach 1 = 343 blocks/s)
            double dtFar = BlastPhysics.shockwaveArrivalSeconds(spec, 686.0)
                    - BlastPhysics.shockwaveArrivalSeconds(spec, 343.0);
            assertEquals(1.0, dtFar, 0.015, "Far-field shockwave must travel at 343 blocks/s");
        }
        assertEquals(20, BlastPhysics.acousticArrivalTicks(343.0), "Pure acoustic 343 blocks must take 20 ticks (1s)");
    }

    @Test
    void biggerCloudsAreSeenFromFartherOff() {
        Vec3 origin = new Vec3(0, 64, 0);
        double scale = BlastSpec.DEFAULT_WORLD_SCALE;
        BlastSpec nuke = BlastSpec.tacticalNuke500t(origin, BurstGeometry.SURFACE, scale);
        double cruise = BlastPhysics.sightRangeBlocks(BlastSpec.cruiseMissileMedium(origin, scale));
        assertEquals(300.0, BlastPhysics.sightRangeBlocks(BlastSpec.clusterBomblet(origin, scale)));
        assertTrue(cruise > 900.0 && cruise < 1400.0, "cruise missile " + cruise);
        assertTrue(BlastPhysics.sightRangeBlocks(nuke) > 4000.0, "nuke " + BlastPhysics.sightRangeBlocks(nuke));
        assertEquals(1400.0, BlastPhysics.characteristicRadii(nuke).visualRange(), "felt no farther than before");
    }
}
