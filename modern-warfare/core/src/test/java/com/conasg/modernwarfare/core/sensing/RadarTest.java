package com.conasg.modernwarfare.core.sensing;

import com.conasg.modernwarfare.core.math.Vec3;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The radar end to end: a sweeping sensor feeding a track store. */
class RadarTest {

    private static final double DT = 0.05;
    private static final Vec3 ORIGIN = Vec3.ZERO;

    private static double rad(double deg) {
        return Math.toRadians(deg);
    }

    @Test
    void aStationaryTargetIsTrackedAndPersistsBetweenSweeps() {
        // 90°/s => 4 s rotation; maxAge 5 s > rotation, so the track survives the gap between passes.
        Radar radar = new Radar(new RadarSensor(200, rad(5), rad(90), 0, false), new TrackStore(5.0, 0.15));
        DetectableTarget target = new DetectableTarget(1, new Vec3(100, 10, 0), Vec3.ZERO); // bearing 90°

        boolean everTracked = false;
        int continuousAfterFirst = 0;
        boolean firstSeen = false;
        for (int i = 0; i < 200; i++) { // 10 s, ~2.5 rotations
            radar.tick(ORIGIN, List.of(target), LineOfSight.ALWAYS_CLEAR, DT);
            boolean present = !radar.tracks().isEmpty();
            everTracked |= present;
            if (present) {
                firstSeen = true;
            } else if (firstSeen) {
                continuousAfterFirst++; // ticks where it dropped out after first being seen
            }
        }
        assertTrue(everTracked, "the target should be detected");
        assertEquals(0, continuousAfterFirst, "track should persist continuously once acquired (maxAge > rotation)");
        assertEquals(1, radar.tracks().size(), "exactly one track for the one target");
    }

    @Test
    void aTargetThatDisappearsFadesFromTheTrackList() {
        Radar radar = new Radar(new RadarSensor(200, rad(5), rad(180), 0, false), new TrackStore(2.0, 0.5));
        DetectableTarget target = new DetectableTarget(1, new Vec3(100, 10, 0), Vec3.ZERO);

        for (int i = 0; i < 80; i++) { // 4 s of presence -> acquired
            radar.tick(ORIGIN, List.of(target), LineOfSight.ALWAYS_CLEAR, DT);
        }
        assertTrue(!radar.tracks().isEmpty(), "should be tracked while present");

        for (int i = 0; i < 80; i++) { // 4 s with the target gone from the world
            radar.tick(ORIGIN, List.of(), LineOfSight.ALWAYS_CLEAR, DT);
        }
        assertTrue(radar.tracks().isEmpty(), "track should fade out once the target is gone");
    }

    @Test
    void multipleTargetsEachGetTheirOwnTrack() {
        Radar radar = new Radar(new RadarSensor(300, rad(5), rad(180), 0, false), new TrackStore(5.0, 0.1));
        List<DetectableTarget> targets = List.of(
                new DetectableTarget(1, new Vec3(100, 10, 0), Vec3.ZERO),
                new DetectableTarget(2, new Vec3(-120, 10, 40), Vec3.ZERO),
                new DetectableTarget(3, new Vec3(0, 10, 150), Vec3.ZERO));
        for (int i = 0; i < 60; i++) { // > one 2 s rotation
            radar.tick(ORIGIN, targets, LineOfSight.ALWAYS_CLEAR, DT);
        }
        assertEquals(3, radar.tracks().size());
    }

    @Test
    void clearTracksImmediatelyInvalidatesThePicture() {
        Radar radar = new Radar(new RadarSensor(200, rad(180), 0, 0, false), new TrackStore(5.0, 0.1));
        radar.tick(ORIGIN, List.of(
                new DetectableTarget(1, new Vec3(100, 10, 0), Vec3.ZERO)), LineOfSight.ALWAYS_CLEAR, DT);
        assertEquals(1, radar.tracks().size());

        radar.clearTracks();

        assertTrue(radar.tracks().isEmpty());
    }
}
