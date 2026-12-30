package com.conasg.modernwarfare.core.flight;

import com.conasg.modernwarfare.core.math.Vec3;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OnlookerTest {

    private static Vec3 way(double seconds) {
        return new Vec3(60 * seconds, 80, 0);
    }

    @Test
    void somebodyOnItsWayMattersBeforeItGetsThere() {
        List<Onlooker> one = List.of(new Onlooker(new Vec3(700, 64, 0), 0, 220));
        assertEquals(8, Onlooker.soonest(OnlookerTest::way, one));
        assertEquals(Double.POSITIVE_INFINITY, Onlooker.soonest(OnlookerTest::way, List.of(new Onlooker(new Vec3(300, 64, 400), 0, 220))), "it passes by");
        assertEquals(0, Onlooker.soonest(OnlookerTest::way, List.of(new Onlooker(new Vec3(-100, 64, 0), 0, 220))), "right behind it");
    }

    /** Wherever a jet turns, it cannot get there sooner than we say. */
    @Test
    void aJetIsNeverASurprise() {
        for (int degrees = 0; degrees < 360; degrees += 15) {
            Vec3 from = new Vec3(400 + 900 * Math.sin(Math.toRadians(degrees)), 200, 900 * Math.cos(Math.toRadians(degrees)));
            double said = Onlooker.soonest(OnlookerTest::way, List.of(new Onlooker(from, 80, 220)));
            Vec3 jet = from;
            for (int tick = 0; tick < 280; tick++) {
                Vec3 missile = way(tick / 20.0);
                Vec3 to = missile.sub(jet).withY(0);
                jet = jet.add(to.normalize().scale(4));
                if (jet.horizontalDistance(missile) < 220) {
                    assertTrue(said <= tick / 20.0 + 1, "from " + degrees + " it is there after " + tick / 20.0 + " s, not " + said);
                    break;
                }
            }
        }
    }
}
