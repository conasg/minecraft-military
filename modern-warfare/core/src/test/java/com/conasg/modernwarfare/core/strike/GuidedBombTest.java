package com.conasg.modernwarfare.core.strike;

import com.conasg.modernwarfare.core.math.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** How far the drone's small bombs glide, and how well they follow the camera. */
class GuidedBombTest {

    private static final Vec3 CRUISING = new Vec3(0, 0, 26);

    /** How near it came, with the target driving off at a speed. */
    private static double misses(double height, Vec3 target, Vec3 moving) {
        GuidedBomb bomb = new GuidedBomb(new Vec3(0, height, 0), CRUISING);
        Vec3 at = target;
        double nearest = 1e9;
        for (int i = 0; i < GuidedBomb.LONGEST && bomb.position().y() > at.y() - 1; i++) {
            Vec3 before = bomb.position();
            bomb.step(at, moving);
            at = at.add(moving.scale(0.05));
            for (int k = 0; k <= 10; k++) {
                nearest = Math.min(nearest, before.lerp(bomb.position(), k / 10.0).distance(at));
            }
        }
        return nearest;
    }

    @Test
    void strikesWhereTheCameraPoints() {
        for (double height : new double[]{60, 100, 180}) {
            for (double far : new double[]{0.6, 1.2, 1.8}) {
                for (double side : new double[]{0, -0.5, 0.5}) {
                    double miss = misses(height, new Vec3(side * height, 0, far * height), Vec3.ZERO);
                    assertTrue(miss < 1, "from " + height + " at " + far + ", " + side + " it missed by " + miss);
                }
            }
        }
    }

    @Test
    void followsSomethingThatDrivesOff() {
        for (Vec3 moving : new Vec3[]{new Vec3(12, 0, 0), new Vec3(-8, 0, 12), new Vec3(0, 0, -14)}) {
            double miss = misses(100, new Vec3(0, 0, 130), moving);
            assertTrue(miss < 1.6, "it missed by " + miss + " at " + moving);
        }
    }

    @Test
    void knowsBeforehandHowFarItGets() {
        Vec3 from = new Vec3(0, 100, 0);
        assertTrue(GuidedBomb.reaches(from, CRUISING, new Vec3(0, 0, 180)));
        assertFalse(GuidedBomb.reaches(from, CRUISING, new Vec3(0, 0, 700)), "it has no motor");
        assertFalse(GuidedBomb.reaches(from, CRUISING, new Vec3(0, 0, -200)), "nor can it turn round");
        assertFalse(GuidedBomb.reaches(new Vec3(0, 5, 0), CRUISING, new Vec3(0, 0, 8)), "nor go off beside the drone");
        double furthest = 0;
        for (double z = 50; z < 700; z += 10) {
            furthest = GuidedBomb.reaches(from, CRUISING, new Vec3(0, 0, z)) ? z : furthest;
        }
        assertTrue(furthest > 220 && furthest < 500, "from 100 up it should glide some way, not " + furthest);
    }

    @Test
    void fallsWhenNobodyShowsItAnything() {
        GuidedBomb bomb = new GuidedBomb(new Vec3(0, 100, 0), CRUISING);
        for (int i = 0; i < 60; i++) {
            bomb.step(null, Vec3.ZERO);
        }
        assertTrue(bomb.position().y() < 40);
    }
}
