package com.conasg.modernwarfare.core.sensing;

import com.conasg.modernwarfare.core.math.Vec3;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RadarSensorTest {

    private static final double DT = 0.05; // 20 Hz
    private static final Vec3 ORIGIN = Vec3.ZERO;

    private static double rad(double deg) {
        return Math.toRadians(deg);
    }

    /** A target at the given compass bearing (degrees, 0 = +Z), range, and altitude. */
    private static DetectableTarget atBearing(long id, double bearingDeg, double range, double y) {
        double a = rad(bearingDeg);
        return new DetectableTarget(id, new Vec3(Math.sin(a) * range, y, Math.cos(a) * range), Vec3.ZERO);
    }

    private static boolean detectedWithin(RadarSensor radar, DetectableTarget t, LineOfSight los, int ticks) {
        for (int i = 0; i < ticks; i++) {
            if (!radar.update(ORIGIN, List.of(t), los, DT).isEmpty()) {
                return true;
            }
        }
        return false;
    }

    @Test
    void sweepDetectsAnInRangeTargetWithinOneRotation() {
        RadarSensor radar = new RadarSensor(200, rad(5), rad(90), 0, false); // 4 s/rotation
        DetectableTarget t = atBearing(1, 90, 100, 10);
        assertTrue(detectedWithin(radar, t, LineOfSight.ALWAYS_CLEAR, 90));
    }

    /** Launch detection: a boosting missile's plume (signature > 1) is seen beyond nominal range. */
    @Test
    void highSignatureTargetIsSeenBeyondNominalRange() {
        double a = rad(90);
        Vec3 farOut = new Vec3(Math.sin(a) * 380, 60, Math.cos(a) * 380); // 380 > 200 nominal
        DetectableTarget flare = new DetectableTarget(1, farOut, Vec3.ZERO, 2.5);
        DetectableTarget quiet = new DetectableTarget(2, farOut, Vec3.ZERO);
        assertTrue(detectedWithin(new RadarSensor(200, rad(5), rad(90), 0, false),
                        flare, LineOfSight.ALWAYS_CLEAR, 90),
                "a 2.5x-signature plume at 380 blocks should be inside the scaled envelope");
        assertFalse(detectedWithin(new RadarSensor(200, rad(5), rad(90), 0, false),
                        quiet, LineOfSight.ALWAYS_CLEAR, 90),
                "a signature-1 airframe at 380 blocks must stay outside the 200-block envelope");
    }

    @Test
    void targetIsNotDetectedBeforeTheBeamReachesIt() {
        RadarSensor radar = new RadarSensor(200, rad(5), rad(90), 0, false);
        DetectableTarget east = atBearing(1, 90, 100, 10); // beam starts at bearing 0
        // First tick: beam is near bearing 0, the target is 90° away -> not yet seen.
        assertTrue(radar.update(ORIGIN, List.of(east), LineOfSight.ALWAYS_CLEAR, DT).isEmpty());
    }

    @Test
    void outOfRangeIsNeverDetected() {
        RadarSensor radar = new RadarSensor(200, rad(5), rad(90), 0, false);
        DetectableTarget tooFar = atBearing(1, 90, 300, 10);
        assertFalse(detectedWithin(radar, tooFar, LineOfSight.ALWAYS_CLEAR, 100));
    }

    @Test
    void belowAltitudeFloorIsNeverDetected() {
        RadarSensor radar = new RadarSensor(200, rad(5), rad(90), 64, false);
        DetectableTarget low = atBearing(1, 90, 100, 30); // y=30 < floor 64
        assertFalse(detectedWithin(radar, low, LineOfSight.ALWAYS_CLEAR, 100));
    }

    @Test
    void lineOfSightGatesDetectionWhenRequired() {
        DetectableTarget t = atBearing(1, 90, 100, 10);
        assertFalse(detectedWithin(new RadarSensor(200, rad(5), rad(90), 0, true), t, (a, b) -> false, 100),
                "blocked LOS should hide the target");
        assertTrue(detectedWithin(new RadarSensor(200, rad(5), rad(90), 0, true), t, LineOfSight.ALWAYS_CLEAR, 100),
                "clear LOS should reveal it");
    }

    @Test
    void aFullRotationCoversEveryBearing() {
        RadarSensor radar = new RadarSensor(200, rad(5), rad(90), 0, false);
        List<DetectableTarget> ring = new ArrayList<>();
        for (int k = 0; k < 8; k++) {
            ring.add(atBearing(k, k * 45.0, 120, 10));
        }
        Set<Long> seen = new HashSet<>();
        for (int i = 0; i < 100; i++) { // > one 4 s rotation
            for (Detection d : radar.update(ORIGIN, ring, LineOfSight.ALWAYS_CLEAR, DT)) {
                seen.add(d.id());
            }
        }
        assertEquals(8, seen.size(), "every in-range bearing should be detected at least once per rotation");
    }

    @Test
    void aFastSweepDoesNotSkipTargetsBetweenTicks() {
        // 720°/s => 36°/tick, far wider than the 10° beam. Naive "is the beam pointing at it now?"
        // would skip bearings between ticks; the swept-arc coverage must still catch them all.
        RadarSensor radar = new RadarSensor(200, rad(5), rad(720), 0, false);
        List<DetectableTarget> ring = new ArrayList<>();
        for (int k = 0; k < 8; k++) {
            ring.add(atBearing(k, k * 45.0, 120, 10));
        }
        Set<Long> seen = new HashSet<>();
        for (int i = 0; i < 20; i++) { // a couple of full rotations
            for (Detection d : radar.update(ORIGIN, ring, LineOfSight.ALWAYS_CLEAR, DT)) {
                seen.add(d.id());
            }
        }
        assertEquals(8, seen.size(), "swept-arc coverage must not skip bearings even at high sweep rate");
    }

    @Test
    void staringSensorSeesOnlyItsSector() {
        // A phased-array stare: 60-deg half-width fixed on bearing 90 deg (+X), no sweep.
        RadarSensor radar = new RadarSensor(200, rad(60), 0.0, -64, false, rad(90));
        LineOfSight clear = (a, b) -> true;

        DetectableTarget inSector = atBearing(1, 90, 100, 10);     // dead ahead
        DetectableTarget sectorEdge = atBearing(2, 40, 100, 10);   // 50 deg off boresight - inside
        DetectableTarget behind = atBearing(3, 270, 100, 10);      // directly behind

        assertTrue(detectedWithin(radar, inSector, clear, 5), "boresight target seen immediately");
        assertTrue(detectedWithin(radar, sectorEdge, clear, 5), "in-sector target seen");
        assertFalse(detectedWithin(radar, behind, clear, 100), "a staring array is blind behind its face");
    }
}
