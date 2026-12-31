package com.conasg.modernwarfare.core.sensing;

import com.conasg.modernwarfare.core.math.Vec3;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FarTrailTest {

    private static FarTrail flown(double seconds, double speed) {
        FarTrail trail = new FarTrail(FarTrail.Kind.ROCKET, 1, 0.3);
        for (int i = 0; i <= seconds * 60; i++) {
            trail.leave(new Vec3(0, 100 + i / 60.0 * speed, 0), 1, 4, i / 60.0);
        }
        return trail;
    }

    @Test
    void neverGrowsBeyondWhatIsWorthDrawing() {
        assertTrue(flown(24, 200).places(24).size() <= 181, "a long trail must not cost more and more");
    }

    @Test
    void widensAndFadesUntilNothingIsLeft() {
        FarTrail trail = flown(5, 60);
        List<FarTrail.Place> places = trail.places(5);
        FarTrail.Place oldest = places.getFirst();
        FarTrail.Place newest = places.getLast();
        assertTrue(oldest.radius() > newest.radius() * 1.5, "old smoke has spread");
        assertTrue(oldest.opacity() < newest.opacity(), "old smoke is thinner");
        assertFalse(trail.isOver(20));
        assertTrue(trail.isOver(5 + FarTrail.Kind.ROCKET.life() + 1));
        assertTrue(trail.places(40).isEmpty());
    }

    @Test
    void driftsWithoutJumping() {
        FarTrail trail = flown(2, 60);
        for (int frame = 0; frame < 600; frame++) {
            Vec3 before = trail.places(2 + frame / 60.0).getLast().at();
            Vec3 after = trail.places(2 + (frame + 1) / 60.0).getLast().at();
            assertTrue(before.distance(after) < 0.05, "smoke jumped by " + before.distance(after) + " in frame " + frame);
        }
    }

    @Test
    void doesNotJoinWhatWasApart() {
        FarTrail trail = flown(1, 60);
        trail.pause(1.1);
        trail.leave(new Vec3(500, 100, 0), 1, 4, 3);
        assertEquals(1, trail.places(3).stream().filter(place -> place.opacity() == 0).count(), "a gap between the two");
    }

    @Test
    void smokeOverAWreckRisesAndLeansWithTheWind() {
        FarTrail trail = new FarTrail(FarTrail.Kind.WRECK, 1, 0);
        for (int i = 0; i < 60 * 40; i++) {
            trail.leave(new Vec3(0, 64, 0), 1, 3, i / 60.0);
        }
        List<FarTrail.Place> places = trail.places(40);
        assertTrue(places.size() > 15, "only " + places.size());
        double top = places.getFirst().at().y() - 64;
        assertTrue(top > 35 && top < 80, "it is " + top + " blocks high");
        assertTrue(places.getFirst().at().x() > 15, "the wind has bent it");
        for (int i = 1; i < places.size(); i++) {
            assertTrue(places.get(i - 1).at().y() > places.get(i).at().y() - 1, "older smoke is higher");
        }
    }

    @Test
    void onlyHighPlanesLeaveIce() {
        assertEquals(0, FarTrail.contrail(200));
        assertEquals(1, FarTrail.contrail(400));
    }
}
