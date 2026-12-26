package com.conasg.modernwarfare.core.sensing;

import com.conasg.modernwarfare.core.math.Vec3;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Radars that see, and what they give away while they do. */
class ListeningTest {

    private static final Vec3 BASE = new Vec3(0, 70, 0);
    private static final NoseRadar.Spec NOSE = new NoseRadar.Spec(600, 60);

    @Test
    void aRadarIsHeardFromFurtherThanItSees() {
        Emission dish = Emission.allRound(BASE, 384);
        assertTrue(dish.reaches(new Vec3(700, 100, 0)));
        assertTrue(dish.reaches(new Vec3(-300, 100, -600)), "it turns all the way round");
        assertFalse(dish.reaches(new Vec3(800, 100, 0)));
    }

    @Test
    void oneThatLooksOneWayIsHardToHearFromBehind() {
        Emission array = new Emission(BASE, 600, new Vec3(0, 0, 1), Math.toRadians(60));
        assertTrue(array.reaches(new Vec3(0, 100, 1100)));
        assertFalse(array.reaches(new Vec3(0, 100, -500)));
        assertTrue(array.reaches(new Vec3(0, 100, -300)), "but close by it is");
        assertTrue(array.reaches(BASE));
    }

    @Test
    void flyingPastFindsTheBase() {
        RadarEars ears = new RadarEars();
        ears.hear(1, new Vec3(0, 150, -600), BASE, true, 0);
        RadarEars.Heard first = ears.heard(new Vec3(0, 150, -600), 0).getFirst();
        assertTrue(first.place().isEmpty(), "from one spot there is only a direction");
        assertTrue(first.way().z() > 0.95);
        double found = -1;
        for (int i = 1; i < 60 && found < 0; i++) { // across its front at 50 blocks a second, listening twice a second
            Vec3 ear = new Vec3(i * 25, 150, -600);
            ears.hear(1, ear, BASE, true, i * 0.5);
            found = ears.heard(ear, i * 0.5).getFirst().place().isPresent() ? i * 0.5 : -1;
        }
        assertTrue(found >= 1 && found < 4, "found after " + found + " s");
        assertEquals(BASE, ears.heard(new Vec3(100, 150, -600), 31).getFirst().place().orElseThrow());
    }

    @Test
    void flyingStraightAtItSaysNothingOfHowFarItIs() {
        RadarEars ears = new RadarEars();
        for (int i = 0; i < 20; i++) {
            ears.hear(1, new Vec3(0, 70, -900 + i * 25), BASE, true, i * 0.5);
        }
        assertTrue(ears.heard(new Vec3(0, 70, -425), 10).getFirst().place().isEmpty());
    }

    @Test
    void aBaseIsRememberedAfterItFallsSilentButADirectionIsNot() {
        RadarEars ears = new RadarEars();
        ears.hear(1, new Vec3(0, 150, -600), BASE, true, 0);
        ears.hear(1, new Vec3(200, 150, -600), BASE, true, 1);
        ears.hear(2, new Vec3(200, 150, -600), new Vec3(500, 70, 0), true, 1);
        Vec3 later = new Vec3(300, 150, -600);
        List<RadarEars.Heard> kept = ears.heard(later, 60);
        assertEquals(1, kept.size());
        assertTrue(kept.getFirst().quiet() && kept.getFirst().place().isPresent());
        assertTrue(kept.getFirst().way().x() < 0, "seen from where we are now");
        assertTrue(ears.heard(later, 2000).isEmpty());
    }

    @Test
    void anotherPlaneFliesOnSoItsPlaceIsLost() {
        RadarEars ears = new RadarEars();
        Vec3 there = new Vec3(0, 150, 0);
        ears.hear(5, new Vec3(0, 150, -300), there, false, 0);
        ears.hear(5, new Vec3(60, 150, -300), there, false, 0.1);
        assertTrue(ears.heard(new Vec3(60, 150, -300), 0.1).getFirst().place().isPresent(), "two at once can tell");
        ears.hear(5, new Vec3(70, 150, -300), new Vec3(50, 150, 0), false, 0.6);
        assertTrue(ears.heard(new Vec3(70, 150, -300), 0.6).getFirst().place().isEmpty(), "but it has moved since");
        assertTrue(ears.heard(new Vec3(70, 150, -300), 5).isEmpty());
    }

    @Test
    void twoStationsFarApartCrossTheirBearings() {
        Vec3 jet = new Vec3(0, 200, 800);
        assertTrue(RadarEars.crosses(new Vec3(0, 70, 0), new Vec3(150, 70, 0), jet));
        assertFalse(RadarEars.crosses(new Vec3(0, 70, 0), new Vec3(20, 70, 0), jet));
    }

    @Test
    void theNoseRadarSeesOnlyAheadAndNotThroughHills() {
        NoseRadar nose = new NoseRadar(NOSE);
        nose.face(new Vec3(1, 0, 0));
        List<DetectableTarget> world = List.of(one(1, new Vec3(500, 150, 100)), one(2, new Vec3(-100, 150, 0)), one(3, new Vec3(700, 150, 0)),
                new DetectableTarget(4, new Vec3(300, 150, 0), Vec3.ZERO, 0.2), one(5, new Vec3(200, 90, 100)));
        Set<Long> seen = nose.update(new Vec3(0, 150, 0), world, (from, to) -> to.y() > 100, 0.25).stream()
                .map(Detection::id).collect(Collectors.toSet());
        assertEquals(Set.of(1L), seen, "not behind, too far, too small or hidden");
        assertTrue(nose.emission(new Vec3(0, 150, 0)).reaches(new Vec3(1100, 150, 0)), "and is heard twice as far off");
    }

    private static DetectableTarget one(long id, Vec3 at) {
        return new DetectableTarget(id, at, Vec3.ZERO);
    }
}
