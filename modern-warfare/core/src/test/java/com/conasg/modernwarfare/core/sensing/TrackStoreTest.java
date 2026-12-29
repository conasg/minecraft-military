package com.conasg.modernwarfare.core.sensing;

import com.conasg.modernwarfare.core.math.Vec3;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TrackStoreTest {

    private static final double DT = 0.05;

    private static Detection det(long id, double x) {
        return new Detection(id, new Vec3(x, 0, 0), Vec3.ZERO);
    }

    @Test
    void detectionCreatesAFullConfidenceTrack() {
        TrackStore store = new TrackStore(5.0, 0.5);
        store.update(List.of(det(1, 10)), 1.0, DT);

        assertEquals(1, store.size());
        Track t = store.get(1).orElseThrow();
        assertEquals(1.0, t.confidence(), 1e-9);
        assertEquals(1.0, t.lastSeenTime(), 1e-9);
        assertEquals(10.0, t.position().x(), 1e-9);
    }

    @Test
    void anUnrefreshedTrackDecaysThenDrops() {
        TrackStore store = new TrackStore(100.0, 0.5); // confidence is the limiter: 0.5/s -> 0 at 2 s
        store.update(List.of(det(1, 10)), 0.0, DT);

        double now = 0.0;
        for (int i = 0; i < 20; i++) { // advance 1 s with no detections
            now += DT;
            store.update(List.of(), now, DT);
        }
        Track mid = store.get(1).orElseThrow();
        assertTrue(mid.confidence() < 1.0 && mid.confidence() > 0.0, "should be partway decayed: " + mid.confidence());

        while (now < 2.2) { // past the 2 s point where confidence hits 0
            now += DT;
            store.update(List.of(), now, DT);
        }
        assertTrue(store.get(1).isEmpty(), "fully-decayed track should be dropped");
    }

    @Test
    void maxAgeDropsATrackEvenWithoutConfidenceDecay() {
        TrackStore store = new TrackStore(1.0, 0.0); // no decay; pure 1 s age limit
        store.update(List.of(det(1, 10)), 0.0, DT);

        double now = 0.0;
        while (now < 0.9) {
            now += DT;
            store.update(List.of(), now, DT);
        }
        assertTrue(store.get(1).isPresent(), "still within max age");

        while (now < 1.2) {
            now += DT;
            store.update(List.of(), now, DT);
        }
        assertTrue(store.get(1).isEmpty(), "dropped once older than max age");
    }

    @Test
    void aFreshDetectionResetsConfidenceAndPosition() {
        TrackStore store = new TrackStore(5.0, 0.5);
        store.update(List.of(det(1, 10)), 0.0, DT);

        double now = 0.0;
        for (int i = 0; i < 10; i++) { // decay for ~0.5 s
            now += DT;
            store.update(List.of(), now, DT);
        }
        assertTrue(store.get(1).orElseThrow().confidence() < 1.0);

        now += DT;
        store.update(List.of(det(1, 42)), now, DT); // re-detected, moved
        Track t = store.get(1).orElseThrow();
        assertEquals(1.0, t.confidence(), 1e-9);
        assertEquals(now, t.lastSeenTime(), 1e-9);
        assertEquals(42.0, t.position().x(), 1e-9);
    }

    @Test
    void aCoastingTrackExtrapolatesSmoothlyAlongVelocity() {
        TrackStore store = new TrackStore(5.0, 0.5);
        store.update(List.of(new Detection(1, new Vec3(0, 10, 0), new Vec3(20, 0, 0))), 0.0, DT);

        double now = 0.0;
        for (int i = 0; i < 10; i++) { // 0.5 s coasting at 20 blocks/s -> x = 10
            now += DT;
            store.update(List.of(), now, DT);
        }
        Track coasting = store.get(1).orElseThrow();
        assertTrue(coasting.confidence() < 1.0);
        assertEquals(10.0, coasting.position().x(), 1e-6);
    }

    @Test
    void tracksAreIndependentPerId() {
        TrackStore store = new TrackStore(5.0, 0.5);
        store.update(List.of(det(1, 10), det(2, 20)), 0.0, DT);
        assertEquals(2, store.size());
        store.update(List.of(det(1, 11)), 0.05, DT); // only refresh #1
        assertEquals(1.0, store.get(1).orElseThrow().confidence(), 1e-9);
        assertTrue(store.get(2).orElseThrow().confidence() < 1.0);
    }
}
